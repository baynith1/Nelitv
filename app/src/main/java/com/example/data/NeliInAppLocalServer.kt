package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.LiveChannel
import com.example.player.TokenManager
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * NeliTv's Own Built-In In-App Local Server (`http://127.0.0.1:<port>`).
 *
 * Replaces external `nelitv.online` so the app NEVER dies or stalls when external servers go down:
 * - `GET /health` -> health & active channel count
 * - `GET /api/app` & `GET /api/channels` -> authoritative built-in + Firebase-synced channel catalog, ClearKeys & CDN config
 * - `GET /api/cdn-token` -> active CDN host & token (0ms latency)
 * - `GET /api/proxy-stream?url=<encoded>` -> live local OkHttp streaming relay for ExoPlayer failover,
 *   including automatic User-Agent/Referer injection, Range forwarding, and relative HLS `.m3u8` URL resolution.
 */
object NeliInAppLocalServer {

    private const val TAG = "NeliInAppServer"
    private const val LOOPBACK_HOST = "127.0.0.1"
    private const val STREAM_BUFFER_SIZE = 16 * 1024

    private val running = AtomicBoolean(false)
    private val workerCounter = AtomicInteger(1)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var boundPort: Int = -1

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var startedAtMs: Long = 0L

    // Optional live channel URL overrides pushed via Firebase RTDB (`config/channel_urls/{id}`)
    private val remoteChannelUrlOverrides = ConcurrentHashMap<String, String>()

    private val workerPool: ThreadPoolExecutor by lazy {
        ThreadPoolExecutor(
            2,
            24,
            30L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
            ThreadFactory { r ->
                Thread(r, "neli-local-srv-${workerCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            },
            ThreadPoolExecutor.CallerRunsPolicy()
        )
    }

    private val upstreamClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(12, 3, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * Starts the embedded loopback HTTP server if not already running and returns the bound port.
     */
    @Synchronized
    fun ensureStarted(context: Context? = null): Int {
        if (running.get() && boundPort > 0 && serverSocket?.isClosed == false) {
            return boundPort
        }
        return try {
            val socket = ServerSocket(0, 64, InetAddress.getByName(LOOPBACK_HOST))
            serverSocket = socket
            boundPort = socket.localPort
            startedAtMs = System.currentTimeMillis()
            running.set(true)

            val thread = Thread({
                acceptLoop(socket)
            }, "neli-local-srv-accept").apply {
                isDaemon = true
            }
            acceptThread = thread
            thread.start()
            runCatching { Log.i(TAG, "NeliTv built-in in-app server listening on http://$LOOPBACK_HOST:$boundPort") }
            boundPort
        } catch (t: Throwable) {
            runCatching { Log.e(TAG, "Failed to start NeliTv built-in server: ${t.message}", t) }
            running.set(false)
            boundPort = -1
            -1
        }
    }

    fun isRunning(): Boolean = running.get() && boundPort > 0 && serverSocket?.isClosed == false

    fun getPort(): Int = if (isRunning()) boundPort else ensureStarted()

    fun getBaseUrl(): String {
        val port = getPort()
        return if (port > 0) "http://$LOOPBACK_HOST:$port" else ""
    }

    /**
     * Builds a local in-app proxy stream URL (`http://127.0.0.1:<port>/api/proxy-stream?url=...`)
     * that works 100% independently without relying on external `nelitv.online`.
     */
    fun buildLocalProxyUrl(rawStreamUrl: String): String {
        val clean = rawStreamUrl.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith("http://$LOOPBACK_HOST:", ignoreCase = true) &&
            clean.contains("/api/proxy-stream", ignoreCase = true)
        ) {
            return clean
        }
        val base = getBaseUrl()
        if (base.isEmpty()) return clean
        val encoded = URLEncoder.encode(clean, Charsets.UTF_8.name())
        return "$base/api/proxy-stream?url=$encoded"
    }

    /**
     * Applies live channel URL overrides synced from Firebase RTDB (`config/channel_urls`)
     * so channels can be updated remotely even when `nelitv.online` is offline.
     */
    fun applyRemoteChannelUrlOverrides(overrides: Map<String, String>) {
        if (overrides.isEmpty()) return
        overrides.forEach { (id, url) ->
            val cleanId = id.trim()
            val cleanUrl = url.trim()
            if (cleanId.isNotEmpty() &&
                (cleanUrl.startsWith("http://", ignoreCase = true) || cleanUrl.startsWith("https://", ignoreCase = true))
            ) {
                remoteChannelUrlOverrides[cleanId] = cleanUrl
            }
        }
    }

    fun getChannelUrlOverride(channelId: String): String? = remoteChannelUrlOverrides[channelId.trim()]

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = -1
        acceptThread = null
    }

    /**
     * Builds an [NeliTvRepository.AppBootstrapState] directly from the app's own built-in server
     * catalog + any Firebase overrides + active CDN token/ClearKeys (0ms, never fails).
     */
    fun buildLocalBootstrapState(): NeliTvRepository.AppBootstrapState {
        val activeToken = ChannelRepository.AZAM_CDN_TOKEN
        val activeHost = ChannelRepository.AZAM_CDN_HOST.ifBlank { NeliTvRepository.DEFAULT_CDN_HOST }
        val resolvedChannels = ChannelRepository.channels.map { ch ->
            val overrideUrl = remoteChannelUrlOverrides[ch.id]
            val effectivePrimary = overrideUrl ?: ch.streamUrl
            val effectiveProxy = if (effectivePrimary.isNotBlank() && !ch.isEmbedded) {
                buildLocalProxyUrl(effectivePrimary)
            } else {
                ""
            }
            ch.copy(
                streamUrl = effectivePrimary,
                proxyStreamUrl = effectiveProxy,
                isFromNeliTvServer = true
            )
        }
        val mergedClearKeys = LinkedHashMap<String, String>()
        resolvedChannels.forEach { ch ->
            ch.clearKeys.forEach { (k, v) ->
                if (k.length == 32 && v.length == 32) mergedClearKeys[k] = v
            }
        }
        return NeliTvRepository.AppBootstrapState(
            token = activeToken,
            cdnHost = activeHost,
            neverExpires = true,
            exp = ChannelRepository.EXTENDED_TOKEN_EXPIRY_EPOCH_SEC,
            clearKeys = mergedClearKeys,
            channels = resolvedChannels,
            headers = mapOf(
                "User-Agent" to NeliTvRepository.DEFAULT_USER_AGENT
            ),
            refreshIntervalSeconds = 1_800L,
            lastSyncedAtMs = System.currentTimeMillis(),
            isFromCache = false,
            lastErrorMessage = null
        )
    }

    /**
     * Serializes the live built-in catalog payload served on `GET /api/app` & `GET /api/channels`.
     */
    fun buildAppCatalogJson(): String {
        val state = buildLocalBootstrapState()
        val channelsArr = JSONArray()
        state.channels.forEach { ch ->
            val obj = JSONObject().apply {
                put("id", ch.id)
                put("slug", ch.slug)
                put("name", ch.name)
                put("description", ch.description)
                put("streamUrl", ch.streamUrl)
                put("backupStreamUrl", ch.backupStreamUrl)
                put("proxyStreamUrl", ch.proxyStreamUrl)
                put("embedUrl", ch.embedUrl)
                put("streamFormat", ch.streamFormat)
                put("thumbnailUrl", ch.thumbnailUrl)
                put("language", ch.language)
                put("country", ch.country)
                put("encryptionType", ch.encryptionType)
                put("isAzam", ch.isAzam)
                put("enabled", ch.enabled)
                put("published", ch.published)
                put("categories", JSONArray(ch.categories))
                if (ch.clearKeys.isNotEmpty()) {
                    put("clearKeys", JSONObject(ch.clearKeys))
                }
            }
            channelsArr.put(obj)
        }
        val root = JSONObject().apply {
            put("status", "ok")
            put("engine", "neli-inapp-server")
            put("token", state.token)
            put("cdnHost", state.cdnHost)
            put("neverExpires", true)
            put("exp", state.exp)
            put("clearKeys", JSONObject(state.clearKeys))
            put("channels", channelsArr)
            put("channelCount", channelsArr.length())
        }
        return root.toString()
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get() && !socket.isClosed) {
            try {
                val client = socket.accept()
                workerPool.execute {
                    handleClient(client)
                }
            } catch (_: Throwable) {
                if (!running.get() || socket.isClosed) break
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 15_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                writeJsonResponse(output, 400, "Bad Request", """{"error":"malformed_request"}""")
                return
            }
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            // Parse request headers
            val reqHeaders = LinkedHashMap<String, String>()
            while (true) {
                val headerLine = readAsciiLine(input) ?: break
                if (headerLine.isEmpty()) break
                val colon = headerLine.indexOf(':')
                if (colon > 0) {
                    val key = headerLine.substring(0, colon).trim().lowercase()
                    val value = headerLine.substring(colon + 1).trim()
                    reqHeaders[key] = value
                }
            }

            val path = fullTarget.substringBefore("?")
            val rawQuery = fullTarget.substringAfter("?", "")
            val queryParams = parseQueryParams(rawQuery)

            when (path) {
                "/health", "/" -> {
                    val body = JSONObject().apply {
                        put("status", "ok")
                        put("engine", "neli-inapp-server")
                        put("port", boundPort)
                        put("channels", ChannelRepository.channels.size)
                        put("uptimeMs", System.currentTimeMillis() - startedAtMs)
                    }.toString()
                    writeJsonResponse(output, 200, "OK", body, headOnly = method == "HEAD")
                }

                "/api/app", "/api/channels", "/baynithalex/api/app", "/baynithalex/api/channels" -> {
                    val body = buildAppCatalogJson()
                    writeJsonResponse(output, 200, "OK", body, headOnly = method == "HEAD")
                }

                "/api/cdn-token", "/baynithalex/api/cdn-token" -> {
                    val body = JSONObject().apply {
                        put("status", "ok")
                        put("source", "neli-inapp-server")
                        put("token", ChannelRepository.AZAM_CDN_TOKEN)
                        put("cdnHost", ChannelRepository.AZAM_CDN_HOST.ifBlank { NeliTvRepository.DEFAULT_CDN_HOST })
                        put("neverExpires", true)
                        put("exp", ChannelRepository.EXTENDED_TOKEN_EXPIRY_EPOCH_SEC)
                    }.toString()
                    writeJsonResponse(output, 200, "OK", body, headOnly = method == "HEAD")
                }

                "/api/proxy-stream" -> {
                    val targetUrl = queryParams["url"].orEmpty().trim()
                    if (!targetUrl.startsWith("http://", ignoreCase = true) &&
                        !targetUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        writeJsonResponse(output, 400, "Bad Request", """{"error":"missing_or_invalid_url"}""")
                        return
                    }
                    handleStreamProxy(
                        method = method,
                        targetUrl = targetUrl,
                        clientRange = reqHeaders["range"],
                        output = output
                    )
                }

                else -> {
                    writeJsonResponse(output, 404, "Not Found", """{"error":"not_found","path":"$path"}""")
                }
            }
        } catch (_: Throwable) {
            // Client disconnected mid-stream (normal during ExoPlayer seeks / channel switches)
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handleStreamProxy(
        method: String,
        targetUrl: String,
        clientRange: String?,
        output: OutputStream
    ) {
        val reqBuilder = Request.Builder().url(targetUrl)
        if (method == "HEAD") {
            reqBuilder.head()
        } else {
            reqBuilder.get()
        }

        // Attach domain-aware streaming headers
        val exoHeaders = TokenManager.buildExoPlayerHeaders(streamUrl = targetUrl)
        exoHeaders.forEach { (k, v) ->
            if (!k.equals("Connection", ignoreCase = true) && !k.equals("Host", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        if (!clientRange.isNullOrBlank()) {
            reqBuilder.header("Range", clientRange)
        }

        try {
            upstreamClient.newCall(reqBuilder.build()).execute().use { resp ->
                val code = resp.code
                val msg = resp.message.ifBlank { if (code in 200..299) "OK" else "Error" }
                val contentType = resp.header("Content-Type") ?: guessContentType(targetUrl)
                val finalUrl = resp.request.url.toString()

                val isHlsManifest = code in 200..299 && (
                    contentType.contains("mpegurl", ignoreCase = true) ||
                        finalUrl.substringBefore("?").endsWith(".m3u8", ignoreCase = true)
                    )

                if (method == "HEAD") {
                    val headerSb = StringBuilder()
                    headerSb.append("HTTP/1.1 ").append(code).append(' ').append(msg).append("\r\n")
                    headerSb.append("Content-Type: ").append(contentType).append("\r\n")
                    resp.header("Content-Length")?.let { headerSb.append("Content-Length: ").append(it).append("\r\n") }
                    resp.header("Accept-Ranges")?.let { headerSb.append("Accept-Ranges: ").append(it).append("\r\n") }
                    headerSb.append("Access-Control-Allow-Origin: *\r\n")
                    headerSb.append("Connection: close\r\n\r\n")
                    output.write(headerSb.toString().toByteArray(Charsets.UTF_8))
                    output.flush()
                    return
                }

                if (isHlsManifest) {
                    val rawPlaylist = resp.body?.string().orEmpty()
                    val rewritten = rewriteHlsManifestRelativeUrls(rawPlaylist, finalUrl)
                    val bytes = rewritten.toByteArray(Charsets.UTF_8)
                    val headerSb = StringBuilder()
                    headerSb.append("HTTP/1.1 ").append(code).append(' ').append(msg).append("\r\n")
                    headerSb.append("Content-Type: application/vnd.apple.mpegurl; charset=utf-8\r\n")
                    headerSb.append("Content-Length: ").append(bytes.size).append("\r\n")
                    headerSb.append("Cache-Control: no-cache\r\n")
                    headerSb.append("Access-Control-Allow-Origin: *\r\n")
                    headerSb.append("Connection: close\r\n\r\n")
                    output.write(headerSb.toString().toByteArray(Charsets.UTF_8))
                    output.write(bytes)
                    output.flush()
                    return
                }

                val body = resp.body
                val contentLength = body?.contentLength() ?: -1L
                val headerSb = StringBuilder()
                headerSb.append("HTTP/1.1 ").append(code).append(' ').append(msg).append("\r\n")
                headerSb.append("Content-Type: ").append(contentType).append("\r\n")
                if (contentLength >= 0L) {
                    headerSb.append("Content-Length: ").append(contentLength).append("\r\n")
                }
                resp.header("Content-Range")?.let { headerSb.append("Content-Range: ").append(it).append("\r\n") }
                resp.header("Accept-Ranges")?.let { headerSb.append("Accept-Ranges: ").append(it).append("\r\n") }
                headerSb.append("Access-Control-Allow-Origin: *\r\n")
                headerSb.append("Connection: close\r\n\r\n")
                output.write(headerSb.toString().toByteArray(Charsets.UTF_8))

                if (body != null) {
                    val buf = ByteArray(STREAM_BUFFER_SIZE)
                    val stream = body.byteStream()
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                    }
                }
                output.flush()
            }
        } catch (t: Throwable) {
            writeJsonResponse(
                output,
                502,
                "Bad Gateway",
                JSONObject().apply {
                    put("error", "upstream_unreachable")
                    put("detail", t.message ?: "connect_failed")
                }.toString()
            )
        }
    }

    /**
     * Resolves relative segment & sub-playlist URIs inside an HLS `#EXTM3U` manifest
     * against [baseManifestUrl] so ExoPlayer never tries to fetch relative paths from `127.0.0.1`.
     */
    internal fun rewriteHlsManifestRelativeUrls(manifest: String, baseManifestUrl: String): String {
        if (!manifest.contains("#EXTM3U")) return manifest
        val baseUri = runCatching { URI(baseManifestUrl) }.getOrNull() ?: return manifest
        val lines = manifest.split("\n")
        val out = StringBuilder(manifest.length + 512)
        val uriAttrRegex = Regex("""URI="([^"]+)"""")

        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            val trimmed = line.trim()
            val rewrittenLine = when {
                trimmed.isEmpty() -> line
                trimmed.startsWith("#") -> {
                    uriAttrRegex.replace(line) { m ->
                        val ref = m.groupValues[1]
                        val resolved = resolveAbsoluteUri(baseUri, ref)
                        """URI="$resolved""""
                    }
                }
                else -> resolveAbsoluteUri(baseUri, trimmed)
            }
            out.append(rewrittenLine).append('\n')
        }
        return out.toString()
    }

    private fun resolveAbsoluteUri(baseUri: URI, ref: String): String {
        val clean = ref.trim()
        if (clean.startsWith("http://", ignoreCase = true) ||
            clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("data:", ignoreCase = true)
        ) {
            return clean
        }
        return runCatching { baseUri.resolve(clean).toString() }.getOrDefault(clean)
    }

    private fun guessContentType(url: String): String {
        val clean = url.substringBefore("?").lowercase()
        return when {
            clean.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            clean.endsWith(".mpd") -> "application/dash+xml"
            clean.endsWith(".ts") -> "video/mp2t"
            clean.endsWith(".mp4") || clean.endsWith(".m4s") -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    private fun writeJsonResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        body: String,
        headOnly: Boolean = false
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.UTF_8))
        if (!headOnly) {
            output.write(bytes)
        }
        output.flush()
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8.name()) }
                    .getOrDefault(pair.substring(0, idx))
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name()) }
                    .getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream(128)
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            }
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (bytes.isNotEmpty() && prev == '\r'.code) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
            if (out.size() > 8192) {
                return out.toString(Charsets.UTF_8.name())
            }
        }
    }
}
