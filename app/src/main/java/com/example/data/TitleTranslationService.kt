package com.example.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Automatic Chinese/CJK-to-English title and synopsis translator with persistent local caching.
 *
 * Guarantees that Hongniu movies, series, and short dramas always display crisp English titles
 * even when TMDB has no match or no TMDB API key is configured, while preserving `originalTitle`
 * for accurate TMDB verification and deduplication.
 */
object TitleTranslationService {

    private const val PREFS_NAME = "neli_english_title_cache_v1"
    private const val PREFS_SYNOPSIS_NAME = "neli_english_synopsis_cache_v1"
    private const val MAX_PERSISTED_ENTRIES = 4000
    private const val MAX_PERSISTED_SYNOPSES = 2000
    private const val BATCH_DELIMITER = "\n"

    private val titleCache = ConcurrentHashMap<String, String>()
    private val synopsisCache = ConcurrentHashMap<String, String>()
    private val enToZhQueryCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var hasLoadedDiskCache = false

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun initPersistentCache(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (hasLoadedDiskCache) return
        synchronized(this) {
            if (hasLoadedDiskCache) return
            try {
                val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.all.forEach { (k, v) ->
                    val translated = v as? String
                    if (!translated.isNullOrBlank() && !containsCjk(translated)) {
                        titleCache[k] = translated
                    }
                }
            } catch (_: Exception) {
            }
            try {
                val synPrefs = app.getSharedPreferences(PREFS_SYNOPSIS_NAME, Context.MODE_PRIVATE)
                synPrefs.all.forEach { (k, v) ->
                    val translated = v as? String
                    if (!translated.isNullOrBlank() && !containsCjk(translated)) {
                        synopsisCache[k] = translated
                    }
                }
            } catch (_: Exception) {
            }
            hasLoadedDiskCache = true
        }
    }

    fun containsCjk(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return text.any { ch ->
            val code = ch.code
            code in 0x4E00..0x9FFF ||
                code in 0x3400..0x4DBF ||
                code in 0x3040..0x30FF ||
                code in 0xAC00..0xD7AF
        }
    }

    fun getCachedEnglishTitle(rawTitle: String): String? {
        val key = rawTitle.trim()
        if (key.isBlank()) return null
        return titleCache[key]
    }

    private fun synopsisCacheKey(rawSynopsis: String): String {
        val clean = rawSynopsis.trim().take(240)
        return "s_${clean.hashCode()}_${clean.length}"
    }

    fun getCachedEnglishSynopsis(rawSynopsis: String): String? {
        val clean = rawSynopsis.trim()
        if (clean.isBlank()) return null
        return synopsisCache[clean] ?: synopsisCache[synopsisCacheKey(clean)]
    }

    /**
     * Translates an English search query to Simplified Chinese so Hongniu's Chinese-indexed
     * catalog returns matching movies even when the user searches in English.
     */
    suspend fun translateEnglishQueryToChinese(englishQuery: String): String? = withContext(Dispatchers.IO) {
        val clean = englishQuery.trim()
        if (clean.length < 2 || containsCjk(clean)) return@withContext null
        val key = clean.lowercase(Locale.US)
        enToZhQueryCache[key]?.let { return@withContext it }

        val zh = translateViaGoogleGtx(text = clean, sourceLang = "en", targetLang = "zh-CN")
            ?.trim()
            ?.takeIf { it.isNotBlank() && containsCjk(it) }
        if (zh != null) {
            enToZhQueryCache[key] = zh
        }
        zh
    }

    /**
     * Normalizes Hongniu remarks (e.g. "正片", "HD中字", "更新至12集", "全24集") to clean English labels.
     */
    fun normalizeEnglishRemark(raw: String, isMultiEpisode: Boolean, episodeCount: Int): String {
        val clean = raw.trim()
        if (clean.isBlank()) {
            return if (isMultiEpisode) "${episodeCount.coerceAtLeast(1)} Eps" else "HD"
        }
        if (!containsCjk(clean)) return clean

        Regex("(?:更新至|更至|第)\\s*(\\d+)\\s*[集话期]").find(clean)?.let { m ->
            return "Ep ${m.groupValues[1]}"
        }
        Regex("全\\s*(\\d+)\\s*[集话期]").find(clean)?.let { m ->
            return "${m.groupValues[1]} Eps"
        }
        return when {
            clean.contains("完结") || clean.contains("已完") -> {
                if (episodeCount > 1) "$episodeCount Eps" else "Complete"
            }
            clean.contains("正片") -> "Full Movie"
            clean.contains("超清") || clean.contains("蓝光") || clean.contains("1080") -> "Full HD"
            clean.contains("高清") || clean.contains("HD", ignoreCase = true) || clean.contains("中字") -> "HD"
            clean.contains("抢先") || clean.contains("TC", ignoreCase = true) -> "CAM"
            clean.contains("预告") -> "Trailer"
            isMultiEpisode -> "${episodeCount.coerceAtLeast(1)} Eps"
            else -> "HD"
        }
    }

    /**
     * Cleans raw translated or catalog title output so it displays like an authentic cinema title
     * (strips messy brackets, CAM/HDTS/TS/1080P tags, and Chinese edition suffixes like 普通话版).
     */
    fun polishEnglishTitle(raw: String): String {
        val cleaned = raw
            .replace("《", "")
            .replace("》", "")
            .replace("【", "")
            .replace("】", "")
            .replace("“", "\"")
            .replace("”", "\"")
            .replace("：", ": ")
            .replace(
                Regex(
                    "\\s*[\\(\\[]?(HDTS|HDTC|HDRIP|WEBRIP|BLURAY|BDRIP|DVDRIP|CAMRIP|HD|TC|TS|CAM|1080P|720P|4K)?\\s*(普通话版|国语版|粤语版|英语版|原声版|中英双字|中文字幕|中字|双语|国语|粤语|抢先版|完整版|未删减版|修正版|加长版)[\\)\\]]?\\s*",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(
                Regex(
                    "\\s*[\\(\\[]?(HDTS|HDTC|CAMRIP|WEB-DL|WEBRIP|BLURAY|1080P|720P|HDRIP|CAM|TC|TS)[\\)\\]]?\\s*$",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('"', '\'', '-', '·', '|', ':', '/')

        if (cleaned.isBlank()) return ""

        val minorWords = setOf("a", "an", "and", "as", "at", "but", "by", "for", "in", "nor", "of", "on", "or", "the", "to", "up")
        val words = cleaned.split(" ")
        return words.mapIndexed { idx, token ->
            val lower = token.lowercase(Locale.US)
            when {
                token.length >= 2 && token.all { it.isUpperCase() || it.isDigit() } -> token
                idx > 0 && idx < words.lastIndex && lower in minorWords -> lower
                else -> lower.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                }
            }
        }.joinToString(" ")
    }

    /**
     * Zero-latency English title resolver used across Cloudflare Worker, Hongniu, Search, and UI cards.
     * 1. Returns cached translated English title if available.
     * 2. If [rawTitle] contains CJK characters, extracts the cleanest English candidate from [altTitle]
     *    (e.g. "Spider-Man 4" from "蜘蛛侠: 英雄重生(港) / ... / Spider-Man 4") with zero network calls.
     * 3. Strips messy CAM/HDTS/普通话版/中字 release tags from all titles while keeping clean casing.
     */
    fun extractBestEnglishTitle(
        rawTitle: String,
        altTitle: String = "",
        originalTitle: String = ""
    ): String {
        val cleanRaw = rawTitle.trim()
        if (cleanRaw.isBlank()) return ""

        if (!containsCjk(cleanRaw)) {
            val stripped = cleanRaw
                .replace(
                    Regex(
                        "\\s*[\\(\\[]?(HDTS|HDTC|CAMRIP|WEB-DL|WEBRIP|BLURAY|1080P|720P|HDRIP|CAM|TC|TS)[\\)\\]]?\\s*$",
                        RegexOption.IGNORE_CASE
                    ),
                    ""
                )
                .replace(Regex("\\s+"), " ")
                .trim()
            return stripped.ifBlank { cleanRaw }
        }

        // 1. Check in-memory / disk English translation cache first
        getCachedEnglishTitle(cleanRaw)?.takeIf { it.isNotBlank() && !containsCjk(it) }?.let { return it }
        if (originalTitle.isNotBlank() && originalTitle != cleanRaw) {
            getCachedEnglishTitle(originalTitle)?.takeIf { it.isNotBlank() && !containsCjk(it) }?.let { return it }
        }

        // 2. Scan altTitle / aliases for a clean Latin/English cinema title (0ms, zero network)
        val aliasPool = listOf(altTitle, originalTitle)
            .filter { it.isNotBlank() }
            .joinToString(" / ")
        if (aliasPool.isNotBlank()) {
            val englishCandidates = aliasPool.split("/", "|", ",", ";", "／")
                .map { it.trim() }
                .filter { candidate ->
                    candidate.length in 2..85 &&
                        !containsCjk(candidate) &&
                        candidate.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                        candidate.count { it in 'A'..'Z' || it in 'a'..'z' || it.isDigit() || it == ' ' || it == '-' || it == ':' || it == '\'' } >= (candidate.length * 7) / 10 &&
                        !candidate.equals("HD", ignoreCase = true) &&
                        !candidate.equals("TC", ignoreCase = true) &&
                        !candidate.equals("TS", ignoreCase = true) &&
                        !candidate.equals("CAM", ignoreCase = true) &&
                        !candidate.equals("1080P", ignoreCase = true)
                }
            val bestCandidate = englishCandidates.maxByOrNull { cand ->
                val wordCount = cand.split(" ").count { it.isNotBlank() }
                (if (wordCount in 2..8) 25 else 0) + cand.length.coerceAtMost(48)
            }
            if (!bestCandidate.isNullOrBlank()) {
                val polished = polishEnglishTitle(bestCandidate).ifBlank { bestCandidate }
                if (polished.isNotBlank() && !containsCjk(polished)) {
                    cacheTitle(cleanRaw, polished)
                    return polished
                }
            }
        }

        // 3. Fallback: strip CJK release noise (普通话版, 中字, HDTS) so even untranslated titles look tidy
        return polishEnglishTitle(cleanRaw).ifBlank { cleanRaw }
    }

    /**
     * Translates a single Chinese/CJK title into clean English (cached in memory + SharedPreferences).
     */
    suspend fun translateTitleToEnglish(rawTitle: String, context: Context? = null): String = withContext(Dispatchers.IO) {
        if (context != null) initPersistentCache(context)
        val cleanKey = rawTitle.trim()
        if (cleanKey.isBlank() || !containsCjk(cleanKey)) return@withContext cleanKey

        titleCache[cleanKey]?.let { return@withContext it }

        val translated = translateSingleViaGoogleGtx(cleanKey)
            ?.takeIf { it.isNotBlank() && !containsCjk(it) }
            ?: translateSingleViaMyMemory(cleanKey)
                ?.takeIf { it.isNotBlank() && !containsCjk(it) }

        val polished = translated?.let(::polishEnglishTitle).orEmpty()
        if (polished.isNotBlank() && !containsCjk(polished)) {
            cacheTitle(cleanKey, polished)
            polished
        } else {
            cleanKey
        }
    }

    /**
     * Translates a batch of Chinese/CJK titles into clean English using minimal HTTP requests.
     * Returns a map of `originalRawTitle -> polishedEnglishTitle`.
     */
    suspend fun translateTitlesBatchToEnglish(
        rawTitles: List<String>,
        context: Context? = null
    ): Map<String, String> = withContext(Dispatchers.IO) {
        if (context != null) initPersistentCache(context)
        val results = linkedMapOf<String, String>()
        val missing = mutableListOf<String>()

        rawTitles.map { it.trim() }
            .filter { it.isNotBlank() && containsCjk(it) }
            .distinct()
            .forEach { key ->
                val cached = titleCache[key]
                if (!cached.isNullOrBlank()) {
                    results[key] = cached
                } else {
                    missing.add(key)
                }
            }

        if (missing.isEmpty()) return@withContext results

        // Batch 12 titles per request using newline separators (fast & respects URL length limits)
        for (chunk in missing.chunked(12)) {
            val batchTranslated = translateBatchViaGoogleGtx(chunk)
            if (batchTranslated.size == chunk.size) {
                chunk.forEachIndexed { idx, original ->
                    val polished = polishEnglishTitle(batchTranslated[idx])
                    if (polished.isNotBlank() && !containsCjk(polished)) {
                        cacheTitle(original, polished)
                        results[original] = polished
                    }
                }
            } else {
                // Fallback per item if delimiter count shifted on a multi-line/unusual title
                for (original in chunk) {
                    val single = translateSingleViaGoogleGtx(original)
                        ?.takeIf { it.isNotBlank() && !containsCjk(it) }
                        ?: translateSingleViaMyMemory(original)
                            ?.takeIf { it.isNotBlank() && !containsCjk(it) }
                    val polished = single?.let(::polishEnglishTitle).orEmpty()
                    if (polished.isNotBlank() && !containsCjk(polished)) {
                        cacheTitle(original, polished)
                        results[original] = polished
                    }
                }
            }
        }
        results
    }

    /**
     * Translates a Chinese/CJK movie or series synopsis to clean readable English and persists it
     * to SharedPreferences so descriptions remain English across app restarts.
     */
    suspend fun translateSynopsisToEnglish(rawSynopsis: String, context: Context? = null): String = withContext(Dispatchers.IO) {
        if (context != null) initPersistentCache(context)
        val clean = rawSynopsis.trim()
        if (clean.isBlank() || !containsCjk(clean)) return@withContext clean

        getCachedEnglishSynopsis(clean)?.let { return@withContext it }

        val clipped = clean.take(650)
        val translated = translateSingleViaGoogleGtx(clipped)
            ?.takeIf { it.isNotBlank() && !containsCjk(it) }
            ?: translateSingleViaMyMemory(clipped.take(450))
                ?.takeIf { it.isNotBlank() && !containsCjk(it) }

        if (!translated.isNullOrBlank()) {
            val formatted = translated.replace(Regex("\\s+"), " ").trim()
            cacheSynopsis(clean, formatted)
            formatted
        } else {
            clean
        }
    }

    fun cacheTitle(original: String, english: String) {
        val origKey = original.trim()
        val engVal = english.trim()
        if (origKey.isBlank() || engVal.isBlank() || containsCjk(engVal)) return
        titleCache[origKey] = engVal
        val app = appContext ?: return
        try {
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.all.size < MAX_PERSISTED_ENTRIES || prefs.contains(origKey)) {
                prefs.edit().putString(origKey, engVal).apply()
            }
        } catch (_: Exception) {
        }
    }

    fun cacheSynopsis(original: String, english: String) {
        val cleanOrig = original.trim()
        val engVal = english.trim()
        if (cleanOrig.isBlank() || engVal.isBlank() || containsCjk(engVal)) return
        val diskKey = synopsisCacheKey(cleanOrig)
        synopsisCache[cleanOrig] = engVal
        synopsisCache[diskKey] = engVal
        val app = appContext ?: return
        try {
            val prefs = app.getSharedPreferences(PREFS_SYNOPSIS_NAME, Context.MODE_PRIVATE)
            if (prefs.all.size < MAX_PERSISTED_SYNOPSES || prefs.contains(diskKey)) {
                prefs.edit().putString(diskKey, engVal).apply()
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun translateBatchViaGoogleGtx(items: List<String>): List<String> {
        if (items.isEmpty()) return emptyList()
        val sanitizedInputs = items.map { it.replace("\n", " ").replace("\r", " ").trim() }
        val payload = sanitizedInputs.joinToString(BATCH_DELIMITER)
        val translated = translateSingleViaGoogleGtx(payload) ?: return emptyList()
        val lines = translated.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        return if (lines.size == items.size) lines else emptyList()
    }

    private suspend fun translateSingleViaGoogleGtx(text: String): String? =
        translateViaGoogleGtx(text = text, sourceLang = "auto", targetLang = "en")

    private suspend fun translateViaGoogleGtx(text: String, sourceLang: String, targetLang: String): String? {
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceLang&tl=$targetLang&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .get()
                .build()
            httpClient.executeCancellable(req).use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                parseGoogleGtxResponse(body)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses the nested JSON array response from `translate.googleapis.com/translate_a/single`.
     */
    internal fun parseGoogleGtxResponse(body: String): String? {
        return try {
            val root = JSONArray(body)
            val segments = root.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until segments.length()) {
                val seg = segments.optJSONArray(i) ?: continue
                val chunk = seg.optString(0, "")
                if (chunk.isNotEmpty() && chunk != "null") {
                    sb.append(chunk)
                }
            }
            sb.toString().trim().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun translateSingleViaMyMemory(text: String): String? {
        return try {
            val encoded = URLEncoder.encode(text.take(450), "UTF-8")
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=zh-CN|en"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "NeliPlay/1.0 Android")
                .get()
                .build()
            httpClient.executeCancellable(req).use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                val root = JSONObject(body)
                val translated = root.optJSONObject("responseData")
                    ?.optString("translatedText", "")
                    ?.trim()
                    .orEmpty()
                if (translated.isBlank() || translated.contains("MYMEMORY WARNING", ignoreCase = true)) {
                    null
                } else {
                    translated
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }
}
