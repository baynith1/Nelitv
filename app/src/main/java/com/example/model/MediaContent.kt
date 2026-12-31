package com.example.model

enum class DownloadQualityOption(
    val qualityKey: String,
    val label: String,
    val resolutionBadge: String,
    val description: String,
    val estimatedMovieSize: String,
    val estimatedEpisodeSize: String
) {
    LOW_360P(
        qualityKey = "360p",
        label = "Data Saver (360p)",
        resolutionBadge = "360p SD",
        description = "Fastest download • Uses minimal mobile data & storage",
        estimatedMovieSize = "280 MB",
        estimatedEpisodeSize = "160 MB"
    ),
    STANDARD_480P(
        qualityKey = "480p",
        label = "Standard Quality (480p)",
        resolutionBadge = "480p SD",
        description = "Balanced clarity & file size for mobile screens",
        estimatedMovieSize = "480 MB",
        estimatedEpisodeSize = "290 MB"
    ),
    HIGH_720P(
        qualityKey = "720p",
        label = "High Definition (720p HD)",
        resolutionBadge = "720p HD",
        description = "Sharp HD picture quality for offline cinema viewing",
        estimatedMovieSize = "780 MB",
        estimatedEpisodeSize = "450 MB"
    ),
    FULL_HD_1080P(
        qualityKey = "1080p",
        label = "Full HD (1080p)",
        resolutionBadge = "1080p FHD",
        description = "Maximum cinema resolution & audio fidelity",
        estimatedMovieSize = "1.3 GB",
        estimatedEpisodeSize = "720 MB"
    );

    fun resolveQualityStreamUrl(
        originalUrl: String,
        explicitQualityUrls: Map<String, String> = emptyMap()
    ): String {
        val explicitMatch = explicitQualityUrls.entries.firstOrNull { (k, v) ->
            v.isNotBlank() && (
                k.equals(qualityKey, ignoreCase = true) ||
                    k.equals(qualityKey.removeSuffix("p"), ignoreCase = true)
                )
        }?.value?.trim()
        if (!explicitMatch.isNullOrBlank()) {
            return explicitMatch
        }

        val clean = originalUrl.trim()
        val baseUrl = clean.substringBefore("?")
        val querySuffix = clean.substringAfter("?", "").let { if (it.isNotEmpty()) "?$it" else "" }

        if (baseUrl.contains("b-cdn.net", ignoreCase = true)) {
            val baseDir = baseUrl.substringBeforeLast("/")
            if (baseDir.startsWith("http")) {
                return "$baseDir/play_${qualityKey}.mp4$querySuffix"
            }
        }
        if (baseUrl.contains("play_360p.mp4") || baseUrl.contains("play_480p.mp4") ||
            baseUrl.contains("play_720p.mp4") || baseUrl.contains("play_1080p.mp4")
        ) {
            return clean.replace(Regex("play_\\d+p\\.mp4"), "play_${qualityKey}.mp4")
        }
        return clean
    }
}

data class CastMember(
    val id: String,
    val name: String,
    val role: String,
    val avatarUrl: String
)

data class AudioTrackOption(
    val lang: String,
    val label: String,
    val streamUrl: String
) {
    fun isSwahiliAudioTrack(): Boolean {
        val combined = "${lang.trim()} ${label.trim()}".lowercase()
        return lang.equals("sw", ignoreCase = true) ||
            lang.equals("swa", ignoreCase = true) ||
            combined.contains("swahili") ||
            combined.contains("kiswahili") ||
            combined.contains("tafsiri") ||
            combined.contains("dj ")
    }
}

/**
 * Represents a category inside the Firestore `categories` collection.
 */
data class FirestoreCategoryItem(
    val id: String,
    val name: String,
    val nameSw: String = name
)

/**
 * Represents a notification inside the Firestore `notifications` collection.
 */
data class FirestoreNotificationItem(
    val id: String,
    val title: String,
    val message: String,
    val imageUrl: String = "",
    val mediaId: String = "",
    val channelId: String = "",
    val createdAtEpochMs: Long = 0L
)

/**
 * Represents a season inside a Firestore `series` document (`seasons` array of maps).
 */
data class SeriesSeason(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String = "",
    val overview: String = "",
    val posterPath: String = ""
)

/**
 * Represents an episode inside the Firestore `episodes` collection.
 */
data class EpisodeItem(
    val id: String,
    val seriesId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val stillPath: String,
    val streamUrl: String,
    val playbackType: String = "m3u8", // "m3u8", "mp4", "dash"
    val runtime: Int = 45,
    val airDate: String = "",
    val narrated: Boolean = false,
    val narrationLanguage: String = "",
    val downloadEnabled: Boolean = true,
    val published: Boolean = true,
    val viewsCount: Long = 0L,
    val playbackUrl: String = streamUrl,
    val downloadUrl: String = streamUrl,
    val subtitleUrl: String = "",
    val allowStreaming: Boolean = true,
    val allowDownload: Boolean = downloadEnabled,
    val youtubeVideoId: String = "",
    val youtubeUrl: String = "",
    val channelName: String = "",
    val qualityUrls: Map<String, String> = emptyMap(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val playbackSources: List<PlaybackSourceOption> = emptyList(),
    val providerId: String = "",
    val providerName: String = "",
    val tmdbUrl: String = ""
) {
    val title: String
        get() = name

    val posterUrl: String
        get() = stillPath

    val durationLabel: String
        get() = if (runtime > 0) "${runtime}m" else "45m"

    val isYoutubeSource: Boolean
        get() = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = streamUrl.ifBlank { playbackUrl },
            youtubeVideoId = youtubeVideoId,
            youtubeUrl = youtubeUrl,
            playbackType = playbackType
        )

    val isDownloadPermitted: Boolean
        get() = downloadEnabled && allowDownload

    fun toPlayableChannel(
        seriesTitle: String = "",
        selectedSource: PlaybackSourceOption? = null
    ): LiveChannel {
        val rankedSources = rankPlaybackSourcesPreferEnglish(playbackSources)
        val validSelectedSource = selectedSource?.takeIf { sel ->
            val selUrl = sel.streamUrl.trim()
            selUrl.isNotBlank() && (
                playbackSources.any { it.streamUrl.trim().equals(selUrl, ignoreCase = true) } ||
                    streamUrl.trim().equals(selUrl, ignoreCase = true) ||
                    playbackUrl.trim().equals(selUrl, ignoreCase = true) ||
                    (playbackSources.isEmpty() && streamUrl.isBlank() && playbackUrl.isBlank())
                )
        }
        val chosenSource = validSelectedSource
            ?: rankedSources.firstOrNull { it.isAuthorized && it.isDirectPlayable }
            ?: rankedSources.firstOrNull { it.isAuthorized }
        val rawStreamUrl = chosenSource?.streamUrl?.takeIf { it.isNotBlank() }
            ?: streamUrl.ifBlank { playbackUrl }.ifBlank { downloadUrl }
        val displayTitle = if (seriesTitle.isNotBlank()) {
            "$seriesTitle • S${seasonNumber}E${episodeNumber}: $name"
        } else {
            "S${seasonNumber}E${episodeNumber} • $name"
        }
        val cleanEpPath = rawStreamUrl.substringBefore("?").lowercase()
        val isHongniuWebEmbed = chosenSource?.format.equals("web", ignoreCase = true) ||
            chosenSource?.sourceName.equals("hnyun", ignoreCase = true) ||
            rawStreamUrl.contains("hnjiexi.com/m3u8", ignoreCase = true) ||
            rawStreamUrl.contains("hongniujiexi.com/m3u8", ignoreCase = true) ||
            (chosenSource?.isDirectPlayable == false &&
                !cleanEpPath.endsWith(".m3u8") &&
                !cleanEpPath.endsWith(".mp4") &&
                !cleanEpPath.endsWith(".mpd"))
        val isEmbedSource = chosenSource?.format.equals("embed", ignoreCase = true) ||
            isHongniuWebEmbed ||
            isYoutubeSource ||
            playbackType.equals("embedded", ignoreCase = true) ||
            playbackType.equals("embed", ignoreCase = true) ||
            playbackType.equals("web", ignoreCase = true) ||
            rawStreamUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true)

        val isYtEmbed = isYoutubeSource ||
            rawStreamUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true) ||
            rawStreamUrl.contains("/embed-video/", ignoreCase = true) ||
            rawStreamUrl.contains("/embed-neli/", ignoreCase = true)

        val resolvedEmbedUrl = if (isEmbedSource && isYtEmbed) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = rawStreamUrl,
                youtubeVideoId = youtubeVideoId,
                youtubeUrl = youtubeUrl
            )
        } else {
            rawStreamUrl
        }

        val format = when {
            isEmbedSource -> "embedded"
            playbackType.equals("mp4", ignoreCase = true) || cleanEpPath.endsWith(".mp4") -> "mp4"
            playbackType.equals("dash", ignoreCase = true) || rawStreamUrl.contains(".mpd", ignoreCase = true) -> "dash"
            else -> "hls"
        }
        val directBackupUrl = rankedSources.firstOrNull { src ->
            src.isAuthorized &&
                src.isDirectPlayable &&
                !src.format.equals("embed", ignoreCase = true) &&
                !src.format.equals("web", ignoreCase = true) &&
                !src.sourceName.equals("hnyun", ignoreCase = true) &&
                src.streamUrl.isNotBlank() &&
                !src.streamUrl.equals(resolvedEmbedUrl, ignoreCase = true)
        }?.streamUrl ?: com.example.data.HongniuApiService.buildHttpDowngradeUrl(resolvedEmbedUrl).orEmpty()
        return LiveChannel(
            id = "ep_$id",
            name = displayTitle,
            description = if (narrated && narrationLanguage.isNotBlank()) {
                "Narrated in $narrationLanguage • $durationLabel"
            } else {
                durationLabel
            },
            streamUrl = resolvedEmbedUrl,
            backupStreamUrl = directBackupUrl,
            streamFormat = format,
            thumbnailUrl = stillPath,
            categories = listOf("Series", if (narrated) narrationLanguage else "Drama"),
            language = if (narrated) "sw" else "en",
            encryptionType = "none",
            isLiveBroadcast = false,
            seriesId = seriesId,
            episodeId = id,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            isSwahiliNarratedMovie = false,
            isAdultContent = false,
            embeddedHtml = if (isEmbedSource && isYtEmbed) {
                com.example.player.NeliEmbedPlayerHelper.buildNeliEmbedHtml(
                    youtubeVideoId.ifBlank { youtubeUrl }.ifBlank { resolvedEmbedUrl }
                )
            } else "",
            allowPip = !isYtEmbed,
            isYoutubeEmbedded = isYtEmbed,
            channelAttribution = channelName
        )
    }
}

/**
 * Represents a Movie (`movies` collection) or Series (`series` collection) from Cloud Firestore.
 */
data class MediaContent(
    val id: String,
    val title: String,
    val type: String, // "movie" or "series"
    val posterUrl: String,
    val backdropUrl: String,
    val streamUrl: String,
    val streamFormat: String = "hls", // "hls", "mp4", "dash"
    val genre: String,
    val subGenres: List<String> = listOf(genre),
    val duration: String,
    val rating: String,
    val director: String = "Neli Studios",
    val screenplay: String = "Original",
    val production: String = "International",
    val synopsis: String,
    val cast: List<CastMember> = emptyList(),
    val isTrending: Boolean = false,
    val isComingSoon: Boolean = false,
    val isKids: Boolean = false,
    val releaseYear: String = "2025",
    // Cloud Firestore specific fields
    val originalTitle: String = "",
    val originalLanguage: String = "en",
    val narrated: Boolean = false,
    val narrationLanguage: String = "",
    val downloadEnabled: Boolean = true,
    val featured: Boolean = false,
    val published: Boolean = true,
    val runtimeMinutes: Int = 0,
    val tmdbId: Long = 0L,
    val viewsCount: Long = 0L,
    val voteCount: Long = 0L,
    val watchlistsCount: Long = 0L,
    val productionCountries: List<String> = emptyList(),
    val numberOfSeasons: Int = 0,
    val numberOfEpisodes: Int = 0,
    val firstAirDate: String = "",
    val lastAirDate: String = "",
    val seasons: List<SeriesSeason> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val thumbnailUrl: String = posterUrl,
    val imageUrl: String = posterUrl,
    val playbackUrl: String = streamUrl,
    val downloadUrl: String = streamUrl,
    val subtitleUrl: String = "",
    val categoryId: String = type,
    val allowStreaming: Boolean = true,
    val allowDownload: Boolean = downloadEnabled,
    val youtubeVideoId: String = "",
    val youtubeUrl: String = "",
    val channelName: String = "",
    val qualityUrls: Map<String, String> = emptyMap(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val tmdbUrl: String = "",
    // Normalized Provider & Traceability Fields (Hongniu / Multi-provider architecture)
    val providerId: String = "",
    val providerName: String = "",
    val providerCategoryId: Int = 0,
    val providerCategoryName: String = "",
    val alternativeTitle: String = "",
    val contentTypeTag: String = type, // "movie", "series", "anime", "short_drama", "documentary", "variety"
    val playbackSources: List<PlaybackSourceOption> = emptyList(),
    val tmdbMatchStatus: TmdbMatchStatus = TmdbMatchStatus.UNMATCHED,
    val lastSyncedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val newlyAvailableAtMs: Long = 0L,
    val remarks: String = "",
    val watchId: String = "",
    val shareId: String = "",
    val contentId: String = "",
    val sourceId: String = "",
    val watchUrl: String = "",
    val shareUrl: String = "",
    val releaseDate: String = "",
    val isTmdbDiscoveryOnly: Boolean = false,
    val classification: ContentClassification = ContentClassification.GENERAL
) {
    val availableLanguages: List<String>
        get() = buildList {
            if (isSwahiliNarratedMovie || narrated) {
                add(inferVerifiedAudioLanguage(originalLanguage, narrated, narrationLanguage))
            }
            playbackSources.filter { it.isAuthorized && !it.availabilityStatus.equals("unavailable", ignoreCase = true) }
                .forEach { src ->
                    val lang = src.audioLanguage.ifBlank { "Unknown Language" }
                    if (!contains(lang)) add(lang)
                }
            if (isEmpty() && originalLanguage.isNotBlank()) {
                add(inferVerifiedAudioLanguage(originalLanguage, narrated, narrationLanguage))
            }
        }.distinct()

    val availableVersionCount: Int
        get() = playbackSources.count {
            it.isAuthorized &&
                it.streamUrl.isNotBlank() &&
                !it.availabilityStatus.equals("unavailable", ignoreCase = true)
        }.coerceAtLeast(if (streamUrl.isNotBlank()) 1 else 0)

    val isYoutubeSource: Boolean
        get() = com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliSource(
            streamUrl = streamUrl.ifBlank { playbackUrl },
            youtubeVideoId = youtubeVideoId,
            youtubeUrl = youtubeUrl,
            playbackType = streamFormat
        )

    val hasPlayableStream: Boolean
        get() = streamUrl.isNotBlank() ||
            playbackUrl.isNotBlank() ||
            downloadUrl.isNotBlank() ||
            playbackSources.any {
                it.isAuthorized &&
                    it.streamUrl.isNotBlank() &&
                    !it.availabilityStatus.equals("unavailable", ignoreCase = true)
            } ||
            audioTracks.any { it.streamUrl.isNotBlank() }

    fun resolvedAvailabilityStatus(nowMs: Long = System.currentTimeMillis()): AvailabilityStatus {
        if (hasPlayableStream) return AvailabilityStatus.AVAILABLE
        val cleanDate = releaseDate.ifBlank { firstAirDate }.trim()
        if (cleanDate.length >= 10) {
            val parsedMs = runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                    isLenient = false
                }.parse(cleanDate.take(10))?.time
            }.getOrNull()
            if (parsedMs != null && parsedMs > nowMs) {
                return AvailabilityStatus.UPCOMING
            }
        }
        if (isComingSoon) return AvailabilityStatus.UPCOMING
        val yr = releaseYear.filter { it.isDigit() }.take(4).toIntOrNull()
        val calYear = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }.get(java.util.Calendar.YEAR)
        if (yr != null && yr >= calYear) return AvailabilityStatus.UPCOMING
        return AvailabilityStatus.RELEASED_UNAVAILABLE
    }

    val isDownloadPermitted: Boolean
        get() = downloadEnabled && allowDownload && hasPlayableStream

    val isSeries: Boolean =
        type.equals("series", ignoreCase = true) ||
            type.equals("tv_show", ignoreCase = true) ||
            categoryId.equals("series", ignoreCase = true) ||
            contentTypeTag.equals("series", ignoreCase = true) ||
            contentTypeTag.equals("short_drama", ignoreCase = true)

    val isAnime: Boolean
        get() = contentTypeTag.equals("anime", ignoreCase = true) ||
            genre.contains("anime", ignoreCase = true) ||
            subGenres.any { it.contains("anime", ignoreCase = true) }

    val isDocumentary: Boolean
        get() = contentTypeTag.equals("documentary", ignoreCase = true) ||
            genre.contains("documentary", ignoreCase = true) ||
            subGenres.any { it.contains("documentary", ignoreCase = true) }

    val isShortDrama: Boolean
        get() = contentTypeTag.equals("short_drama", ignoreCase = true) ||
            genre.contains("short drama", ignoreCase = true) ||
            genre.contains("ai drama", ignoreCase = true) ||
            genre.contains("ai anime drama", ignoreCase = true) ||
            genre.contains("短剧") ||
            subGenres.any {
                it.contains("short drama", ignoreCase = true) ||
                    it.contains("ai drama", ignoreCase = true) ||
                    it.contains("短剧")
            }

    val isVerticalShortDrama: Boolean
        get() = isShortDrama ||
            providerCategoryId == 30 ||
            providerCategoryId in 43..49 ||
            providerCategoryId == 51 ||
            title.contains("9:16", ignoreCase = true) ||
            originalTitle.contains("短剧")

    val isSportsCategory: Boolean
        get() = contentTypeTag.equals("sports_vod", ignoreCase = true) ||
            providerCategoryId == 29 ||
            providerCategoryId in 32..35 ||
            genre.contains("sport", ignoreCase = true) ||
            genre.contains("football", ignoreCase = true) ||
            genre.contains("soccer", ignoreCase = true) ||
            genre.contains("体育") ||
            subGenres.any { it.contains("sport", ignoreCase = true) || it.contains("体育") }

    val isAdult: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        type.equals("adult", ignoreCase = true) ||
            contentTypeTag.equals("mature_romance", ignoreCase = true) ||
            providerCategoryId == 21 ||
            classification == ContentClassification.MIDNIGHT ||
            com.example.data.MediaContentRepository.isAdultKeywordOrQuery(type) ||
            com.example.data.MediaContentRepository.isAdultKeywordOrQuery(categoryId) ||
            com.example.data.MediaContentRepository.isAdultKeywordOrQuery(genre) ||
            subGenres.any { com.example.data.MediaContentRepository.isAdultKeywordOrQuery(it) }
    }

    val isMovie: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        !isSeries && !isAdult
    }

    /**
     * Strictly true ONLY for Movies narrated in Swahili/Kiswahili (DJ narrated movies with 5m30s intro ads).
     * Never true for Adult, Live TV, Series, or Episodes.
     */
    val isSwahiliNarratedMovie: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        isMovie &&
            !isSeries &&
            !isAdult &&
            narrated &&
            (narrationLanguage.contains("swahili", ignoreCase = true) ||
                narrationLanguage.equals("sw", ignoreCase = true) ||
                screenplay.contains("swahili", ignoreCase = true))
    }

    val shouldAutoSkipSwahiliMovieIntro: Boolean
        get() = isSwahiliNarratedMovie

    val isAdultContent: Boolean
        get() = isAdult

    /**
     * Always prefers a clean English cinema title (extracting from alternativeTitle when raw title
     * arrives in Chinese/CJK and stripping CAM/HDTS/普通话版 tags).
     */
    val cleanDisplayTitle: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        com.example.data.TitleTranslationService.extractBestEnglishTitle(
            rawTitle = title,
            altTitle = alternativeTitle,
            originalTitle = originalTitle
        ).ifBlank { title }
    }

    /**
     * True whenever this title has Swahili narration, Swahili audio, or Bongo/Kiswahili tagging.
     */
    val hasSwahiliBadge: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        isSwahiliNarratedMovie ||
            narrated ||
            originalLanguage.equals("sw", ignoreCase = true) ||
            originalLanguage.contains("swahili", ignoreCase = true) ||
            narrationLanguage.contains("swahili", ignoreCase = true) ||
            audioTracks.any { it.lang.equals("sw", ignoreCase = true) || it.label.contains("swahili", ignoreCase = true) }
    }

    /**
     * Strictly returns ONLY the first primary genre for this media item so movies are never duplicated across genres.
     */
    val primaryGenre: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        com.example.data.MediaContentRepository.extractPrimaryGenre(this)
    }

    val posterPath: String
        get() = posterUrl

    val backdropPath: String
        get() = backdropUrl

    val overview: String
        get() = synopsis

    fun toPlayableChannel(
        selectedTrack: AudioTrackOption? = null,
        selectedSource: PlaybackSourceOption? = null
    ): LiveChannel {
        val rankedSources = rankPlaybackSourcesPreferEnglish(playbackSources)
        val chosenSource = selectedSource
            ?: rankedSources.firstOrNull { it.isAuthorized && it.isDirectPlayable }
            ?: rankedSources.firstOrNull { it.isAuthorized }
        val rawStreamUrl = selectedTrack?.streamUrl?.takeIf { it.isNotBlank() }
            ?: chosenSource?.streamUrl?.takeIf { it.isNotBlank() }
            ?: streamUrl.ifBlank { playbackUrl }.ifBlank { downloadUrl }
        val cleanPath = rawStreamUrl.substringBefore("?").lowercase()
        val isHongniuWebEmbed = chosenSource?.format.equals("web", ignoreCase = true) ||
            chosenSource?.sourceName.equals("hnyun", ignoreCase = true) ||
            rawStreamUrl.contains("hnjiexi.com/m3u8", ignoreCase = true) ||
            rawStreamUrl.contains("hongniujiexi.com/m3u8", ignoreCase = true) ||
            (chosenSource?.isDirectPlayable == false &&
                !cleanPath.endsWith(".m3u8") &&
                !cleanPath.endsWith(".mp4") &&
                !cleanPath.endsWith(".mpd"))
        val isEmbedSource = chosenSource?.format.equals("embed", ignoreCase = true) ||
            isHongniuWebEmbed ||
            isYoutubeSource ||
            streamFormat.equals("embedded", ignoreCase = true) ||
            streamFormat.equals("embed", ignoreCase = true) ||
            streamFormat.equals("web", ignoreCase = true) ||
            rawStreamUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true)

        val isYtEmbed = isYoutubeSource ||
            rawStreamUrl.contains("baynith-tv.base44.app/embed", ignoreCase = true) ||
            rawStreamUrl.contains("/embed-video/", ignoreCase = true) ||
            rawStreamUrl.contains("/embed-neli/", ignoreCase = true)

        val effectiveStreamUrl = if (isEmbedSource && isYtEmbed) {
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = rawStreamUrl,
                youtubeVideoId = youtubeVideoId,
                youtubeUrl = youtubeUrl
            )
        } else {
            rawStreamUrl
        }

        val detectedFormat = when {
            isEmbedSource -> "embedded"
            cleanPath.endsWith(".mp4") || cleanPath.endsWith(".ts") ||
                    streamFormat.equals("mp4", ignoreCase = true) -> "mp4"
            cleanPath.endsWith(".mpd") || streamFormat.equals("dash", ignoreCase = true) -> "dash"
            else -> "hls"
        }
        val directBackupUrl = rankedSources.firstOrNull { src ->
            src.isAuthorized &&
                src.isDirectPlayable &&
                !src.format.equals("embed", ignoreCase = true) &&
                !src.format.equals("web", ignoreCase = true) &&
                !src.sourceName.equals("hnyun", ignoreCase = true) &&
                src.streamUrl.isNotBlank() &&
                !src.streamUrl.equals(effectiveStreamUrl, ignoreCase = true)
        }?.streamUrl ?: com.example.data.HongniuApiService.buildHttpDowngradeUrl(effectiveStreamUrl).orEmpty()
        val attribution = channelName.ifBlank {
            director.takeIf { it.isNotBlank() && !it.equals("Neli Studios", ignoreCase = true) }.orEmpty()
        }
        val isActiveSourceSwahili: Boolean = when {
            selectedTrack != null -> selectedTrack.isSwahiliAudioTrack()
            chosenSource != null -> when {
                chosenSource.isSwahiliAudioSource() -> true
                chosenSource.isExplicitNonSwahiliAudioSource() -> false
                else -> isSwahiliNarratedMovie &&
                    (streamUrl.isBlank() || chosenSource.streamUrl.equals(streamUrl, ignoreCase = true))
            }
            else -> isSwahiliNarratedMovie
        }
        val effectiveIsSwahiliNarratedMovie = isMovie && !isSeries && !isAdult && isActiveSourceSwahili
        val effectiveLanguageCode = when {
            effectiveIsSwahiliNarratedMovie -> "sw"
            selectedTrack != null && selectedTrack.lang.isNotBlank() -> selectedTrack.lang
            chosenSource != null && chosenSource.isExplicitNonSwahiliAudioSource() -> {
                val lowerLang = chosenSource.audioLanguage.lowercase()
                when {
                    lowerLang.contains("english") -> "en"
                    lowerLang.contains("chinese") || lowerLang.contains("mandarin") -> "zh"
                    lowerLang.contains("japanese") -> "ja"
                    lowerLang.contains("korean") -> "ko"
                    lowerLang.contains("hindi") -> "hi"
                    lowerLang.contains("french") -> "fr"
                    lowerLang.contains("spanish") -> "es"
                    else -> chosenSource.audioLanguage
                }
            }
            else -> originalLanguage.ifBlank { "en" }
        }
        return LiveChannel(
            id = "vod_$id",
            name = title,
            description = buildString {
                append(genre)
                append(" • ")
                append(duration)
                if (effectiveIsSwahiliNarratedMovie && narrationLanguage.isNotBlank()) {
                    append(" • ")
                    append(narrationLanguage)
                } else if (chosenSource != null && chosenSource.isExplicitNonSwahiliAudioSource() && chosenSource.audioLanguage.isNotBlank()) {
                    append(" • ")
                    append(chosenSource.audioLanguage)
                }
            },
            streamUrl = effectiveStreamUrl,
            backupStreamUrl = directBackupUrl,
            streamFormat = detectedFormat,
            thumbnailUrl = backdropUrl.ifBlank { posterUrl },
            categories = subGenres,
            language = effectiveLanguageCode,
            encryptionType = "none",
            isLiveBroadcast = false,
            seriesId = if (isSeries) id else "",
            isSwahiliNarratedMovie = effectiveIsSwahiliNarratedMovie,
            isAdultContent = isAdult,
            embeddedHtml = if (isEmbedSource && isYtEmbed) {
                com.example.player.NeliEmbedPlayerHelper.buildNeliEmbedHtml(
                    youtubeVideoId.ifBlank { youtubeUrl }.ifBlank { effectiveStreamUrl }
                )
            } else "",
            allowPip = !isYtEmbed,
            isYoutubeEmbedded = isYtEmbed,
            channelAttribution = attribution,
            watchId = watchId,
            shareId = shareId,
            contentId = contentId,
            sourceId = sourceId,
            watchUrl = watchUrl,
            shareUrl = shareUrl
        )
    }
}
