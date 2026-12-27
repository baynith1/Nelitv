package com.example.celebration

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary

/**
 * PHASE 15: USER CELEBRATION SETTINGS SECTION (Integrated into existing Me/Settings tab)
 */
@Composable
fun NeliCelebrationSettingsSection(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by NeliCelebrationEngine.state.collectAsState()
    val prefs = state.preferences
    val profile = state.profile
    var showCountryDropdown by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliSurface)
            .border(1.dp, Color(0xFF252D40), RoundedCornerShape(18.dp))
            .padding(16.dp)
            .testTag("celebration_settings_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeliDynamicBrandLogo(size = 38.dp, themeId = state.effectiveLogoId)
                Column {
                    Text(
                        text = "Global Celebrations",
                        color = NeliTextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Every Country. Every Celebration. One NeliPlay.",
                        color = NeliTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            if (state.isCelebrationActive) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(state.effectiveThemeId.accentHex).copy(alpha = 0.2f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = state.effectiveThemeId.displayName,
                        color = Color(0xFFFDE047),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Country (separate from Timezone!) info + Manual Country Picker
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0C1224))
                .border(0.5.dp, Color(0xFF22304C), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Country: ${profile.countryName} (${profile.confirmedCountryIso})",
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Detected: ${profile.detectedCountryIso} (${profile.detectionSource}) • TZ: ${profile.ianaTimezone}",
                        color = NeliTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Box {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x2200E5FF))
                            .border(1.dp, NeliGenreCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable { showCountryDropdown = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("celebration_change_country_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Change country",
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Change",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    DropdownMenu(
                        expanded = showCountryDropdown,
                        onDismissRequest = { showCountryDropdown = false },
                        containerColor = Color(0xFF141B30)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Auto-Detect (${profile.detectedCountryIso})", color = NeliGenreCyan, fontWeight = FontWeight.Bold) },
                            onClick = {
                                NeliCelebrationEngine.resetCountryToAutoDetected(context)
                                showCountryDropdown = false
                            }
                        )
                        NeliGlobalHolidayCatalog.SUPPORTED_COUNTRIES.forEach { (iso, name) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "$name ($iso)",
                                        color = if (iso == profile.confirmedCountryIso) Color(0xFFFDE047) else Color.White
                                    )
                                },
                                onClick = {
                                    NeliCelebrationEngine.setManualCountry(context, iso)
                                    showCountryDropdown = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // All 7 User Celebration Toggles
        CelebrationToggleRow("Holiday Themes", prefs.holidayThemesEnabled, "toggle_holiday_themes") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(holidayThemesEnabled = v) }
        }
        CelebrationToggleRow("Festive Animations", prefs.festiveAnimationsEnabled, "toggle_festive_animations") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(festiveAnimationsEnabled = v) }
        }
        CelebrationToggleRow("Holiday Greeting Popups", prefs.greetingPopupsEnabled, "toggle_greeting_popups") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(greetingPopupsEnabled = v) }
        }
        CelebrationToggleRow("Large Lock-Screen Notifications", prefs.largeLockScreenNotificationsEnabled, "toggle_lock_notifs") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(largeLockScreenNotificationsEnabled = v) }
        }
        CelebrationToggleRow("Occasion Movie Recommendations", prefs.movieRecommendationsEnabled, "toggle_movie_recs") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(movieRecommendationsEnabled = v) }
        }
        CelebrationToggleRow("Free Celebration Announcements", prefs.freeCelebrationAnnouncementsEnabled, "toggle_free_access_ann") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(freeCelebrationAnnouncementsEnabled = v) }
        }
        CelebrationToggleRow("NeliPlay Super Thanks", prefs.superThanksEnabled, "toggle_super_thanks") { v ->
            NeliCelebrationEngine.updatePreferences(context) { it.copy(superThanksEnabled = v) }
        }

        // Preview Seasonal Themes Row + Restore Original Appearance Button
        Text(
            text = "Preview Seasonal Theme & Logo",
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            val previewList = listOf(
                CelebrationThemeId.DEFAULT,
                CelebrationThemeId.EASTER,
                CelebrationThemeId.CHRISTMAS,
                CelebrationThemeId.NEW_YEAR,
                CelebrationThemeId.EID,
                CelebrationThemeId.MAULID,
                CelebrationThemeId.TANZANIA_INDEPENDENCE,
                CelebrationThemeId.VALENTINE,
                CelebrationThemeId.DIWALI,
                CelebrationThemeId.KENYA_NATIONAL,
                CelebrationThemeId.UGANDA_INDEPENDENCE,
                CelebrationThemeId.CHINESE_NEW_YEAR
            )
            items(previewList) { theme ->
                val isSelected = state.effectiveThemeId == theme
                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isSelected) Color(theme.accentHex).copy(alpha = 0.30f) else Color(0xFF0E1528)
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) Color(theme.secondaryHex) else Color(0xFF283450),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            if (theme == CelebrationThemeId.DEFAULT) {
                                NeliCelebrationEngine.restoreOriginalAppearance(context)
                            } else {
                                NeliCelebrationEngine.setThemePreview(context, theme)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("preview_theme_${theme.key}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NeliDynamicBrandLogo(
                        size = 44.dp,
                        themeId = theme,
                        contentDescription = "${theme.displayName} logo preview"
                    )
                    Text(
                        text = theme.displayName,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A2238))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
                    .clickable { NeliCelebrationEngine.restoreOriginalAppearance(context) }
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .testTag("restore_original_appearance_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Restore, contentDescription = "Restore original appearance", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Restore Original", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.horizontalGradient(listOf(NeliMagenta, Color(0xFFFF6B00))))
                    .clickable {
                        val activeTheme = if (state.effectiveThemeId == CelebrationThemeId.DEFAULT) {
                            CelebrationThemeId.CHRISTMAS
                        } else state.effectiveThemeId
                        val rec = NeliCelebrationEngine.getOccasionRecommendations(limit = 1).firstOrNull()
                        NeliCelebrationNotificationManager.showCelebrationNotification(
                            context = context,
                            deliveryKey = "manual_preview_${System.currentTimeMillis()}",
                            holidayName = activeTheme.displayName,
                            themeId = activeTheme,
                            greetingTitle = "Happy ${activeTheme.displayName}, ${state.personalizedUserName}!",
                            greetingBody = "Thank you for being part of NeliPlay. Enjoy this special celebration pick!",
                            recommendedMedia = rec,
                            isFreeToday = state.activePromotion != null,
                            ignoreDuplicateCheck = true
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .testTag("preview_lock_notification_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Notifications, contentDescription = "Preview celebration notification", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Test Notification", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CelebrationToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = NeliTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeliMagenta
            )
        )
    }
}

/**
 * PHASE 17 & 20: AUTHORIZED ADMIN CELEBRATION STUDIO & TESTING SIMULATOR
 * Strictly requires an active authorized Admin session. Preview mode never publishes real promotions.
 */
@Composable
fun NeliAdminCelebrationStudioScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val state by NeliCelebrationEngine.state.collectAsState()
    val events by NeliCelebrationEngine.allEvents.collectAsState()
    val promos by NeliCelebrationEngine.promotions.collectAsState()
    val auditLog by NeliCelebrationEngine.auditLog.collectAsState()
    val isAdmin = NeliCelebrationEngine.isAuthorizedAdmin()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Simulator, 1=Holidays, 2=Promotions, 3=Audit
    var simCountry by remember { mutableStateOf("TZ") }
    var simName by remember { mutableStateOf("Baynith") }
    var simDateIdx by remember { mutableIntStateOf(0) }
    var promoTitle by remember { mutableStateOf("Christmas Free Celebration Pass") }
    var promoHours by remember { mutableStateOf("24") }
    var newHolidayName by remember { mutableStateOf("") }
    var newHolidayCountry by remember { mutableStateOf("TZ") }
    var newHolidayMonth by remember { mutableStateOf("12") }
    var newHolidayDay by remember { mutableStateOf("25") }

    val presets = remember {
        listOf(
            Triple("Easter / Pasaka (Apr 5)", Triple(2026, 4, 5), "TZ"),
            Triple("Christmas (Dec 25)", Triple(2026, 12, 25), "TZ"),
            Triple("New Year (Jan 1)", Triple(2026, 1, 1), "US"),
            Triple("Valentine's Day (Feb 14)", Triple(2026, 2, 14), "TZ"),
            Triple("Eid al-Fitr (Mar 20)", Triple(2026, 3, 20), "TZ"),
            Triple("Eid al-Adha (May 27)", Triple(2026, 5, 27), "TZ"),
            Triple("Maulid Nabi (Aug 25)", Triple(2026, 8, 25), "TZ"),
            Triple("TZ Independence (Dec 9)", Triple(2026, 12, 9), "TZ"),
            Triple("Diwali (Nov 8)", Triple(2026, 11, 8), "TZ"),
            Triple("KE Madaraka (Jun 1)", Triple(2026, 6, 1), "KE"),
            Triple("UG Independence (Oct 9)", Triple(2026, 10, 9), "UG"),
            Triple("Chinese NY (Feb 17)", Triple(2026, 2, 17), "CN"),
            Triple("Thanksgiving (Nov 26)", Triple(2026, 11, 26), "US"),
            Triple("Normal Day (Jul 15)", Triple(2026, 7, 15), "TZ")
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060A18))
            .padding(16.dp)
            .testTag("admin_celebration_studio"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("admin_studio_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Icon(Icons.Default.Celebration, contentDescription = null, tint = Color(0xFFFDE047))
            Column(modifier = Modifier.weight(1f)) {
                Text("Admin Celebration Studio", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = if (state.simulation.enabled) "PREVIEW SIMULATOR ACTIVE (Not Published)" else "Server Time Synced: ${state.trustedServerTimeSynced}",
                    color = if (state.simulation.enabled) Color(0xFFFDE047) else NeliTextSecondary,
                    fontSize = 11.5.sp
                )
            }
        }

        if (!isAdmin) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x33E11D48))
                    .padding(18.dp)
            ) {
                Text(
                    text = "Unauthorized: Admin credentials are required to access Celebration Studio.",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
            return
        }

        // Studio Navigation Tabs
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tabs = listOf("Simulator", "Holidays (${events.size})", "Free Access (${promos.size})", "Audit Log")
            items(tabs.indices.toList()) { idx ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) NeliMagenta else Color(0xFF121A30))
                        .clickable { selectedTab = idx }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("admin_studio_tab_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(tabs[idx], color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    // TESTING SIMULATOR (Preview Mode ONLY — never publishes real promotions!)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(NeliSurface)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Testing Simulator (Safe Preview Mode)", color = Color(0xFFFDE047), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            OutlinedTextField(
                                value = simName,
                                onValueChange = { simName = it },
                                label = { Text("Simulated User Name (blank -> Dear NeliPlay User)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Text("Tap any country/occasion preset to simulate instantly:", color = NeliTextSecondary, fontSize = 12.sp)
                            presets.forEachIndexed { idx, (label, ymd, iso) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (simDateIdx == idx && state.simulation.enabled) Color(0x33FF2E7E) else Color(0xFF0E1528))
                                        .clickable {
                                            simDateIdx = idx
                                            simCountry = iso
                                            NeliCelebrationEngine.applySimulation(
                                                context,
                                                CelebrationSimulationConfig(
                                                    enabled = true,
                                                    countryIso = iso,
                                                    year = ymd.first,
                                                    month = ymd.second,
                                                    day = ymd.third,
                                                    userName = simName
                                                )
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("sim_preset_$idx"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(iso, color = NeliGenreCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1E293B))
                                    .clickable { NeliCelebrationEngine.stopSimulation(context) }
                                    .padding(vertical = 11.dp)
                                    .testTag("sim_stop_restore_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Exit Simulator & Restore Real Date/Theme", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                1 -> {
                    // HOLIDAY MANAGEMENT
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeliSurface)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Add Custom Holiday", color = Color(0xFFFDE047), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            OutlinedTextField(
                                value = newHolidayName,
                                onValueChange = { newHolidayName = it },
                                label = { Text("Holiday Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = newHolidayCountry,
                                    onValueChange = { newHolidayCountry = it.take(6).uppercase() },
                                    label = { Text("ISO") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                                )
                                OutlinedTextField(
                                    value = newHolidayMonth,
                                    onValueChange = { newHolidayMonth = it.filter(Char::isDigit).take(2) },
                                    label = { Text("Mo") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                                )
                                OutlinedTextField(
                                    value = newHolidayDay,
                                    onValueChange = { newHolidayDay = it.filter(Char::isDigit).take(2) },
                                    label = { Text("Day") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliMagenta)
                                    .clickable {
                                        if (newHolidayName.isNotBlank()) {
                                            NeliCelebrationEngine.adminAddCustomHoliday(
                                                context,
                                                CelebrationEvent(
                                                    id = "custom_${System.currentTimeMillis()}",
                                                    name = newHolidayName.trim(),
                                                    countryIso = newHolidayCountry.ifBlank { "GLOBAL" },
                                                    category = CelebrationCategory.NATIONAL,
                                                    ruleType = HolidayDateRuleType.FIXED_MMDD,
                                                    month = newHolidayMonth.toIntOrNull() ?: 12,
                                                    day = newHolidayDay.toIntOrNull() ?: 25,
                                                    priority = 85,
                                                    themeId = CelebrationThemeId.NATIONAL_DAY,
                                                    greetingTitleTemplate = "Happy ${newHolidayName.trim()}, {name}!",
                                                    greetingBody = "Celebrating ${newHolidayName.trim()} together on NeliPlay."
                                                )
                                            )
                                            newHolidayName = ""
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Add Holiday", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    items(events, key = { it.id }) { ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeliSurface)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${ev.name} (${ev.countryIso})", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${ev.category.displayName} • Priority ${ev.priority} • Theme: ${ev.themeId.displayName}",
                                    color = NeliTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = ev.isActive,
                                onCheckedChange = { NeliCelebrationEngine.adminToggleEventActive(context, ev.id, it) }
                            )
                        }
                    }
                }
                2 -> {
                    // FREE CELEBRATION ACCESS MANAGEMENT (Server-Time Auto-Expiring)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeliSurface)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Create Timed Free Celebration Access", color = Color(0xFFFDE047), fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            OutlinedTextField(
                                value = promoTitle,
                                onValueChange = { promoTitle = it },
                                label = { Text("Promotion Title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            OutlinedTextField(
                                value = promoHours,
                                onValueChange = { promoHours = it.filter(Char::isDigit).take(3) },
                                label = { Text("Duration (Hours before automatic expiration)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF16A34A), Color(0xFF0EA5E9))))
                                    .clickable {
                                        val now = NeliCelebrationEngine.getTrustedServerNowMs() ?: System.currentTimeMillis()
                                        val hrs = (promoHours.toLongOrNull() ?: 24L).coerceIn(1L, 168L)
                                        NeliCelebrationEngine.adminUpsertPromotion(
                                            context,
                                            CelebrationFreeAccessPromo(
                                                promoId = "promo_${System.currentTimeMillis()}",
                                                title = promoTitle.ifBlank { "Celebration Free Pass" },
                                                countries = setOf("GLOBAL"),
                                                categories = setOf("movies", "series", "live_tv"),
                                                unlockLiveChannels = true,
                                                startEpochMs = now,
                                                endEpochMs = now + hrs * 3_600_000L,
                                                enabled = true
                                            )
                                        )
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Activate Timed Free Access", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    items(promos, key = { it.promoId }) { p ->
                        val activeNow = p.isActiveAt(NeliCelebrationEngine.getTrustedServerNowMs() ?: System.currentTimeMillis())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeliSurface)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(
                                    text = if (activeNow) "ACTIVE • Auto-expires on schedule" else "EXPIRED / RESTORED",
                                    color = if (activeNow) Color(0xFF22C55E) else Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                            }
                            if (activeNow) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFFE11D48))
                                        .clickable { NeliCelebrationEngine.adminTerminatePromotion(context, p.promoId) }
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Text("Terminate", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                else -> {
                    // AUDIT LOG
                    items(auditLog) { entry ->
                        Text(entry, color = Color(0xFFCBD5E1), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
