package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.example.R
import com.example.model.MediaContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Process-wide network-recovery event bus for poster & artwork loading across Android Mobile and Android TV.
 *
 * When a user starts the app on slow or interrupted internet and connectivity subsequently recovers
 * (or validates), [posterRetryEpoch] increments so every failed/placeholder poster composable
 * (`NeliCinemaArtworkImage`, Live TV logos, episode stills) automatically retries image loading and
 * triggers TMDB poster re-hydration without restarting the app.
 */
object NeliPosterRecoveryBus {

    private val _posterRetryEpoch = MutableStateFlow(0L)
    val posterRetryEpoch: StateFlow<Long> = _posterRetryEpoch.asStateFlow()

    private val _isNetworkValidated = MutableStateFlow(true)
    val isNetworkValidated: StateFlow<Boolean> = _isNetworkValidated.asStateFlow()

    private val initialized = AtomicBoolean(false)
    private val lastBumpAtMs = AtomicLong(0L)

    @Volatile
    private var hadOfflineOrUnvalidatedState = false

    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appCtx = context.applicationContext ?: context
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

        val initiallyValidated = isCurrentlyValidated(cm)
        _isNetworkValidated.value = initiallyValidated
        if (!initiallyValidated) {
            hadOfflineOrUnvalidatedState = true
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasDegraded = hadOfflineOrUnvalidatedState || !_isNetworkValidated.value
                _isNetworkValidated.value = true
                hadOfflineOrUnvalidatedState = false
                if (wasDegraded) {
                    notifyNetworkRecovered(force = false)
                }
            }

            override fun onLost(network: Network) {
                val stillOnline = isCurrentlyValidated(cm)
                _isNetworkValidated.value = stillOnline
                if (!stillOnline) {
                    hadOfflineOrUnvalidatedState = true
                }
            }

            override fun onUnavailable() {
                _isNetworkValidated.value = false
                hadOfflineOrUnvalidatedState = true
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val validated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    hasInternet && networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                } else {
                    hasInternet
                }
                val wasUnvalidated = !_isNetworkValidated.value || hadOfflineOrUnvalidatedState
                _isNetworkValidated.value = validated
                if (validated && wasUnvalidated) {
                    hadOfflineOrUnvalidatedState = false
                    notifyNetworkRecovered(force = false)
                } else if (!validated) {
                    hadOfflineOrUnvalidatedState = true
                }
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, callback)
            }
        } catch (_: Exception) {
        }
    }

    fun notifyNetworkRecovered(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prev = lastBumpAtMs.get()
        if (!force && (now - prev) < 1_500L) return
        if (!lastBumpAtMs.compareAndSet(prev, now)) return

        runCatching { TmdbRepository.clearFailedLookupCaches() }
        _posterRetryEpoch.value = _posterRetryEpoch.value + 1L
    }

    private fun isCurrentlyValidated(cm: ConnectivityManager): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            true
        }
    }
}

/**
 * Permanent built-in poster exemptions integrated directly into NeliPlay (Android Mobile & TV).
 * Ensures exempted titles ALWAYS render their dedicated high-resolution bundled poster immediately
 * (0ms, works even completely offline or when external TMDB/CDN lookups fail or mismatch).
 */
object NeliPosterExemptions {

    const val SPIDERMAN_BRAND_NEW_DAY_TMDB_ID: Long = 969681L
    const val SPIDERMAN_BRAND_NEW_DAY_CANONICAL_TITLE = "Spider-Man: Brand New Day"
    const val SPIDERMAN_BRAND_NEW_DAY_TMDB_URL =
        "https://www.themoviedb.org/movie/969681-spider-man-brand-new-day"
    const val SPIDERMAN_BRAND_NEW_DAY_STREAM_URL =
        "https://hn.bfvvs.com/play/axklJyqe/index.m3u8"
    const val SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL =
        "https://hn.bfvvs.com/play/axklJyqe"
    const val SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL =
        "https://image.tmdb.org/t/p/w500/bjiS5ipwxb9JFy3XRRN4OAilSeX.jpg"
    const val SPIDERMAN_BRAND_NEW_DAY_LOCAL_URI =
        "android.resource://com.nelitv.app/drawable/img_spiderman_brand_new_day"

    private val spiderMan4Regex = Regex("""spider[-\s]?man\s*4\b""", RegexOption.IGNORE_CASE)

    fun isSpiderManBrandNewDay(
        title: String = "",
        originalTitle: String = "",
        alternativeTitle: String = "",
        tmdbId: Long = 0L
    ): Boolean {
        if (tmdbId == SPIDERMAN_BRAND_NEW_DAY_TMDB_ID) return true
        val combined = "$title $originalTitle $alternativeTitle".lowercase(Locale.US).trim()
        if (combined.isBlank()) return false
        if (combined.contains("spider") && combined.contains("brand new day")) return true
        if (combined.contains("spider") && combined.contains("new day")) return true
        if (spiderMan4Regex.containsMatchIn(combined)) return true
        if (combined.contains("蜘蛛侠") && (combined.contains("崭新之日") || combined.contains("4"))) return true
        return false
    }

    fun isSpiderManBrandNewDay(media: MediaContent): Boolean {
        return isSpiderManBrandNewDay(
            title = media.title,
            originalTitle = media.originalTitle,
            alternativeTitle = media.alternativeTitle,
            tmdbId = media.tmdbId
        )
    }

    fun matchesSpiderManBrandNewDayQuery(rawQuery: String): Boolean {
        val q = rawQuery.lowercase(Locale.US).trim()
        if (q.length < 3) return false
        val compact = q.replace(Regex("[^\\p{L}\\p{N}]+"), "")
        return q.contains("969681") ||
            q.contains("brand new day") ||
            compact.contains("spiderman") ||
            compact.contains("spidman") ||
            q.contains("spider") ||
            q.contains("蜘蛛侠")
    }

    fun spiderManBrandNewDayPlaybackSources(): List<com.example.model.PlaybackSourceOption> = listOf(
        com.example.model.PlaybackSourceOption(
            sourceName = "hnm3u8",
            label = "HD Server 1 (Direct)",
            streamUrl = SPIDERMAN_BRAND_NEW_DAY_STREAM_URL,
            format = "hls",
            isDirectPlayable = true,
            parserUrl = SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL,
            backupParserUrl = SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL,
            isAuthorized = true,
            providerName = HongniuApiService.PROVIDER_NAME,
            audioLanguage = "English",
            versionLabel = "HD Direct",
            availabilityStatus = "available"
        ),
        com.example.model.PlaybackSourceOption(
            sourceName = "hn_server",
            label = "Server 2 (Cloud)",
            streamUrl = SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL,
            format = "embed",
            isDirectPlayable = false,
            parserUrl = SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL,
            backupParserUrl = SPIDERMAN_BRAND_NEW_DAY_STREAM_URL,
            isAuthorized = true,
            providerName = HongniuApiService.PROVIDER_NAME,
            audioLanguage = "English",
            versionLabel = "Cloud Server",
            availabilityStatus = "available"
        )
    )

    fun buildSpiderManBrandNewDayMedia(): MediaContent = MediaContent(
        id = "curated_spiderman_brand_new_day_969681",
        title = SPIDERMAN_BRAND_NEW_DAY_CANONICAL_TITLE,
        originalTitle = SPIDERMAN_BRAND_NEW_DAY_CANONICAL_TITLE,
        alternativeTitle = "Spider-Man 4 / Spiderman Brand New Day / 蜘蛛侠：崭新之日",
        type = "movie",
        categoryId = "movie",
        posterUrl = SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL,
        backdropUrl = SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL,
        thumbnailUrl = SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL,
        imageUrl = SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL,
        streamUrl = SPIDERMAN_BRAND_NEW_DAY_STREAM_URL,
        playbackUrl = SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL,
        downloadUrl = SPIDERMAN_BRAND_NEW_DAY_STREAM_URL,
        streamFormat = "hls",
        genre = "Action, Adventure, Science Fiction",
        duration = "2h 15m",
        rating = "8.4",
        synopsis = "Peter Parker begins a brand new chapter as Spider-Man in New York City, confronting powerful new threats while protecting the people he loves from the shadows.",
        releaseYear = "2026",
        releaseDate = "2026-07-31",
        tmdbId = SPIDERMAN_BRAND_NEW_DAY_TMDB_ID,
        tmdbUrl = SPIDERMAN_BRAND_NEW_DAY_TMDB_URL,
        tmdbMatchStatus = com.example.model.TmdbMatchStatus.MATCHED,
        providerName = HongniuApiService.PROVIDER_NAME,
        playbackSources = spiderManBrandNewDayPlaybackSources(),
        isTmdbDiscoveryOnly = false,
        isComingSoon = false,
        isTrending = true,
        featured = true,
        downloadEnabled = true,
        allowDownload = true,
        published = true,
        productionCountries = listOf("United States")
    )

    /**
     * Returns null so Spider-Man: Brand New Day always loads its genuine official TMDB poster
     * instead of the legacy mismatched local placeholder drawable.
     */
    fun bundledPosterDrawableResOrNull(
        title: String = "",
        originalTitle: String = "",
        alternativeTitle: String = "",
        tmdbId: Long = 0L
    ): Int? {
        return null
    }

    /**
     * Returns the official TMDB poster URL for Spider-Man: Brand New Day so every card,
     * hero banner, and search result renders its genuine official poster.
     */
    fun integratedPosterUriOrNull(media: MediaContent): String? {
        return if (isSpiderManBrandNewDay(media)) SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL else null
    }

    fun applyPosterExemption(media: MediaContent): MediaContent {
        if (!isSpiderManBrandNewDay(media)) return media
        val currentPoster = media.posterUrl.trim()
        val hasValidRemotePoster = currentPoster.startsWith("https://image.tmdb.org/", ignoreCase = true)
        val officialPoster = if (hasValidRemotePoster) currentPoster else SPIDERMAN_BRAND_NEW_DAY_TMDB_POSTER_URL
        val curatedSources = spiderManBrandNewDayPlaybackSources()
        val mergedSources = if (media.playbackSources.any { it.streamUrl.equals(SPIDERMAN_BRAND_NEW_DAY_STREAM_URL, ignoreCase = true) }) {
            media.playbackSources
        } else {
            curatedSources + media.playbackSources.filterNot {
                it.streamUrl.equals(SPIDERMAN_BRAND_NEW_DAY_STREAM_URL, ignoreCase = true) ||
                    it.streamUrl.equals(SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL, ignoreCase = true)
            }
        }
        return media.copy(
            tmdbId = if (media.tmdbId <= 0L) SPIDERMAN_BRAND_NEW_DAY_TMDB_ID else media.tmdbId,
            tmdbUrl = media.tmdbUrl.ifBlank { SPIDERMAN_BRAND_NEW_DAY_TMDB_URL },
            tmdbMatchStatus = com.example.model.TmdbMatchStatus.MATCHED,
            posterUrl = officialPoster,
            backdropUrl = media.backdropUrl.takeIf { it.startsWith("https://image.tmdb.org/", ignoreCase = true) }
                ?: officialPoster,
            thumbnailUrl = officialPoster,
            imageUrl = officialPoster,
            streamUrl = media.streamUrl.ifBlank { SPIDERMAN_BRAND_NEW_DAY_STREAM_URL },
            playbackUrl = media.playbackUrl.ifBlank { SPIDERMAN_BRAND_NEW_DAY_PLAYBACK_SERVER_URL },
            downloadUrl = media.downloadUrl.ifBlank { SPIDERMAN_BRAND_NEW_DAY_STREAM_URL },
            streamFormat = media.streamFormat.ifBlank { "hls" },
            playbackSources = mergedSources,
            isTmdbDiscoveryOnly = false,
            isComingSoon = false,
            downloadEnabled = true,
            allowDownload = true,
            published = true
        )
    }
}
