package com.example.data

import android.content.Context
import com.example.data.local.UserAccountEntity
import com.example.model.LiveChannel
import com.example.notifications.NeliNotificationScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AdminBannerPlacement(val key: String, val labelSwahili: String) {
    ABOVE_SLIDER("ABOVE_SLIDER", "Juu ya Slider"),
    BELOW_SLIDER("BELOW_SLIDER", "Chini ya Slider");

    companion object {
        fun fromKey(key: String?): AdminBannerPlacement {
            return entries.find { it.key.equals(key, ignoreCase = true) } ?: BELOW_SLIDER
        }
    }
}

data class AdminBroadcastMessage(
    val id: String,
    val message: String,
    val createdAtMs: Long,
    val sendAsPushNotification: Boolean = true,
    val placement: AdminBannerPlacement = AdminBannerPlacement.BELOW_SLIDER,
    val title: String = "Taarifa Muhimu",
    val category: String = "TAARIFA"
)

/**
 * Manages the Mini Admin Panel capabilities:
 * 1. Strict Admin Authentication check (`Admin@login.com` / `123456`).
 *    The Admin Panel is ONLY visible in Account when logged in with `Admin@login.com` and `123456`.
 * 2. Adding new Live TV channels (`addChannelByAdmin`) and removing custom channels.
 * 3. Locking / Unlocking channels for Free Users (`lockAllChannels`, `unlockAllChannels`, `setChannelLocked`):
 *    - By default, all channels are unlocked (free).
 *    - When Admin locks a single channel or all channels, Free Users cannot watch locked channels until they subscribe.
 *    - For verified Premium Members, all channels remain OPEN even if Admin locks them, until their package expires.
 * 4. Writing, adding & deleting Admin notifications (`publishAdminSms`, `clearAdminSms`) that sit strictly
 *    either ABOVE the Slider (`Juu ya Slider`) or BELOW the Slider (`Chini ya Slider`) on the Home page only.
 */
object NeliAdminManager {

    const val ADMIN_EMAIL = "Admin@login.com"
    const val ADMIN_PASSWORD = "123456"

    private const val PREFS_NAME = "neli_mini_admin_prefs"
    private const val KEY_LOCK_ALL_CHANNELS = "lock_all_channels"
    private const val KEY_LOCKED_CHANNEL_IDS = "locked_channel_ids"
    private const val KEY_HIDDEN_CHANNEL_IDS = "hidden_channel_ids"
    private const val KEY_CUSTOM_CHANNELS_JSON = "custom_channels_json"
    private const val KEY_ADMIN_SMS_TEXT = "admin_sms_text"
    private const val KEY_ADMIN_SMS_TITLE = "admin_sms_title"
    private const val KEY_ADMIN_SMS_CATEGORY = "admin_sms_category"
    private const val KEY_ADMIN_SMS_ID = "admin_sms_id"
    private const val KEY_ADMIN_SMS_TIME = "admin_sms_time"
    private const val KEY_ADMIN_SMS_PLACEMENT = "admin_sms_placement"
    private const val KEY_LAST_NOTIFIED_ADMIN_ID = "last_notified_admin_sms_id"

    private val _areAllChannelsLocked = MutableStateFlow(false)
    val areAllChannelsLocked: StateFlow<Boolean> = _areAllChannelsLocked.asStateFlow()

    private val _areAllAzamChannelsLocked = MutableStateFlow(false)
    val areAllAzamChannelsLocked: StateFlow<Boolean> = _areAllAzamChannelsLocked.asStateFlow()

    private val _isAdminSessionActive = MutableStateFlow(false)
    val isAdminSessionActive: StateFlow<Boolean> = _isAdminSessionActive.asStateFlow()

    fun setAdminSessionActive(context: Context? = null, active: Boolean) {
        _isAdminSessionActive.value = active
    }

    fun isAzamChannel(channel: LiveChannel?): Boolean {
        return channel?.isAzamPriority == true
    }

    fun getChannelMatchKeys(channelId: String): Set<String> {
        val channel = ChannelRepository.liveChannelsFlow.value.firstOrNull { it.id == channelId }
        val keys = mutableSetOf(channelId)
        if (channel != null) {
            keys.add(channel.name.lowercase().replace(" ", "_"))
        }
        return keys
    }

    private val _lockedChannelIds = MutableStateFlow<Set<String>>(emptySet())
    val lockedChannelIds: StateFlow<Set<String>> = _lockedChannelIds.asStateFlow()

    private val _hiddenChannelIds = MutableStateFlow<Set<String>>(emptySet())
    val hiddenChannelIds: StateFlow<Set<String>> = _hiddenChannelIds.asStateFlow()

    private val _customAddedChannels = MutableStateFlow<List<LiveChannel>>(emptyList())
    val customAddedChannels: StateFlow<List<LiveChannel>> = _customAddedChannels.asStateFlow()

    private val _activeAdminSms = MutableStateFlow<AdminBroadcastMessage?>(null)
    val activeAdminSms: StateFlow<AdminBroadcastMessage?> = _activeAdminSms.asStateFlow()

    private val _adminBannerPlacement = MutableStateFlow(AdminBannerPlacement.BELOW_SLIDER)
    val adminBannerPlacement: StateFlow<AdminBannerPlacement> = _adminBannerPlacement.asStateFlow()

    fun isAdminCredentials(email: String, password: String): Boolean {
        return email.trim().equals(ADMIN_EMAIL, ignoreCase = true) && password.trim() == ADMIN_PASSWORD
    }

    fun isAdminEmail(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        val e = email.trim().lowercase()
        return e == ADMIN_EMAIL.lowercase() ||
            e == "baynithcinema@gmail.com" ||
            e == "baynithromanapp@gmail.com" ||
            e == "admin@neliplay.tz" ||
            e == "admin@neliplay.com"
    }

    fun isAdminUser(user: UserAccountEntity?): Boolean {
        return user != null && user.isLoggedIn && isAdminEmail(user.email)
    }

    val DEFAULT_LOCKED_CHANNEL_IDS = emptySet<String>()

    fun initialize(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _areAllChannelsLocked.value = prefs.getBoolean(KEY_LOCK_ALL_CHANNELS, false)
        val existingSaved = prefs.getStringSet(KEY_LOCKED_CHANNEL_IDS, emptySet())?.toSet() ?: emptySet()
        val savedLocked = (existingSaved + DEFAULT_LOCKED_CHANNEL_IDS)
        _lockedChannelIds.value = savedLocked
        prefs.edit().putStringSet(KEY_LOCKED_CHANNEL_IDS, savedLocked).apply()
        val savedHidden = prefs.getStringSet(KEY_HIDDEN_CHANNEL_IDS, emptySet())?.toSet() ?: emptySet()
        _hiddenChannelIds.value = savedHidden

        val customJson = prefs.getString(KEY_CUSTOM_CHANNELS_JSON, "").orEmpty()
        val parsedCustom = parseCustomChannelsJson(customJson)
        _customAddedChannels.value = parsedCustom

        val savedPlacement = AdminBannerPlacement.fromKey(prefs.getString(KEY_ADMIN_SMS_PLACEMENT, AdminBannerPlacement.BELOW_SLIDER.key))
        _adminBannerPlacement.value = savedPlacement

        val smsText = prefs.getString(KEY_ADMIN_SMS_TEXT, "").orEmpty().trim()
        if (smsText.isNotBlank()) {
            _activeAdminSms.value = AdminBroadcastMessage(
                id = prefs.getString(KEY_ADMIN_SMS_ID, "sms_default").orEmpty(),
                message = smsText,
                createdAtMs = prefs.getLong(KEY_ADMIN_SMS_TIME, System.currentTimeMillis()),
                placement = savedPlacement,
                title = prefs.getString(KEY_ADMIN_SMS_TITLE, "Taarifa Muhimu").orEmpty().ifBlank { "Taarifa Muhimu" },
                category = prefs.getString(KEY_ADMIN_SMS_CATEGORY, "TAARIFA").orEmpty().ifBlank { "TAARIFA" }
            )
        } else {
            _activeAdminSms.value = null
        }

        if (parsedCustom.isNotEmpty() || savedHidden.isNotEmpty()) {
            ChannelRepository.refreshLiveChannels()
        }

        NeliFirebaseSyncManager.initialize(context)
    }

    fun applyCloudChannelLocks(
        context: Context,
        lockAll: Boolean,
        lockedIds: Set<String>,
        hiddenIds: Set<String>
    ) {
        _areAllChannelsLocked.value = lockAll
        _lockedChannelIds.value = lockedIds
        _hiddenChannelIds.value = hiddenIds
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOCK_ALL_CHANNELS, lockAll)
            .putStringSet(KEY_LOCKED_CHANNEL_IDS, lockedIds)
            .putStringSet(KEY_HIDDEN_CHANNEL_IDS, hiddenIds)
            .apply()
        ChannelRepository.refreshLiveChannels()
    }

    fun mergeCloudLockedChannels(context: Context, newLockedIds: Set<String>) {
        val merged = _lockedChannelIds.value.toMutableSet().apply { addAll(newLockedIds) }
        _lockedChannelIds.value = merged
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_LOCKED_CHANNEL_IDS, merged).apply()
    }

    fun applyCloudAdminNotification(
        context: Context,
        id: String,
        message: String,
        placement: AdminBannerPlacement,
        sendPushNotification: Boolean,
        createdAtMs: Long,
        title: String = "Taarifa Muhimu",
        category: String = "TAARIFA"
    ) {
        val cleanTitle = title.trim().ifBlank { "Taarifa Muhimu" }
        val cleanCategory = category.trim().ifBlank { "TAARIFA" }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = _activeAdminSms.value
        val msg = AdminBroadcastMessage(
            id = id,
            message = message,
            createdAtMs = createdAtMs,
            sendAsPushNotification = sendPushNotification,
            placement = placement,
            title = cleanTitle,
            category = cleanCategory
        )
        if (current?.id != id || current.message != message || current.title != cleanTitle || current.placement != placement) {
            _adminBannerPlacement.value = placement
            _activeAdminSms.value = msg
            prefs.edit()
                .putString(KEY_ADMIN_SMS_TEXT, message)
                .putString(KEY_ADMIN_SMS_TITLE, cleanTitle)
                .putString(KEY_ADMIN_SMS_CATEGORY, cleanCategory)
                .putString(KEY_ADMIN_SMS_ID, id)
                .putLong(KEY_ADMIN_SMS_TIME, createdAtMs)
                .putString(KEY_ADMIN_SMS_PLACEMENT, placement.key)
                .apply()
        }

        val lastNotifiedId = prefs.getString(KEY_LAST_NOTIFIED_ADMIN_ID, "").orEmpty()
        if (sendPushNotification && id.isNotBlank() && lastNotifiedId != id) {
            prefs.edit().putString(KEY_LAST_NOTIFIED_ADMIN_ID, id).apply()
            NeliNotificationScheduler.sendAdminBroadcastNotification(
                context = context,
                smsMessage = message,
                title = cleanTitle,
                categoryLabel = "NELIPLAY • ${cleanCategory.uppercase()}"
            )
        }
    }

    /**
     * Super Sport HD & EPL League TV are Tanzania-only exclusives that ALWAYS stay locked
     * until the user has an active MONTHLY subscription (Daily/Weekly plans & holidays do NOT unlock).
     */
    fun isMonthlyOnlyExclusiveChannel(channel: LiveChannel?): Boolean {
        if (channel == null) return false
        return ChannelRepository.isSuperSportOrEplChannel(channel)
    }

    fun isChannelExplicitlyFree(channel: LiveChannel): Boolean {
        if (!channel.isLiveBroadcast) return true
        val name = channel.name.trim().lowercase()
        val id = channel.id.trim().lowercase()

        // Never lock offline downloads or VOD items
        if (id.startsWith("dl_") || id.startsWith("vod_") || channel.streamUrl.startsWith("file:", ignoreCase = true)) {
            return true
        }

        // Super Sport HD & EPL League TV are NEVER free (TZ Monthly subscription ONLY)
        if (isMonthlyOnlyExclusiveChannel(channel)) {
            return false
        }

        // Azam One, Sinema Zetu, UTV, Crown TV & Nickelodeon are ALWAYS FREE
        if (id == "c405ae74-c4c5-4842-9f26-130ce380b307" || name == "azam one" || name == "azam 1") return true
        if (id == "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e" || name.contains("sinema zetu")) return true
        if (name == "utv" || id == "d7b415f7-d024-4c7f-a570-653367e8dc5c") return true
        if (name.contains("crown tv") || name.contains("clown tv") || id == "bba104f4-f5ac-41c9-aa36-7af71aaa1993" || id == "dc8114f0-ec7b-40fa-8640-5e36a6cfd767") return true
        if (name.contains("nickelodeon") || id == "nickelodeon_baynith_live") return true

        // Paid Azam channels (Azam Two, Azam Sports 1-5) & KIX require VIP in Tanzania (free in Kenya & on holidays)
        if (channel.isAzam ||
            name.contains("azam two") ||
            name.contains("azam sport") ||
            name.contains("kix") ||
            id == "008ffe6e-a30f-4ed1-9ddb-4033dde18576" ||
            id == "r17juvbcezu2etbjne74" ||
            id == "f74ba826-f031-4e64-9ec1-f7ffa4e6ec0f" ||
            id == "1c976127-e8a4-4bd6-8e73-5da0edce369b" ||
            id == "244bcd50-b3bf-4d5e-8419-08cc7bad1a7c" ||
            id == "azam_sport_5_baynith" ||
            id == "4f36f2d1-ff7f-467b-b4f2-6f303263f28b"
        ) {
            return false
        }

        // 1. All World Country Directory channels and Free Tanzania channels (visible & free globally)
        if (id.startsWith("world_") || id.startsWith("iptv_") || id.startsWith("baynith_") || channel.countryCode.isNotBlank()) return true
        if (name == "zbc" || name == "zbc2" || name == "zbc 2" || id == "101e9c3f-de90-47fb-a69c-342be8a0bb80" || id == "b502217f-a9d0-4aef-99e6-8a784adedc65") return true
        if (name.contains("tbc 1") || id == "tbc_1_live") return true
        if (name.contains("tbc 2") || id == "tbc_2_live") return true
        if (name.contains("tanzania safari") || name.contains("safari channel") || id == "tanzania_safari_channel_live") return true
        if (name.contains("arise and shine") || id == "afrozstream:ariseandshine") return true
        if (name.contains("tv3 sport") || id == "afrozstream:tv3sports") return true
        if (name.contains("wasafi") || id == "80e54146-1d9b-4c91-8f71-de0ea4866833" || id == "f989cbb6-46a9-4b68-b765-b1a37c0fa31e") return true
        if (name.contains("crown tv") || id == "bba104f4-f5ac-41c9-aa36-7af71aaa1993" || id == "dc8114f0-ec7b-40fa-8640-5e36a6cfd767") return true

        // 2. Public News, African TV, Music & General Entertainment free channels
        if (name.contains("bbc news") || id == "9mfg4jzctlxcekfv5tf6") return true
        if (name == "cnn" || id == "dbssfqwbxjrsnbctaimk") return true
        if (name.contains("sabc news") || id == "svqcjnwwkyhclxvucppl") return true
        if (name.contains("yahoo finance") || id == "vshw4jeuarpzdcndlzcn") return true
        if (name.contains("now global") || id == "now_global_channel") return true
        if (name.contains("trace latina") || id == "trace_latina_channel") return true
        if (name.contains("1 kzn") || id == "8q6h024omdn8ziztg4zz") return true
        if (name.contains("cape town tv") || id == "iodxhm3b7jd3c7lu5vki") return true
        if (name.contains("soweto tv") || id == "w7mboct7hirmu5rhvl4j") return true
        if (name == "wild" || id == "ntlfo9ki3ezrgmtms8am") return true
        if (name.contains("amc absolute reality") || id == "bhlb91ftoscpbtd2ommp") return true
        if (name.contains("anime x hidive") || id == "o56rdn4usdfd8rmfqpgt") return true
        if (name.contains("dish on tv") || id == "dc7152673681") return true

        // 3. Kids & Cartoons channels (free for families)
        if (name.contains("tom and jerry") || name.contains("toma and jerry") || id == "tom_and_jerry_channel") return true
        if (name.contains("tinypop") || name.contains("tiny pop") || id == "tinypop_kids_channel") return true
        if (name.contains("pop animation") || name.contains("pop kids") || id == "pop_animation_network_channel" || id == "tv_1788953482934_twaqe" || id == "pop_kids_channel") return true
        if (name.contains("lego channel") || id == "lego_channel_official_live") return true
        if (name.contains("moonbug") || id == "moonbug_kids_official_live") return true
        if (name.contains("nick jr") || id == "nick_jr_official_live") return true
        if (name.contains("mr bean") || id == "mr_bean_live_action_official_live") return true
        if (name.contains("baby tv") || id == "68354b4a-d06c-4c8b-b6be-85cc3e95a43b") return true
        if (name.contains("cartoon network") || id == "80212719-1b5c-45b3-9e52-b59e533705f1") return true
        if (name.contains("cbeebies") || id == "fbc3ebe6-29c5-418a-89cd-3aa17a05e337") return true
        if (name.contains("gosper cartoons") || name.contains("gospel cartoons") || id == "0zpw7ulyy8iloyos8ywf") return true

        // 4. Selected free Movie channels (Sony Movie One, Zee Cinema, Movie Box, Movie Sphere, Comedy & MBC 2 remain VIP locked)
        if (name.contains("movie korea") || id == "movie_korea_channel") return true
        if (name.contains("movie room") || id == "movie_room_channel") return true

        // 5. Open Sports highlights & club channels (Azam Sports 1-4 & flagship live football stay VIP locked)
        if (name.contains("fox sports news") || id == "fox_sports_news_official_live") return true
        if (name.contains("nbc sports now") || id == "nbc_sports_now_official_live") return true
        if (name.contains("real madrid tv") || id == "real_madrid_tv_official_live") return true
        if (name.contains("fifa+ women") || id == "fifa_plus_women_official_live") return true
        if (name.contains("red bull tv") || id == "red_bull_tv_official_live") return true
        if (name.contains("inter tv") || id == "inter_tv_official_live") return true
        if (name.contains("bek sports") || name.contains("bek tv sports") || id == "bek_sports_official_live" || id == "jgv8vrshs7f1hxjvqiun") return true

        return false
    }

    fun isChannelLockedByDefault(channel: LiveChannel): Boolean {
        if (!channel.isLiveBroadcast) return false
        return !isChannelExplicitlyFree(channel)
    }

    /**
     * Checks whether this Live TV channel requires VIP (either by default Freemium lock
     * or by Admin lock configuration). VOD movies/series and offline downloads are never locked here.
     */
    fun isChannelLockedByAdmin(channelId: String, channelObj: LiveChannel? = null): Boolean {
        val cleanId = channelId.trim()
        if (cleanId.startsWith("dl_", ignoreCase = true) || cleanId.startsWith("vod_", ignoreCase = true)) {
            return false
        }
        val resolvedChannel = channelObj ?: ChannelRepository.getChannelById(cleanId)
        if (resolvedChannel != null) {
            if (!resolvedChannel.isLiveBroadcast || resolvedChannel.streamUrl.startsWith("file:", ignoreCase = true)) {
                return false
            }
            if (_areAllChannelsLocked.value || _lockedChannelIds.value.contains(cleanId)) {
                return true
            }
            return isChannelLockedByDefault(resolvedChannel)
        }
        return _areAllChannelsLocked.value || _lockedChannelIds.value.contains(cleanId)
    }

    /**
     * Evaluates whether a Live TV channel is locked for the current user in real time.
     * Unlocks ALL channels immediately once the user has an active verified VIP subscription,
     * and automatically re-locks VIP channels the second the subscription expires.
     */
    fun isChannelLockedForUser(
        channelId: String,
        channelObj: LiveChannel? = null,
        currentUser: UserAccountEntity? = null,
        isPremiumActive: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        context: Context? = null
    ): Boolean {
        // Android Smart TV is 100% free: no login, no premium account, no locked channels
        if (context != null && com.example.ui.tv.NeliTvDetector.isTelevision(context)) {
            return false
        }
        // Live TV channel locks apply ONLY in Tanzania; unlock ALL Live TV channels in all other countries
        if (!UserLocationManager.isTanzaniaUserNow()) {
            return false
        }
        val cleanId = channelId.trim()
        if (cleanId.startsWith("dl_", ignoreCase = true) || cleanId.startsWith("vod_", ignoreCase = true)) {
            return false
        }
        val resolvedChannel = channelObj ?: ChannelRepository.getChannelById(cleanId)
        if (resolvedChannel != null && (!resolvedChannel.isLiveBroadcast || resolvedChannel.streamUrl.startsWith("file:", ignoreCase = true))) {
            return false
        }
        // Super Sport HD & EPL League TV: ALWAYS locked in Tanzania unless user has an active MONTHLY plan
        if (resolvedChannel != null && isMonthlyOnlyExclusiveChannel(resolvedChannel)) {
            val hasMonthly = NeliSubscriptionManager.subscriptionState.value.isMonthlyActiveAt(nowMs) ||
                NeliFreeForeverAccountsManager.isSpecialAdFreeUser(currentUser) ||
                NeliFreeForeverAccountsManager.isFreeForeverUser(currentUser)
            return !hasMonthly
        }

        val hasActiveVip = isPremiumActive ||
            NeliSubscriptionManager.isPremiumMemberActive(nowMs = nowMs, context = context) ||
            NeliFreeForeverAccountsManager.isSpecialAdFreeUser(currentUser) ||
            NeliFreeForeverAccountsManager.isFreeForeverUser(currentUser)
        if (hasActiveVip) return false
        if (com.example.celebration.NeliCelebrationEngine.isHolidayTodayForUser() ||
            com.example.celebration.NeliCelebrationEngine.hasActiveCelebrationFreeAccessForChannel(cleanId)
        ) {
            return false
        }
        return isChannelLockedByAdmin(cleanId, resolvedChannel)
    }

    fun setLockAllChannels(context: Context, lockAll: Boolean) {
        // Re-evaluate active subscription state so users who already paid while channels were free stay unlocked
        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val allIds = if (lockAll) {
            ChannelRepository.liveChannelsFlow.value.map { it.id }.toSet()
        } else {
            emptySet()
        }
        prefs.edit()
            .putBoolean(KEY_LOCK_ALL_CHANNELS, lockAll)
            .putStringSet(KEY_LOCKED_CHANNEL_IDS, allIds)
            .apply()
        _areAllChannelsLocked.value = lockAll
        _lockedChannelIds.value = allIds
        NeliFirebaseSyncManager.pushChannelLockStateToFirebase(lockAll, allIds, _hiddenChannelIds.value)
    }

    fun setLockAllAzamChannels(context: Context, lockAllAzam: Boolean) {
        _areAllAzamChannelsLocked.value = lockAllAzam
        val azamIds = ChannelRepository.liveChannelsFlow.value.filter { it.isAzamPriority }.map { it.id }.toSet()
        val currentSet = _lockedChannelIds.value.toMutableSet()
        if (lockAllAzam) {
            currentSet.addAll(azamIds)
        } else {
            currentSet.removeAll(azamIds)
        }
        _lockedChannelIds.value = currentSet
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_LOCKED_CHANNEL_IDS, currentSet).apply()
        NeliFirebaseSyncManager.pushChannelLockStateToFirebase(_areAllChannelsLocked.value, currentSet, _hiddenChannelIds.value)
    }

    fun applyCloudState(
        context: Context,
        lockAll: Boolean,
        lockAllAzam: Boolean = false,
        lockedIds: Set<String>,
        hiddenIds: Set<String>,
        customChannels: List<LiveChannel> = emptyList(),
        smsId: String = "",
        smsText: String = "",
        smsCreatedAtMs: Long = 0L,
        smsPlacementKey: String = AdminBannerPlacement.BELOW_SLIDER.key
    ) {
        applyCloudChannelLocks(context, lockAll, lockedIds, hiddenIds)
        if (lockAllAzam) {
            setLockAllAzamChannels(context, true)
        }
        if (customChannels.isNotEmpty()) {
            _customAddedChannels.value = customChannels
        }
        if (smsText.isNotBlank()) {
            val placement = AdminBannerPlacement.entries.find { it.key == smsPlacementKey }
                ?: AdminBannerPlacement.BELOW_SLIDER
            applyCloudAdminNotification(context, smsId, smsText, placement, false, smsCreatedAtMs)
        }
    }

    fun toggleSingleChannelLock(context: Context, channelId: String) {
        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        val currentSet = _lockedChannelIds.value.toMutableSet()
        val currentlyLocked = _areAllChannelsLocked.value || currentSet.contains(channelId)
        if (_areAllChannelsLocked.value) {
            // Populate all current channel IDs first, then remove this one
            currentSet.addAll(ChannelRepository.liveChannelsFlow.value.map { it.id })
            currentSet.remove(channelId)
            _areAllChannelsLocked.value = false
        } else if (currentlyLocked) {
            currentSet.remove(channelId)
        } else {
            currentSet.add(channelId)
        }

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOCK_ALL_CHANNELS, _areAllChannelsLocked.value)
            .putStringSet(KEY_LOCKED_CHANNEL_IDS, currentSet)
            .apply()
        _lockedChannelIds.value = currentSet.toSet()
        NeliFirebaseSyncManager.pushChannelLockStateToFirebase(_areAllChannelsLocked.value, currentSet, _hiddenChannelIds.value)
    }

    fun setSingleChannelLock(context: Context, channelId: String, locked: Boolean) {
        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        val currentSet = _lockedChannelIds.value.toMutableSet()
        if (!locked && _areAllChannelsLocked.value) {
            currentSet.addAll(ChannelRepository.liveChannelsFlow.value.map { it.id })
            currentSet.remove(channelId)
            _areAllChannelsLocked.value = false
        } else if (locked) {
            currentSet.add(channelId)
        } else {
            currentSet.remove(channelId)
        }

        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOCK_ALL_CHANNELS, _areAllChannelsLocked.value)
            .putStringSet(KEY_LOCKED_CHANNEL_IDS, currentSet)
            .apply()
        _lockedChannelIds.value = currentSet.toSet()
        NeliFirebaseSyncManager.pushChannelLockStateToFirebase(_areAllChannelsLocked.value, currentSet, _hiddenChannelIds.value)
    }

    /**
     * Adds a new Live TV channel from the Mini Admin Panel and immediately publishes it to [ChannelRepository].
     */
    fun addChannelByAdmin(
        context: Context,
        name: String,
        streamUrl: String,
        thumbnailUrl: String,
        category: String = "Entertainment",
        description: String = "Live TV HD",
        lockForFreeUsers: Boolean = false
    ): Result<LiveChannel> {
        val cleanName = name.trim()
        val cleanStream = streamUrl.trim()
        val cleanThumb = thumbnailUrl.trim()
        val cleanCategory = category.trim().ifBlank { "Entertainment" }
        val cleanDesc = description.trim().ifBlank { "Watch $cleanName Live HD" }

        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Tafadhali andika jina la Channel."))
        }
        if (cleanStream.isBlank() || (!cleanStream.startsWith("http://", true) && !cleanStream.startsWith("https://", true))) {
            return Result.failure(IllegalArgumentException("Tafadhali weka Stream URL sahihi inayoanza na https:// au http://"))
        }

        val format = when {
            cleanStream.contains(".mpd", ignoreCase = true) || cleanStream.contains("/dash/", ignoreCase = true) -> "dash"
            cleanStream.contains(".mp4", ignoreCase = true) -> "mp4"
            else -> "hls"
        }

        val newChannel = LiveChannel(
            id = "admin_ch_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = cleanName,
            description = cleanDesc,
            streamUrl = cleanStream,
            streamFormat = format,
            thumbnailUrl = cleanThumb,
            categories = listOf(cleanCategory.lowercase(), "tanzania"),
            language = "sw",
            encryptionType = "none",
            country = "Tanzania",
            featured = true,
            enabled = true,
            published = true
        )

        val updatedList = listOf(newChannel) + _customAddedChannels.value
        _customAddedChannels.value = updatedList
        saveCustomChannels(context, updatedList)

        if (lockForFreeUsers) {
            setSingleChannelLock(context, newChannel.id, true)
        }

        ChannelRepository.refreshLiveChannels()
        return Result.success(newChannel)
    }

    /**
     * Checks whether the Admin has hidden this channel from the viewer catalog.
     * Note: Channels can NEVER be deleted (even newly added channels); they can only be hidden or unhidden.
     */
    fun isChannelHidden(channelId: String): Boolean {
        if (ChannelRepository.isExcludedChannel("", channelId)) return true
        return _hiddenChannelIds.value.contains(channelId)
    }

    fun setChannelHidden(context: Context, channelId: String, hidden: Boolean) {
        val currentSet = _hiddenChannelIds.value.toMutableSet()
        if (hidden) {
            currentSet.add(channelId)
        } else {
            currentSet.remove(channelId)
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putStringSet(KEY_HIDDEN_CHANNEL_IDS, currentSet)
            .apply()
        _hiddenChannelIds.value = currentSet.toSet()
        ChannelRepository.refreshLiveChannels()
        NeliFirebaseSyncManager.pushChannelLockStateToFirebase(_areAllChannelsLocked.value, _lockedChannelIds.value, currentSet)
    }

    fun toggleChannelHidden(context: Context, channelId: String): Boolean {
        val nowHidden = !isChannelHidden(channelId)
        setChannelHidden(context, channelId, nowHidden)
        return nowHidden
    }

    /**
     * Channels cannot be deleted in Admin (even newly added channels).
     * Calling this hides the channel instead of deleting it.
     */
    fun removeAdminChannel(context: Context, channelId: String) {
        setChannelHidden(context, channelId, true)
    }

    fun setAdminBannerPlacement(context: Context, placement: AdminBannerPlacement) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_ADMIN_SMS_PLACEMENT, placement.key).apply()
        _adminBannerPlacement.value = placement
        _activeAdminSms.value = _activeAdminSms.value?.copy(placement = placement)
    }

    /**
     * Publishes an Announcement / Notification from Admin Panel:
     * 1. Displays it on the Home page (Above or Below the Hero Slider).
     * 2. Syncs the SAME canonical notification ID, title, category & message to Firebase so ALL user devices receive it once.
     * 3. Sends an immediate Android system notification when [sendPushNotification] is true.
     */
    fun publishAdminSms(
        context: Context,
        messageText: String,
        sendPushNotification: Boolean = true,
        placement: AdminBannerPlacement = _adminBannerPlacement.value,
        titleText: String = "Taarifa Muhimu",
        categoryTag: String = "TAARIFA"
    ): Result<AdminBroadcastMessage> {
        val cleanText = messageText.trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("Tafadhali andika ujumbe wa notification kwanza."))
        }
        val cleanTitle = titleText.trim().ifBlank { "Taarifa Muhimu" }
        val cleanCategory = categoryTag.trim().ifBlank { "TAARIFA" }
        val nowMs = System.currentTimeMillis()
        val canonicalId = "notif_$nowMs"

        _adminBannerPlacement.value = placement
        val msg = AdminBroadcastMessage(
            id = canonicalId,
            message = cleanText,
            createdAtMs = nowMs,
            sendAsPushNotification = sendPushNotification,
            placement = placement,
            title = cleanTitle,
            category = cleanCategory
        )
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_ADMIN_SMS_TEXT, msg.message)
            .putString(KEY_ADMIN_SMS_TITLE, msg.title)
            .putString(KEY_ADMIN_SMS_CATEGORY, msg.category)
            .putString(KEY_ADMIN_SMS_ID, msg.id)
            .putLong(KEY_ADMIN_SMS_TIME, msg.createdAtMs)
            .putString(KEY_ADMIN_SMS_PLACEMENT, placement.key)
            .putString(KEY_LAST_NOTIFIED_ADMIN_ID, canonicalId)
            .apply()

        _activeAdminSms.value = msg

        // Push to BOTH cloud endpoints with the same canonical ID so every user device gets it cleanly once
        NeliFirebaseSyncManager.pushAdminNotificationToFirebase(
            message = cleanText,
            placement = placement,
            sendPush = sendPushNotification,
            notificationId = canonicalId,
            title = cleanTitle,
            category = cleanCategory
        )
        FirebaseGlobalManager.syncBroadcastSmsToCloud(msg)

        if (sendPushNotification) {
            NeliNotificationScheduler.sendAdminBroadcastNotification(
                context = context,
                smsMessage = cleanText,
                title = cleanTitle,
                categoryLabel = "NELIPLAY • ${cleanCategory.uppercase()}"
            )
        }

        return Result.success(msg)
    }

    fun clearAdminSms(context: Context, notifyCloud: Boolean = true) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_ADMIN_SMS_TEXT)
            .remove(KEY_ADMIN_SMS_TITLE)
            .remove(KEY_ADMIN_SMS_CATEGORY)
            .remove(KEY_ADMIN_SMS_ID)
            .remove(KEY_ADMIN_SMS_TIME)
            .apply()
        _activeAdminSms.value = null
        if (notifyCloud) {
            NeliFirebaseSyncManager.clearAdminNotificationFromFirebase()
            FirebaseGlobalManager.clearBroadcastSmsInCloud()
        }
    }

    private fun saveCustomChannels(context: Context, channels: List<LiveChannel>) {
        try {
            val arr = JSONArray()
            channels.forEach { ch ->
                val obj = JSONObject().apply {
                    put("id", ch.id)
                    put("name", ch.name)
                    put("description", ch.description)
                    put("streamUrl", ch.streamUrl)
                    put("streamFormat", ch.streamFormat)
                    put("thumbnailUrl", ch.thumbnailUrl)
                    put("category", ch.categories.firstOrNull() ?: "entertainment")
                }
                arr.put(obj)
            }
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_CUSTOM_CHANNELS_JSON, arr.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun parseCustomChannelsJson(rawJson: String): List<LiveChannel> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(rawJson)
            val list = mutableListOf<LiveChannel>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifBlank { continue }
                val name = obj.optString("name", "").ifBlank { continue }
                val streamUrl = obj.optString("streamUrl", "").ifBlank { continue }
                val desc = obj.optString("description", "Live TV HD")
                val format = obj.optString("streamFormat", "hls")
                val thumb = obj.optString("thumbnailUrl", "")
                val cat = obj.optString("category", "entertainment")
                list.add(
                    LiveChannel(
                        id = id,
                        name = name,
                        description = desc,
                        streamUrl = streamUrl,
                        streamFormat = format,
                        thumbnailUrl = thumb,
                        categories = listOf(cat.lowercase(), "tanzania"),
                        language = "sw",
                        encryptionType = "none",
                        country = "Tanzania",
                        featured = true,
                        enabled = true,
                        published = true
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun resetForTesting(context: Context? = null) {
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.clear()?.commit()
        _areAllChannelsLocked.value = false
        _lockedChannelIds.value = emptySet()
        _hiddenChannelIds.value = emptySet()
        _customAddedChannels.value = emptyList()
        _activeAdminSms.value = null
    }
}
