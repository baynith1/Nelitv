package com.example.player

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.StringWriter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Fixes the Android Emulator (Cuttlefish/Goldfish) WebView `MediaCodec` adaptive-playback
 * `SurfaceTexture` crop-rect bug where multi-resolution DASH/HLS Live TV streams starting at
 * 360p (640x360) or 480p (854x480) inside a 1920x1080 adaptive buffer render in the top-left
 * corner instead of scaling to full screen.
 *
 * Strictly active ONLY on Android Emulators (`SafeMedia3RenderersFactory.isAndroidEmulator()`):
 * - Real phones, tablets, and Android TVs NEVER run this interceptor and keep full ABR.
 * - On emulators, multi-rendition DASH (`.mpd`) and Master HLS (`.m3u8`) manifests for Live TV
 *   embeds are filtered down to the single highest-resolution video track with matching
 *   `maxWidth`/`maxHeight` so decoded frames match the surface buffer 1:1 from frame #1.
 */
object EmulatorManifestFullScreenHelper {

    private const val MAX_MANIFEST_BYTES = 256 * 1024
    private const val MAX_CACHE_ENTRIES = 400

    private val nonMasterPlaylistUrls = ConcurrentHashMap<String, Boolean>()

    private val manifestClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val BINARY_SEGMENT_EXTENSIONS = listOf(
        ".ts", ".m4s", ".mp4", ".m4v", ".m4a", ".aac", ".mp3", ".cmfv", ".cmfa",
        ".webm", ".key", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico",
        ".css", ".js", ".mjs", ".map", ".woff", ".woff2", ".ttf", ".otf",
        ".vtt", ".srt", ".json"
    )

    private fun decodeUrlSafely(raw: String): String {
        return try {
            java.net.URLDecoder.decode(raw, "UTF-8")
        } catch (_: Throwable) {
            raw
        }
    }

    private fun extractProxyTargetUrl(uri: android.net.Uri): String {
        val candidateKeys = listOf("url", "src", "stream", "target", "link", "u")
        for (key in candidateKeys) {
            val value = try {
                uri.getQueryParameter(key)
            } catch (_: Throwable) {
                null
            }
            if (!value.isNullOrBlank()) {
                return decodeUrlSafely(value.trim())
            }
        }
        return ""
    }

    private fun hasBinaryExtension(pathOrUrl: String): Boolean {
        val clean = pathOrUrl.substringBefore("?").substringBefore("#").lowercase(Locale.US)
        return BINARY_SEGMENT_EXTENSIONS.any { clean.endsWith(it) }
    }

    fun interceptManifestIfNeeded(
        request: WebResourceRequest?,
        userAgent: String
    ): WebResourceResponse? {
        if (request == null) return null
        if (!request.method.equals("GET", ignoreCase = true)) return null
        val uri = request.url ?: return null
        val urlStr = uri.toString()
        val lowerPath = uri.path.orEmpty().lowercase(Locale.US)
        if (lowerPath.contains("serverapi") || hasBinaryExtension(lowerPath)) return null

        val proxyTarget = extractProxyTargetUrl(uri)
        if (proxyTarget.isNotBlank() && hasBinaryExtension(proxyTarget)) return null

        val decodedLower = decodeUrlSafely(urlStr).lowercase(Locale.US)
        val targetLower = proxyTarget.lowercase(Locale.US)

        val isMpd = lowerPath.endsWith(".mpd") ||
            decodedLower.contains(".mpd?") ||
            decodedLower.contains(".mpd&") ||
            decodedLower.endsWith(".mpd") ||
            targetLower.substringBefore("?").endsWith(".mpd") ||
            lowerPath.endsWith("/manifest") ||
            lowerPath.contains("/manifest.")

        val isM3u8 = lowerPath.endsWith(".m3u8") ||
            decodedLower.contains(".m3u8?") ||
            decodedLower.contains(".m3u8&") ||
            decodedLower.endsWith(".m3u8") ||
            targetLower.substringBefore("?").endsWith(".m3u8") ||
            lowerPath.endsWith("/playlist") ||
            lowerPath.endsWith("/master")

        val isStreamProxyManifest = (lowerPath.contains("streamproxy") ||
            lowerPath.contains("hlsproxy") ||
            lowerPath.contains("liveproxy") ||
            lowerPath.contains("/proxy")) && (
            decodedLower.contains("m3u8") ||
                decodedLower.contains("mpd") ||
                decodedLower.contains("manifest") ||
                decodedLower.contains("playlist") ||
                decodedLower.contains("master") ||
                decodedLower.contains("hls") ||
                decodedLower.contains("dash")
            )

        if (!isMpd && !isM3u8 && !isStreamProxyManifest) return null

        // Build a collision-free cache key so shared proxy endpoints (?url=...) never poison each other
        val cacheKey = if (proxyTarget.isNotBlank()) {
            "${uri.host.orEmpty()}$lowerPath|${proxyTarget.substringBefore("?")}"
        } else {
            urlStr.substringBefore("?")
        }
        if (nonMasterPlaylistUrls.containsKey(cacheKey)) {
            return null
        }

        return try {
            val reqBuilder = Request.Builder().url(urlStr)
            var requestOrigin = ""
            request.requestHeaders?.forEach { (k, v) ->
                if (k.equals("Origin", ignoreCase = true)) {
                    requestOrigin = v
                }
                if (!k.equals("Accept-Encoding", ignoreCase = true) &&
                    !k.equals("Host", ignoreCase = true)
                ) {
                    reqBuilder.header(k, v)
                }
            }
            if (userAgent.isNotBlank()) {
                reqBuilder.header("User-Agent", userAgent)
            }
            val cookie = try {
                CookieManager.getInstance().getCookie(urlStr).orEmpty()
            } catch (_: Throwable) {
                ""
            }
            if (cookie.isNotBlank()) {
                reqBuilder.header("Cookie", cookie)
            }

            manifestClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code != 200) return null
                val rawContentType = resp.header("Content-Type").orEmpty()
                val lowerContentType = rawContentType.lowercase(Locale.US)
                if (lowerContentType.startsWith("video/") ||
                    lowerContentType.startsWith("audio/") ||
                    lowerContentType.startsWith("image/")
                ) {
                    rememberNonMasterPlaylist(cacheKey)
                    return null
                }
                val contentLen = resp.body?.contentLength() ?: -1L
                if (contentLen > MAX_MANIFEST_BYTES) {
                    rememberNonMasterPlaylist(cacheKey)
                    return null
                }
                val rawBody = resp.body?.string() ?: return null
                if (rawBody.length > MAX_MANIFEST_BYTES || rawBody.isBlank()) {
                    rememberNonMasterPlaylist(cacheKey)
                    return null
                }

                val finalUrl = resp.request.url.toString()
                val wasRedirected = !sameBaseDirectory(urlStr, finalUrl)
                val trimmedBody = rawBody.trimStart()

                val rewritten: String? = when {
                    trimmedBody.startsWith("#EXTM3U") -> {
                        if (!rawBody.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                            rememberNonMasterPlaylist(cacheKey)
                            null
                        } else {
                            filterMasterHlsToTopResolution(rawBody, finalUrl, wasRedirected)
                        }
                    }
                    trimmedBody.contains("<MPD", ignoreCase = true) -> {
                        filterDashMpdToTopResolution(rawBody, finalUrl, wasRedirected)
                    }
                    else -> {
                        rememberNonMasterPlaylist(cacheKey)
                        null
                    }
                }

                val outputBody = rewritten ?: rawBody
                val mimeType = rawContentType.substringBefore(";").trim().ifBlank {
                    if (trimmedBody.contains("<MPD", ignoreCase = true) || isMpd) {
                        "application/dash+xml"
                    } else {
                        "application/vnd.apple.mpegurl"
                    }
                }

                val headersMap = linkedMapOf<String, String>()
                for (name in resp.headers.names()) {
                    val lower = name.lowercase(Locale.US)
                    if (lower == "content-length" ||
                        lower == "content-encoding" ||
                        lower == "transfer-encoding"
                    ) {
                        continue
                    }
                    resp.header(name)?.let { headersMap[name] = it }
                }
                if (requestOrigin.isNotBlank() &&
                    headersMap.keys.none { it.equals("Access-Control-Allow-Origin", ignoreCase = true) }
                ) {
                    headersMap["Access-Control-Allow-Origin"] = requestOrigin
                    headersMap["Access-Control-Allow-Credentials"] = "true"
                    headersMap["Vary"] = "Origin"
                }

                WebResourceResponse(
                    mimeType,
                    "UTF-8",
                    resp.code,
                    resp.message.ifBlank { "OK" },
                    headersMap,
                    outputBody.toByteArray(Charsets.UTF_8).inputStream()
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun rememberNonMasterPlaylist(cacheKey: String) {
        if (nonMasterPlaylistUrls.size > MAX_CACHE_ENTRIES) {
            nonMasterPlaylistUrls.clear()
        }
        nonMasterPlaylistUrls[cacheKey] = true
    }

    private fun sameBaseDirectory(urlA: String, urlB: String): Boolean {
        val dirA = urlA.substringBefore("?").substringBeforeLast("/", "")
        val dirB = urlB.substringBefore("?").substringBeforeLast("/", "")
        return dirA.equals(dirB, ignoreCase = true)
    }

    private fun resolveRelativeUrl(baseUrl: String, relativeOrAbsolute: String): String {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return baseUrl.toHttpUrlOrNull()?.resolve(trimmed)?.toString() ?: trimmed
    }

    private data class HlsVariant(
        val infLine: String,
        val uriLine: String,
        val pixels: Long,
        val bandwidth: Long
    )

    private fun filterMasterHlsToTopResolution(
        playlist: String,
        finalUrl: String,
        resolveUris: Boolean
    ): String? {
        val lines = playlist.split(Regex("\\r?\\n"))
        val headerAndNonVariants = mutableListOf<String>()
        val variants = mutableListOf<HlsVariant>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                var j = i + 1
                while (j < lines.size && (lines[j].isBlank() || lines[j].trim().startsWith("#"))) {
                    j++
                }
                if (j < lines.size) {
                    val uriLine = lines[j].trim()
                    val resMatch = Regex("""RESOLUTION\s*=\s*(\d+)x(\d+)""", RegexOption.IGNORE_CASE)
                        .find(trimmed)
                    val w = resMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val h = resMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L
                    val bwMatch = Regex("""BANDWIDTH\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
                        .find(trimmed)
                    val bw = bwMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    variants.add(
                        HlsVariant(
                            infLine = line,
                            uriLine = if (resolveUris) resolveRelativeUrl(finalUrl, uriLine) else uriLine,
                            pixels = w * h,
                            bandwidth = bw
                        )
                    )
                    i = j + 1
                    continue
                }
            }
            val updatedLine = if (resolveUris && trimmed.contains("URI=\"", ignoreCase = true)) {
                Regex("""URI="([^"]+)"""", RegexOption.IGNORE_CASE).replace(line) { m ->
                    val resolved = resolveRelativeUrl(finalUrl, m.groupValues[1])
                    "URI=\"$resolved\""
                }
            } else {
                line
            }
            headerAndNonVariants.add(updatedLine)
            i++
        }

        if (variants.size < 2) return null

        // Select the single highest rendition up to 1080p (1920x1080) on emulators so decoded frames
        // match Cuttlefish's 1920x1080 adaptive SurfaceTexture buffer 1:1 (preventing the top-left corner crop),
        // while real phones/tablets/TVs never run this interceptor and keep full 144p..1080p ABR.
        val maxEmulatorPixels = 1920L * 1080L
        val preferredPool = variants.filter { it.pixels in 1L..maxEmulatorPixels }.ifEmpty { variants }
        val best = preferredPool.maxWithOrNull(
            compareBy<HlsVariant> { it.pixels }.thenBy { it.bandwidth }
        ) ?: return null

        return buildString(playlist.length) {
            headerAndNonVariants.forEach {
                append(it)
                append('\n')
            }
            append(best.infLine)
            append('\n')
            append(best.uriLine)
            append('\n')
        }
    }

    private fun filterDashMpdToTopResolution(
        rawXml: String,
        finalUrl: String,
        wasRedirected: Boolean
    ): String? {
        return try {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                try {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                } catch (_: Throwable) {
                }
            }
            val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(rawXml.toByteArray(Charsets.UTF_8)))
            val root = doc.documentElement ?: return null

            var modified = false
            val adaptationSets = root.getElementsByTagNameNS("*", "AdaptationSet")
            for (idx in 0 until adaptationSets.length) {
                val setEl = adaptationSets.item(idx) as? Element ?: continue
                val setMime = setEl.getAttribute("mimeType").lowercase(Locale.US)
                val setContentType = setEl.getAttribute("contentType").lowercase(Locale.US)

                val reps = mutableListOf<Element>()
                val children = setEl.childNodes
                for (c in 0 until children.length) {
                    val child = children.item(c)
                    if (child is Element && child.localName.equals("Representation", ignoreCase = true)) {
                        reps.add(child)
                    }
                }
                if (reps.size < 2) continue

                val isVideoSet = setMime.startsWith("video/") ||
                    setContentType == "video" ||
                    reps.any { r ->
                        r.getAttribute("mimeType").lowercase(Locale.US).startsWith("video/") ||
                            (r.hasAttribute("width") && r.hasAttribute("height"))
                    }
                if (!isVideoSet) continue

                val maxEmulatorPixels = 1920L * 1080L
                val preferredReps = reps.filter { r ->
                    val w = r.getAttribute("width").toLongOrNull() ?: 0L
                    val h = r.getAttribute("height").toLongOrNull() ?: 0L
                    (w * h) in 1L..maxEmulatorPixels
                }.ifEmpty { reps }
                val bestRep = preferredReps.maxWithOrNull(
                    compareBy<Element> { r ->
                        val w = r.getAttribute("width").toLongOrNull() ?: 0L
                        val h = r.getAttribute("height").toLongOrNull() ?: 0L
                        w * h
                    }.thenBy { r ->
                        r.getAttribute("bandwidth").toLongOrNull() ?: 0L
                    }
                ) ?: continue

                for (rep in reps) {
                    if (rep !== bestRep) {
                        setEl.removeChild(rep)
                        modified = true
                    }
                }

                val bestW = bestRep.getAttribute("width").trim()
                val bestH = bestRep.getAttribute("height").trim()
                if (bestW.isNotEmpty() && bestH.isNotEmpty()) {
                    setEl.setAttribute("maxWidth", bestW)
                    setEl.setAttribute("minWidth", bestW)
                    setEl.setAttribute("maxHeight", bestH)
                    setEl.setAttribute("minHeight", bestH)
                }
            }

            if (!modified) return null

            if (wasRedirected) {
                val baseDir = finalUrl.substringBefore("?").substringBeforeLast("/") + "/"
                var hasAbsoluteRootBase = false
                val rootChildren = root.childNodes
                for (c in 0 until rootChildren.length) {
                    val ch = rootChildren.item(c)
                    if (ch is Element && ch.localName.equals("BaseURL", ignoreCase = true)) {
                        val txt = ch.textContent.orEmpty().trim()
                        if (txt.startsWith("http://", true) || txt.startsWith("https://", true)) {
                            hasAbsoluteRootBase = true
                        }
                    }
                }
                if (!hasAbsoluteRootBase && baseDir.startsWith("http", ignoreCase = true)) {
                    val ns = root.namespaceURI
                    val baseEl = if (ns != null) doc.createElementNS(ns, "BaseURL") else doc.createElement("BaseURL")
                    baseEl.textContent = baseDir
                    root.insertBefore(baseEl, root.firstChild)
                }
            }

            val transformer = TransformerFactory.newInstance().newTransformer().apply {
                setOutputProperty(OutputKeys.ENCODING, "UTF-8")
                setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            }
            val writer = StringWriter()
            transformer.transform(DOMSource(doc), StreamResult(writer))
            writer.toString()
        } catch (_: Throwable) {
            null
        }
    }
}
