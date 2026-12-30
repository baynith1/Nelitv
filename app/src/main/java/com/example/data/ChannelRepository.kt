package com.example.data

import com.example.model.ChannelScheduleEvent
import com.example.model.LiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

typealias TokenManager = com.example.player.TokenManager

object ChannelRepository {

    const val DEFAULT_AZAM_CDN_HOST = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_HOST
    const val DEFAULT_AZAM_CDN_TOKEN = StreamZoneEmbeddedCatalog.EMBEDDED_CDN_TOKEN
    const val AZAM_SPORT_1_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SPORT_2_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SPORT_3_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SPORT_4_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SPORT_5_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_ONE_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_TWO_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val SINEMA_ZETU_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val UTV_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SECONDARY_CDN_TOKEN = DEFAULT_AZAM_CDN_TOKEN
    const val AZAM_SECONDARY_CDN_TOKEN_ENCODED = DEFAULT_AZAM_CDN_TOKEN
    const val DEFAULT_AZAM_CDN_SOURCE = "streamzone"
    const val DEFAULT_AZAM_CDN_PROVIDER = "aztv"
    const val NELITV_SERVER_BASE_URL = "https://streamzone.fun"
    const val NELITV_SERVER_STATUS_URL = "https://streamzone.fun/api/channel-source"
    const val NELITV_APP_SYNC_URL = "https://streamzone.fun/api/channels"
    const val NELITV_CONTENT_API_URL = "https://streamzone.fun/api/channels"
    const val NELITV_PROXY_STREAM_URL = "https://streamzone.fun/api/sports/stream-proxy"
    const val DEFAULT_TOKEN_ENDPOINT_URL = "https://streamzone.fun/api/cdn-token"
    const val DEFAULT_CHANNELS_BACKUP_API_URL = "https://streamzone.fun/api/channels"
    const val FALLBACK_STREAMZONE_TOKEN_URL = "https://streamzone.fun/api/cdn-token"
    const val FALLBACK_STREAMZONE_CHANNELS_URL = "https://streamzone.fun/api/channels"
    const val DEFAULT_AZAM_WIDEVINE_LICENSE_URL = "https://azy4sj9b.anycast.nagra.com/AZY4SJ9B/wvls/contentlicenseservice/v1/licenses"
    const val CHANNEL_FIFTY_YEAR_LIFETIME_SEC = 50L * 365L * 24L * 60L * 60L
    const val EXTENDED_TOKEN_EXPIRY_EPOCH_SEC = 3_374_352_000L // 50-year channel & token expiry (~2076)

    private val AZAM_HOST_REGEX = Regex("^https?://[a-zA-Z0-9.-]*azamtvltd\\.co\\.tz(?::\\d+)?", RegexOption.IGNORE_CASE)

    /**
     * Known dummy/revoked test token fragments that must never overwrite the active Azam CDN token.
     */
    private val SUPERSEDED_TOKEN_FRAGMENTS = listOf(
        "eyJleHAiOiIxNjAwMDAwMDAwIn0"
    )

    @Volatile
    var AZAM_CDN_HOST: String = DEFAULT_AZAM_CDN_HOST
        private set

    @Volatile
    var AZAM_CDN_TOKEN: String = DEFAULT_AZAM_CDN_TOKEN
        private set

    @Volatile
    var AZAM_CDN_NEVER_EXPIRES: Boolean = true
        private set

    @Volatile
    var AZAM_CDN_EXP: Long? = EXTENDED_TOKEN_EXPIRY_EPOCH_SEC
        private set

    @Volatile
    var effectiveTokenExpiryEpochSec: Long = EXTENDED_TOKEN_EXPIRY_EPOCH_SEC
        private set

    @Volatile
    var hasAuthoritativeLiveToken: Boolean = false
        private set

    internal fun resetTokenStateForTesting(token: String, authoritative: Boolean, provider: String = DEFAULT_AZAM_CDN_PROVIDER) {
        AZAM_CDN_TOKEN = token
        hasAuthoritativeLiveToken = authoritative
        AZAM_CDN_PROVIDER = provider
    }

    @Volatile
    var lastLiveTokenSyncEpochMs: Long = 0L
        private set

    @Volatile
    var AZAM_CDN_SOURCE: String = DEFAULT_AZAM_CDN_SOURCE
        private set

    @Volatile
    var AZAM_CDN_PROVIDER: String = DEFAULT_AZAM_CDN_PROVIDER
        private set

    @Volatile
    var AZAM_TOKEN_ENDPOINT_URL: String = DEFAULT_TOKEN_ENDPOINT_URL
        private set

    @Volatile
    var CHANNELS_BACKUP_API_URL: String = DEFAULT_CHANNELS_BACKUP_API_URL
        private set

    @Volatile
    private var cachedBackupApiChannels: List<LiveChannel> = emptyList()

    @Volatile
    var lastRefreshedEpochMs: Long = System.currentTimeMillis()
        private set

    private val _isAutoSynced = MutableStateFlow(false)
    val isAutoSynced: StateFlow<Boolean> = _isAutoSynced.asStateFlow()

    /**
     * Applies a parsed [NeliTvRepository.AppBootstrapState] (from RAM/disk cache or live `/baynithalex/api/app`)
     * into ChannelRepository without ever wiping cached channels if the remote list is empty.
     */
    fun applyNeliTvBootstrapState(state: NeliTvRepository.AppBootstrapState) {
        if (state.cdnHost.startsWith("http", ignoreCase = true)) {
            AZAM_CDN_HOST = state.cdnHost.trim().removeSuffix("/")
        }
        if (state.token.isNotBlank() && !isSupersededOrRevokedToken(state.token)) {
            AZAM_CDN_TOKEN = state.token.trim()
            hasAuthoritativeLiveToken = true
            lastLiveTokenSyncEpochMs = state.lastSyncedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        }
        AZAM_CDN_NEVER_EXPIRES = true
        AZAM_CDN_EXP = maxOf(state.exp, EXTENDED_TOKEN_EXPIRY_EPOCH_SEC)
        effectiveTokenExpiryEpochSec = maxOf(state.exp, EXTENDED_TOKEN_EXPIRY_EPOCH_SEC)
        if (state.channels.isNotEmpty()) {
            cachedBackupApiChannels = NeliTvRepository.mergeServerChannelLists(
                primary = state.channels,
                supplementary = cachedBackupApiChannels
            )
            refreshLiveChannels()
        }
        com.example.player.TokenManager.syncStateFromRepository()
    }

    /**
     * Automatically syncs all Live TV channels via single-flight [NeliTvRepository]
     * without blocking channel clicks or duplicating concurrent network requests.
     */
    fun autoSyncAllChannelsNow(): List<LiveChannel> {
        try {
            NeliTvRepository.fetchAppBootstrapBlocking(forceRefresh = false)
        } catch (_: Exception) {
        }
        val synced = refreshLiveChannels()
        _isAutoSynced.value = true
        return synced
    }

    /**
     * Checks if a channel is requested to be excluded completely from the app:
     * - ITV Tanzania HD
     * - Azam Xtra HD
     * - Clouds TV HD
     * - Azam Movie HD
     * - Baynith Sport HD / Baynith Sports HD
     * - Azam Sport 5 HD / Azm Sport 5
     */
    fun isExcludedChannel(name: String, id: String = ""): Boolean {
        val lower = name.trim().lowercase()
        val idLower = id.trim().lowercase()
        return lower.contains("itv tanzania") ||
               lower.contains("azam xtra") ||
               lower.contains("clouds tv") ||
               lower.contains("azam movie") ||
               lower == "baynith sports hd" ||
               lower == "baynith sport hd" ||
               lower.contains("cartoon network") ||
               idLower == "80212719-1b5c-45b3-9e52-b59e533705f1" ||
               idLower.startsWith("fb_") ||
               idLower.startsWith("firebase_") ||
               idLower.contains("azam_xtra") ||
               idLower.contains("azam_movies") ||
               idLower.contains("azam_clouds") ||
               idLower.contains("azam_itv") ||
               idLower == "baynith_sports_hd"
    }

    /**
     * When true, Azam channels use our trusted Baynith embedded links instead of legacy Azam CDN DASH relays.
     */
    const val USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM = true

    fun isSuperSportOrEplChannel(channel: LiveChannel): Boolean {
        val lowerName = channel.name.trim().lowercase()
        val lowerId = channel.id.trim().lowercase()
        return lowerId == "baynith_sport_1" ||
            lowerId == "baynith_sport_2" ||
            lowerId == "super_sport_live" ||
            lowerId == "epl_league_tv_live" ||
            lowerName.contains("super sport") ||
            lowerName.contains("supersport") ||
            lowerName.contains("epl league") ||
            lowerName.contains("premier league tv")
    }

    fun isAzamBouquetChannel(channel: LiveChannel): Boolean {
        val lowerName = channel.name.trim().lowercase()
        val lowerId = channel.id.trim().lowercase()
        return channel.isAzam ||
            lowerName.contains("azam") ||
            lowerName.contains("sinema zetu") ||
            lowerId == "c405ae74-c4c5-4842-9f26-130ce380b307" ||
            lowerId == "008ffe6e-a30f-4ed1-9ddb-4033dde18576" ||
            lowerId == "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e" ||
            lowerId == "r17juvbcezu2etbjne74" ||
            lowerId == "f74ba826-f031-4e64-9ec1-f7ffa4e6ec0f" ||
            lowerId == "1c976127-e8a4-4bd6-8e73-5da0edce369b" ||
            lowerId == "244bcd50-b3bf-4d5e-8419-08cc7bad1a7c" ||
            lowerId == "azam_sport_5_baynith" ||
            lowerId == "afrozstream:azamsport5"
    }

    /**
     * Regional Live TV visibility policy:
     * - Super Sport HD & EPL League TV: FREE and visible worldwide.
     * - Azam channels (Azam One, Azam Two, Sinema Zetu, Azam Sports 1-5): always visible and prioritized at the top.
     * - All other Tanzania, World, Kids, Movies, News & Sports channels: visible globally.
     */
    fun isChannelAllowedInCurrentRegion(channel: LiveChannel): Boolean {
        return true
    }

    private fun applyBaynithExactOverridePreservingIdentity(ch: LiveChannel): LiveChannel {
        val ov = BaynithLiveChannelsClient.findExactOverrideForChannel(ch.name, ch.slug)
        if (!BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED) {
            val jsonEntry = ChannelsJsonStreamResolver.findEntryForChannel(ch)
                ?: ov?.let { ChannelsJsonStreamResolver.findEntryByNameOrSlug(ch.name, it.base44ChannelId) }
            if (jsonEntry != null && jsonEntry.streamUrl.startsWith("http", ignoreCase = true)) {
                val remoteLogoValid = jsonEntry.logo.isNotBlank() &&
                    !jsonEntry.logo.contains("raw.githubusercontent.com/baynith1/Nelitv/main/logos/", ignoreCase = true)
                val updatedLogo = if (ChannelsJsonStreamResolver.hasAuthoritativeRemoteCatalog && remoteLogoValid) {
                    jsonEntry.logo
                } else {
                    ov?.logoOverride?.takeIf { it.isNotBlank() }
                        ?: ch.thumbnailUrl.takeIf { it.isNotBlank() }
                        ?: jsonEntry.logo.takeIf { it.isNotBlank() }
                        ?: ""
                }
                val updatedName = if (ChannelsJsonStreamResolver.hasAuthoritativeRemoteCatalog && jsonEntry.name.isNotBlank()) {
                    jsonEntry.name
                } else {
                    ch.name
                }
                val updatedCategories = if (ChannelsJsonStreamResolver.hasAuthoritativeRemoteCatalog && jsonEntry.categories.isNotEmpty()) {
                    jsonEntry.categories.map { it.lowercase() }
                } else {
                    ch.categories
                }
                return ch.copy(
                    slug = jsonEntry.id.ifBlank { ov?.base44ChannelId ?: ch.slug },
                    name = updatedName,
                    description = jsonEntry.description.ifBlank { ch.description },
                    streamUrl = jsonEntry.streamUrl,
                    backupStreamUrl = jsonEntry.streamUrl,
                    backupStreamUrls = listOf(jsonEntry.streamUrl),
                    embedUrl = "",
                    embeddedHtml = "",
                    streamFormat = jsonEntry.streamFormat.ifBlank { ch.streamFormat },
                    encryptionType = if (jsonEntry.clearKeys.isNotEmpty()) "clearkey" else "none",
                    clearKeys = jsonEntry.clearKeys,
                    thumbnailUrl = updatedLogo,
                    categories = updatedCategories,
                    isFromNeliTvServer = true
                )
            }
            // Preserve Super Sport HD & EPL League TV so they remain visible and playable worldwide
            if (isSuperSportOrEplChannel(ch)) {
                return ch
            }
            // Never emit blocked baynith-tv.base44.app URLs while Baynith server is disabled
            val hasBlockedBaynithUrl = ch.streamUrl.contains("baynith-tv.base44.app", ignoreCase = true) ||
                ch.embedUrl.contains("baynith-tv.base44.app", ignoreCase = true)
            if (hasBlockedBaynithUrl) {
                return ch.copy(
                    slug = ov?.base44ChannelId ?: ch.slug,
                    streamUrl = if (ch.streamUrl.contains("baynith-tv.base44.app", ignoreCase = true)) "" else ch.streamUrl,
                    backupStreamUrl = if (ch.backupStreamUrl.contains("baynith-tv.base44.app", ignoreCase = true)) "" else ch.backupStreamUrl,
                    embedUrl = if (ch.embedUrl.contains("baynith-tv.base44.app", ignoreCase = true)) "" else ch.embedUrl,
                    embeddedHtml = if (ch.embeddedHtml.contains("baynith-tv.base44.app", ignoreCase = true)) "" else ch.embeddedHtml,
                    streamFormat = ov?.streamFormat ?: ch.streamFormat,
                    encryptionType = ov?.drmType ?: ch.encryptionType
                )
            }
            return ch
        }
        if (ov == null) return ch
        val updatedLogo = ov.logoOverride?.takeIf { it.isNotBlank() } ?: ch.thumbnailUrl
        // Always point at Base44 runtime playback endpoint so source changes on the server
        // take effect immediately with zero app update and zero persisted stream URLs/keys.
        return ch.copy(
            slug = ov.base44ChannelId,
            streamUrl = ov.playbackEndpointUrl,
            backupStreamUrl = ov.playbackEndpointUrl,
            embedUrl = "",
            embeddedHtml = "",
            streamFormat = ov.streamFormat,
            encryptionType = ov.drmType,
            clearKeys = emptyMap(),
            thumbnailUrl = updatedLogo,
            isFromNeliTvServer = true
        )
    }

    /**
     * Refreshes the Live TV channel feed in-place without restarting the app:
     * merges built-in channels + Admin channels + primary channels.json (or Baynith backend when enabled)
     * without duplicating existing channels and without altering existing names or logos.
     */
    fun refreshLiveChannels(): List<LiveChannel> {
        val adminChannels = NeliAdminManager.customAddedChannels.value
        val baynithServerChannels = if (BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED) {
            BaynithLiveChannelsClient.serverChannels.value
        } else {
            ChannelsJsonStreamResolver.catalogChannels.value
        }

        // When GitHub channels.json sets "replaceAll": true, show ONLY the live GitHub catalog (+ Admin channels)
        // so deleting built-in channels in GitHub immediately removes them on every user's APK.
        if (!BaynithLiveChannelsClient.BAYNITH_SERVER_ENABLED &&
            ChannelsJsonStreamResolver.isRemoteReplaceAllMode &&
            baynithServerChannels.isNotEmpty()
        ) {
            val guaranteedSports = channels.filter { isSuperSportOrEplChannel(it) }
            val remoteOnly = deduplicateChannelsByIdentity(
                (adminChannels + baynithServerChannels + guaranteedSports)
                    .filter {
                        !NeliAdminManager.isChannelHidden(it.id) &&
                            (isSuperSportOrEplChannel(it) || !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it)) &&
                            isChannelAllowedInCurrentRegion(it)
                    }
                    .map { ch ->
                        val resolvedLogo = resolveGuaranteedChannelLogoUrl(ch)
                        if (resolvedLogo != ch.thumbnailUrl) ch.copy(thumbnailUrl = resolvedLogo) else ch
                    }
            )
            _liveChannelsFlow.value = remoteOnly
            lastRefreshedEpochMs = System.currentTimeMillis()
            return remoteOnly
        }

        val baseExisting = (adminChannels + channels).distinctBy { it.id }
            .filter { !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) }
            .map { applyBaynithExactOverridePreservingIdentity(it) }

        fun canonicalDedupeKey(ch: LiveChannel): String {
            val canonicalId = BaynithLiveChannelsClient.resolveBase44ChannelId(ch)?.trim()?.lowercase()
            if (!canonicalId.isNullOrBlank()) return "id:$canonicalId"
            return "name:" + BaynithLiveChannelsClient.normalizeMatchKey(ch.name).ifBlank { ch.id.lowercase() }
        }

        // Deduplicate against existing channels by canonical ID / normalized name while keeping existing names & logos
        val existingByKey = LinkedHashMap<String, LiveChannel>()
        baseExisting.forEach { ch ->
            val key = canonicalDedupeKey(ch)
            if (!existingByKey.containsKey(key)) {
                existingByKey[key] = ch
            }
        }

        // Overlay primary channels.json / Base44 playback metadata onto matching existing channels (without changing name/logo!)
        // and append only genuinely new channels not already represented in existingByKey.
        val serverExtras = mutableListOf<LiveChannel>()
        baynithServerChannels.forEach { srv ->
            val key = canonicalDedupeKey(srv)
            val existing = existingByKey[key]
            if (existing != null) {
                val hasExplicitOverride = BaynithLiveChannelsClient.findExactOverrideForChannel(existing.name, existing.slug) != null
                if (!hasExplicitOverride) {
                    val base44Id = BaynithLiveChannelsClient.resolveBase44ChannelId(srv)
                    if (!base44Id.isNullOrBlank()) {
                        existingByKey[key] = existing.copy(
                            slug = base44Id,
                            name = if (ChannelsJsonStreamResolver.hasAuthoritativeRemoteCatalog && srv.name.isNotBlank()) srv.name else existing.name,
                            streamUrl = srv.streamUrl.ifBlank { existing.streamUrl },
                            backupStreamUrl = srv.backupStreamUrl.ifBlank { existing.backupStreamUrl },
                            embedUrl = "",
                            embeddedHtml = "",
                            streamFormat = srv.streamFormat.ifBlank { existing.streamFormat },
                            encryptionType = srv.encryptionType.ifBlank { existing.encryptionType },
                            clearKeys = if (srv.clearKeys.isNotEmpty()) srv.clearKeys else existing.clearKeys,
                            thumbnailUrl = if (ChannelsJsonStreamResolver.hasAuthoritativeRemoteCatalog && srv.thumbnailUrl.isNotBlank()) {
                                srv.thumbnailUrl
                            } else {
                                existing.thumbnailUrl.ifBlank { srv.thumbnailUrl }
                            },
                            isFromNeliTvServer = true
                        )
                    } else if (srv.embedUrl.isNotBlank()) {
                        existingByKey[key] = existing.copy(
                            streamUrl = srv.embedUrl,
                            embedUrl = srv.embedUrl,
                            embeddedHtml = srv.embeddedHtml.ifBlank {
                                BaynithLiveChannelsClient.buildStandardEmbedHtml(srv.embedUrl, existing.name)
                            },
                            backupStreamUrl = srv.embedUrl,
                            streamFormat = "embedded",
                            encryptionType = "none",
                            clearKeys = emptyMap()
                        )
                    }
                }
            } else {
                val decorated = applyBaynithExactOverridePreservingIdentity(srv)
                existingByKey[key] = decorated
                serverExtras.add(decorated)
            }
        }

        val combined = existingByKey.values.toList()
            .filter {
                !NeliAdminManager.isChannelHidden(it.id) &&
                    !isExcludedChannel(it.name, it.id) &&
                    !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                    it.priorityTier >= 0 &&
                    isChannelAllowedInCurrentRegion(it)
            }

        val merged = mergeWithBackupChannels(
            getPrioritizedAllChannels(combined).map { ch ->
                if (ch.isEmbedded) ch
                else ch.copy(
                    streamUrl = normalizeDashStreamUrl(ch.streamUrl),
                    backupStreamUrl = if (ch.backupStreamUrl.isNotBlank()) normalizeDashStreamUrl(ch.backupStreamUrl) else ""
                )
            },
            cachedBackupApiChannels.filter {
                !NeliAdminManager.isChannelHidden(it.id) &&
                    !isExcludedChannel(it.name, it.id) &&
                    !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                    it.priorityTier >= 0 &&
                    isChannelAllowedInCurrentRegion(it)
            }
        ).filter {
            !NeliAdminManager.isChannelHidden(it.id) &&
                !isExcludedChannel(it.name, it.id) &&
                !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                it.priorityTier >= 0 &&
                isChannelAllowedInCurrentRegion(it)
        }.map { applyBaynithExactOverridePreservingIdentity(it) }

        val refreshed = deduplicateChannelsByIdentity(
            AzamResolverRepository.overlayManagedAzamChannels(merged)
                .filter {
                    !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                        isChannelAllowedInCurrentRegion(it)
                }
        )
        _liveChannelsFlow.value = refreshed
        lastRefreshedEpochMs = System.currentTimeMillis()
        return refreshed
    }

    /**
     * Computes a canonical deduplication key so equivalent variants like
     * "Azam Sports 1 HD" and "Azam Sport 1" collapse into a single channel card.
     */
    fun canonicalChannelDedupeKey(channel: LiveChannel): String {
        val normName = normalizeChannelMatchKey(channel.name)
        if (normName.isNotEmpty()) return "name:$normName"
        val base44Id = BaynithLiveChannelsClient.resolveBase44ChannelId(channel)?.trim()?.lowercase()
        if (!base44Id.isNullOrBlank()) return "id:$base44Id"
        return "id:${channel.id.trim().lowercase()}"
    }

    /**
     * Deduplicates channels by canonical identity while keeping the first/highest-priority entry
     * and preserving a guaranteed working logo URL.
     */
    fun deduplicateChannelsByIdentity(list: List<LiveChannel>): List<LiveChannel> {
        if (list.size <= 1) return list
        val byKey = LinkedHashMap<String, LiveChannel>(list.size)
        for (ch in list) {
            val key = canonicalChannelDedupeKey(ch)
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = ch
            } else {
                val existingLogo = resolveGuaranteedChannelLogoUrl(existing)
                val incomingLogo = resolveGuaranteedChannelLogoUrl(ch)
                if (existingLogo.isBlank() && incomingLogo.isNotBlank()) {
                    byKey[key] = existing.copy(thumbnailUrl = incomingLogo)
                }
            }
        }
        return byKey.values.toList()
    }

    /**
     * Returns ALL channels (built-in + custom Admin channels, including hidden ones) for the Mini Admin Panel
     * so Admin can hide or unhide any channel without ever deleting it.
     */
    fun getAllChannelsIncludingHiddenForAdmin(): List<LiveChannel> {
        val combined = (NeliAdminManager.customAddedChannels.value + channels + cachedBackupApiChannels)
            .distinctBy { it.id }
        return combined.map { ch ->
            val resolvedLogo = resolveGuaranteedChannelLogoUrl(ch)
            if (resolvedLogo != ch.thumbnailUrl) ch.copy(thumbnailUrl = resolvedLogo) else ch
        }.sortedByDescending { it.priorityTier }
    }

    fun refreshCdnTokenFromEndpointSync(apiUrl: String = AZAM_TOKEN_ENDPOINT_URL): Boolean {
        val fetched = TokenManager.fetchLiveTokenBlocking(forceRefresh = true, apiUrl = apiUrl)
        return fetched.isNotBlank()
    }

    val categories = listOf(
        "All",
        "Azam TV",
        "Sports",
        "Entertainment",
        "Movies",
        "Kids",
        "News",
        "Music",
        "Africa",
        "Tanzania",
        "Documentary",
        "Other"
    )

    val channels: List<LiveChannel> = listOf(
        // 1. AZAM ONE (Always FREE • Baynith Embed Live • Visible in TZ & KE)
        LiveChannel(
            id = "c405ae74-c4c5-4842-9f26-130ce380b307",
            slug = "AzamOne",
            name = "Azam One",
            description = "Burudani na Filamu za Afrika Mashariki • Tanzania Live",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120051",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120051",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/8gtr1n42/1000221072.jpg",
            categories = listOf("entertainment", "movies", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = false,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120051"
        ),
        // 2. AZAM TWO (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "008ffe6e-a30f-4ed1-9ddb-4033dde18576",
            slug = "AzamTwo",
            name = "Azam Two",
            description = "Tamthilia za Kiswahili na Burudani Live • Tanzania",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120052",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120052",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/Z6sdp2tg/1000221074.jpg",
            categories = listOf("entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120052"
        ),
        // 3. SINEMA ZETU (Always FREE • Baynith Embed Live • Visible in TZ & KE)
        LiveChannel(
            id = "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e",
            slug = "SinemaZetu",
            name = "Sinema Zetu",
            description = "Filamu za Kiswahili & Bongo Movies 24/7 • Tanzania",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd0",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd0",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/twBGTs4s/1000221073.jpg",
            categories = listOf("entertainment", "movies", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = false,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd0"
        ),
        // SUPER SPORT HD (Visible Worldwide • Paid in Tanzania like Azam VIP)
        LiveChannel(
            id = "baynith_sport_1",
            name = "Super Sport HD",
            description = "Super Sport HD Live • Premier Football & Global Sports",
            streamUrl = "https://baynith-tv.base44.app/embed/sport-1",
            backupStreamUrl = "https://baynith-tv.base44.app/embed/sport-1",
            streamFormat = "embedded",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQRXdkBQjulSPjDIGj-uoSq4M-KtghT3B5s8wHWxPA8uw&s=10",
            categories = listOf("sports", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "International",
            countryCode = "ALL",
            featured = true,
            isLockedDefault = true,
            isUniversalAllNations = true,
            embedUrl = "https://baynith-tv.base44.app/embed/sport-1",
            embeddedHtml = """<iframe src="https://baynith-tv.base44.app/embed/sport-1" width="100%" height="100%" style="aspect-ratio:16/9;border:0;" allow="autoplay; fullscreen; picture-in-picture" allowfullscreen></iframe>"""
        ),
        // EPL LEAGUE TV (Visible Worldwide • Paid in Tanzania like Azam VIP)
        LiveChannel(
            id = "baynith_sport_2",
            name = "EPL League Tv",
            description = "EPL League Tv Live • English Premier League 24/7",
            streamUrl = "https://baynith-tv.base44.app/embed/sport-2",
            backupStreamUrl = "https://baynith-tv.base44.app/embed/sport-2",
            streamFormat = "embedded",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRCz0sRYKbBB2ulNZ5yIvWFMPp7IRlkD8KcJAmTZDlAwA&s=10",
            categories = listOf("sports", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "International",
            countryCode = "ALL",
            featured = true,
            isLockedDefault = true,
            isUniversalAllNations = true,
            embedUrl = "https://baynith-tv.base44.app/embed/sport-2",
            embeddedHtml = """<iframe src="https://baynith-tv.base44.app/embed/sport-2" width="100%" height="100%" style="aspect-ratio:16/9;border:0;" allow="autoplay; fullscreen; picture-in-picture" allowfullscreen></iframe>"""
        ),
        // 4. TOM AND JERRY (Free Channel • Juu Juu 24/7 Non-stop Kids Cartoons)
        LiveChannel(
            id = "tom_and_jerry_channel",
            name = "Tom and Jerry",
            description = "Tom and Jerry 24/7 Non-stop Classic Cartoons • Free Channel",
            streamUrl = "https://183.giatvcdn.com/giatvplayout7/giatv-208314/playlist.m3u8",
            backupStreamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.pinimg.com/1200x/d2/d0/c6/d2d0c69e6ec56ef717b9bbc23fc8e2fc.jpg",
            categories = listOf("kids", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // NICKELODEON (Kids • Baynith Embed Live with exact requested logo)
        LiveChannel(
            id = "nickelodeon_baynith_live",
            slug = "Nickelodeon",
            name = "Nickelodeon",
            description = "Nickelodeon Kids Cartoons & Family Fun Live 24/7",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd4",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd4",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.scdn.co/image/ab6761610000e5eb48c209065ea0afd328c8d43e",
            categories = listOf("kids", "entertainment"),
            language = "en",
            encryptionType = "none",
            country = "International",
            featured = true,
            isLockedDefault = false,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f215e19088d6c3f28acd4"
        ),
        // 5. AZAM SPORTS 1 HD (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "R17JUvbCEzu2eTbjnE74",
            slug = "AzamSport1",
            name = "Azam Sports 1 HD",
            description = "Mpira Live • Ligi Kuu Tanzania Bara",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120053",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120053",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png",
            categories = listOf("sports", "sport", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120053",
            embeddedHtml = """<iframe src="https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120053" width="100%" height="100%" style="aspect-ratio:16/9;border:0;" allow="autoplay; fullscreen; picture-in-picture" allowfullscreen></iframe>"""
        ),
        // 6. AZAM SPORTS 2 HD (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "f74ba826-f031-4e64-9ec1-f7ffa4e6ec0f",
            slug = "AzamSport2",
            name = "Azam Sports 2 HD",
            description = "Mpira Live • Ligi Kuu & Mashindano",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120054",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120054",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/Y7Cj3Wtj/azam-sport-2-01.png",
            categories = listOf("sports", "sport", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120054"
        ),
        // 7. AZAM SPORTS 3 HD (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "1c976127-e8a4-4bd6-8e73-5da0edce369b",
            slug = "AzamSport3",
            name = "Azam Sports 3 HD",
            description = "Mpira Live & Michezo Mbalimbali",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120055",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120055",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/2YfLQ545/1000221070.png",
            categories = listOf("sports", "sport", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120055"
        ),
        // 8. AZAM SPORTS 4 HD (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "244bcd50-b3bf-4d5e-8419-08cc7bad1a7c",
            slug = "AzamSport4",
            name = "Azam Sports 4 HD",
            description = "Mpira Live • Ligi & Michezo HD",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120056",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120056",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/SwtFQNsh/1000221063.jpg",
            categories = listOf("sports", "sport", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120056"
        ),
        // 8B. AZAM SPORTS 5 HD (Baynith Embed Live • Paid in TZ, Free in KE)
        LiveChannel(
            id = "azam_sport_5_baynith",
            slug = "AzamSport5",
            name = "Azam Sport 5",
            description = "Mpira Live • Michezo HD • Azam TV",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120057",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120057",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/SwtFQNsh/1000221063.jpg",
            categories = listOf("sports", "sport", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f1f250e11253066120057"
        ),
        // 9. beIN Sports (Official Live Stream - Verified HTTP 200)
        LiveChannel(
            id = "bein_sports_official_live",
            name = "beIN Sports",
            description = "beIN Sports Live Football & Champions League HD",
            streamUrl = "https://bein-xtra-bein.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTe_WqQisMRWGDios7Dg-Y9-cktdA91Ebx_dDJusVORPA&s=10",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        // 10. ESPN 7 (Verified Live HTTPS CloudFront + ESPN HD Backup)
        LiveChannel(
            id = "espn_7_official_live",
            name = "ESPN 7",
            description = "ESPN 7 Live Sports & Football HD",
            streamUrl = "https://d3b6q2ou5kp8ke.cloudfront.net/ESPNTheOcho.m3u8",
            backupStreamUrl = "http://85.237.89.160:9590/usa-s/ESPN-HD/index.m3u8",
            audioStreamUrl = "",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTpavpazIXesA-dugZUG8XMc6MXDNf7qzM1rMD3m0IO1bl1s0HX_IC2mOE&s=10",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 11. Fox Sports News (Verified HTTP 200)
        LiveChannel(
            id = "fox_sports_news_official_live",
            name = "Fox Sports News",
            description = "Fox Sports News 24/7 Live Highlights, Breaking Scores & Analysis HD",
            streamUrl = "https://skynewsau-live-premium.akamaized.net/hls/live/2105307/foxsportsnews/live_1080p.m3u8",
            backupStreamUrl = "https://dai.google.com/linear/hls/event/Sid4xiTQTkCT1SLu6rjUSQ/master.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.imgur.com/FhMQrJk.png",
            categories = listOf("sports", "news"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 12. NBC Sports NOW (Verified Live Master Manifest + CBS Sports Golazo Backup)
        LiveChannel(
            id = "nbc_sports_now_official_live",
            name = "NBC Sports NOW",
            description = "NBC Sports NOW 24/7 Live Premier League & Olympic Sports HD",
            streamUrl = "https://d4whmvwm0rdvi.cloudfront.net/10007/99993008/hls/master.m3u8?ads.xumo_channelId=99993008",
            backupStreamUrl = "https://jmp2.uk/plu-5e9f2c05172a0f0007db4786.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.imgur.com/EzNf2Yx.png",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "USA",
            featured = true,
            isLockedDefault = false
        ),
        // 13. Real Madrid TV (Verified HTTP 200)
        LiveChannel(
            id = "real_madrid_tv_official_live",
            name = "Real Madrid TV",
            description = "Real Madrid TV Live Matches, Documentaries & Santiago Bernabeu HD",
            streamUrl = "https://rmtv.akamaized.net/hls/live/2043154/rmtv-en-web/bitrate_3.m3u8",
            backupStreamUrl = "https://rmtv.akamaized.net/hls/live/2043154/rmtv-en-web/master.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSqZKGMKFxGg4ztxI_Saar2JHCDDdg9gX31gx1tZ5CKgDpTm-RMQuKfSodr&s=10",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "Spain",
            featured = true,
            isLockedDefault = false
        ),
        // 14. MUTV (Manchester United TV - Verified Brightcove Live Master + Golazo Backup)
        LiveChannel(
            id = "mutv_official_live",
            name = "MUTV",
            description = "MUTV Official Manchester United Live Action, Interviews & Previews",
            streamUrl = "https://fastly.live.brightcove.com/6374054671112/eu-west-1/6058004203001/eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJob3N0IjoiYXplMnp5LmVncmVzcy55ODN1ZWIiLCJhY2NvdW50X2lkIjoiNjA1ODAwNDIwMzAwMSIsImVobiI6ImZhc3RseS5saXZlLmJyaWdodGNvdmUuY29tIiwiaXNzIjoiYmxpdmUtcGxheWJhY2stc291cmNlLWFwaSIsInN1YiI6InBhdGhtYXB0b2tlbiIsImF1ZCI6WyI2MDU4MDA0MjAzMDAxIl0sImp0aSI6IjYzNzQwNTQ2NzExMTIifQ.3FmuTna3DAmY7xlhK5fk6LMrosrtrR5VsU2QOgYO5y4/playlist-hls.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-5e9f2c05172a0f0007db4786.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://d2n0069hmnqmmx.cloudfront.net/epgdata/1.0/newchanlogos/512/512/skychb1834.png",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "UK",
            featured = true,
            isLockedDefault = false
        ),
        // 15. FIFA+ Women (Verified Wurl Master Manifest + Global FIFA+ Backup)
        LiveChannel(
            id = "fifa_plus_women_official_live",
            name = "FIFA+ Women",
            description = "FIFA+ Women Football World Cup & Global Matches Live HD",
            streamUrl = "https://cffda8ff.wurl.com/master/f36d25e7e52f1ba8d7e56eb859c636563214f541/U2Ftc3VuZy1nYl9GSUZBUGx1c3dvbWVuX0hMUw/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/LhpwRm8V/GB3800009-F0-20251028-T010335-SQUARE.png",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 16. BEK Sports (Verified HTTP 200 Master)
        LiveChannel(
            id = "bek_sports_official_live",
            name = "BEK Sports",
            description = "BEK Sports Prime Live High School & Regional Sports HD",
            streamUrl = "https://cdn3.wowza.com/5/ZWQ1K2NYTmpFbGsr/BEK-WOWZA-1/smil:BEKPRIMEW.smil/playlist.m3u8",
            backupStreamUrl = "https://cdn3.wowza.com/5/ZWQ1K2NYTmpFbGsr/BEK-WOWZA-1/smil:BEKPRIMEW.smil/chunklist_b3596000_slENG.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://cdn.tvpassport.com/image/station/100x100/beksports.png",
            categories = listOf("sports"),
            language = "en",
            country = "USA",
            featured = true,
            isLockedDefault = false
        ),
        // 17. Inter TV (Verified HTTP 200)
        LiveChannel(
            id = "inter_tv_official_live",
            name = "Inter TV",
            description = "Inter TV Official Inter Milan Live Football, Training & Matchday",
            streamUrl = "https://d3k8wzt41aflvx.cloudfront.net/INTERTV/Live_aac128.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-5e9f2c05172a0f0007db4786.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.imgur.com/FUTqh2L.png",
            categories = listOf("sports", "entertainment"),
            language = "it",
            country = "Italy",
            featured = true,
            isLockedDefault = false
        ),
        // 18. Red Bull TV (Verified Akamai Master + Wurl Backup)
        LiveChannel(
            id = "red_bull_tv_official_live",
            name = "Red Bull TV",
            description = "Red Bull TV Live Extreme Sports, Formula 1, Moto & Adventures",
            streamUrl = "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8",
            backupStreamUrl = "https://3ea22335.wurl.com/master/f36d25e7e52f1ba8d7e56eb859c636563214f541/UmFrdXRlblRWLWdiX1JlZEJ1bGxUVl9ITFM/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.postimg.cc/8c78JM28/image.png",
            categories = listOf("sports", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 19. LEGO Channel (Kids - Verified HTTP 200)
        LiveChannel(
            id = "lego_channel_official_live",
            name = "LEGO Channel",
            description = "LEGO Channel 24/7 Fun LEGO Adventures, Ninjago & City Animation",
            streamUrl = "https://dh18i7whff86v.cloudfront.net/1.m3u8",
            backupStreamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.imgur.com/xePwW13.png",
            categories = listOf("kids", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 20. Moonbug Kids (Verified HTTP 200)
        LiveChannel(
            id = "moonbug_kids_official_live",
            name = "Moonbug Kids",
            description = "Moonbug Kids CoComelon, Blippi, Little Baby Bum & Moriah HD",
            streamUrl = "https://newidco-babysharktv-1-us.roku.wurl.tv/playlist.m3u8",
            backupStreamUrl = "https://mumbai-edge.smartplaytv.in/Moonbug/tracks-v1a1/mono.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSYUJh9fLEdYSmF93ijEnWQCBG8EBZCH3l22pG_RpHydg&s=10",
            categories = listOf("kids", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 21. Nick Jr. (Verified HTTP 200)
        LiveChannel(
            id = "nick_jr_official_live",
            name = "Nick Jr.",
            description = "Nick Jr. Paw Patrol, Peppa Pig, Blaze & Dora The Explorer Live HD",
            streamUrl = "https://jmp2.uk/plu-5ca6748a37b88b269472dad9.m3u8",
            backupStreamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Nick_Jr._logo_2023_%28outline%29.svg/960px-Nick_Jr._logo_2023_%28outline%29.svg.png",
            categories = listOf("kids", "entertainment"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        // 22. Mr Bean Live Action (Verified Live Amagi Banijay Master + Backup)
        LiveChannel(
            id = "mr_bean_live_action_official_live",
            name = "Mr Bean Live Action",
            description = "Mr Bean 24/7 Comedy & Classic Hilarious Episodes",
            streamUrl = "https://amg00627-amg00627c30-rakuten-es-3990.playouts.now.amagi.tv/playlist/amg00627-banijayfast-mrbeanescc-rakutenes/playlist.m3u8",
            backupStreamUrl = "https://amg00627-amg00627c31-rakuten-fr-3991.playouts.now.amagi.tv/playlist/amg00627-banijayfast-mrbeanfrcc-rakutenfr/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRWM8SdLFRvr2dkOeHaGo6UYkc20lkllZzmcoKYa8gB1A&s",
            categories = listOf("kids", "comedy", "entertainment"),
            language = "en",
            country = "UK",
            featured = true,
            isLockedDefault = false
        ),
        // 10. BEIN SPORT (Verified Live beIN SPORTS XTRA + AynaOTT Backup)
        LiveChannel(
            id = "bein_sport_live",
            name = "Bein Sport",
            description = "BeIN Sports Football & Champions League Live HD",
            streamUrl = "https://bein-xtra-bein.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSYv3V0QAsKFCFzyPGWigFAllYgF8HTfiqJLb6DQsEcqw&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        // 11. B SPORT (Verified Live CBS Sports HQ Football HD)
        LiveChannel(
            id = "b_sport_live",
            name = "B Sport",
            description = "B Sport Live Football & Highlights HD",
            streamUrl = "https://jmp2.uk/plu-5e9f2c05172a0f0007db4786.m3u8",
            backupStreamUrl = "https://dai.google.com/linear/hls/event/Sid4xiTQTkCT1SLu6rjUSQ/master.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQYPtr8ODbygdQebUarVmkvFAbZw4YqcZ12WHQNY1RlKg&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        // 12. B ESPORTS (Verified Live eSports Max TV / Esport3 HD)
        LiveChannel(
            id = "b_esports_live",
            name = "B Esports",
            description = "B Esports Live Gaming Tournaments & Streams",
            streamUrl = "https://cdnlive.klicgo.net/esportsmax/live/playlist_dvr.m3u8",
            backupStreamUrl = "https://sportsgrid-klowdtv.amagi.tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSpzWZDACgrDrUuLD4dmaSqjj8m_FUOcQQFpv-IeCSgzg&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        // 13. SKY SPORTS (Verified Live CBS Sports HQ + FIFA+ Football HD)
        LiveChannel(
            id = "sky_sports_live",
            name = "Sky sports",
            description = "Sky Sports Premier League & International Football HD",
            streamUrl = "https://dai.google.com/linear/hls/event/Sid4xiTQTkCT1SLu6rjUSQ/master.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSHi2obhEkN9sPdFFwT3y3V08OSPlFKIt1ToooIBCO93A&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "UK",
            featured = true,
            isLockedDefault = true
        ),
        // 14. ZIGGO SPORT 4 (Verified Live DAZN 5 / Africa 24 Sport HD)
        LiveChannel(
            id = "ziggo_sport_4_live",
            name = "ziggo sport 4",
            description = "Ziggo Sport 4 Football, Racing & UEFA Matches HD",
            streamUrl = "https://jmp2.uk/plu-64d626ac9b414d000820e2fc.m3u8",
            backupStreamUrl = "https://africa24.vedge.infomaniak.com/livecast/ik:africa24sport/manifest.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQ9RQedtjkxno4UB_zWIQfPUhf3YYNIhISN2w33lOnPPA&s",
            categories = listOf("sport", "europe"),
            language = "nl",
            country = "Europe",
            featured = true,
            isLockedDefault = true
        ),
        // 15. SK 5 HD (Verified Live FIFA+ Global HD)
        LiveChannel(
            id = "sk_5_hd_live",
            name = "sk 5 hd",
            description = "Sport Klub 5 Football Live HD",
            streamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            backupStreamUrl = "",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTOyWcGSigA2P8pHYAQLfAvlU_aIWWcEidrnwm46ro3Tw&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "Europe",
            featured = true,
            isLockedDefault = true
        ),
        // 16. SK 3 HD (Verified Live 5Sport / DAZN 5 HD)
        LiveChannel(
            id = "sk_3_hd_live",
            name = "sk 3 hd",
            description = "Sport Klub 3 Premier Sports Live HD",
            streamUrl = "https://r.il.cdn-redge.media/livehls/oil/freetv/live/sport_5/live.livx/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-64d626ac9b414d000820e2fc.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQFGk-MjWfRyP-pvylD3ACtcFG3UJCXm4K8ubf0wVzviA&s=10",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "Europe",
            featured = true,
            isLockedDefault = true
        ),
        // 17. SK 6 HD (Verified Live FIFA+ US HD)
        LiveChannel(
            id = "sk_6_hd_live",
            name = "sk 6 hd",
            description = "Sport Klub 6 Live Football HD",
            streamUrl = "https://d2w9q46ikgrcwx.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-of5cbk3sav3w5/v1/sysdata_s_p_a_fifa_7/samsungheadend_us/latest/main/hls/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "android.resource://com.nelitv.app/drawable/channel_poster_sk6_hd",
            categories = listOf("sport", "europe"),
            language = "en",
            country = "Europe",
            featured = true,
            isLockedDefault = true
        ),
        // 13. UTV (Baynith Embed Live • Preserving Name & Logo)
        LiveChannel(
            id = "d7b415f7-d024-4c7f-a570-653367e8dc5c",
            slug = "UTV",
            name = "UTV",
            description = "Habari, Michezo na Burudani • Tanzania",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5f0",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5f0",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/N2nCDLwD/1000221071.png",
            categories = listOf("news", "entertainment", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = false,
            isAzam = false,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5f0"
        ),
        // 14. ZBC2 (DASH + ClearKey)
        LiveChannel(
            id = "b502217f-a9d0-4aef-99e6-8a784adedc65",
            slug = "ZBC2",
            name = "ZBC2",
            description = "Zanzibar Broadcasting Corporation 2",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/TI-PfkcGAfPhaeYRSJ1o7w==,1796508071/live/eds/ZBC2/DASH/ZBC2.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL1pCQzIvREFTSC9aQkMyLm1wZCIsImRldmljZV9pZCI6ImY3MTlkYjMzLTVjZDAtNDUxNy04OTAyLTNlMGIwNGY3OTllOCIsIm1heF9zZXNzaW9ucyI6MSwic2lwIjoiNzQuMjIwLjQ4LjE4NiIsImV4cCI6MTc5NjQ5NzU3MSwiY2xpZW50X2lkIjoiNDg0MDgzMiJ9.X1upHuz1atBCU9_zb-8U_1G7oUHuu6sZPQtestJ-3OK411K29mOk1HDjLPPvwjLGIoDT19duLCtuEUgG5Onu8g",
            backupStreamUrl = "$DEFAULT_AZAM_CDN_HOST/live/eds/ZBC2/DASH/ZBC2.mpd",
            streamFormat = "dash",
            thumbnailUrl = "https://i.imgur.com/5HqOXH0.jpeg",
            categories = listOf("tanzania", "entertainment"),
            language = "sw",
            encryptionType = "clearkey",
            clearKeys = mapOf("f38b03549d023f3a883997328537bf4d" to "90f9d2d9cc26009c437905692ad70730"),
            country = "Tanzania",
            featured = true,
            isAzam = true
        ),
        // 15. ZBC (DASH + ClearKey)
        LiveChannel(
            id = "101e9c3f-de90-47fb-a69c-342be8a0bb80",
            slug = "ZBC",
            name = "ZBC",
            description = "Zanzibar Broadcasting Corporation",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/ji82hjB4UGkBnInerf58WA==,1796508002/live/eds/ZBCZimbabwe/DASH/ZBCZimbabwe.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL1pCQ1ppbWJhYndlL0RBU0gvWkJDWmltYmFid2UubXBkIiwiZGV2aWNlX2lkIjoiZjcxOWRiMzMtNWNkMC00NTE3LTg5MDItM2UwYjA0Zjc5OWU4IiwibWF4X3Nlc3Npb25zIjoxLCJzaXAiOiI3NC4yMjAuNDguMTg2IiwiZXhwIjoxNzk2NDk3NTAyLCJjbGllbnRfaWQiOiI0ODQwODMyIn0.bC10fTJCNYSRdq7dqMxpLD679kJFRwQF6Z-m-A2vJuGCXneog9V2JgN16Xltmg2A0WSTocnEaJXYxxyqNDJR0Q",
            backupStreamUrl = "$DEFAULT_AZAM_CDN_HOST/live/eds/ZBC/DASH/ZBC.mpd",
            streamFormat = "dash",
            thumbnailUrl = "https://i.ibb.co/xtynWQsN/1000221078.png",
            categories = listOf("tanzania", "other"),
            language = "en",
            encryptionType = "clearkey",
            clearKeys = mapOf(
                "902151820a5d3092900813d64b469805" to "79884fad0dbfcdc43d3e33c82a1f1cfa",
                "e91fec140bc5316f919b4dc9c16287d7" to "79884fad0dbfcdc43d3e33c82a1f1cfa"
            ),
            country = "Tanzania",
            featured = true,
            isAzam = true
        ),
        // TBC 1 (Tanzania Live TV — built-in in-app server + live Firebase RTDB override ready)
        LiveChannel(
            id = "tbc_1_live",
            slug = "tbc-1",
            name = "TBC 1",
            description = "Tanzania Broadcasting Corporation 1 • Live",
            streamUrl = "https://mahaasintv.livebox.co.in/mahaasintvhls/mahaasintv.m3u8",
            backupStreamUrl = "http://68.183.41.209:8080/live/5d9a537c64b9c/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSso9jJvEyNK7Co1mEWcXrrAgdA09c7aPjbgrIQY5VyEQ&s",
            categories = listOf("tanzania", "news", "entertainment"),
            language = "sw",
            country = "Tanzania",
            featured = true,
            isLockedDefault = false,
            isFromNeliTvServer = true
        ),
        // TBC 2 (Vijana na Michezo — built-in in-app server + live Firebase RTDB override ready)
        LiveChannel(
            id = "tbc_2_live",
            slug = "tbc-2",
            name = "TBC 2",
            description = "TBC 2 Live Vijana na Michezo",
            streamUrl = "https://goliveafrica.media:9998/live/625965017ed69/index.m3u8",
            backupStreamUrl = "https://livecdn.premiumfree.tv/afxpstr/K24Backup/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRyV0Gv7ug0KHjYX-ClvuH2_1o6_VUDm0tCpBVY_GsMS6ibELZHIKoherU&s=10",
            categories = listOf("tanzania", "news", "sports"),
            language = "sw",
            country = "Tanzania",
            featured = true,
            isLockedDefault = false,
            isFromNeliTvServer = true
        ),
        // TANZANIA SAFARI CHANNEL (built-in in-app server + live Firebase RTDB override ready)
        LiveChannel(
            id = "tanzania_safari_channel_live",
            slug = "tanzania-safari-channel",
            name = "Tanzania Safari Channel",
            description = "Tanzania Safari Channel • Utalii na Maliasili za Tanzania",
            streamUrl = "https://fta.ektv.in/live/410/master.m3u8",
            backupStreamUrl = "https://dfhsahpa45kk2.cloudfront.net/scheduler/scheduleMaster/476/variant/22100055.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQHsiVkshN5UFUd1Jz7ea1aJ_0JiFQOohUCXH_nDiyuMW5xJ8-GY5JlHsg&s=10",
            categories = listOf("tanzania", "documentary"),
            language = "sw",
            country = "Tanzania",
            featured = true,
            isLockedDefault = false,
            isFromNeliTvServer = true
        ),
        // Tiny PoP (Top Kids Channel)
        LiveChannel(
            id = "tinypop_kids_channel",
            name = "Tiny PoP",
            description = "Tiny PoP 24/7 Fun, Music & Kids Learning • Free Channel",
            streamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            backupStreamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "android.resource://com.nelitv.app/drawable/tinypop_kids_logo",
            categories = listOf("kids", "azam tv"),
            language = "en",
            encryptionType = "none",
            featured = true,
            isLockedDefault = false
        ),
        // 16. KIX Movies (Baynith Embed Live • Preserving Name & Logo)
        LiveChannel(
            id = "4f36f2d1-ff7f-467b-b4f2-6f303263f28b",
            slug = "KIXMovies",
            name = "KIX Movies",
            description = "Action Movies • Live HD",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ef",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ef",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/Y4YTfZ3q/1745861711450-KIXMovies-poster-Image.webp",
            categories = listOf("movies"),
            language = "en",
            encryptionType = "none",
            featured = true,
            isLockedDefault = true,
            isAzam = false,
            isFromNeliTvServer = true,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ef"
        ),
        // 17. Crown Tv (Baynith Embed Live • Preserving Name & Logo)
        LiveChannel(
            id = "bba104f4-f5ac-41c9-aa36-7af71aaa1993",
            slug = "CrownTv",
            name = "Crown Tv",
            description = "Muziki na Burudani Live • Tanzania",
            streamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ee",
            backupStreamUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ee",
            streamFormat = "embedded",
            thumbnailUrl = "https://i.ibb.co/GfWDtdQT/1000221075.png",
            categories = listOf("music", "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            countryCode = "TZ",
            featured = true,
            isLockedDefault = false,
            isAzam = false,
            embedUrl = "https://baynith-tv.base44.app/embed-live/6b2f2f3e3875a5e0e2acc5ee"
        ),
        // 18. Wasafi (DASH + ClearKey)
        LiveChannel(
            id = "80e54146-1d9b-4c91-8f71-de0ea4866833",
            slug = "WasafiTV",
            name = "Wasafi",
            description = "Muziki na Burudani Live • Tanzania",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/eTrcWNSsJxRfVOU3Si47OQ==,1796508149/live/eds/WasafiTV/DASH/WasafiTV.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL1dhc2FmaVRWL0RBU0gvV2FzYWZpVFYubXBkIiwiZGV2aWNlX2lkIjoiZjcxOWRiMzMtNWNkMC00NTE3LTg5MDItM2UwYjA0Zjc5OWU4IiwibWF4X3Nlc3Npb25zIjoxLCJzaXAiOiI3NC4yMjAuNDguMTg2IiwiZXhwIjoxNzk2NDk3NjQ5LCJjbGllbnRfaWQiOiI0ODQwODMyIn0.fUmH4TBhfKKVQy0GFIFizmWFtvFmArAw4jAJPvOwF_eMxIzfUaOYUvsih3knxThJjXk7sDbXFzE-xuOnySVIyA",
            backupStreamUrl = "$DEFAULT_AZAM_CDN_HOST/live/eds/WasafiTV/DASH/WasafiTV.mpd",
            streamFormat = "dash",
            thumbnailUrl = "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png",
            categories = listOf("music", "entertainment", "tanzania"),
            language = "en",
            encryptionType = "clearkey",
            clearKeys = mapOf("8714fe102679348e9c76cfd315dacaa0" to "a8b86ceda831061c13c7c4c67bd77f8e"),
            country = "Tanzania",
            featured = true,
            isAzam = true
        ),
        // 19. Baby Tv (MPD + ClearKey + Verified Kids HLS Backup)
        LiveChannel(
            id = "68354b4a-d06c-4c8b-b6be-85cc3e95a43b",
            name = "Baby Tv",
            description = "Baby TV 24/7 Kids Cartoons & Early Learning",
            streamUrl = "https://cache07.zapitv.com/live/eds_c2/BABYTV/dash_live_ez/BABYTV.mpd",
            backupStreamUrl = "https://newidco-babysharktv-1-us.roku.wurl.tv/playlist.m3u8",
            streamFormat = "dash",
            thumbnailUrl = "https://i.ibb.co/B0D1MgZ/Baby-TV-logo.png",
            categories = listOf("kids"),
            language = "en",
            encryptionType = "clearkey",
            clearKeys = mapOf("7556319f3ce54d51b955fa0887ee7388" to "d36a3893e796b5934d17fd866f133a82")
        ),
        // 20. TNT SPORTS 1 HD (Verified Live Sports HLS)
        LiveChannel(
            id = "ee2ba70e-c28b-40ce-8ba1-0c20f133d04c",
            name = "TNT SPORTS 1  HD",
            description = "TNT Sports 1 Live Football, Highlights & Action HD",
            streamUrl = "https://sportsgrid-klowdtv.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://cdn3.wowza.com/5/ZWQ1K2NYTmpFbGsr/BEK-WOWZA-1/smil:BEKPRIMEW.smil/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/R4NBCtMm/4ae6eef1-b7ab-4fcd-bc20-18ac49124d95.jpg",
            categories = listOf("sport"),
            language = "en",
            encryptionType = "none",
            clearKeys = emptyMap(),
            isLockedDefault = true
        ),
        // 21. TNT SPORTS 2 HD (Verified Live Sports HLS)
        LiveChannel(
            id = "ba2b232c-a79d-4130-b5d8-4883fbce7a1d",
            name = "TNT SPORTS 2 HD",
            description = "TNT Sports 2 Live Matches & International Sports HD",
            streamUrl = "https://d2w9q46ikgrcwx.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-of5cbk3sav3w5/v1/sysdata_s_p_a_fifa_7/samsungheadend_us/latest/main/hls/playlist.m3u8",
            backupStreamUrl = "",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/R4NBCtMm/4ae6eef1-b7ab-4fcd-bc20-18ac49124d95.jpg",
            categories = listOf("sport"),
            language = "en",
            encryptionType = "none",
            clearKeys = emptyMap(),
            isLockedDefault = true
        ),
        // 22. Cartoon network (M3U8 HLS)
        LiveChannel(
            id = "80212719-1b5c-45b3-9e52-b59e533705f1",
            name = "Cartoon network",
            description = "",
            streamUrl = "https://cdn4.skygo.mn/live/disk1/Cartoon_Network/HLSv3-FTA/Cartoon_Network.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/8gV4tq4g/1000221079.png",
            categories = listOf("kids"),
            language = "en",
            encryptionType = "none"
        ),
        // 23. 1 KZN TV (M3U8 HLS - Verified Live South Africa)
        LiveChannel(
            id = "8Q6H024OmdN8zIZTG4Zz",
            name = "1 KZN TV",
            description = "ENJOY STREAM",
            streamUrl = "https://viewmedia7219.bozztv.com/wmedia/viewmedia100/web_022/Stream/playlist.m3u8",
            backupStreamUrl = "https://cdnstack.internetmultimediaonline.org/ln24/ln24.stream/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://starsat.co.za/wp-content/uploads/2023/08/1KZN-TV.png",
            categories = listOf("africa"),
            language = "en",
            encryptionType = "none"
        ),
        // 24. YAHOO FINANCE (M3U8 HLS)
        LiveChannel(
            id = "Vshw4JeUaRpzDcNdlzcn",
            name = "YAHOO FINANCE",
            description = "WATCH NOW",
            streamUrl = "https://d1ewctnvcwvvvu.cloudfront.net/playlist.m3u8",
            backupStreamUrl = "https://bloomberg.com/media-manifest/streams/qt.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://images-cdn3.welcomesoftware.com/assets/yahoo+finance.jpg/Zz0yNWFjNTk0NjlkMmQxMWVmYjhlNjFlYTY2MTI5N2IyNg==?width=768&height=430",
            categories = listOf("other"),
            language = "en",
            encryptionType = "none"
        ),
        // 25. BBC NEWS (M3U8 HLS)
        LiveChannel(
            id = "9mFG4jZCtlXCEKfv5TF6",
            name = "BBC NEWS",
            description = "NEWS",
            streamUrl = "https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_news_channel_hd/t=3840/v=pv14/b=5070016/main.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://yt3.googleusercontent.com/v4JamQ9B-PUiJHjmZQs9UwTaoLQW8vijJMMpV5QvA2wHQ6iwWM8Q1s6O4jgTl0dtDigVWAi7SA=s900-c-k-c0x00ffffff-no-rj",
            categories = listOf("news"),
            language = "en",
            encryptionType = "none"
        ),
        // 26. AMC Absolute Reality (M3U8 HLS)
        LiveChannel(
            id = "bhlB91ftosCPbTd2OMmP",
            name = "AMC Absolute Reality",
            description = "",
            streamUrl = "https://amc-absolutereality-1-us.plex.wurl.tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/fYM014TZ/download-2.png",
            categories = listOf("other"),
            language = "en",
            encryptionType = "none"
        ),
        // 27. CAPE TOWN TV (M3U8 HLS - Verified Live South Africa 1080p)
        LiveChannel(
            id = "IoDxhM3b7jd3c7lU5vkI",
            name = "CAPE TOWN TV",
            description = "CAPETOWN TV",
            streamUrl = "https://cdnstack.internetmultimediaonline.org/ln24/ln24.stream/playlist.m3u8",
            backupStreamUrl = "https://viewmedia7219.bozztv.com/wmedia/viewmedia100/web_002/Stream/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://capetowntv.org/wp-content/uploads/2023/01/cropped-Web-icon.png",
            categories = listOf("africa"),
            language = "en",
            encryptionType = "none"
        ),
        // 28. Anime X Hidive (M3U8 HLS - Verified Live Official Pluto/Cineverse Feed)
        LiveChannel(
            id = "O56rdn4uSDFd8rMFQpgT",
            name = "Anime X Hidive",
            description = "24/7 Anime & HIDIVE Favorites",
            streamUrl = "https://jmp2.uk/plu-6793eaa4bc03978b9bc63db1.m3u8",
            backupStreamUrl = "https://linear-899.frequency.stream/dist/cineverse/899/hls/master/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "android.resource://com.nelitv.app/drawable/channel_poster_anime_hidive",
            categories = listOf("kids"),
            language = "en",
            encryptionType = "none"
        ),
        // 29. CNN (M3U8 HLS)
        LiveChannel(
            id = "DBSsfqWBXJRSnbCtaImk",
            name = "CNN",
            description = "NEWS",
            streamUrl = "https://turnerlive.warnermediacdn.com/hls/live/586495/cnngo/cnn_slate/VIDEO_0_3564000.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://cdn-1.webcatalog.io/catalog/cnn-international/cnn-international-icon-unplated.png?v=1716987984587",
            categories = listOf("news"),
            language = "en",
            encryptionType = "none"
        ),
        // 30. GOSPER CARTOONS (M3U8 HLS)
        LiveChannel(
            id = "0ZPw7ulYy8ILOyos8ywF",
            name = "GOSPER CARTOONS",
            description = "KIDS",
            streamUrl = "https://stmv1.srvif.com/gospelcartoon/gospelcartoon/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "android.resource://com.nelitv.app/drawable/channel_poster_gospel_cartoons",
            categories = listOf("kids"),
            language = "en",
            encryptionType = "none"
        ),
        // 31. BEK TV Sports West (M3U8 HLS)
        LiveChannel(
            id = "JgV8VrShS7f1hXJvQiUn",
            name = "BEK TV Sports West",
            description = "",
            streamUrl = "https://cdn3.wowza.com/5/ZWQ1K2NYTmpFbGsr/BEK-WOWZA-1/smil:BEKPRIMEW.smil/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRouVhLTmPWd6crbON-IgQpS1fBerasj88W1Npd06GUfA&s=10",
            categories = listOf("sport"),
            language = "en",
            encryptionType = "none"
        ),
        // 32. WWE (M3U8 HLS)
        LiveChannel(
            id = "0d7274cb-6a3e-464d-8b8d-bc3c6d433cc2",
            name = "WWE",
            description = "",
            streamUrl = "https://dpv6ceilvhyrw.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-7ufe851j0vqbg/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/zW4Jvp6z/WWE-official-logo-svg.png",
            categories = listOf("sport", "entertainment"),
            language = "en",
            encryptionType = "none",
            featured = true
        ),
        // 33. CBEEBIES (M3U8 HLS - Verified Kids Backup)
        LiveChannel(
            id = "fbc3ebe6-29c5-418a-89cd-3aa17a05e337",
            name = "CBEEBIES",
            description = "",
            streamUrl = "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8",
            backupStreamUrl = "https://newidco-babysharktv-1-us.roku.wurl.tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://i.ibb.co/FLXj9vtv/cbeebies-cbbc-television-channel-itv3-apps.jpg",
            categories = listOf("kids"),
            language = "en",
            encryptionType = "none"
        ),
        // 34. SABC NEWS (M3U8 HLS)
        LiveChannel(
            id = "sVQCJNWwkyHclXVuCPpL",
            name = "SABC NEWS",
            description = "INDEPENDENT. IMPARTIAL",
            streamUrl = "https://sabconetanw.cdn.mangomolo.com/news/smil:news.stream.smil/chunklist_b250000_t64MjQwcA==.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://yt3.googleusercontent.com/x5Bgc7UBYZvOHvp3UG91lZbV6ND0YCOi2a026vLPDGIU5GF2qp5JnHnCeLyPegWhEjM5njpN=s900-c-k-c0x00ffffff-no-rj",
            categories = listOf("news"),
            language = "en",
            encryptionType = "none"
        ),
        // 35. SOWETO TV (M3U8 HLS - Verified Live South Africa)
        LiveChannel(
            id = "W7mBoCT7HiRMU5rHVL4J",
            name = "SOWETO TV",
            description = "HI",
            streamUrl = "https://viewmedia7219.bozztv.com/wmedia/viewmedia100/web_012/Stream/playlist.m3u8",
            backupStreamUrl = "https://livestream2.bokradio.co.za/hls/Bok5c.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTHIRfIk1qiekejwXNifTZCXGm0hS1cLmxiqg&s",
            categories = listOf("africa"),
            language = "en",
            encryptionType = "none"
        ),
        // 36. WILD (M3U8 HLS)
        LiveChannel(
            id = "nTlfO9ki3eZrGmTmS8am",
            name = "WILD",
            description = "TELEVISION NETWORK",
            streamUrl = "https://dfhsahpa45kk2.cloudfront.net/scheduler/scheduleMaster/476/variant/22100055.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://yt3.googleusercontent.com/ZBZVBI42wYc6U1UTNnIkdjrdtB1WKUeAXDhbTwvDk8zjbeGIvMmdxAHOtzOzC75wHtITnqvSGw=s900-c-k-c0x00ffffff-no-rj",
            categories = listOf("documentary"),
            language = "en",
            encryptionType = "none"
        ),
        // 37. Dish on TV (DC7 • DStv / Showmax Linear Entertainment Channel)
        LiveChannel(
            id = "DC7152673681",
            name = "Dish on TV",
            description = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
            streamUrl = "https://amc-absolutereality-1-us.plex.wurl.tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "android.resource://com.nelitv.app/drawable/channel_poster_dish_on_tv",
            categories = listOf("other", "entertainment"),
            language = "en",
            encryptionType = "none",
            channelTag = "DC7",
            rating = "FAM",
            scheduleEvents = listOf(
                ChannelScheduleEvent(
                    id = "DC7152673681",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-09-30T10:00:00.000+0000",
                    endDateTime = "2026-09-30T16:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "2843879f-7c62-42e2-a026-bb423fb13e5f",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673680",
                    nextEventId = "DC7152673682"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673682",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-09-30T16:00:00.000+0000",
                    endDateTime = "2026-09-30T22:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "af000a5f-0e5b-4ed8-a0bd-dddb603f1175",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673681",
                    nextEventId = "DC7152673683"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673683",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-09-30T22:00:00.000+0000",
                    endDateTime = "2026-10-01T04:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "9d88e656-9666-4472-919d-bc2a88ffa3a0",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673682",
                    nextEventId = "DC7152673684"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673684",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-10-01T04:00:00.000+0000",
                    endDateTime = "2026-10-01T10:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "3f1520b7-9d33-4ba3-9428-9a3f202742c9",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673683",
                    nextEventId = "DC7152673685"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673685",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-10-01T10:00:00.000+0000",
                    endDateTime = "2026-10-01T16:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "d68b2d9b-398d-4421-92ba-9abe575ebed2",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673684",
                    nextEventId = "DC7152673686"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673686",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-10-01T16:00:00.000+0000",
                    endDateTime = "2026-10-01T22:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "6e41c9c2-8b14-4d0e-9e12-54c9b2e13c86",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673685",
                    nextEventId = "DC7152673687"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673687",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-10-01T22:00:00.000+0000",
                    endDateTime = "2026-10-02T04:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "7b52d8d3-9c25-4e1f-af23-65dac3f24d97",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673686",
                    nextEventId = "DC7152673688"
                ),
                ChannelScheduleEvent(
                    id = "DC7152673688",
                    correlationId = "0x841EDF",
                    correlationGroupId = "0x00000000",
                    mainTitle = "Dish on TV",
                    synopsis = "This video channel is a complimentary and supportive entertainment channel to Dish on TV, showcasing the best programming , highlights and so much more on DStv. To access the Dish on TV Application, press OK on your remote control.",
                    startDateTime = "2026-10-02T04:00:00.000+0000",
                    endDateTime = "2026-10-02T10:00:00.000+0000",
                    duration = "06:00:00",
                    rating = "FAM",
                    ratingSummary = "FAM",
                    genres = listOf("Other"),
                    channelTag = "DC7",
                    scheduleId = "8c63e9e4-ad36-4f20-b034-76ebd4035ea8",
                    product = "DStv",
                    scheduling = "Linear",
                    packages = "DSTV_NOW,SHOWMAX",
                    pulseHost = "https://za-mc.videoplaza.tv",
                    streamable = true,
                    previousEventId = "DC7152673687",
                    nextEventId = "DC7152673689"
                )
            )
        ),
        // Europe Football Channels (Verified HTTP 200 Live Streams)
        LiveChannel(
            id = "sk_moments_europe",
            name = "Sk moments",
            description = "Europe Sports Football Live 24/7",
            streamUrl = "https://africa24.vedge.infomaniak.com/livecast/ik:africa24sport/manifest.m3u8",
            backupStreamUrl = "",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTx_W8lvvsgWCozWCdQ_4m-QsdrR1MV4C3kZrHEv5m3DQ&s=10",
            categories = listOf("sports", "europe"),
            language = "en",
            country = "Europe",
            featured = true,
            isLockedDefault = false
        ),
        LiveChannel(
            id = "sport_tv_1_europe",
            name = "Sport tv.1",
            description = "Sport TV.1 Europe Football Live HD",
            streamUrl = "https://bein-xtra-bein.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://jmp2.uk/plu-660c29b5aec9680008f5b4a4.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQvBJ5bD2rUOiTX-jfSJECmEqwkX0r3gSDdLgrhazB-Hw&s",
            categories = listOf("sports", "europe"),
            language = "pt",
            country = "Europe",
            featured = true,
            isLockedDefault = true
        ),
        // New Azam TV Additions
        LiveChannel(
            id = "now_global_channel",
            name = "Now Global",
            description = "Now Global World News & Entertainment",
            streamUrl = "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8",
            backupStreamUrl = "https://live.france24.com/hls/live/2037218-b/F24_EN_HI_HLS/master_5000.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRtL5D2iA10D6DJeuXFY12Fp-JWgHEekueHxIGMRDZpwQ&s=10",
            categories = listOf("news", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        LiveChannel(
            id = "zee_cinema_channel",
            name = "Zee Cinema",
            description = "Zee Cinema Blockbuster Hindi & Bollywood Movies",
            streamUrl = "https://mumt04.tangotv.in/m18aqlK4GOLDMINEMOVIES/index.m3u8",
            backupStreamUrl = "https://drk6xq0vhn.gpcdn.net/hls/set_max_m4fb8dz2wp6kr9s_720/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTdG9GLKG_zhevUt2nTSQPIXOHM-CmIXn-YMPYC31rR&s=10",
            categories = listOf("movies", "azam tv"),
            language = "hi",
            country = "India",
            featured = true,
            isLockedDefault = true
        ),
        LiveChannel(
            id = "movie_box_channel",
            name = "Movie Box",
            description = "Movie Box Non-stop 24/7 Action & Movies",
            streamUrl = "https://amg00353-lionsgatestudio-moviesphere-xumo-zh5u0.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://cdn4.skygo.mn/live/disk1/Moviebox/HLSv3-FTA/Moviebox.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://archive.org/download/movie-box-logo/movie%20box%20logo.jpg",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        LiveChannel(
            id = "trace_latina_channel",
            name = "Trace Latina",
            description = "Trace Latina 24/7 Best Latin Music & Videos",
            streamUrl = "https://amg01131-tracetv-tracelatina-glewed-vtnk7.amagi.tv/playlist1080P.m3u8",
            backupStreamUrl = "https://amg01131-tracetv-tracelatina-glewed-vtnk7.amagi.tv/playlist1080P.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQ1v7AjVIoK9whQOmp595LUtSsI59yEMnkdOEteFaWGWw&s=10",
            categories = listOf("music", "azam tv"),
            language = "es",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        LiveChannel(
            id = "mbc_2_channel",
            slug = "MBC2",
            name = "MBC 2",
            description = "MBC 2 24 Hours Non-stop Blockbusters",
            streamUrl = "https://afrostream-cdn-relay.mosesstanslaus.workers.dev/cdn-proxy/LyEgv-tmimdmLpF3ic8Q_A==,1796520159/live/eds/MBC2/DASH/MBC2.mpd?cdntoken=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9.eyJwYXRoIjoiL2xpdmUvZWRzL01CQzIvREFTSC9NQkMyLm1wZCIsImRldmljZV9pZCI6ImY3MTlkYjMzLTVjZDAtNDUxNy04OTAyLTNlMGIwNGY3OTllOCIsIm1heF9zZXNzaW9ucyI6MSwic2lwIjoiNzQuMjIwLjQ4LjE4NiIsImV4cCI6MTc5NjUwOTY1OSwiY2xpZW50X2lkIjoiNDg0MDgzMiJ9.JqJ8Mwee_F7fZ_xztXfjCc464TVMjW6C5yDsaqUcBg8bw6YIrkhdYTHgmG4lxg2HOsQoYq4w-vuBHML17xXisQ",
            backupStreamUrl = "$DEFAULT_AZAM_CDN_HOST/live/eds/MBC2/DASH/MBC2.mpd",
            streamFormat = "dash",
            thumbnailUrl = "https://upload.wikimedia.org/wikipedia/commons/5/50/MBC2_Logo.png?utm_source=commons.wikimedia.org&utm_campaign=index&utm_content=original",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true,
            isAzam = true,
            isFromNeliTvServer = true,
            streamZoneProvider = "afrozstream",
            streamZoneProviderChannelId = "MBC2",
            widevineLicenseUrl = DEFAULT_AZAM_WIDEVINE_LICENSE_URL
        ),
        LiveChannel(
            id = "movie_sphere_channel",
            name = "Movie Sphere",
            description = "Movie Sphere Cult Classics & Hollywood Hits",
            streamUrl = "https://amg00353-lionsgatestudio-moviesphere-xumo-zh5u0.amagi.tv/playlist.m3u8",
            backupStreamUrl = "https://moviesphereuk-samsunguk.amagi.tv/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSVSAzHl4Qy_rIK_fq6E90XZO0ZdmRwyd2088IXjS0c96BwqacsHZ8Asuo&s=10",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        ),
        LiveChannel(
            id = "comedy_channel",
            name = "Comedy",
            description = "Comedy 24/7 Stand-up, Sitcoms & Non-stop Laughter",
            streamUrl = "https://comedyhls.persiana.live/hls/stream.m3u8",
            backupStreamUrl = "https://comedyhls.persiana.live/hls/stream.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://yt3.googleusercontent.com/qA3cXkcYRZ94HYb9t32lpsq4Gq7fh6o9KVSyEBwszvJM2PmyxBBGzJOuyM3iCFCoXb7YNGK5=s900-c-k-c0x00ffffff-no-rj",
            categories = listOf("other", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        LiveChannel(
            id = "movie_korea_channel",
            name = "Movie Korea",
            description = "Movie Korea Premium K-Dramas & Asian Cinema",
            streamUrl = "https://korhls.persiana.live/hls/stream.m3u8",
            backupStreamUrl = "https://korhls.persiana.live/hls/stream.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSKjKVrv0U9gpeCxkTm9GaA_34AQ7BQfDmOioI4IlwfyVmqbjtlf4uRHHM&s=10",
            categories = listOf("movies", "azam tv"),
            language = "ko",
            country = "Korea",
            featured = true,
            isLockedDefault = false
        ),
        LiveChannel(
            id = "sony_movie_action_channel",
            name = "Sony Movie One",
            description = "Sony Movie Action Hits & Blockbusters",
            streamUrl = "https://5098a8b860504a3690fd2e7c0a18d68f.mediatailor.us-west-2.amazonaws.com/v1/master/ba62fe743df0fe93366eba3a257d792884136c7f/LINEAR-817-FR-SONYONEHITSACTION-LG_FR/playlist.m3u8",
            backupStreamUrl = "https://5098a8b860504a3690fd2e7c0a18d68f.mediatailor.us-west-2.amazonaws.com/v1/master/ba62fe743df0fe93366eba3a257d792884136c7f/LINEAR-817-FR-SONYONEHITSACTION-LG_FR/playlist.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRSy2_gW5KuUSiPH32xPrmKXt7UMWdHbRCwjfqUyZqarg&s=10",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        LiveChannel(
            id = "movie_room_channel",
            name = "Movie Room",
            description = "Movie Room Cinema Master 24/7",
            streamUrl = "https://d1j2u714xk898n.cloudfront.net/scheduler/scheduleMaster/145.m3u8",
            backupStreamUrl = "https://d1j2u714xk898n.cloudfront.net/scheduler/scheduleMaster/145.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQAGj1X9WOA4z-8QHpMnyMwkFE1zcYIwqOHtyvPqHWx3jIQ_BWXsVqRxDQd&s=10",
            categories = listOf("movies", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = true
        ),
        // 27. POP Animation Network (Free Channel)
        LiveChannel(
            id = "pop_animation_network_channel",
            name = "POP Animation Network",
            description = "POP Animation Network 24/7 Cartoons & Anime • Free Channel",
            streamUrl = "https://narrative-popkids-rakuten.amagi.tv/1080p/index.m3u8",
            backupStreamUrl = "https://narrative-popkids-rakuten.amagi.tv/1080p/index.m3u8",
            streamFormat = "hls",
            thumbnailUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRZD3actU8XChxT38HWiBH-1Q7n60jJbzh8LGf1AMA-sQ&s=10",
            categories = listOf("kids", "entertainment", "azam tv"),
            language = "en",
            country = "International",
            featured = true,
            isLockedDefault = false
        )
    ) + StreamZoneEmbeddedCatalog.newPlayableChannels

    private val _liveChannelsFlow = MutableStateFlow(
        channels.filter { isChannelAllowedInCurrentRegion(it) }
    )
    val liveChannelsFlow: StateFlow<List<LiveChannel>> = _liveChannelsFlow.asStateFlow()

    private val homepageChannelIds = listOf(
        "c405ae74-c4c5-4842-9f26-130ce380b307", // Azam One (Free)
        "008ffe6e-a30f-4ed1-9ddb-4033dde18576", // Azam Two (Zakulipia)
        "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e", // Sinema Zetu (Free)
        "tom_and_jerry_channel",                 // Tom and Jerry (Free • Juu Juu)
        "1c976127-e8a4-4bd6-8e73-5da0edce369b", // Azam Sports 3 HD (Free)
        "244bcd50-b3bf-4d5e-8419-08cc7bad1a7c", // Azam Sports 4 HD (Free)
        "d7b415f7-d024-4c7f-a570-653367e8dc5c", // UTV (Free)
        "R17JUvbCEzu2eTbjnE74",                 // Azam Sports 1 HD (Zakulipia)
        "f74ba826-f031-4e64-9ec1-f7ffa4e6ec0f", // Azam Sports 2 HD (Zakulipia)
        "4f36f2d1-ff7f-467b-b4f2-6f303263f28b", // KIX (Azam TV Bouquet)
        "0d7274cb-6a3e-464d-8b8d-bc3c6d433cc2", // WWE (Azam TV Bouquet)
        "101e9c3f-de90-47fb-a69c-342be8a0bb80", // ZBC (Free)
        "b502217f-a9d0-4aef-99e6-8a784adedc65", // ZBC2 (Free)
        "movie_korea_channel",                   // Movie Korea (Free)
        "now_global_channel",                   // Now Global (Free)
        "trace_latina_channel",                 // Trace Latina (Free)
        "movie_sphere_channel",                 // Movie Sphere (Free)
        "pop_kids_channel"                      // Pop Kids (Free)
    )

    /**
     * Curated Live TV channels for the Homepage, including the expanded Azam TV bouquet.
     */
    val homePageFeaturedChannels: List<LiveChannel>
        get() {
            val source = _liveChannelsFlow.value
            return homepageChannelIds.mapNotNull { targetId ->
                source.find { it.id == targetId } ?: channels.find { it.id == targetId }
            }
        }

    /**
     * All Azam TV priority channels placed first for the Live TV screen and slider.
     */
    val azamPriorityChannels: List<LiveChannel>
        get() = _liveChannelsFlow.value
            .filter { (it.isAzamPriority || isAzamBouquetChannel(it)) && isChannelAllowedInCurrentRegion(it) }
            .ifEmpty {
                channels.filter { (it.isAzamPriority || isAzamBouquetChannel(it)) && isChannelAllowedInCurrentRegion(it) }
            }

    /**
     * Strictly the hardcoded AZAM TV live channels defined in [channels].
     * Used as the exclusive source of truth for Scan to Cast.
     */
    val hardcodedAzamChannels: List<LiveChannel>
        get() = channels.filter {
            it.isLiveBroadcast &&
                it.isAzamPriority &&
                (it.isAzam || it.streamUrl.contains("/live/eds/", ignoreCase = true) || it.streamUrl.contains("cdn77.org", ignoreCase = true))
        }

    /**
     * Returns true ONLY if [channel] is one of the existing hardcoded AZAM TV live channels.
     * Strictly returns false for Movies, Series, Episodes, Offline Downloads, and non-AZAM Firebase Live TV channels.
     */
    fun isHardcodedAzamChannel(channel: LiveChannel?): Boolean {
        if (channel == null) return false
        if (!channel.isLiveBroadcast) return false
        if (channel.seriesId.isNotBlank() || channel.episodeId.isNotBlank()) return false
        if (channel.id.startsWith("mov_", ignoreCase = true) ||
            channel.id.startsWith("ser_", ignoreCase = true) ||
            channel.id.startsWith("ep_", ignoreCase = true) ||
            channel.id.startsWith("dl_", ignoreCase = true) ||
            channel.streamUrl.startsWith("file:", ignoreCase = true)
        ) {
            return false
        }
        val targetMatchKey = normalizeChannelMatchKey(channel.name)
        return hardcodedAzamChannels.any { hardcoded ->
            hardcoded.id.equals(channel.id, ignoreCase = true) ||
                (targetMatchKey.isNotEmpty() && normalizeChannelMatchKey(hardcoded.name) == targetMatchKey)
        }
    }

    /**
     * Resolves [channel] against the canonical hardcoded AZAM channel definition in [hardcodedAzamChannels]
     * while preserving the exact tokenized stream URL produced by the existing Android playback pipeline.
     */
    fun resolveHardcodedAzamChannel(channel: LiveChannel): LiveChannel {
        val targetMatchKey = normalizeChannelMatchKey(channel.name)
        val hardcoded = hardcodedAzamChannels.firstOrNull { cand ->
            cand.id.equals(channel.id, ignoreCase = true) ||
                (targetMatchKey.isNotEmpty() && normalizeChannelMatchKey(cand.name) == targetMatchKey)
        } ?: return channel

        val activeMatch = _liveChannelsFlow.value.firstOrNull { cand ->
            cand.id.equals(hardcoded.id, ignoreCase = true)
        }
        val rawPrimaryUrl = when {
            channel.streamUrl.contains("azamtvltd.co.tz", ignoreCase = true) ||
                channel.streamUrl.contains("/live/eds/", ignoreCase = true) -> channel.streamUrl
            activeMatch != null && activeMatch.streamUrl.contains("azamtvltd.co.tz", ignoreCase = true) -> activeMatch.streamUrl
            else -> hardcoded.streamUrl
        }
        val rawBackupUrl = when {
            channel.backupStreamUrl.isNotBlank() -> channel.backupStreamUrl
            activeMatch != null && activeMatch.backupStreamUrl.isNotBlank() -> activeMatch.backupStreamUrl
            else -> hardcoded.backupStreamUrl
        }
        return hardcoded.copy(
            streamUrl = resolvePlayableAzamManifestUrl(rawPrimaryUrl),
            backupStreamUrl = if (rawBackupUrl.isNotBlank()) resolvePlayableAzamManifestUrl(rawBackupUrl) else "",
            thumbnailUrl = resolveGuaranteedChannelLogoUrl(hardcoded),
            clearKeys = if (hardcoded.clearKeys.isNotEmpty()) hardcoded.clearKeys else channel.clearKeys
        )
    }

    /**
     * All Tanzania Live TV channels (including Azam bouquet + Tanzania Firestore channels).
     */
    val tanzaniaPriorityChannels: List<LiveChannel>
        get() = _liveChannelsFlow.value
            .filter { it.isTanzaniaChannel && it.enabled && it.published }
            .sortedByDescending { it.priorityTier }

    /**
     * Returns ALL enabled & published Live TV channels ordered strictly by priority:
     * 1st: Azam TV channels (`isAzamPriority`, tier 3)
     * 2nd: Tanzania channels (`isTanzaniaChannel`, tier 2)
     * 3rd: Featured & Other International channels (tiers 1 & 0)
     */
    fun getPrioritizedAllChannels(source: List<LiveChannel> = _liveChannelsFlow.value): List<LiveChannel> {
        val effectiveSource = if (ChannelsJsonStreamResolver.isRemoteReplaceAllMode &&
            ChannelsJsonStreamResolver.catalogChannels.value.isNotEmpty()
        ) {
            source.ifEmpty { ChannelsJsonStreamResolver.catalogChannels.value }
        } else {
            source.ifEmpty { channels }
        }
        val combinedSource = deduplicateChannelsByIdentity(
            (NeliAdminManager.customAddedChannels.value + effectiveSource).distinctBy { it.id }
        )
        val active = combinedSource
            .filter {
                it.enabled &&
                    it.published &&
                    !NeliAdminManager.isChannelHidden(it.id) &&
                    !isExcludedChannel(it.name, it.id) &&
                    !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                    it.priorityTier >= 0 &&
                    isChannelAllowedInCurrentRegion(it)
            }
            .ifEmpty {
                effectiveSource.filter {
                    !NeliAdminManager.isChannelHidden(it.id) &&
                        !isExcludedChannel(it.name, it.id) &&
                        !ChannelsJsonStreamResolver.isRemovedByRemoteCatalog(it) &&
                        it.priorityTier >= 0 &&
                        isChannelAllowedInCurrentRegion(it)
                }
            }
        return deduplicateChannelsByIdentity(active)
            .map { ch ->
                val resolvedLogo = resolveGuaranteedChannelLogoUrl(ch)
                if (resolvedLogo != ch.thumbnailUrl) ch.copy(thumbnailUrl = resolvedLogo) else ch
            }
            .sortedWith(
                compareByDescending<LiveChannel> { ch ->
                    val n = ch.name.trim().lowercase()
                    when {
                        n.contains("azam one") -> 500
                        n.contains("azam two") -> 495
                        n.contains("sinema zetu") -> 490
                        n.contains("azam sport 1") || n.contains("azam sports 1") -> 485
                        n.contains("azam sport 2") || n.contains("azam sports 2") -> 480
                        n.contains("azam sport 3") || n.contains("azam sports 3") -> 475
                        n.contains("azam sport 4") || n.contains("azam sports 4") -> 470
                        n.contains("azam sport 5") || n.contains("azam sports 5") -> 465
                        isSuperSportOrEplChannel(ch) -> 458
                        isAzamBouquetChannel(ch) -> 450
                        n == "utv" || n.startsWith("utv ") -> 430
                        n == "kix" || n.startsWith("kix ") -> 425
                        n.contains("clown") || n.contains("crown") -> 420
                        ch.isAzamPriority -> 410
                        ch.isTanzaniaChannel -> 300
                        else -> ch.priorityTier
                    }
                }.thenByDescending { it.priorityTier }
            )
    }

    /**
     * Groups channels into vertical chunks of 6 channels for clean Live TV grid spacing and inline banners
     * is embedded after every 6 channels in the All Channels vertical view.
     */
    fun getAllChannelsChunkedEverySixForAds(
        source: List<LiveChannel> = _liveChannelsFlow.value
    ): List<List<LiveChannel>> {
        val list = if (source.isEmpty()) getPrioritizedAllChannels() else source
        return list.chunked(6)
    }

    fun getChannelsByCategory(category: String): List<LiveChannel> = filterChannels("", category)

    /**
     * Ordered homepage category sections requested before "All Channels":
     * 1. Azam TV (all Azam TV channels)
     * 2. Sports
     * 3. Entertainment
     * 4. Kids
     * 5. News
     * 6. Movies
     * ...followed by Music, Documentary, Africa, Tanzania, and any remaining categories.
     */
    val homepageOrderedCategoryNames: List<String> = listOf(
        "Azam TV",
        "Sports",
        "Entertainment",
        "Kids",
        "News",
        "Movies",
        "Music",
        "Documentary",
        "Africa",
        "Tanzania",
        "Other"
    )

    /**
     * Groups Live TV channels into ordered category shelves for the Homepage before "All Channels":
     * Starts with Azam TV (all Azam TV channels), then Sports, Entertainment, Kids, News, Movies,
     * and remaining categories until all categories are shown.
     */
    fun getChannelsGroupedByHomepageCategories(
        source: List<LiveChannel> = _liveChannelsFlow.value
    ): List<Pair<String, List<LiveChannel>>> {
        val active = getPrioritizedAllChannels(source).map { ch ->
            val resolvedLogo = resolveGuaranteedChannelLogoUrl(ch)
            if (resolvedLogo != ch.thumbnailUrl) ch.copy(thumbnailUrl = resolvedLogo) else ch
        }
        val result = mutableListOf<Pair<String, List<LiveChannel>>>()
        val seenCategoryKeys = mutableSetOf<String>()

        for (categoryName in homepageOrderedCategoryNames) {
            val matching = when (categoryName.lowercase()) {
                "azam tv" -> active.filter { it.isAzamPriority }
                "sports" -> active.filter { ch ->
                    ch.categories.any { it.equals("sport", true) || it.equals("sports", true) } ||
                        ch.name.contains("sport", ignoreCase = true)
                }
                "entertainment" -> active.filter { ch ->
                    ch.categories.any { it.equals("entertainment", true) }
                }
                "kids" -> active.filter { ch ->
                    ch.categories.any {
                        it.equals("kids", true) ||
                            it.equals("kid", true) ||
                            it.contains("cartoon", true) ||
                            it.contains("animation", true)
                    }
                }
                "news" -> active.filter { ch ->
                    ch.categories.any { it.equals("news", true) } ||
                        ch.name.contains("news", ignoreCase = true)
                }
                "movies" -> active.filter { ch ->
                    ch.categories.any {
                        it.equals("movies", true) ||
                            it.equals("movie", true) ||
                            it.contains("cinema", true)
                    } || ch.name.contains("sinema", ignoreCase = true) ||
                        ch.name.contains("movies", ignoreCase = true)
                }
                "music" -> active.filter { ch ->
                    ch.categories.any { it.equals("music", true) }
                }
                "documentary" -> active.filter { ch ->
                    ch.categories.any { it.equals("documentary", true) }
                }
                "africa" -> active.filter { ch ->
                    ch.categories.any { it.equals("africa", true) }
                }
                "tanzania" -> active.filter { it.isTanzaniaChannel }
                "other" -> active.filter { ch ->
                    ch.categories.isEmpty() || ch.categories.any { it.equals("other", true) }
                }
                else -> active.filter { ch ->
                    ch.categories.any { it.equals(categoryName, true) }
                }
            }
            if (matching.isNotEmpty()) {
                result.add(categoryName to matching)
                seenCategoryKeys.add(categoryName.lowercase())
            }
        }

        // Also include any custom Firebase channel categories not already in the standard list
        val extraCategories = LinkedHashSet<String>()
        active.forEach { ch ->
            ch.categories.forEach { rawCat ->
                val clean = rawCat.trim()
                val lower = clean.lowercase()
                if (clean.isNotEmpty() &&
                    lower != "sport" &&
                    lower !in seenCategoryKeys
                ) {
                    extraCategories.add(clean.replaceFirstChar { it.uppercase() })
                }
            }
        }
        for (extraCat in extraCategories) {
            val matching = active.filter { ch ->
                ch.categories.any { it.equals(extraCat, ignoreCase = true) }
            }
            if (matching.isNotEmpty()) {
                result.add(extraCat to matching)
            }
        }

        return result
    }

    /**
     * Guarantees every channel has a valid, non-blank logo URL in both category rows and All Channels.
     */
    fun resolveGuaranteedChannelLogoUrl(channel: LiveChannel): String {
        val lowerName = channel.name.lowercase()
        val lowerId = channel.id.lowercase()
        // Check Tiny Pop BEFORE Pop Kids because "tinypop_kids_channel" contains "pop_kids"!
        if (lowerId.contains("tinypop") || lowerName.contains("tinypop") || lowerName.contains("tiny pop")) {
            return "android.resource://com.nelitv.app/drawable/tinypop_kids_logo"
        }
        if (lowerId.contains("pop_animation") || lowerId.contains("pop_kids") || lowerName.contains("pop animation") || lowerName.contains("pop kids") || lowerName.contains("pop network")) {
            return "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRZD3actU8XChxT38HWiBH-1Q7n60jJbzh8LGf1AMA-sQ&s=10"
        }
        if (lowerId.contains("tom_and_jerry") || lowerName.contains("tom and jerry") || lowerName.contains("tom & jerry")) {
            return "https://i.pinimg.com/1200x/d2/d0/c6/d2d0c69e6ec56ef717b9bbc23fc8e2fc.jpg"
        }
        if (lowerId.contains("espn_7") || lowerName == "espn 7" || lowerName == "espn7") {
            return "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTpavpazIXesA-dugZUG8XMc6MXDNf7qzM1rMD3m0IO1bl1s0HX_IC2mOE&s=10"
        }
        if (lowerId.contains("bein_sport") || lowerName == "bein sports" || lowerName == "bein sport") {
            return "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTe_WqQisMRWGDios7Dg-Y9-cktdA91Ebx_dDJusVORPA&s=10"
        }
        val raw = channel.thumbnailUrl.trim()
        val isKnownBrokenLogo = raw.contains("raw.githubusercontent.com/baynith1/Nelitv/main/logos/", ignoreCase = true)
        if (!isKnownBrokenLogo) {
            if (raw.startsWith("android.resource://", ignoreCase = true)) {
                return raw
            }
            if (raw.startsWith("//")) {
                return "https:$raw"
            }
            if (raw.startsWith("http://", ignoreCase = true)) {
                return "https://" + raw.removePrefix("http://").removePrefix("HTTP://")
            }
            if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("data:image/", ignoreCase = true)) {
                return raw
            }
        }
        return resolveFallbackChannelLogoUrl(channel)
    }

    /**
     * Reliable fallback logo URL strictly for the exact same channel if its remote logo fails to load.
     * NEVER returns another channel's logo or a category-wide logo from a different channel; returns ""
     * so the UI renders a clean channel-branded monogram badge instead of displaying a wrong channel logo.
     */
    fun resolveFallbackChannelLogoUrl(channel: LiveChannel): String {
        val lowerName = channel.name.trim().lowercase()
        val lowerId = channel.id.trim().lowercase()
        val normalizedKey = normalizeChannelMatchKey(channel.name)

        // Check Tiny Pop BEFORE Pop Kids because "tinypop_kids_channel" contains "pop_kids"
        if (lowerId.contains("tinypop") || lowerName.contains("tinypop") || lowerName.contains("tiny pop")) {
            return "android.resource://com.nelitv.app/drawable/tinypop_kids_logo"
        }
        if (lowerId.contains("pop_animation") || lowerId.contains("pop_kids") ||
            lowerName == "pop" || lowerName.contains("pop animation") ||
            lowerName.contains("pop kids") || lowerName.contains("pop network")
        ) {
            return "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRZD3actU8XChxT38HWiBH-1Q7n60jJbzh8LGf1AMA-sQ&s=10"
        }
        if (lowerId.contains("tom_and_jerry") || lowerName.contains("tom and jerry") || lowerName.contains("tom & jerry")) {
            return "https://i.pinimg.com/1200x/d2/d0/c6/d2d0c69e6ec56ef717b9bbc23fc8e2fc.jpg"
        }

        // Strict exact match ONLY (by ID or exact normalized name) — never fuzzy substring matching
        val localMatch = channels.find { builtIn ->
            builtIn.id.equals(channel.id, ignoreCase = true) ||
                builtIn.name.equals(channel.name.trim(), ignoreCase = true) ||
                (normalizedKey.isNotEmpty() && normalizeChannelMatchKey(builtIn.name) == normalizedKey)
        }
        if (localMatch != null &&
            localMatch.thumbnailUrl.isNotBlank() &&
            !localMatch.thumbnailUrl.equals(channel.thumbnailUrl.trim(), ignoreCase = true)
        ) {
            return localMatch.thumbnailUrl
        }

        return when {
            normalizedKey == "azamsport1" || normalizedKey == "azamsports1" || normalizedKey == "azamsports1hd" ->
                "https://i.ibb.co/B29Xvb5P/azam-sport-1-01.png"
            normalizedKey == "azamsport2" || normalizedKey == "azamsports2" || normalizedKey == "azamsports2hd" ->
                "https://i.ibb.co/Y7Cj3Wtj/azam-sport-2-01.png"
            normalizedKey == "azamsport3" || normalizedKey == "azamsports3" || normalizedKey == "azamsports3hd" ->
                "https://i.ibb.co/2YfLQ545/1000221070.png"
            normalizedKey == "azamsport4" || normalizedKey == "azamsports4" || normalizedKey == "azamsports4hd" ->
                "https://i.ibb.co/SwtFQNsh/1000221063.jpg"
            normalizedKey == "azamsport5" || normalizedKey == "azamsports5" || normalizedKey == "azamsports5hd" ->
                "https://i.ibb.co/SwtFQNsh/1000221063.jpg"
            normalizedKey == "azamone" || normalizedKey == "azamonehd" || normalizedKey == "azamxtra" ->
                "https://i.ibb.co/8gtr1n42/1000221072.jpg"
            normalizedKey == "azamtwo" || normalizedKey == "azamtwohd" ->
                "https://i.ibb.co/Z6sdp2tg/1000221074.jpg"
            normalizedKey == "sinemazetu" || normalizedKey == "sinemazetuhd" || normalizedKey == "azammovies" ->
                "https://i.ibb.co/twBGTs4s/1000221073.jpg"
            normalizedKey == "utv" || normalizedKey == "utvhd" || normalizedKey == "utvtanzania" ->
                "https://i.ibb.co/N2nCDLwD/1000221071.png"
            normalizedKey == "nickelodeon" || normalizedKey == "nickelodeonhd" ->
                "https://i.scdn.co/image/ab6761610000e5eb48c209065ea0afd328c8d43e"
            normalizedKey == "supersport" || normalizedKey == "supersporthd" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQRXdkBQjulSPjDIGj-uoSq4M-KtghT3B5s8wHWxPA8uw&s=10"
            normalizedKey == "eplleague" || normalizedKey == "eplleaguetv" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRCz0sRYKbBB2ulNZ5yIvWFMPp7IRlkD8KcJAmTZDlAwA&s=10"
            normalizedKey == "mutv" ->
                "https://d2n0069hmnqmmx.cloudfront.net/epgdata/1.0/newchanlogos/512/512/skychb1834.png"
            normalizedKey == "tbc1" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSso9jJvEyNK7Co1mEWcXrrAgdA09c7aPjbgrIQY5VyEQ&s"
            normalizedKey == "tbc2" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRyV0Gv7ug0KHjYX-ClvuH2_1o6_VUDm0tCpBVY_GsMS6ibELZHIKoherU&s=10"
            normalizedKey == "tanzaniasafarichannel" || normalizedKey == "safarichannel" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQHsiVkshN5UFUd1Jz7ea1aJ_0JiFQOohUCXH_nDiyuMW5xJ8-GY5JlHsg&s=10"
            normalizedKey == "ariseandshine" ->
                "https://i.ibb.co/4nzTKPVq/ARISE.jpg"
            normalizedKey == "tv3sports" || normalizedKey == "tv3sport" ->
                "https://i.ibb.co/d0PDk5nK/TV3.webp"
            normalizedKey == "sk6hd" || normalizedKey == "sk6" ->
                "android.resource://com.nelitv.app/drawable/channel_poster_sk6_hd"
            normalizedKey == "animexhidive" || normalizedKey == "hidive" ->
                "android.resource://com.nelitv.app/drawable/channel_poster_anime_hidive"
            normalizedKey == "gospercartoons" || normalizedKey == "gospelcartoons" ->
                "android.resource://com.nelitv.app/drawable/channel_poster_gospel_cartoons"
            normalizedKey == "dishontv" ->
                "android.resource://com.nelitv.app/drawable/channel_poster_dish_on_tv"
            normalizedKey == "zbc" ->
                "https://i.ibb.co/xtynWQsN/1000221078.png"
            normalizedKey == "wasafitv" || normalizedKey == "wasafi" ->
                "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png"
            normalizedKey == "crowntv" || normalizedKey == "crown" ->
                "https://i.ibb.co/GfWDtdQT/1000221075.png"
            normalizedKey == "kix" || normalizedKey == "kixmovies" ->
                "https://i.ibb.co/ch6qGQT3/KIX-logo-svg.png"
            normalizedKey == "espn7" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTpavpazIXesA-dugZUG8XMc6MXDNf7qzM1rMD3m0IO1bl1s0HX_IC2mOE&s=10"
            normalizedKey == "beinsports" || normalizedKey == "beinsport" ->
                "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTe_WqQisMRWGDios7Dg-Y9-cktdA91Ebx_dDJusVORPA&s=10"
            else -> ""
        }
    }

    /**
     * Checks whether a candidate token string is a known superseded or revoked token
     * so stale cloud config documents never overwrite a working Azam TV token.
     */
    fun isSupersededOrRevokedToken(candidateToken: String): Boolean {
        val clean = candidateToken.trim()
        if (clean.isEmpty()) return true
        return SUPERSEDED_TOKEN_FRAGMENTS.any { fragment ->
            clean.contains(fragment, ignoreCase = false)
        }
    }

    /**
     * Extracts the `exp` claim (epoch seconds) from a JWT token string if present.
     */
    fun extractJwtExpEpochSeconds(jwtToken: String): Long? {
        return try {
            val parts = jwtToken.trim().split(".")
            if (parts.size < 2) return null
            val payloadBase64 = parts[1]
            val padded = when (payloadBase64.length % 4) {
                2 -> "$payloadBase64=="
                3 -> "$payloadBase64="
                else -> payloadBase64
            }
            val decodedBytes = try {
                android.util.Base64.decode(
                    padded,
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
                )
            } catch (_: Throwable) {
                android.util.Base64.decode(
                    padded,
                    android.util.Base64.DEFAULT
                )
            }
            val payloadJson = JSONObject(String(decodedBytes, Charsets.UTF_8))
            val expStr = payloadJson.optString("exp", "").trim()
            expStr.toLongOrNull() ?: payloadJson.optLong("exp", 0L).takeIf { it > 0L }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Updates the active CDN authorization token and dynamic edge host from a JSON payload or raw JWT:
     * `{"token": "...", "cdnHost": "https://1445733302.rsc.cdn77.org", "neverExpires": true}`
     */
    fun updateCdnAuthorizationToken(
        jsonStr: String,
        isAuthoritativeTokenApi: Boolean = false
    ): Boolean {
        val trimmed = jsonStr.trim()
        if (trimmed.isEmpty()) return false
        return try {
            var newToken = ""
            var newHost = ""
            var newSource = AZAM_CDN_SOURCE
            var newEndpoint = ""
            var parsedExp: Long? = null

            if (trimmed.startsWith("eyJ") && !trimmed.startsWith("{")) {
                newToken = trimmed.removeSurrounding("\"")
            } else {
                val root = JSONObject(trimmed)
                val targetObj = root.optJSONObject("data")
                    ?: root.optJSONObject("result")
                    ?: root.optJSONObject("payload")
                    ?: root.optJSONObject("cdn_token")
                    ?: root.optJSONObject("azam_token")
                    ?: root.optJSONObject("cdnToken")
                    ?: root

                val tokenKeys = listOf(
                    "token",
                    "cdnToken",
                    "cdntoken",
                    "cdn_token",
                    "azamToken",
                    "azam_token",
                    "access_token",
                    "jwt",
                    "value"
                )
                for (k in tokenKeys) {
                    val v = targetObj.optString(k, "").trim()
                    if (v.isNotEmpty() && !v.startsWith("{")) {
                        newToken = v
                        break
                    }
                    val rootVal = root.optString(k, "").trim()
                    if (rootVal.isNotEmpty() && !rootVal.startsWith("{")) {
                        newToken = rootVal
                        break
                    }
                }
                newHost = targetObj.optString(
                    "cdnHost",
                    targetObj.optString("cdn_host", root.optString("cdnHost", root.optString("cdn_host", "")))
                ).trim().removeSuffix("/")
                newSource = targetObj.optString("source", root.optString("source", AZAM_CDN_SOURCE))
                    .ifBlank { DEFAULT_AZAM_CDN_SOURCE }
                val newProvider = targetObj.optString(
                    "provider",
                    root.optString(
                        "provider",
                        targetObj.optString("primaryProvider", root.optString("primaryProvider", ""))
                    )
                )
                    .trim()
                    .lowercase()
                newEndpoint = targetObj.optString(
                    "tokenEndpointUrl",
                    targetObj.optString("apiUrl", root.optString("tokenEndpointUrl", root.optString("apiUrl", "")))
                ).trim()
                val rawExp = targetObj.optLong("exp", root.optLong("exp", 0L))
                if (rawExp > 0L) {
                    parsedExp = rawExp
                }

                if (newEndpoint.startsWith("http", ignoreCase = true)) {
                    AZAM_TOKEN_ENDPOINT_URL = newEndpoint
                }
                if (newToken.isNotEmpty() && !isSupersededOrRevokedToken(newToken)) {
                    val currentExp = extractJwtExpEpochSeconds(AZAM_CDN_TOKEN) ?: 0L
                    val candidateExp = extractJwtExpEpochSeconds(newToken) ?: parsedExp ?: 0L

                    val isOlderNonAuthoritative = !isAuthoritativeTokenApi &&
                        currentExp > 0L &&
                        (candidateExp == 0L || candidateExp < currentExp)
                    val shouldReplaceToken = when {
                        isAuthoritativeTokenApi -> true
                        isOlderNonAuthoritative -> false
                        !hasAuthoritativeLiveToken && candidateExp >= currentExp -> true
                        !hasAuthoritativeLiveToken && currentExp == 0L -> true
                        candidateExp > currentExp -> true
                        AZAM_CDN_TOKEN == DEFAULT_AZAM_CDN_TOKEN -> true
                        else -> false
                    }

                    if (shouldReplaceToken) {
                        AZAM_CDN_TOKEN = newToken
                        if (newProvider.isNotEmpty()) {
                            AZAM_CDN_PROVIDER = newProvider
                        }
                        if (isAuthoritativeTokenApi) {
                            hasAuthoritativeLiveToken = true
                            lastLiveTokenSyncEpochMs = System.currentTimeMillis()
                        }
                    }
                    if (newHost.startsWith("http", ignoreCase = true)) {
                        AZAM_CDN_HOST = newHost
                    }
                    AZAM_CDN_EXP = parsedExp
                    effectiveTokenExpiryEpochSec = candidateExp.takeIf { it > 0L }
                        ?: (extractJwtExpEpochSeconds(newToken) ?: EXTENDED_TOKEN_EXPIRY_EPOCH_SEC)
                    AZAM_CDN_SOURCE = newSource
                    cachedBackupApiChannels = cachedBackupApiChannels.map { ch ->
                        val resolvedKeys = resolveClearKeysForChannel(ch)
                        ch.copy(
                            streamUrl = normalizeDashStreamUrl(ch.streamUrl),
                            backupStreamUrl = if (ch.backupStreamUrl.isNotBlank()) normalizeDashStreamUrl(ch.backupStreamUrl) else "",
                            clearKeys = resolvedKeys,
                            encryptionType = if (resolvedKeys.isNotEmpty()) "clearkey" else ch.encryptionType
                        )
                    }
                    _liveChannelsFlow.value = _liveChannelsFlow.value.map { ch ->
                        val resolvedKeys = resolveClearKeysForChannel(ch)
                        ch.copy(
                            streamUrl = normalizeDashStreamUrl(ch.streamUrl),
                            backupStreamUrl = if (ch.backupStreamUrl.isNotBlank()) normalizeDashStreamUrl(ch.backupStreamUrl) else "",
                            clearKeys = resolvedKeys,
                            encryptionType = if (resolvedKeys.isNotEmpty()) "clearkey" else ch.encryptionType
                        )
                    }
                    com.example.player.TokenManager.syncStateFromRepository()
                    return true
                } else {
                    return false
                }
            }

            if (newEndpoint.startsWith("http", ignoreCase = true)) {
                AZAM_TOKEN_ENDPOINT_URL = newEndpoint
            }
            if (newToken.isNotEmpty() && !isSupersededOrRevokedToken(newToken)) {
                val currentExp = extractJwtExpEpochSeconds(AZAM_CDN_TOKEN) ?: 0L
                val candidateExp = extractJwtExpEpochSeconds(newToken) ?: parsedExp ?: 0L

                val isOlderNonAuthoritative = !isAuthoritativeTokenApi &&
                    currentExp > 0L &&
                    (candidateExp == 0L || candidateExp < currentExp)
                val shouldReplaceToken = when {
                    isAuthoritativeTokenApi -> true
                    isOlderNonAuthoritative -> false
                    !hasAuthoritativeLiveToken && candidateExp >= currentExp -> true
                    !hasAuthoritativeLiveToken && currentExp == 0L -> true
                    candidateExp > currentExp -> true
                    AZAM_CDN_TOKEN == DEFAULT_AZAM_CDN_TOKEN -> true
                    else -> false
                }

                if (shouldReplaceToken) {
                    AZAM_CDN_TOKEN = newToken
                    if (isAuthoritativeTokenApi) {
                        hasAuthoritativeLiveToken = true
                        lastLiveTokenSyncEpochMs = System.currentTimeMillis()
                    }
                }
                if (newHost.startsWith("http", ignoreCase = true)) {
                    AZAM_CDN_HOST = newHost
                }
                AZAM_CDN_EXP = parsedExp
                effectiveTokenExpiryEpochSec = candidateExp.takeIf { it > 0L }
                    ?: (extractJwtExpEpochSeconds(newToken) ?: EXTENDED_TOKEN_EXPIRY_EPOCH_SEC)
                AZAM_CDN_SOURCE = newSource
                cachedBackupApiChannels = cachedBackupApiChannels.map { ch ->
                    val resolvedKeys = resolveClearKeysForChannel(ch)
                    ch.copy(
                        streamUrl = normalizeDashStreamUrl(ch.streamUrl),
                        backupStreamUrl = if (ch.backupStreamUrl.isNotBlank()) normalizeDashStreamUrl(ch.backupStreamUrl) else "",
                        clearKeys = resolvedKeys,
                        encryptionType = if (resolvedKeys.isNotEmpty()) "clearkey" else ch.encryptionType
                    )
                }
                _liveChannelsFlow.value = _liveChannelsFlow.value.map { ch ->
                    val resolvedKeys = resolveClearKeysForChannel(ch)
                    ch.copy(
                        streamUrl = normalizeDashStreamUrl(ch.streamUrl),
                        backupStreamUrl = if (ch.backupStreamUrl.isNotBlank()) normalizeDashStreamUrl(ch.backupStreamUrl) else "",
                        clearKeys = resolvedKeys,
                        encryptionType = if (resolvedKeys.isNotEmpty()) "clearkey" else ch.encryptionType
                    )
                }
                com.example.player.TokenManager.syncStateFromRepository()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Directly applies and persists an authoritative CDN authorization token,
     * updating all stream URLs and ExoPlayer HTTP headers.
     */
    fun applyDirectAuthorizationToken(
        token: String,
        cdnHost: String = AZAM_CDN_HOST,
        source: String = AZAM_CDN_SOURCE,
        expEpochSec: Long? = null
    ): Boolean {
        val trimmed = token.trim()
        if (trimmed.isBlank() || isSupersededOrRevokedToken(trimmed)) return false
        val tokenJson = JSONObject().apply {
            put("token", trimmed)
            put("cdnHost", cdnHost)
            put("source", source)
            if (expEpochSec != null && expEpochSec > 0L) {
                put("exp", expEpochSec)
            }
        }
        return updateCdnAuthorizationToken(tokenJson.toString(), isAuthoritativeTokenApi = true)
    }

    fun mergeFirebaseChannelsWithAzamPriority(remoteChannels: List<LiveChannel>) {
        val activeRemote = remoteChannels.filter { it.enabled && it.published }.map { rem ->
            val remKey = normalizeChannelMatchKey(rem.name)
            val remPath = extractStreamIdentityPath(rem.streamUrl)
            val matchingLocal = channels.find {
                it.id.equals(rem.id, ignoreCase = true) ||
                    it.name.equals(rem.name, ignoreCase = true) ||
                    (remKey.isNotEmpty() && normalizeChannelMatchKey(it.name) == remKey) ||
                    (remPath.isNotEmpty() && extractStreamIdentityPath(it.streamUrl) == remPath)
            }
            val mergedKeys = if (rem.clearKeys.isNotEmpty()) {
                matchingLocal?.clearKeys.orEmpty() + rem.clearKeys
            } else {
                matchingLocal?.clearKeys.orEmpty()
            }
            val rawSafeUrl = if (rem.streamUrl.contains("cinerama.uz/1501", ignoreCase = true) && matchingLocal != null) {
                matchingLocal.streamUrl
            } else {
                rem.streamUrl
            }
            val safeBackupUrl = if (rem.backupStreamUrl.contains("cinerama.uz/1501", ignoreCase = true) || rem.backupStreamUrl.isBlank()) {
                matchingLocal?.backupStreamUrl.orEmpty()
            } else {
                rem.backupStreamUrl
            }
            val normalizedUrl = resolvePlayableAzamManifestUrl(rawSafeUrl)
            val isDash = normalizedUrl.contains(".mpd", ignoreCase = true) ||
                normalizedUrl.contains("/live/eds/", ignoreCase = true)
            val resolvedLogo = rem.thumbnailUrl.trim()
                .ifEmpty { matchingLocal?.thumbnailUrl.orEmpty() }
                .let { candidate ->
                    if (candidate.isNotBlank()) candidate else resolveGuaranteedChannelLogoUrl(rem)
                }
            rem.copy(
                streamUrl = normalizedUrl,
                backupStreamUrl = safeBackupUrl,
                streamFormat = if (isDash) "dash" else rem.streamFormat,
                thumbnailUrl = resolvedLogo,
                encryptionType = if (mergedKeys.isNotEmpty()) "clearkey" else rem.encryptionType,
                clearKeys = mergedKeys
            )
        }
        val azamFirst = channels.filter { it.isAzamPriority }.map { ch ->
            val chKey = normalizeChannelMatchKey(ch.name)
            val matchingRemote = activeRemote.find {
                it.id.equals(ch.id, ignoreCase = true) ||
                    it.name.equals(ch.name.trim(), ignoreCase = true) ||
                    (chKey.isNotEmpty() && normalizeChannelMatchKey(it.name) == chKey)
            }
            val mergedLogo = matchingRemote?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: ch.thumbnailUrl
            val mergedKeys = if (matchingRemote != null && matchingRemote.clearKeys.isNotEmpty()) {
                ch.clearKeys + matchingRemote.clearKeys
            } else {
                ch.clearKeys
            }
            val preferredPrimaryUrl = selectPreferredAzamStreamUrl(
                localUrl = ch.streamUrl,
                remoteOrBackupUrl = matchingRemote?.streamUrl.orEmpty()
            )
            ch.copy(
                streamUrl = preferredPrimaryUrl,
                backupStreamUrl = matchingRemote?.streamUrl?.takeIf { it.isNotBlank() }?.let { resolvePlayableAzamManifestUrl(it) } ?: ch.backupStreamUrl,
                clearKeys = mergedKeys,
                encryptionType = if (mergedKeys.isNotEmpty()) "clearkey" else ch.encryptionType,
                thumbnailUrl = resolveGuaranteedChannelLogoUrl(ch.copy(thumbnailUrl = mergedLogo))
            )
        }
        val remainingLocal = channels.filterNot { it.isAzamPriority }.map { ch ->
            ch.copy(
                streamUrl = resolvePlayableAzamManifestUrl(ch.streamUrl),
                thumbnailUrl = resolveGuaranteedChannelLogoUrl(ch)
            )
        }
        val newRemote = activeRemote.filter { rem ->
            val remKey = normalizeChannelMatchKey(rem.name)
            azamFirst.none {
                it.id.equals(rem.id, ignoreCase = true) ||
                    it.name.equals(rem.name.trim(), ignoreCase = true) ||
                    (remKey.isNotEmpty() && normalizeChannelMatchKey(it.name) == remKey)
            }
        }
        val combinedRemaining = (newRemote + remainingLocal.filter { loc ->
            val locKey = normalizeChannelMatchKey(loc.name)
            newRemote.none {
                it.id == loc.id ||
                    it.name.equals(loc.name, ignoreCase = true) ||
                    (locKey.isNotEmpty() && normalizeChannelMatchKey(it.name) == locKey)
            }
        }).sortedByDescending { it.priorityTier }

        // Strictly order: Azam priority channels (TZ only) -> Tanzania Live TV -> Featured -> Other Live TV
        _liveChannelsFlow.value = mergeWithBackupChannels(azamFirst + combinedRemaining, cachedBackupApiChannels)
            .filter { isChannelAllowedInCurrentRegion(it) }
    }

    fun getCachedBackupApiChannels(): List<LiveChannel> = cachedBackupApiChannels

    /**
     * Returns all known ClearKey `KID -> Key` pairs across all built-in and backup channels.
     */
    fun getAllKnownClearKeys(): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        NeliTvRepository.getGlobalClearKeys().forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) map[k.trim().lowercase()] = v.trim().lowercase()
        }
        cachedBackupApiChannels.forEach { ch ->
            ch.clearKeys.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) map[k.trim().lowercase()] = v.trim().lowercase()
            }
        }
        channels.forEach { ch ->
            ch.clearKeys.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) map.putIfAbsent(k.trim().lowercase(), v.trim().lowercase())
            }
        }
        return map
    }

    /**
     * Resolves the complete ClearKey map for a channel:
     * 1. The channel's own `clearKeys` (or matching backup/built-in channel's `clearKeys`) come first
     *    so `Mp4CencDecryptor.fallbackKeyBytes` is the exact channel key.
     * 2. All other known `KID -> Key` entries follow so any multi-key or switched representation is decrypted by KID.
     */
    fun resolveClearKeysForChannel(channel: LiveChannel): Map<String, String> {
        val primaryMap = LinkedHashMap<String, String>()
        channel.clearKeys.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                primaryMap[k.trim().lowercase()] = v.trim().lowercase()
            }
        }
        val targetKey = normalizeChannelMatchKey(channel.name)
        val targetPath = extractStreamIdentityPath(channel.streamUrl)
        val backupMatch = cachedBackupApiChannels.firstOrNull { cand ->
            cand.id.equals(channel.id, ignoreCase = true) ||
                (targetKey.isNotEmpty() && normalizeChannelMatchKey(cand.name) == targetKey) ||
                (targetPath.isNotEmpty() && extractStreamIdentityPath(cand.streamUrl) == targetPath)
        }
        backupMatch?.clearKeys?.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                primaryMap[k.trim().lowercase()] = v.trim().lowercase()
            }
        }
        val builtInMatch = channels.firstOrNull { loc ->
            loc.id.equals(channel.id, ignoreCase = true) ||
                (targetKey.isNotEmpty() && normalizeChannelMatchKey(loc.name) == targetKey) ||
                (targetPath.isNotEmpty() && extractStreamIdentityPath(loc.streamUrl) == targetPath)
        }
        builtInMatch?.clearKeys?.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank() && !primaryMap.containsKey(k.trim().lowercase())) {
                primaryMap[k.trim().lowercase()] = v.trim().lowercase()
            }
        }
        // If this is a DASH or Azam channel, also include all known KID->Key mappings for KID lookup
        if (primaryMap.isNotEmpty() || channel.isDash || channel.isAzamPriority) {
            getAllKnownClearKeys().forEach { (k, v) ->
                if (!primaryMap.containsKey(k)) {
                    primaryMap[k] = v
                }
            }
        }
        return primaryMap
    }

    /**
     * Returns true for TBC 1, TBC 2, and Tanzania Safari Channel whose live stream links
     * are strictly managed from `nelitv.online` so server link updates take effect automatically.
     */
    fun isServerDrivenTbcChannel(id: String, name: String): Boolean {
        val cleanId = id.trim().lowercase()
        if (cleanId == "tbc_1_live" || cleanId == "tbc_2_live" || cleanId == "tanzania_safari_channel_live") {
            return true
        }
        val key = normalizeChannelMatchKey(name)
        return key == "tbc1" || key == "tbc2" || key == "safari"
    }

    fun normalizeChannelMatchKey(nameOrId: String): String {
        val cleaned = nameOrId.lowercase()
            .replace("tanzania", "")
            .replace("sports", "sport")
            .replace("channel", "")
            .replace("live", "")
            .replace("hd", "")
            .replace("tv", "")
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
        return when (cleaned) {
            "tbcone", "tbc01", "tbc1tz" -> "tbc1"
            "tbctwo", "tbc02", "tbc2tz" -> "tbc2"
            "tbcsafari", "safaritz", "safarichannel" -> "safari"
            else -> cleaned
        }
    }

    private fun extractStreamIdentityPath(url: String): String {
        val base = url.substringBefore("?").trim().lowercase()
        if (base.isEmpty()) return ""
        val liveEdsIdx = base.indexOf("/live/eds/")
        if (liveEdsIdx >= 0) {
            val afterEds = base.substring(liveEdsIdx + "/live/eds/".length)
            val channelDir = afterEds.substringBefore("/").trim()
            if (channelDir.isNotEmpty()) {
                return "/live/eds/$channelDir/dash/$channelDir.mpd"
            }
        }
        val liveIdx = base.indexOf("/live/")
        return if (liveIdx >= 0) base.substring(liveIdx) else base
    }

    private fun extractEmbeddedTokenFromUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val basePath = trimmed.substringBefore("?")
        if (basePath.contains("/tok_", ignoreCase = true)) {
            val tokPart = basePath.substringAfter("/tok_").substringBefore("/").trim()
            if (tokPart.startsWith("eyJ")) {
                return tokPart.replace("%3D", "=", ignoreCase = true)
            }
        }
        val query = trimmed.substringAfter("?", "")
        val queryTok = query.split("&")
            .firstOrNull { it.startsWith("cdntoken=", ignoreCase = true) }
            ?.substringAfter("=")
            ?.trim()
            .orEmpty()
        return queryTok.replace("%3D", "=", ignoreCase = true)
    }

    private fun selectPreferredAzamStreamUrl(localUrl: String, remoteOrBackupUrl: String): String {
        val cleanLocal = localUrl.trim()
        val cleanRemote = remoteOrBackupUrl.trim()
        if (cleanRemote.isEmpty()) return resolvePlayableAzamManifestUrl(cleanLocal)
        if (cleanLocal.isEmpty()) return resolvePlayableAzamManifestUrl(cleanRemote)

        val localHasTokPath = cleanLocal.substringBefore("?").contains("/tok_", ignoreCase = true)
        val remoteHasTokPath = cleanRemote.substringBefore("?").contains("/tok_", ignoreCase = true)
        val localExp = extractJwtExpEpochSeconds(extractEmbeddedTokenFromUrl(cleanLocal)) ?: 0L
        val remoteExp = extractJwtExpEpochSeconds(extractEmbeddedTokenFromUrl(cleanRemote)) ?: 0L

        return when {
            remoteExp > localExp && (remoteHasTokPath || !localHasTokPath) -> resolvePlayableAzamManifestUrl(cleanRemote)
            localHasTokPath && !remoteHasTokPath -> resolvePlayableAzamManifestUrl(cleanLocal)
            localExp >= remoteExp && localExp > 0L -> resolvePlayableAzamManifestUrl(cleanLocal)
            else -> resolvePlayableAzamManifestUrl(cleanRemote)
        }
    }

    /**
     * Converts Azam TV `/live/eds/<Channel>/DASH/<Segment>.mp4` (such as `-init.mp4` segment URLs)
     * into the playable DASH manifest path `/live/eds/<Channel>/DASH/<Channel>.mpd` while preserving
     * any `/tok_<JWT>/` path prefix and `?cdntoken=` query parameters.
     */
    fun resolvePlayableAzamManifestUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        val basePath = trimmed.substringBefore("?")
        val query = trimmed.substringAfter("?", "")

        val rewrittenPath = if (
            basePath.contains("/live/eds/", ignoreCase = true) &&
            basePath.contains("/DASH/", ignoreCase = true) &&
            (basePath.endsWith(".mp4", ignoreCase = true) || basePath.endsWith(".m4s", ignoreCase = true))
        ) {
            val edsIdx = basePath.indexOf("/live/eds/", ignoreCase = true)
            val prefixBeforeEds = basePath.substring(0, edsIdx)
            val afterEds = basePath.substring(edsIdx + "/live/eds/".length)
            val channelDir = afterEds.substringBefore("/").trim()
            if (channelDir.isNotEmpty()) {
                "$prefixBeforeEds/live/eds/$channelDir/DASH/$channelDir.mpd"
            } else {
                basePath
            }
        } else {
            basePath
        }

        val combined = if (query.isNotEmpty()) "$rewrittenPath?$query" else rewrittenPath
        return normalizeDashStreamUrl(combined)
    }

    /**
     * Parses the JSON response from `https://nelitv.online/baynithalex/api/channels`,
     * `https://nelitv.online/baynithalex/api/app`, or `https://nelitv.online/api/v1/content`
     * into [LiveChannel] items, applies any embedded live CDN token/host, and merges them
     * with the active channel catalog.
     */
    fun parseBackupChannelsApiPayload(
        jsonStr: String,
        persistToVault: Boolean = true
    ): List<LiveChannel> {
        val trimmed = jsonStr.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            val itemObjects = mutableListOf<JSONObject>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { itemObjects.add(it) }
                }
            } else if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val nestedData = root.optJSONObject("data")
                    ?: root.optJSONObject("content")
                    ?: root.optJSONObject("result")
                val cdnObj = root.optJSONObject("cdn") ?: nestedData?.optJSONObject("cdn")

                // Extract & apply embedded live CDN token/host/provider/exp from root, data, or cdn object
                val tokenCarrier = when {
                    root.optString("token").isNotBlank() || root.optString("cdnToken").isNotBlank() || root.optString("cdntoken").isNotBlank() -> root
                    nestedData != null && (nestedData.optString("token").isNotBlank() || nestedData.optString("cdnToken").isNotBlank() || nestedData.optString("cdntoken").isNotBlank()) -> nestedData
                    cdnObj != null && (cdnObj.optString("token").isNotBlank() || cdnObj.optString("cdnToken").isNotBlank() || cdnObj.optString("cdntoken").isNotBlank()) -> cdnObj
                    else -> null
                }
                if (tokenCarrier != null) {
                    val embeddedToken = tokenCarrier.optString("token")
                        .ifBlank { tokenCarrier.optString("cdnToken") }
                        .ifBlank { tokenCarrier.optString("cdntoken") }
                    if (embeddedToken.isNotBlank() && !isJwtTokenExpired(embeddedToken)) {
                        val tokenPayload = JSONObject().apply {
                            put("token", embeddedToken)
                            val host = tokenCarrier.optString("cdnHost")
                                .ifBlank { root.optString("cdnHost") }
                                .ifBlank { nestedData?.optString("cdnHost").orEmpty() }
                            if (host.isNotBlank()) put("cdnHost", host)
                            val provider = tokenCarrier.optString("provider")
                                .ifBlank { tokenCarrier.optString("primaryProvider") }
                                .ifBlank { root.optString("provider") }
                                .ifBlank { root.optString("primaryProvider") }
                            if (provider.isNotBlank()) put("provider", provider)
                            val source = tokenCarrier.optString("source")
                                .ifBlank { root.optString("source") }
                            if (source.isNotBlank()) put("source", source)
                            val exp = tokenCarrier.optLong("exp", root.optLong("exp", 0L))
                            if (exp > 0L) put("exp", exp)
                        }
                        updateCdnAuthorizationToken(tokenPayload.toString(), isAuthoritativeTokenApi = true)
                    }
                }

                // Update dynamic endpoints if the NeliTV server payload advertises them
                val endpointsObj = root.optJSONObject("endpoints") ?: nestedData?.optJSONObject("endpoints")
                if (endpointsObj != null) {
                    val advertisedTokenUrl = endpointsObj.optString("cdnToken").trim()
                    if (advertisedTokenUrl.startsWith("http", ignoreCase = true)) {
                        AZAM_TOKEN_ENDPOINT_URL = advertisedTokenUrl
                    }
                    val advertisedChannelsUrl = endpointsObj.optString("channels").trim()
                    if (advertisedChannelsUrl.startsWith("http", ignoreCase = true)) {
                        CHANNELS_BACKUP_API_URL = advertisedChannelsUrl
                    }
                }

                val arrayKeys = listOf("channels", "liveChannels", "tvChannels", "data", "items", "results", "streams", "list")
                var foundArray = false
                for (container in listOfNotNull(root, nestedData)) {
                    for (key in arrayKeys) {
                        val arr = container.optJSONArray(key)
                        if (arr != null) {
                            foundArray = true
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { itemObjects.add(it) }
                            }
                            break
                        }
                    }
                    if (foundArray) break
                }
                if (!foundArray) {
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == "endpoints" || k == "cdn" || k == "meta" || k == "config") continue
                        val childObj = root.optJSONObject(k)
                        if (childObj != null && (childObj.has("streamUrl") || childObj.has("url") || childObj.has("stream") || childObj.has("name"))) {
                            if (!childObj.has("id")) {
                                childObj.put("id", k)
                            }
                            itemObjects.add(childObj)
                        }
                    }
                }
            }

            val parsed = itemObjects.mapIndexedNotNull { index, obj ->
                parseSingleBackupChannelObject(obj, index)
            }
            if (parsed.isNotEmpty()) {
                cachedBackupApiChannels = NeliTvRepository.mergeServerChannelLists(
                    primary = parsed,
                    supplementary = cachedBackupApiChannels
                )
                refreshLiveChannels()
                if (persistToVault) {
                    com.example.player.NeliLocalStreamEngine.saveServerChannelsJsonToVault(trimmed)
                }
            }
            parsed
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun resetBackupChannelsForTesting() {
        cachedBackupApiChannels = emptyList()
        _liveChannelsFlow.value = getPrioritizedAllChannels(channels)
    }

    /**
     * Parses a DStv / Showmax / Linear EPG schedule payload (`total`, `count`, `page`, `items`)
     * into [ChannelScheduleEvent] items and attaches them to the matching [LiveChannel] by `channel_tag` or `main_title`.
     */
    fun parseChannelSchedulePayload(jsonStr: String): List<ChannelScheduleEvent> {
        val trimmed = jsonStr.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            val itemObjects = mutableListOf<JSONObject>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { itemObjects.add(it) }
                }
            } else if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val itemsArr = root.optJSONArray("items")
                    ?: root.optJSONArray("schedule")
                    ?: root.optJSONArray("events")
                    ?: root.optJSONArray("data")
                if (itemsArr != null) {
                    for (i in 0 until itemsArr.length()) {
                        itemsArr.optJSONObject(i)?.let { itemObjects.add(it) }
                    }
                } else if (root.has("main_title") || root.has("channel_tag") || root.has("schedule_id")) {
                    itemObjects.add(root)
                }
            }

            val events = itemObjects.mapNotNull { obj ->
                val id = obj.optString("id").trim()
                val adRequestObj = obj.optJSONObject("ad_request")
                val acpObj = adRequestObj?.optJSONObject("acp")
                val mainTitle = obj.optString("main_title")
                    .ifBlank { acpObj?.optString("title").orEmpty() }
                    .ifBlank { obj.optString("title") }
                    .trim()
                val channelTag = obj.optString("channel_tag").trim()
                if (id.isEmpty() && mainTitle.isEmpty() && channelTag.isEmpty()) return@mapNotNull null

                val genresList = mutableListOf<String>()
                val genresArr = obj.optJSONArray("genres")
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotEmpty()) genresList.add(g)
                    }
                }
                val timeShiftObj = obj.optJSONObject("time_shift_stream")
                val featuresObj = obj.optJSONObject("features")

                ChannelScheduleEvent(
                    id = id.ifEmpty { "${channelTag}_${obj.optString("schedule_id")}" },
                    genRef = obj.optString("gen_ref"),
                    correlationId = obj.optString("correlation_id"),
                    correlationGroupId = obj.optString("correlation_group_id"),
                    mainTitle = mainTitle.ifEmpty { channelTag },
                    episodeTitle = obj.optString("episode_title"),
                    synopsis = obj.optString("synopsis"),
                    seasonNumber = obj.optString("season_number", "0"),
                    episodeNumber = obj.optString("episode_number", "0"),
                    live = obj.optBoolean("live", false),
                    startDateTime = obj.optString("start_date_time"),
                    endDateTime = obj.optString("end_date_time"),
                    duration = obj.optString("duration"),
                    maturityClassification = obj.optString("maturity_classification"),
                    rating = obj.optString("rating"),
                    ratingSummary = obj.optString("rating_summary"),
                    year = obj.optInt("year", 0),
                    genres = genresList,
                    channelTag = channelTag,
                    blockStream = obj.optBoolean("block_stream", false),
                    scheduleId = obj.optString("schedule_id"),
                    product = acpObj?.optString("product").orEmpty(),
                    scheduling = acpObj?.optString("scheduling").orEmpty(),
                    packages = acpObj?.optString("package").orEmpty(),
                    pulseHost = adRequestObj?.optString("pulse_host").orEmpty(),
                    timeShiftDashUrl = timeShiftObj?.optString("dash").orEmpty(),
                    timeShiftHlsUrl = timeShiftObj?.optString("hls").orEmpty(),
                    timeShiftMssUrl = timeShiftObj?.optString("mss").orEmpty(),
                    streamable = featuresObj?.optBoolean("streamable", true) ?: true,
                    recordable = featuresObj?.optBoolean("recordable", false) ?: false,
                    allowPastEventRewatch = featuresObj?.optBoolean("allowPastEventRewatch", false) ?: false,
                    previousEventId = obj.optString("previous_event_id"),
                    nextEventId = obj.optString("next_event_id"),
                    restricted = obj.optBoolean("restricted", false),
                    ageRestriction = obj.optInt("age_restriction", 0)
                )
            }

            if (events.isNotEmpty()) {
                val first = events.first()
                val updatedChannels = _liveChannelsFlow.value.map { ch ->
                    val matchesTag = first.channelTag.isNotEmpty() &&
                        (ch.channelTag.equals(first.channelTag, ignoreCase = true) ||
                            ch.id.startsWith(first.channelTag, ignoreCase = true))
                    val matchesTitle = first.mainTitle.isNotEmpty() &&
                        ch.name.equals(first.mainTitle, ignoreCase = true)
                    if (matchesTag || matchesTitle) {
                        val timeShiftStream = events.firstNotNullOfOrNull { ev ->
                            ev.timeShiftDashUrl.ifBlank { ev.timeShiftHlsUrl }
                                .ifBlank { ev.timeShiftMssUrl }
                                .takeIf { it.isNotBlank() }
                        }
                        ch.copy(
                            description = first.synopsis.ifBlank { ch.description },
                            channelTag = first.channelTag.ifBlank { ch.channelTag },
                            rating = first.rating.ifBlank { ch.rating },
                            streamUrl = timeShiftStream ?: ch.streamUrl,
                            scheduleEvents = events
                        )
                    } else {
                        ch
                    }
                }
                _liveChannelsFlow.value = updatedChannels
            }
            events
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseSingleBackupChannelObject(obj: JSONObject, index: Int): LiveChannel? {
        val adRequestObj = obj.optJSONObject("ad_request")
        val acpObj = adRequestObj?.optJSONObject("acp")
        val name = obj.optString("name")
            .ifBlank { obj.optString("title") }
            .ifBlank { obj.optString("main_title") }
            .ifBlank { acpObj?.optString("title").orEmpty() }
            .ifBlank { obj.optString("channelName") }
            .ifBlank { obj.optString("channel_name") }
            .ifBlank { obj.optString("label") }
            .trim()

        val timeShiftObj = obj.optJSONObject("time_shift_stream")
        val rawUrl = obj.optString("streamUrl")
            .ifBlank { obj.optString("stream_url") }
            .ifBlank { obj.optString("url") }
            .ifBlank { obj.optString("manifestUrl") }
            .ifBlank { obj.optString("manifest_url") }
            .ifBlank { obj.optString("mpdUrl") }
            .ifBlank { obj.optString("mpd") }
            .ifBlank { obj.optString("dashUrl") }
            .ifBlank { obj.optString("hlsUrl") }
            .ifBlank { obj.optString("m3u8Url") }
            .ifBlank { obj.optString("m3u8") }
            .ifBlank { obj.optString("playUrl") }
            .ifBlank { obj.optString("src") }
            .ifBlank { obj.optString("stream") }
            .ifBlank { obj.optString("link") }
            .ifBlank { obj.optString("embedUrl") }
            .ifBlank { obj.optString("embed_url") }
            .ifBlank { obj.optString("playerUrl") }
            .ifBlank { timeShiftObj?.optString("dash").orEmpty() }
            .ifBlank { timeShiftObj?.optString("hls").orEmpty() }
            .ifBlank { timeShiftObj?.optString("mss").orEmpty() }
            .trim()
            .let { url ->
                if (url.startsWith("/")) "$NELITV_SERVER_BASE_URL$url" else url
            }

        if (name.isBlank() || rawUrl.isBlank()) return null

        val rawBackupUrl = obj.optString("backupStreamUrl")
            .ifBlank { obj.optString("backup_url") }
            .ifBlank { obj.optString("backupUrl") }
            .ifBlank { obj.optString("fallbackUrl") }
            .ifBlank { obj.optString("altUrl") }
            .ifBlank { obj.optString("proxyUrl") }
            .trim()
            .let { url ->
                if (url.startsWith("/")) "$NELITV_SERVER_BASE_URL$url" else url
            }

        val clearKeysMap = extractClearKeysMapFromChannelJson(obj)
        val normalizedUrl = resolvePlayableAzamManifestUrl(rawUrl)
        val normalizedBackupUrl = if (rawBackupUrl.isNotBlank()) {
            resolvePlayableAzamManifestUrl(rawBackupUrl)
        } else {
            ""
        }

        val matchingLocal = channels.find {
            it.name.equals(name, ignoreCase = true) ||
                normalizeChannelMatchKey(it.name) == normalizeChannelMatchKey(name) ||
                (extractStreamIdentityPath(it.streamUrl).isNotEmpty() &&
                    extractStreamIdentityPath(it.streamUrl) == extractStreamIdentityPath(normalizedUrl))
        }

        val rawId = obj.optString("id")
            .ifBlank { obj.optString("_id") }
            .ifBlank { obj.optString("channelId") }
            .ifBlank { obj.optString("channel_id") }
            .ifBlank { obj.optString("slug") }
            .ifBlank { matchingLocal?.id.orEmpty() }
            .ifBlank {
                "backup_ch_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}_$index"
            }

        val rawLogo = obj.optString("thumbnailUrl")
            .ifBlank { obj.optString("logoUrl") }
            .ifBlank { obj.optString("logo_url") }
            .ifBlank { obj.optString("logo") }
            .ifBlank { obj.optString("icon") }
            .ifBlank { obj.optString("image") }
            .ifBlank { obj.optString("posterUrl") }
            .ifBlank { obj.optString("thumbnail") }
            .ifBlank { obj.optString("tvgLogo") }
            .ifBlank { obj.optString("tvg_logo") }
            .ifBlank { matchingLocal?.thumbnailUrl.orEmpty() }
            .trim()
            .let { logo ->
                if (logo.startsWith("/")) "$NELITV_SERVER_BASE_URL$logo" else logo
            }

        val categories = extractCategoriesFromChannelJson(obj, name, matchingLocal?.categories.orEmpty())
        val finalClearKeys = if (clearKeysMap.isNotEmpty()) clearKeysMap else matchingLocal?.clearKeys.orEmpty()
        val declaredFormat = obj.optString("streamFormat")
            .ifBlank { obj.optString("stream_format") }
            .ifBlank { obj.optString("format") }
            .ifBlank { obj.optString("playerType") }
            .trim()
            .lowercase()
        val isEmbedded = declaredFormat == "embedded" || declaredFormat == "embed" || declaredFormat == "iframe" ||
            normalizedUrl.contains("/embed/", ignoreCase = true)
        val isMp4 = declaredFormat == "mp4" || normalizedUrl.substringBefore("?").endsWith(".mp4", ignoreCase = true)
        val isDash = !isEmbedded && !isMp4 && (
            declaredFormat == "dash" || declaredFormat == "mpd" ||
                normalizedUrl.contains(".mpd", ignoreCase = true) ||
                normalizedUrl.contains("azamtvltd.co.tz", ignoreCase = true) ||
                normalizedUrl.contains("/live/eds/", ignoreCase = true)
            )
        val resolvedFormat = when {
            isEmbedded -> "embedded"
            isMp4 -> "mp4"
            isDash -> "dash"
            else -> "hls"
        }

        val isAzam = normalizedUrl.contains("azamtvltd.co.tz", ignoreCase = true) ||
            normalizedUrl.contains("cdntoken=", ignoreCase = true) ||
            normalizedUrl.contains("/live/eds/", ignoreCase = true) ||
            matchingLocal?.isAzamPriority == true

        val country = obj.optString("country").ifBlank { matchingLocal?.country ?: "Tanzania" }
        val description = obj.optString("description")
            .ifBlank { obj.optString("synopsis") }
            .ifBlank { obj.optString("tagline") }
            .ifBlank { matchingLocal?.description.orEmpty() }
            .ifBlank { "${categories.firstOrNull() ?: "Live TV"} • $country" }
        val channelTag = obj.optString("channel_tag").ifBlank { matchingLocal?.channelTag.orEmpty() }
        val rating = obj.optString("rating").ifBlank { matchingLocal?.rating.orEmpty() }

        val provisional = LiveChannel(
            id = rawId,
            name = name,
            description = description,
            streamUrl = normalizedUrl,
            backupStreamUrl = normalizedBackupUrl,
            streamFormat = resolvedFormat,
            thumbnailUrl = rawLogo,
            categories = categories,
            language = obj.optString("language").ifBlank { matchingLocal?.language ?: "sw" },
            country = country,
            featured = obj.optBoolean("featured", obj.optBoolean("isFeatured", matchingLocal?.featured ?: isAzam)),
            encryptionType = if (finalClearKeys.isNotEmpty()) "clearkey" else "none",
            clearKeys = finalClearKeys,
            enabled = obj.optBoolean("enabled", true),
            published = obj.optBoolean("published", true),
            channelTag = channelTag,
            rating = rating
        )
        val guaranteedLogo = if (rawLogo.isNotBlank()) rawLogo else resolveGuaranteedChannelLogoUrl(provisional)
        return provisional.copy(thumbnailUrl = guaranteedLogo)
    }

    private fun extractClearKeysMapFromChannelJson(obj: JSONObject): Map<String, String> {
        val result = mutableMapOf<String, String>()

        fun parseColonPair(pairStr: String) {
            val clean = pairStr.trim()
            if (clean.contains(":") && !clean.startsWith("{") && !clean.startsWith("http", ignoreCase = true)) {
                val kid = clean.substringBefore(":").trim()
                val key = clean.substringAfter(":").trim()
                if (kid.isNotEmpty() && key.isNotEmpty()) {
                    result[kid] = key
                }
            }
        }

        parseColonPair(obj.optString("clearKey"))
        parseColonPair(obj.optString("clear_key"))
        parseColonPair(obj.optString("drmKey"))
        parseColonPair(obj.optString("drm_key"))
        parseColonPair(obj.optString("key"))

        val directKid = obj.optString("kid")
            .ifBlank { obj.optString("keyId") }
            .ifBlank { obj.optString("key_id") }
            .trim()
        val directKey = obj.optString("keyValue")
            .ifBlank { obj.optString("key_value") }
            .ifBlank { obj.optString("k") }
            .ifBlank {
                val k = obj.optString("key").trim()
                if (!k.contains(":")) k else ""
            }
            .trim()
        if (directKid.isNotEmpty() && directKey.isNotEmpty()) {
            result[directKid] = directKey
        }

        val mapFields = listOf("clearKeys", "clear_keys", "keys", "drm", "clearKey", "clearkey")
        for (field in mapFields) {
            val nested = obj.optJSONObject(field) ?: continue
            parseColonPair(nested.optString("clearKey"))
            parseColonPair(nested.optString("key"))

            val nestedKid = nested.optString("kid")
                .ifBlank { nested.optString("keyId") }
                .ifBlank { nested.optString("key_id") }
                .trim()
            val nestedKey = nested.optString("keyValue")
                .ifBlank { nested.optString("key") }
                .ifBlank { nested.optString("k") }
                .ifBlank { nested.optString("value") }
                .trim()
            if (nestedKid.isNotEmpty() && nestedKey.isNotEmpty() && !nestedKey.contains(":")) {
                result[nestedKid] = nestedKey
            }

            val innerKeysObj = nested.optJSONObject("clearKeys") ?: nested.optJSONObject("keys") ?: nested
            val keysIter = innerKeysObj.keys()
            while (keysIter.hasNext()) {
                val k = keysIter.next()
                if (k.length >= 16 && k !in listOf("type", "scheme", "licenseUrl", "clearKey", "keyId")) {
                    val v = innerKeysObj.optString(k).trim()
                    if (v.length >= 16) {
                        result[k] = v
                    }
                }
            }
        }
        return result
    }

    private fun extractCategoriesFromChannelJson(
        obj: JSONObject,
        name: String,
        fallbackCategories: List<String>
    ): List<String> {
        val list = mutableListOf<String>()
        val arr = obj.optJSONArray("categories")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotEmpty()) list.add(item)
            }
        }
        val singleCat = obj.optString("category")
            .ifBlank { obj.optString("group") }
            .ifBlank { obj.optString("genre") }
            .ifBlank { obj.optString("type") }
            .trim()
        if (singleCat.isNotEmpty() && list.none { it.equals(singleCat, ignoreCase = true) }) {
            list.add(singleCat)
        }
        if (list.isNotEmpty()) return list
        if (fallbackCategories.isNotEmpty()) return fallbackCategories

        val lower = name.lowercase()
        return when {
            lower.contains("sport") || lower.contains("arena") || lower.contains("espn") || lower.contains("tbc 2") -> listOf("Sports")
            lower.contains("news") || lower.contains("bbc") || lower.contains("jazeera") || lower.contains("cnn") -> listOf("News")
            lower.contains("sinema") || lower.contains("movie") || lower.contains("action") || lower.contains("film") -> listOf("Movies")
            lower.contains("kid") || lower.contains("cartoon") || lower.contains("baby") || lower.contains("nick") -> listOf("Kids")
            lower.contains("music") || lower.contains("trace") || lower.contains("mtv") || lower.contains("wasafi") -> listOf("Music")
            lower.contains("wild") || lower.contains("nat geo") || lower.contains("discovery") || lower.contains("history") -> listOf("Documentary")
            else -> listOf("Entertainment")
        }
    }

    /**
     * Merges primary channels (already in app / Firebase) with backup channels from `https://streamzone.fun/api/channels`.
     * - Channels already in the app keep their primary entry and receive `backupStreamUrl` (and any missing ClearKeys/logo)
     *   from the backup API so the player can seamlessly fail over if needed.
     * - Any extra channels in `https://streamzone.fun/api/channels` not yet in the primary list are added as well.
     */
    fun mergeWithBackupChannels(
        primaryChannels: List<LiveChannel>,
        backupChannels: List<LiveChannel> = cachedBackupApiChannels
    ): List<LiveChannel> {
        if (backupChannels.isEmpty()) return primaryChannels

        val backupById = backupChannels.associateBy { it.id.lowercase() }
        val backupByPath = backupChannels
            .filter { extractStreamIdentityPath(it.streamUrl).isNotEmpty() }
            .associateBy { extractStreamIdentityPath(it.streamUrl) }
        val backupByKey = backupChannels
            .filter { normalizeChannelMatchKey(it.name).isNotEmpty() }
            .associateBy { normalizeChannelMatchKey(it.name) }

        val matchedBackupIds = mutableSetOf<String>()

        val enrichedPrimary = primaryChannels.map { primary ->
            val primaryKey = normalizeChannelMatchKey(primary.name)
            val primaryPath = extractStreamIdentityPath(primary.streamUrl)
            val matchedBackup = backupById[primary.id.lowercase()]
                ?: (if (primaryKey.isNotEmpty()) backupByKey[primaryKey] else null)
                ?: (if (primaryPath.isNotEmpty()) {
                    backupByPath[primaryPath]?.takeIf { candidate ->
                        val candKey = normalizeChannelMatchKey(candidate.name)
                        candKey.isNotEmpty() && candKey == primaryKey
                    }
                } else null)

            if (matchedBackup != null) {
                matchedBackupIds.add(matchedBackup.id)
                if (primary.isEmbedded || (USE_TEMPORARY_FREE_TZ_SPORTS_STREAMS_FOR_AZAM && primary.isAzam)) {
                    return@map primary
                }
                val isServerDrivenTbc = isServerDrivenTbcChannel(primary.id, primary.name)
                // nelitv.online server streamUrl, streamFormat, and ClearKeys update channels dynamically,
                // while guarding against verified dead, SSL-broken, video-only, or degraded upstream links.
                // TBC 1, TBC 2, and Tanzania Safari Channel ALWAYS trust the nelitv.online server link directly.
                val serverUrlBlocked = !isServerDrivenTbc &&
                    isKnownBrokenOrDegradedServerUrl(matchedBackup.streamUrl, primary.name)
                val rawServerPrimary = if (serverUrlBlocked && primary.streamUrl.isNotBlank()) {
                    primary.streamUrl
                } else {
                    matchedBackup.streamUrl
                }
                val serverPrimaryUrl = resolvePlayableAzamManifestUrl(rawServerPrimary)
                    .ifBlank { resolvePlayableAzamManifestUrl(primary.streamUrl) }
                val rawServerBackup = matchedBackup.backupStreamUrl
                    .takeIf { it.isNotBlank() && (isServerDrivenTbc || !isKnownBrokenOrDegradedServerUrl(it, primary.name)) }
                val serverBackupUrl = rawServerBackup
                    ?.let { resolvePlayableAzamManifestUrl(it) }
                    ?.ifBlank { null }
                    ?: if (isServerDrivenTbc && serverPrimaryUrl.isNotBlank()) {
                        matchedBackup.proxyStreamUrl.ifBlank { NeliTvRepository.buildProxyStreamUrl(serverPrimaryUrl) }
                    } else {
                        resolvePlayableAzamManifestUrl(primary.streamUrl)
                            .takeIf { it.isNotBlank() && it != serverPrimaryUrl }
                            ?: primary.backupStreamUrl.takeIf { it.isNotBlank() }
                            ?: resolvePlayableAzamManifestUrl(primary.streamUrl)
                    }
                val resolvedProxyUrl = matchedBackup.proxyStreamUrl.ifBlank {
                    if (isServerDrivenTbc && serverPrimaryUrl.isNotBlank()) {
                        NeliTvRepository.buildProxyStreamUrl(serverPrimaryUrl)
                    } else {
                        primary.proxyStreamUrl
                    }
                }
                // Server ClearKeys take priority over hardcoded APK keys (right-hand map wins in Kotlin +)
                val mergedClearKeys = resolveClearKeysForChannel(
                    primary.copy(clearKeys = primary.clearKeys + matchedBackup.clearKeys)
                )
                val resolvedFormat = if (serverUrlBlocked) {
                    primary.streamFormat
                } else {
                    matchedBackup.streamFormat.ifBlank { primary.streamFormat }
                }
                primary.copy(
                    slug = matchedBackup.slug.ifBlank { primary.slug },
                    streamUrl = serverPrimaryUrl,
                    backupStreamUrl = serverBackupUrl,
                    proxyStreamUrl = resolvedProxyUrl,
                    embedUrl = matchedBackup.embedUrl.ifBlank { primary.embedUrl },
                    streamFormat = resolvedFormat,
                    clearKeys = mergedClearKeys,
                    encryptionType = when {
                        matchedBackup.isWidevine -> "widevine"
                        mergedClearKeys.isNotEmpty() -> "clearkey"
                        else -> matchedBackup.encryptionType
                    },
                    thumbnailUrl = primary.thumbnailUrl.ifBlank { matchedBackup.thumbnailUrl },
                    enabled = matchedBackup.enabled,
                    published = matchedBackup.published,
                    isAzam = matchedBackup.isAzam || primary.isAzam,
                    currentProgram = matchedBackup.currentProgram.ifBlank { primary.currentProgram },
                    nextProgram = matchedBackup.nextProgram.ifBlank { primary.nextProgram },
                    isFromNeliTvServer = matchedBackup.isFromNeliTvServer || primary.isFromNeliTvServer,
                    streamZoneProvider = matchedBackup.streamZoneProvider.ifBlank { primary.streamZoneProvider },
                    streamZoneProviderChannelId = matchedBackup.streamZoneProviderChannelId.ifBlank { primary.streamZoneProviderChannelId },
                    widevineLicenseUrl = matchedBackup.widevineLicenseUrl.ifBlank { primary.widevineLicenseUrl },
                    widevineAuthToken = matchedBackup.widevineAuthToken.ifBlank { primary.widevineAuthToken }
                )
            } else {
                val resolvedKeys = resolveClearKeysForChannel(primary)
                if (resolvedKeys.isNotEmpty() && primary.clearKeys.isEmpty()) {
                    primary.copy(
                        clearKeys = resolvedKeys,
                        encryptionType = "clearkey"
                    )
                } else {
                    primary
                }
            }
        }

        val existingKeys = enrichedPrimary.map { normalizeChannelMatchKey(it.name) }.toSet()
        val existingPaths = enrichedPrimary.map { extractStreamIdentityPath(it.streamUrl) }
            .filter { it.isNotEmpty() }
            .toSet()

        val extraBackupChannels = backupChannels.filter { backup ->
            val key = normalizeChannelMatchKey(backup.name)
            val path = extractStreamIdentityPath(backup.streamUrl)
            backup.id !in matchedBackupIds &&
                (key.isEmpty() || key !in existingKeys) &&
                (path.isEmpty() || path !in existingPaths)
        }.sortedByDescending { it.priorityTier }

        return enrichedPrimary + extraBackupChannels
    }

    /**
     * Guards verified built-in Live TV channels from being overwritten at runtime by server URLs
     * that are known to fail TLS verification, return HTTP 403 on segments, drop audio tracks,
     * or embed short-lived session paths when a permanent fast master manifest is already configured.
     */
    private fun isKnownBrokenOrDegradedServerUrl(url: String, channelName: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return true
        if (lower.contains("cinerama.uz/1501") ||
            lower.contains("live20.bozztv.com") ||
            lower.contains("barinaslive1.boldmss.com") ||
            lower.contains("nowhls.wns.live") ||
            lower.contains("live-pv-ta.amazon.fastly-edge.com") ||
            lower.contains("cdn4.skygo.mn/live/disk1/cbeebies") ||
            lower.contains("/tracks-v1/index.fmp4.m3u8") ||
            lower.contains("rpn.bozztv.com") ||
            lower.contains("tvsen6.aynaott.com") ||
            lower.contains("mumbai-edge.smartplaytv.in") ||
            lower.contains("/ts-eu-w1-n2/playlist/") ||
            lower.contains("directes-tv-int.3catdirectes.cat")
        ) {
            return true
        }
        val nameLower = channelName.trim().lowercase()
        if (nameLower.contains("baby tv") && lower.contains("gospelcartoon")) {
            return true
        }
        return false
    }

    /**
     * Guards against cross-channel failover contamination (e.g., Azam Sport 1 shifting to a beIN Sports
     * stream when a backup or cached URL belongs to a completely different broadcaster).
     */
    fun isCompatibleBackupStreamForChannel(channel: LiveChannel, candidateUrl: String): Boolean {
        val cleanUrl = candidateUrl.trim().lowercase()
        if (cleanUrl.isBlank()) return false
        val nameKey = normalizeChannelMatchKey(channel.name)
        val idLower = channel.id.lowercase()

        // Never route a non-beIN channel to a beIN Sports stream
        val isBeinUrl = cleanUrl.contains("bein-xtra") || cleanUrl.contains("bein.amagi") || cleanUrl.contains("/bein")
        val isBeinChannel = nameKey.contains("bein") || idLower.contains("bein")
        if (isBeinUrl && !isBeinChannel) return false

        // Never route an Azam channel to unrelated third-party FAST/Pluto/Amagi/TNT streams
        val isAzamChannel = channel.isAzam || nameKey.contains("azam") || nameKey.contains("sinemazetu") || idLower.contains("azam")
        if (isAzamChannel) {
            if (cleanUrl.contains("amagi.tv") ||
                cleanUrl.contains("jmp2.uk") ||
                cleanUrl.contains("espn") ||
                cleanUrl.contains("africa24") ||
                cleanUrl.contains("france24") ||
                cleanUrl.contains("dwstream")
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Finds a matching backup channel from `https://streamzone.fun/api/channels` (or built-in fallback)
     * when a channel stream encounters an error during playback.
     */
    fun findBackupChannelFor(channel: LiveChannel): LiveChannel? {
        val targetKey = normalizeChannelMatchKey(channel.name)
        val targetPath = extractStreamIdentityPath(channel.streamUrl)

        val candidate = cachedBackupApiChannels.firstOrNull { candidate ->
            candidate.id.equals(channel.id, ignoreCase = true) ||
                (targetKey.isNotEmpty() && normalizeChannelMatchKey(candidate.name) == targetKey) ||
                (targetPath.isNotEmpty() && extractStreamIdentityPath(candidate.streamUrl) == targetPath)
        } ?: channels.firstOrNull { builtIn ->
            builtIn.id.equals(channel.id, ignoreCase = true) ||
                (targetKey.isNotEmpty() && normalizeChannelMatchKey(builtIn.name) == targetKey)
        }
        if (candidate == null) return null
        val safeStream = candidate.streamUrl.takeIf { isCompatibleBackupStreamForChannel(channel, it) }.orEmpty()
        val safeBackup = candidate.backupStreamUrl.takeIf { isCompatibleBackupStreamForChannel(channel, it) }.orEmpty()
        if (safeStream.isBlank() && safeBackup.isBlank()) return null
        return candidate.copy(streamUrl = safeStream, backupStreamUrl = safeBackup)
    }

    /**
     * Returns true if the given JWT token has an `exp` claim that is already expired (or within 60s of expiry).
     * Permanent tokens (`neverExpires == true` or `exp >= 2_500_000_000L`) are NEVER considered expired.
     */
    fun isJwtTokenExpired(jwtToken: String, nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        val clean = jwtToken.trim()
        if (clean.isEmpty()) return true
        val exp = extractJwtExpEpochSeconds(clean) ?: return false
        if (exp >= NeliTvRepository.PERMANENT_EXP_THRESHOLD_SEC) return false
        return exp <= (nowEpochSec + 60L)
    }

    /**
     * Returns true if the active [AZAM_CDN_TOKEN] is expired and needs a fresh live token sync.
     */
    fun isActiveTokenExpired(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean {
        if (AZAM_CDN_NEVER_EXPIRES || NeliTvRepository.isCurrentTokenPermanent()) return false
        if ((AZAM_CDN_EXP ?: 0L) >= NeliTvRepository.PERMANENT_EXP_THRESHOLD_SEC) return false
        return isJwtTokenExpired(AZAM_CDN_TOKEN, nowEpochSec)
    }

    /**
     * Returns true if the active [AZAM_CDN_TOKEN] is already expired or will expire within [leadSeconds].
     * Always returns false when the server reports a permanent token (`neverExpires == true` or `exp >= 2_500_000_000L`).
     */
    fun isActiveTokenExpiringSoon(
        leadSeconds: Long = 600L,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        if (AZAM_CDN_NEVER_EXPIRES || NeliTvRepository.isCurrentTokenPermanent()) return false
        val clean = AZAM_CDN_TOKEN.trim()
        if (clean.isEmpty() || isSupersededOrRevokedToken(clean)) return true
        val exp = extractJwtExpEpochSeconds(clean) ?: effectiveTokenExpiryEpochSec.takeIf { it > 0L } ?: return false
        if (exp >= NeliTvRepository.PERMANENT_EXP_THRESHOLD_SEC) return false
        return exp <= (nowEpochSec + leadSeconds.coerceAtLeast(60L))
    }

    /**
     * Returns true if [candidateToken] should be replaced by [AZAM_CDN_TOKEN] because it is revoked,
     * expired, or older than the currently synced active CDN token.
     */
    fun isTokenExpiredOrOlderThanActive(
        candidateToken: String,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        val clean = candidateToken.trim()
        if (clean.isEmpty() || isSupersededOrRevokedToken(clean)) return true
        val activeToken = AZAM_CDN_TOKEN.trim()
        if (activeToken.isEmpty() || clean == activeToken) return false

        val candidateExp = extractJwtExpEpochSeconds(clean)
        val activeExp = extractJwtExpEpochSeconds(activeToken)

        if (candidateExp != null && candidateExp <= (nowEpochSec + 60L)) {
            return true
        }
        if (activeExp != null && candidateExp != null && activeExp > candidateExp) {
            return true
        }
        if (hasAuthoritativeLiveToken && activeToken != DEFAULT_AZAM_CDN_TOKEN) {
            return true
        }
        return false
    }

    /**
     * Resolves the exact channel-specific token for an Azam CDN `/live/eds/<ChannelDir>/` stream path.
     * Always prioritizes the active dynamic CDN token fetched from https://streamzone.fun/api/cdn-token
     * whenever a live token is active or the channel's built-in token is expired.
     */
    fun resolveChannelSpecificToken(urlOrPath: String): String {
        if (hasAuthoritativeLiveToken && AZAM_CDN_TOKEN.isNotBlank() && AZAM_CDN_TOKEN != DEFAULT_AZAM_CDN_TOKEN) {
            return AZAM_CDN_TOKEN
        }
        val lower = urlOrPath.lowercase()
        val builtInChannelToken = when {
            lower.contains("/azamsport1/") -> AZAM_SPORT_1_TOKEN
            lower.contains("/azamsport2/") -> AZAM_SPORT_2_TOKEN
            lower.contains("/azamsport3/") -> AZAM_SPORT_3_TOKEN
            lower.contains("/azamsport4/") -> AZAM_SPORT_4_TOKEN
            lower.contains("/azamsport5/") -> AZAM_SPORT_5_TOKEN
            lower.contains("/azamone/") -> AZAM_ONE_TOKEN
            lower.contains("/azamtwo/") -> AZAM_TWO_TOKEN
            lower.contains("/sinemazetu/") -> SINEMA_ZETU_TOKEN
            lower.contains("/utv/") -> UTV_TOKEN
            lower.contains("/zbc2/") -> AZAM_SECONDARY_CDN_TOKEN
            lower.contains("/zbc/") -> AZAM_SECONDARY_CDN_TOKEN
            lower.contains("/kixmovies/") -> AZAM_SECONDARY_CDN_TOKEN
            lower.contains("/crowntv/") -> AZAM_SECONDARY_CDN_TOKEN
            lower.contains("/wasafitv/") -> AZAM_SECONDARY_CDN_TOKEN
            else -> AZAM_CDN_TOKEN
        }
        return if (isTokenExpiredOrOlderThanActive(builtInChannelToken)) {
            AZAM_CDN_TOKEN
        } else {
            builtInChannelToken
        }
    }

    /**
     * Returns true if this Azam channel path uses an embedded `/tok_<JWT>/` path token as its primary format.
     */
    fun usesEmbeddedPathTokenByDefault(urlOrPath: String): Boolean {
        val lower = urlOrPath.lowercase()
        return lower.contains("/azamsport1/") ||
            lower.contains("/azamsport2/") ||
            lower.contains("/azamsport3/") ||
            lower.contains("/azamsport4/") ||
            lower.contains("/azamsport5/") ||
            lower.contains("/azamone/") ||
            lower.contains("/azamtwo/") ||
            lower.contains("/sinemazetu/") ||
            lower.contains("/utv/")
    }

    /**
     * Normalizes Azam TV & dynamic CDN stream URLs:
     * - Preserves direct playable URLs returned by `/baynithalex/api/app` (e.g. `cdn77.org` or `nelitv.online/api/proxy-stream`).
     * - Rewrites any legacy `azamtvltd.co.tz` URL dynamically using the server's active [AZAM_CDN_HOST]:
     *   - If `cdnHost` contains `azamtvltd`: `$cdnHost/tok_$token/live/eds/$slug/DASH/$slug.mpd`
     *   - Otherwise (e.g. `https://1445733302.rsc.cdn77.org`): `$cdnHost/live/eds/$slug/DASH/$slug.mpd`
     * - Leaves external HLS `.m3u8` / MP4 / proxy URLs untouched.
     */
    fun isDirectSignedRelayUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("/cdn-proxy/") ||
            lower.contains(".workers.dev/") ||
            lower.contains("/api/proxy-stream") ||
            GitHubChannelsSyncClient.isAuthoritativeGitHubUrl(url)
    }

    fun normalizeDashStreamUrl(
        rawUrl: String,
        forceLatestLiveToken: Boolean = false
    ): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        if (isDirectSignedRelayUrl(trimmed)) return trimmed

        val activeHost = AZAM_CDN_HOST.trim().removeSuffix("/").ifBlank { DEFAULT_AZAM_CDN_HOST }
        val activeToken = AZAM_CDN_TOKEN.trim()

        val basePath = trimmed.substringBefore("?")
        val isLegacyAzamHost = AZAM_HOST_REGEX.containsMatchIn(basePath)
        if (!isLegacyAzamHost && (basePath.endsWith(".m3u8", ignoreCase = true) || basePath.endsWith(".mp4", ignoreCase = true))) {
            return trimmed
        }
        val hasEdsPath = basePath.contains("/live/eds/", ignoreCase = true)

        if (hasEdsPath) {
            val afterEds = basePath.substringAfter("/live/eds/", "")
            val slug = afterEds.substringBefore("/").trim()
            val currentOriginMatchesActiveHost = basePath.startsWith(activeHost, ignoreCase = true)
            if (slug.isNotEmpty() && (isLegacyAzamHost || forceLatestLiveToken || !currentOriginMatchesActiveHost || activeHost.contains("azamtvltd", ignoreCase = true))) {
                return NeliTvRepository.buildDynamicAzamUrl(
                    slug = slug,
                    cdnHost = activeHost,
                    token = activeToken
                )
            }
            if (!isLegacyAzamHost && !activeHost.contains("azamtvltd", ignoreCase = true)) {
                return trimmed
            }
        }

        if (!isLegacyAzamHost) {
            return trimmed
        }

        // Legacy azamtvltd URL without /live/eds/: swap host to active dynamic cdnHost
        val swapped = AZAM_HOST_REGEX.replace(trimmed, activeHost)
        return if (!activeHost.contains("azamtvltd", ignoreCase = true)) {
            swapped.substringBefore("?")
        } else {
            swapped
        }
    }

    fun getChannelById(id: String): LiveChannel? =
        NeliAdminManager.customAddedChannels.value.find { it.id == id }
            ?: _liveChannelsFlow.value.find { it.id == id }
            ?: cachedBackupApiChannels.find { it.id == id }
            ?: channels.find { it.id == id }

    fun filterChannels(query: String, category: String): List<LiveChannel> {
        val trimmed = query.trim()
        val sourceList = _liveChannelsFlow.value
        val filtered = sourceList.filter { channel ->
            val matchesCategory = when (category.lowercase()) {
                "all" -> true
                "azam tv", "azam" -> channel.isAzamPriority
                "sports" -> channel.categories.any { it.equals("sport", ignoreCase = true) || it.equals("sports", ignoreCase = true) }
                "entertainment" -> channel.categories.any { it.equals("entertainment", ignoreCase = true) }
                "movies" -> channel.categories.any { it.equals("movies", ignoreCase = true) || it.equals("movie", ignoreCase = true) }
                "kids" -> channel.categories.any { it.equals("kids", ignoreCase = true) || it.equals("kid", ignoreCase = true) }
                "news" -> channel.categories.any { it.equals("news", ignoreCase = true) }
                "music" -> channel.categories.any { it.equals("music", ignoreCase = true) }
                "africa" -> channel.categories.any { it.equals("africa", ignoreCase = true) }
                "tanzania" -> channel.isTanzaniaChannel
                "documentary" -> channel.categories.any { it.equals("documentary", ignoreCase = true) }
                "other" -> channel.categories.isEmpty() || channel.categories.any { it.equals("other", ignoreCase = true) }
                else -> channel.categories.any { it.equals(category, ignoreCase = true) }
            }

            val matchesName = trimmed.isEmpty() ||
                    channel.name.contains(trimmed, ignoreCase = true) ||
                    channel.channelTag.contains(trimmed, ignoreCase = true) ||
                    channel.country.contains(trimmed, ignoreCase = true)

            matchesCategory && matchesName && channel.enabled && channel.published &&
                !NeliAdminManager.isChannelHidden(channel.id) &&
                !isExcludedChannel(channel.name, channel.id) &&
                isChannelAllowedInCurrentRegion(channel) &&
                channel.priorityTier >= 0
        }

        // Prioritize Azam TV channels first (3), then Tanzania channels (2), then featured (1), then other channels (0)
        return filtered
            .map { ch ->
                val resolvedLogo = resolveGuaranteedChannelLogoUrl(ch)
                if (resolvedLogo != ch.thumbnailUrl) ch.copy(thumbnailUrl = resolvedLogo) else ch
            }
            .sortedByDescending { it.priorityTier }
    }
}
