package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WorkspacePremium
import com.example.ui.theme.rememberNeliScreenProfile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import com.example.ui.tv.tvCardGrow
import com.example.ui.tv.tvButtonGrow
import com.example.ui.tv.LocalTvConfiguration
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.AdminBannerPlacement
import com.example.data.HarakaPayBalanceResponse
import com.example.data.HarakaPayRepository
import com.example.data.NeliAdminManager
import com.example.data.NeliSubscriptionManager
import com.example.data.NeliSupabaseSyncManager
import com.example.data.PaymentService
import com.example.data.SubscriptionPlanType
import com.example.data.local.UserAccountEntity
import com.example.model.LiveChannel
import com.example.player.CastTvDevice
import com.example.player.NeliCastManager
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class PremiumCheckoutStep {
    CHOOSE_PLAN,
    ENTER_PHONE,
    WAITING_VERIFICATION,
    VERIFIED_SUCCESS
}

/**
 * Modern NeliPlay Notification Banner for Admin broadcasts.
 * Styled in NeliPlay's Pink + Warm Orange + subtle Black-Blue glass palette with category pill,
 * custom title, full readable message, and a 48dp accessible dismiss button.
 */
@Composable
fun AdminTopSmsNotificationBanner(
    smsMessage: String,
    modifier: Modifier = Modifier
) {
    val activeBroadcast by NeliAdminManager.activeAdminSms.collectAsState()
    var dismissedId by rememberSaveable { mutableStateOf("") }
    val activeId = activeBroadcast?.id?.ifBlank { smsMessage } ?: smsMessage
    val isVisible = smsMessage.isNotBlank() && dismissedId != activeId

    val badgeText = remember(activeBroadcast?.category) {
        val cat = activeBroadcast?.category?.trim().orEmpty().ifBlank { "TAARIFA" }
        "NELIPLAY • ${cat.uppercase()}"
    }
    val titleText = remember(activeBroadcast?.title) {
        activeBroadcast?.title?.trim().orEmpty().ifBlank { "Taarifa Muhimu" }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF1A0E26),
                            Color(0xFF121933),
                            Color(0xFF1E1322)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            com.example.ui.theme.NeliPink.copy(alpha = 0.78f),
                            com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.78f)
                        )
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                .testTag("admin_sms_top_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(com.example.ui.theme.NeliPink, com.example.ui.theme.NeliWarmOrange)
                        )
                    )
                    .padding(1.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.neli_logo),
                    contentDescription = "NeliPlay Notification Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(9.5.dp))
                        .testTag("admin_sms_banner_logo")
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(com.example.ui.theme.NeliPink, com.example.ui.theme.NeliWarmOrange)
                                )
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = titleText,
                        color = com.example.ui.theme.NeliOrangeLight,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = smsMessage,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { dismissedId = activeId },
                modifier = Modifier.testTag("admin_sms_banner_dismiss_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss notification",
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Reusable Admin Notification Studio Card (used in BOTH Mini Admin Panel & Full Admin Dashboard):
 * - Category presets (Taarifa, Movie Mpya, Live Match, Update) with smart default titles
 * - Custom Title & Message inputs + Live Style Preview before sending
 * - Android 13+ POST_NOTIFICATIONS permission status & 1-tap permission prompt
 * - "Test Hapa" (local preview notification on Admin's phone) + "Tuma Kwa Wote" (Firebase cloud + push) + "Futa"
 */
@Composable
fun AdminNotificationComposerCard(
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeAdminSms by NeliAdminManager.activeAdminSms.collectAsState()
    val bannerPlacement by NeliAdminManager.adminBannerPlacement.collectAsState()
    val currentSms = activeAdminSms?.message.orEmpty()

    var selectedCategory by rememberSaveable { mutableStateOf(activeAdminSms?.category?.ifBlank { "TAARIFA" } ?: "TAARIFA") }
    var titleInput by rememberSaveable { mutableStateOf(activeAdminSms?.title?.ifBlank { "Taarifa Muhimu" } ?: "Taarifa Muhimu") }
    var smsInput by rememberSaveable { mutableStateOf(currentSms) }
    var sendPushNotification by rememberSaveable { mutableStateOf(true) }
    var hasNotifPermission by remember {
        mutableStateOf(com.example.notifications.NeliNotificationScheduler.canPostNotifications(context))
    }

    val notifPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || com.example.notifications.NeliNotificationScheduler.canPostNotifications(context)
        if (hasNotifPermission) {
            onFeedback("Ruhusa ya Notification imewashwa! Sasa unaweza kutuma na kutest.")
        } else {
            onFeedback("Washa ruhusa ya Notification kwenye Settings za simu ili uone push alerts.")
        }
    }

    val categoryPresets = remember {
        listOf(
            "TAARIFA" to "Taarifa Muhimu",
            "MOVIE MPYA" to "Movie Mpya Imeingia!",
            "LIVE MATCH" to "Mechi Ipo LIVE Sasa!",
            "UPDATE" to "Update Mpya ya NeliPlay"
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = NeliSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            com.example.ui.theme.NeliPink.copy(alpha = 0.45f),
                            com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.45f)
                        )
                    ),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(com.example.ui.theme.NeliPink, com.example.ui.theme.NeliWarmOrange)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Campaign,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tuma Notification Kwa Watumiaji Wote",
                        color = NeliTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Inaenda kama Push Notification + Tangazo la Home (kila mtumiaji anapata mara 1 tu)",
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            // Android 13+ Notification permission warning + 1-tap fix
            if (!hasNotifPermission) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2B180A))
                        .border(1.dp, com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Ruhusa ya Notification imezimwa kwenye simu hii.",
                        color = Color(0xFFFFD5B0),
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.NeliWarmOrange),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Ruhusu", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (currentSms.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF151226))
                        .border(1.dp, com.example.ui.theme.NeliPink.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "LIVE SASA • ${activeAdminSms?.title.orEmpty().ifBlank { "Taarifa Muhimu" }} (${bannerPlacement.labelSwahili})",
                            color = com.example.ui.theme.NeliOrangeLight,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = currentSms,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            smsInput = ""
                            NeliAdminManager.clearAdminSms(context)
                            onFeedback("Notification imefutwa kwa watumiaji wote.")
                        },
                        modifier = Modifier.testTag("admin_delete_active_sms_icon_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Futa Current Notification",
                            tint = NeliLiveRed
                        )
                    }
                }
            }

            // Category Preset Chips
            Text(
                text = "1. Chagua Aina ya Notification:",
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categoryPresets.forEach { (catKey, defaultTitle) ->
                    val isSelected = selectedCategory.equals(catKey, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isSelected) {
                                    Brush.horizontalGradient(
                                        listOf(com.example.ui.theme.NeliPink, com.example.ui.theme.NeliWarmOrange)
                                    )
                                } else {
                                    Brush.horizontalGradient(listOf(NeliSurfaceVariant, NeliSurfaceVariant))
                                }
                            )
                            .border(
                                1.dp,
                                if (isSelected) Color.White.copy(alpha = 0.35f) else NeliBorder,
                                RoundedCornerShape(50)
                            )
                            .clickable {
                                selectedCategory = catKey
                                titleInput = defaultTitle
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("admin_notif_cat_${catKey.lowercase().replace(" ", "_")}")
                    ) {
                        Text(
                            text = catKey,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                    }
                }
            }

            // Custom Title Input
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_notif_title_input"),
                label = { Text("2. Kichwa cha Notification (Title)") },
                placeholder = { Text("Mfano: Movie Mpya Imeingia!") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = NeliTextPrimary,
                    unfocusedTextColor = NeliTextPrimary,
                    focusedBorderColor = com.example.ui.theme.NeliPink,
                    unfocusedBorderColor = NeliBorder
                )
            )

            // Message Input
            OutlinedTextField(
                value = smsInput,
                onValueChange = { smsInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_sms_input"),
                label = { Text("3. Ujumbe wa Notification") },
                placeholder = { Text("Mfano: Filamu mpya za 2026 na mechi LIVE zimeongezwa leo, fungua utazame!") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = NeliTextPrimary,
                    unfocusedTextColor = NeliTextPrimary,
                    focusedBorderColor = com.example.ui.theme.NeliWarmOrange,
                    unfocusedBorderColor = NeliBorder
                )
            )

            // Live Style Preview
            if (smsInput.isNotBlank() || titleInput.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Muonekano wa Notification (Preview):",
                        color = NeliTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0D1429))
                            .border(
                                1.dp,
                                Brush.horizontalGradient(
                                    listOf(
                                        com.example.ui.theme.NeliPink.copy(alpha = 0.65f),
                                        com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.65f)
                                    )
                                ),
                                RoundedCornerShape(14.dp)
                            )
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.neli_logo),
                            contentDescription = "Preview Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "NELIPLAY • ${selectedCategory.uppercase()}",
                                color = com.example.ui.theme.NeliPink,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = titleInput.ifBlank { "Taarifa Muhimu" },
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = smsInput.ifBlank { "Ujumbe wako utaonekana hapa..." },
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Position Selector: Above Slider vs Below Slider (Home Page Only)
            Text(
                text = "Nafasi ya Tangazo kwenye Home:",
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminBannerPlacement.entries.forEach { option ->
                    val isSelected = bannerPlacement == option
                    val tag = if (option == AdminBannerPlacement.ABOVE_SLIDER) {
                        "admin_banner_above_slider_chip"
                    } else {
                        "admin_banner_below_slider_chip"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) com.example.ui.theme.NeliPink else NeliSurfaceVariant)
                            .border(
                                1.dp,
                                if (isSelected) com.example.ui.theme.NeliWarmOrange else NeliBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                NeliAdminManager.setAdminBannerPlacement(context, option)
                                onFeedback("Tangazo litakaa: ${option.labelSwahili}")
                            }
                            .padding(vertical = 10.dp, horizontal = 8.dp)
                            .testTag(tag),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option.labelSwahili,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Tuma pia kama Push Notification kwenye simu za watumiaji",
                    color = NeliTextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = sendPushNotification,
                    onCheckedChange = { sendPushNotification = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = com.example.ui.theme.NeliPink)
                )
            }

            // Primary Send Button
            Button(
                onClick = {
                    if (smsInput.isNotBlank()) {
                        val res = NeliAdminManager.publishAdminSms(
                            context = context,
                            messageText = smsInput,
                            sendPushNotification = sendPushNotification,
                            placement = bannerPlacement,
                            titleText = titleInput.ifBlank { "Taarifa Muhimu" },
                            categoryTag = selectedCategory
                        )
                        if (res.isSuccess) {
                            onFeedback("Imetumwa kwa watumiaji wote (${bannerPlacement.labelSwahili})!")
                        } else {
                            onFeedback(res.exceptionOrNull()?.message ?: "Imeshindwa kutuma notification.")
                        }
                    } else {
                        onFeedback("Tafadhali andika ujumbe wa notification kwanza.")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("admin_publish_sms_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.NeliPink)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Tuma Notification Kwa Wote", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }

            // Secondary row: Test Locally + Clear Active Notification
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (smsInput.isBlank()) {
                            onFeedback("Andika ujumbe kwanza ili u-test notification.")
                        } else {
                            val posted = com.example.notifications.NeliNotificationScheduler.sendAdminBroadcastNotification(
                                context = context,
                                smsMessage = smsInput,
                                title = titleInput.ifBlank { "Taarifa Muhimu" },
                                categoryLabel = "NELIPLAY • ${selectedCategory.uppercase()}"
                            )
                            hasNotifPermission = com.example.notifications.NeliNotificationScheduler.canPostNotifications(context)
                            if (posted) {
                                onFeedback("Test notification imetumwa kwenye simu yako sasa hivi!")
                            } else {
                                onFeedback("Ruhusu Notification permission kwanza ili uone test alert.")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_test_notification_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Test Hapa",
                        color = com.example.ui.theme.NeliOrangeLight,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        smsInput = ""
                        NeliAdminManager.clearAdminSms(context)
                        onFeedback("Notification imefutwa kwa wote.")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_clear_sms_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = NeliLiveRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Futa", color = NeliLiveRed, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }
    }
}

/**
 * PREMIUM TAB CONTENT:
 * - Clearly notes that the app is currently FREE to use.
 * - Includes Back buttons on EVERY Premium payment page and step.
 * - Offers 3 HarakaPay TZS subscription packages:
 *   1) Kwa Siku Mbili — 1,000 TSh
 *   2) Kwa Wiki — 3,500 TSh
 *   3) Kwa Mwezi — 15,000 TSh
 * - Flow: Choose Plan -> Click Next -> Enter Phone Number -> Click Pay ->
 *   Wait for USSD Push Verification (Auto-confirm polling + Manual "Ready" verification button) ->
 *   Post-Payment Login / Sign Up so the user can log in on any other device and sync their data & Cast profile.
 */
@Composable
fun PremiumTabContent(
    currentUser: UserAccountEntity? = null,
    pendingChannelToResume: LiveChannel? = null,
    onPaymentCompletedContinueWatching: () -> Unit = {},
    onNavigateToLoginOrSignUp: () -> Unit = {},
    onBack: () -> Unit = {},
    onSignInUser: (email: String, password: String) -> Unit = { _, _ -> },
    onSignUpUser: (realName: String, email: String, password: String) -> Unit = { _, _, _ -> },
    isAuthLoading: Boolean = false,
    authErrorMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val paymentService = remember { PaymentService() }
    val screenProfile = rememberNeliScreenProfile()

    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val isPremiumActive = subState.isActiveAt(currentTimeMs)
    val countdownBreakdown = remember(subState.expiresAtMs, subState.isVerified, subState.planId, currentTimeMs) {
        subState.remainingBreakdown(currentTimeMs)
    }
    val detectedDeviceIp = remember(subState.deviceIpAddress) {
        subState.deviceIpAddress.ifBlank { NeliSubscriptionManager.resolveDeviceIpAddress(context) }
    }
    val lockedChannelIds by NeliAdminManager.lockedChannelIds.collectAsState()
    val lockAllForFree by NeliAdminManager.areAllChannelsLocked.collectAsState()

    // Real-time 1-second countdown & instant downgrade to Free User when package time reaches 00:00:00
    LaunchedEffect(subState.isVerified, subState.expiresAtMs) {
        while (isActive) {
            val now = System.currentTimeMillis()
            currentTimeMs = now
            if (subState.isVerified && !subState.isFreeForeverAccount && subState.expiresAtMs in 1..now) {
                NeliSubscriptionManager.expireSubscriptionIfNeeded(context, now)
            }
            delay(1000L)
        }
    }

    LaunchedEffect(Unit) {
        PaymentService.prewarmHarakaPayConnection()
        NeliSubscriptionManager.refreshDeviceIp(context)
    }

    var selectedPlanId by rememberSaveable { mutableStateOf(SubscriptionPlanType.DAILY.id) }
    val selectedPlan = remember(selectedPlanId) {
        SubscriptionPlanType.entries.find { it.id == selectedPlanId } ?: SubscriptionPlanType.DAILY
    }

    // ALWAYS start on CHOOSE_PLAN ("Chagua Kifurushi") every time the user enters the Premium page!
    // Never memorize or jump directly to WAITING_VERIFICATION from a previous session or another account.
    var checkoutStep by remember {
        mutableStateOf(PremiumCheckoutStep.CHOOSE_PLAN)
    }

    // Every account MUST have its own payment number, and every time the user enters Premium they
    // start at CHOOSE_PLAN -> enter a fresh phone number -> then proceed to WAITING_VERIFICATION.
    var phoneInput by remember { mutableStateOf("") }
    var isSubmittingPayment by remember { mutableStateOf(false) }
    var isVerifyingStatus by remember { mutableStateOf(false) }
    var statusFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    var showNishalipaDialog by remember { mutableStateOf(false) }
    var nishalipaPhoneInput by remember { mutableStateOf("") }
    var isCheckingNishalipa by remember { mutableStateOf(false) }
    var nishalipaResultMessage by remember { mutableStateOf<String?>(null) }
    var nishalipaIsSuccess by remember { mutableStateOf(false) }

    LaunchedEffect(currentUser?.email, currentUser?.uid) {
        checkoutStep = PremiumCheckoutStep.CHOOSE_PLAN
        phoneInput = ""
        statusFeedbackMessage = null
        isErrorFeedback = false
        NeliSubscriptionManager.clearPendingOrder(context)
        if (currentUser != null && currentUser.email.isNotBlank()) {
            NeliSubscriptionManager.switchActiveAccount(
                context = context,
                uid = currentUser.uid,
                email = currentUser.email,
                realName = currentUser.realName
            )
        } else if (currentUser == null && (subState.linkedUserEmail.isNotBlank() || subState.isFreeForeverAccount)) {
            NeliSubscriptionManager.switchActiveAccount(
                context = context,
                uid = "",
                email = "",
                realName = ""
            )
        }
    }

    val handleStepOrScreenBack: () -> Unit = {
        when (checkoutStep) {
            PremiumCheckoutStep.VERIFIED_SUCCESS -> {
                statusFeedbackMessage = null
                checkoutStep = PremiumCheckoutStep.CHOOSE_PLAN
            }
            PremiumCheckoutStep.WAITING_VERIFICATION -> {
                statusFeedbackMessage = null
                checkoutStep = PremiumCheckoutStep.ENTER_PHONE
            }
            PremiumCheckoutStep.ENTER_PHONE -> {
                statusFeedbackMessage = null
                checkoutStep = PremiumCheckoutStep.CHOOSE_PLAN
            }
            PremiumCheckoutStep.CHOOSE_PLAN -> {
                onBack()
            }
        }
    }

    BackHandler(onBack = handleStepOrScreenBack)

    // High-speed automatic background verification polling (every 1.5s) while waiting on WAITING_VERIFICATION step
    LaunchedEffect(checkoutStep, subState.pendingOrderId) {
        val currentOrderId = subState.pendingOrderId
        if (checkoutStep == PremiumCheckoutStep.WAITING_VERIFICATION && currentOrderId.isNotBlank()) {
            delay(1000L)
            while (isActive) {
                val plan = SubscriptionPlanType.entries.find { it.id == subState.pendingPlanId } ?: selectedPlan
                val checkRes = paymentService.verifyOrderStatus(currentOrderId)
                checkRes.onSuccess { statusObj ->
                    if (statusObj.isCompleted) {
                        NeliSubscriptionManager.activateVerifiedSubscription(
                            context = context,
                            plan = plan,
                            phone = subState.pendingPhone.ifBlank { phoneInput },
                            verifiedOrderId = currentOrderId
                        )
                        isErrorFeedback = false
                        statusFeedbackMessage = "Malipo yamekamilika! Umethibitishwa kuwa Premium Member."
                        checkoutStep = PremiumCheckoutStep.VERIFIED_SUCCESS
                        if (pendingChannelToResume != null) {
                            delay(500L)
                            onPaymentCompletedContinueWatching()
                        }
                        return@LaunchedEffect
                    } else if (statusObj.isFailed) {
                        isErrorFeedback = true
                        statusFeedbackMessage = statusObj.errorMessage.ifBlank { "Malipo yameshindikana (${statusObj.status})." }
                    }
                }
                delay(1500L)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("premium_tab_screen"),
        contentPadding = PaddingValues(
            horizontal = screenProfile.horizontalPadding,
            vertical = screenProfile.verticalPadding
        ),
        verticalArrangement = Arrangement.spacedBy(screenProfile.cardSpacing)
    ) {
        // 0. Single Clean Back Button Header Bar on EVERY Premium Payment Page
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("premium_header_back_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(
                    onClick = handleStepOrScreenBack,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(NeliSurfaceVariant)
                        .border(1.dp, NeliBorder, CircleShape)
                        .testTag("premium_top_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Rudi Nyuma (Back)",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (checkoutStep) {
                            PremiumCheckoutStep.CHOOSE_PLAN -> "Chagua Kifurushi cha Premium"
                            PremiumCheckoutStep.ENTER_PHONE -> "Weka Namba ya Simu"
                            PremiumCheckoutStep.WAITING_VERIFICATION -> "Thibitisha Malipo"
                            PremiumCheckoutStep.VERIFIED_SUCCESS -> "Malipo Yamethibitishwa"
                        },
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = when (checkoutStep) {
                            PremiumCheckoutStep.CHOOSE_PLAN -> "Chagua kifurushi chako (Siku Mbili, Wiki au Mwezi)"
                            PremiumCheckoutStep.ENTER_PHONE -> "${selectedPlan.titleSwahili} • ${selectedPlan.priceFormatted}"
                            PremiumCheckoutStep.WAITING_VERIFICATION -> "Kamilisha malipo kwenye simu yako"
                            PremiumCheckoutStep.VERIFIED_SUCCESS -> "Kifurushi chako cha VIP kiko hai sasa"
                        },
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // 1. Active Premium Membership Status Card + Live Countdown Timer + Extend Package Support
        val showActivePremiumBanner = isPremiumActive
        if (showActivePremiumBanner) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("active_premium_member_card"),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1A160B))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, Color(0xFFF59E0B), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("premium_verified_tick_badge")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x33FF2E7E)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = "Verified Premium Tick",
                                    tint = Color(0xFFFF4DA6),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "✓ VERIFIED PREMIUM MEMBER",
                                    color = Color(0xFFFF4DA6),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "Premium Member ✓ (Active)",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        // Real-time Live Countdown Timer Box (1 Day = 24 Hours)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF101827))
                                .border(1.dp, Color(0xFF34D399).copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(12.dp)
                                .testTag("premium_live_countdown_timer"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "MUDA ULIOBAKI WA KIFURUSHI (REAL-TIME COUNTDOWN • SIKU 1 = SAA 24)",
                                color = NeliGenreCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (screenProfile.isSmallPhone) 4.dp else 8.dp)
                            ) {
                                val units = listOf(
                                    "SIKU" to countdownBreakdown.days.toString(),
                                    "SAA" to String.format(java.util.Locale.US, "%02d", countdownBreakdown.hours),
                                    "DAKIKA" to String.format(java.util.Locale.US, "%02d", countdownBreakdown.minutes),
                                    "SEKUNDE" to String.format(java.util.Locale.US, "%02d", countdownBreakdown.seconds)
                                )
                                units.forEach { (label, value) ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E293B))
                                            .border(1.dp, Color(0x4400E5FF), RoundedCornerShape(10.dp))
                                            .padding(vertical = if (screenProfile.isSmallPhone) 6.dp else 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = value,
                                            color = Color(0xFFFBBF24),
                                            fontSize = if (screenProfile.isSmallPhone) 14.sp else 18.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                        Text(
                                            text = label,
                                            color = NeliTextSecondary,
                                            fontSize = if (screenProfile.isSmallPhone) 8.sp else 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Text(
                                text = subState.formatLiveCountdown(currentTimeMs),
                                color = Color(0xFF34D399),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        if (currentUser != null) {
                            Text(
                                text = "Mwanachama: ${currentUser.realName} (${currentUser.email})",
                                color = NeliGenreCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else if (subState.linkedUserEmail.isNotBlank()) {
                            Text(
                                text = "Mwanachama: ${subState.linkedUserName.ifBlank { "VIP User" }} (${subState.linkedUserEmail})",
                                color = NeliGenreCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = if (!subState.isFreeForeverAccount && subState.totalPackageDays > 0) {
                                "Kifurushi: ${subState.planTitle} • Jumla: Siku ${subState.totalPackageDays} (Saa ${subState.totalPackageHours})"
                            } else {
                                "Kifurushi: ${subState.planTitle} • TZS ${subState.amountTzs}"
                            },
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Simu: ${subState.phoneNumber} • Order ID: ${subState.orderId}",
                            color = NeliTextSecondary,
                            fontSize = 12.sp
                        )
                        if (subState.formattedActivationDate.isNotBlank()) {
                            Text(
                                text = "Ilianza: ${subState.formattedActivationDate} • Inaisha: ${subState.formattedExpiryDate}",
                                color = Color(0xFF34D399),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = "${subState.formatRemainingLabelAt(currentTimeMs)} (Inaisha: ${subState.formattedExpiryDate})",
                                color = Color(0xFF34D399),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Unaweza kuongeza kifurushi kingine hapa chini hata kabla muda haujaisha na siku zitajiongeza mbele moja kwa moja! Kifurushi kikiisha utarudi kuwa Free User.",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Post-Payment Login / Sign Up Card so user can sync across other devices & Cast
            item {
                PostPaymentLoginOrSignUpCard(
                    currentUser = currentUser,
                    subState = subState,
                    isAuthLoading = isAuthLoading,
                    authErrorMessage = authErrorMessage,
                    onSignInUser = onSignInUser,
                    onSignUpUser = onSignUpUser,
                    onNavigateToAccountTab = onNavigateToLoginOrSignUp
                )
            }
        }

        // 2. Step-by-Step Subscription Flow (Simple & Clean with a Single Top Back Button)
        item {
            when (checkoutStep) {
                PremiumCheckoutStep.CHOOSE_PLAN -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Hero Header per user mockup (NeliTv Premium - Your Entertainment, Your Way)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF281138), Color(0xFF100C1F))
                                    )
                                )
                                .border(1.dp, Color(0x55F59E0B), RoundedCornerShape(18.dp))
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(Color(0xFFFFD700), Color(0xFFFF8C00))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WorkspacePremium,
                                    contentDescription = "Crown",
                                    tint = Color.Black,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = "NeliTv Premium",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "Your Entertainment, Your Way • Choose How You Watch",
                                color = Color(0xFFFBBF24),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }

                        // OPTION 1: WATCH WITH ADS (Free Default)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("premium_watch_with_ads_card"),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                            border = BorderStroke(1.dp, Color(0x4434D399))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color(0xFF10B981))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "FREE",
                                                color = Color.Black,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                        Text(
                                            text = "WATCH WITH ADS",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }

                                    if (!isPremiumActive) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0x3310B981))
                                                .border(1.dp, Color(0xFF34D399), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "Active (Default) ✓",
                                                color = Color(0xFF34D399),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Standard access for every user. Enjoy all channels and video content for free with lightweight, non-intrusive ad breaks.",
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "• All channels & Azam live streams 100% free",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "• Ads in standard banner & 15-minute playback breaks",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "• Instant streaming (never blocks if an ad fails)",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }

                                if (!isPremiumActive) {
                                    OutlinedButton(
                                        onClick = onBack,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, Color(0xFF34D399)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = Color(0xFF34D399)
                                        )
                                    ) {
                                        Text(
                                            text = "Watch Free Live TV Now",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }

                        // OPTION 2: PAY FOR PREMIUM (VIP 100% Ad-Free)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("premium_pay_for_premium_card"),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1B0F28)),
                            border = BorderStroke(1.5.dp, Color(0xFFFF2A85))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(Color(0xFFFF2A85), Color(0xFFFF7A00))
                                                    )
                                                )
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "VIP AD-FREE",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                        Text(
                                            text = "PAY FOR PREMIUM",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }

                                    if (isPremiumActive) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0x33F59E0B))
                                                .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "Active VIP ✓",
                                                color = Color(0xFFFBBF24),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "100% Ad-Free uninterrupted streaming. No banners, no interstitial delays, zero ad breaks during live sports or movies.",
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "• Completely ad-free experience on all devices",
                                        color = Color(0xFFFBBF24),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "• Instant channel loading & VIP priority servers",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = "• Multi-device sync across phone, tablet & PC",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }

                                Text(
                                    text = "CHAGUA KIFURUSHI CHAKO:",
                                    color = Color(0xFF00E5FF),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )

                                // The 3 Official Plans (2 Days TSh 1,000 | 7 Days TSh 3,000 | 30 Days TSh 10,000)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SubscriptionPlanType.entries.forEach { plan ->
                                        val isSelected = plan.id == selectedPlan.id
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvCardGrow(
                                                    shape = RoundedCornerShape(14.dp),
                                                    onClick = { selectedPlanId = plan.id }
                                                )
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { selectedPlanId = plan.id }
                                                .border(
                                                    width = if (isSelected) 2.dp else 1.dp,
                                                    color = if (isSelected) Color(0xFFFF2A85) else Color(0x333B4874),
                                                    shape = RoundedCornerShape(14.dp)
                                                )
                                                .testTag("premium_plan_${plan.id}"),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isSelected) Color(0xFF2C133E) else Color(0xFF131023)
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = plan.titleSwahili,
                                                            color = Color.White,
                                                            fontSize = 15.sp,
                                                            fontWeight = FontWeight.Black
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(4.dp))
                                                                .background(Color(0xFF241538))
                                                                .padding(horizontal = 5.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = plan.badgeText,
                                                                color = Color(0xFF00E5FF),
                                                                fontSize = 9.sp,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = plan.subtitleSwahili,
                                                        color = NeliTextSecondary,
                                                        fontSize = 11.sp
                                                    )
                                                }

                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = plan.priceFormatted,
                                                        color = if (isSelected) Color(0xFFFF2A85) else Color(0xFFFBBF24),
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.Black
                                                    )
                                                    Text(
                                                        text = if (isSelected) "Imechaguliwa ✓" else "Gusa kuchagua",
                                                        color = if (isSelected) Color(0xFF34D399) else NeliTextSecondary,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(2.dp))

                                Button(
                                    onClick = {
                                        PaymentService.prewarmHarakaPayConnection()
                                        NeliSubscriptionManager.refreshDeviceIp(context)
                                        phoneInput = ""
                                        statusFeedbackMessage = null
                                        checkoutStep = PremiumCheckoutStep.ENTER_PHONE
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvButtonGrow(shape = RoundedCornerShape(14.dp))
                                        .height(52.dp)
                                        .testTag("premium_next_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2A85))
                                ) {
                                    Text(
                                        text = if (isPremiumActive) {
                                            "Ongeza Muda (+${selectedPlan.durationLabel} • ${selectedPlan.priceFormatted})"
                                        } else {
                                            "Lipa Sasa (${selectedPlan.titleSwahili} • ${selectedPlan.priceFormatted})"
                                        },
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        OutlinedButton(
                            onClick = {
                                nishalipaResultMessage = null
                                nishalipaIsSuccess = false
                                if (currentUser?.email?.contains("@nelitv.phone") == true) {
                                    nishalipaPhoneInput = currentUser.email.substringBefore("@")
                                }
                                showNishalipaDialog = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvButtonGrow(shape = RoundedCornerShape(14.dp))
                                .height(50.dp)
                                .testTag("premium_nishalipa_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.2.dp, Color(0xFF00E5FF)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color(0xFF00E5FF),
                                containerColor = Color(0x1400E5FF)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Nishalipa",
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Nishalipa Tayari (Thibitisha Muamala)",
                                color = Color(0xFF00E5FF),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                PremiumCheckoutStep.ENTER_PHONE -> {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("premium_enter_phone_card"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = NeliSurface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NeliSurfaceVariant)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Kifurushi ulichochagua:",
                                            color = NeliTextSecondary,
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = "${selectedPlan.titleSwahili} (${selectedPlan.durationLabel})",
                                            color = NeliTextPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = selectedPlan.priceFormatted,
                                        color = Color(0xFFFBBF24),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("premium_phone_input"),
                                label = { Text("Namba ya Simu (Mfano: 0712345678)") },
                                placeholder = { Text("0712345678") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.PhoneAndroid,
                                        contentDescription = null,
                                        tint = NeliMagenta
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = NeliTextPrimary,
                                    unfocusedTextColor = NeliTextPrimary,
                                    focusedBorderColor = NeliMagenta,
                                    unfocusedBorderColor = NeliBorder
                                )
                            )

                            Text(
                                text = "Utapokea ujumbe wa USSD Push kwenye simu yako (M-Pesa, Tigo Pesa / Mixx, Airtel Money au HaloPesa) kuweka PIN na kukamilisha malipo ya ${selectedPlan.priceFormatted}.",
                                color = NeliTextSecondary,
                                fontSize = 12.sp
                            )

                            if (!statusFeedbackMessage.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isErrorFeedback) Color(0xFF3B1219) else Color(0xFF0E2923)
                                        )
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isErrorFeedback) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isErrorFeedback) Color(0xFFF87171) else Color(0xFF34D399),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = statusFeedbackMessage!!,
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (isSubmittingPayment) return@Button
                                    val cleanPhone = PaymentService.normalizePhoneNumber(phoneInput)
                                    if (!PaymentService.isValidPhoneNumber(cleanPhone)) {
                                        isErrorFeedback = true
                                        statusFeedbackMessage = "Tafadhali weka namba sahihi ya simu ya Tanzania (mfano 0712345678)."
                                        return@Button
                                    }
                                    isSubmittingPayment = true
                                    statusFeedbackMessage = null
                                    coroutineScope.launch {
                                        val collectRes = paymentService.initiateUssdPushPayment(
                                            phone = cleanPhone,
                                            amount = selectedPlan.amountTzs,
                                            description = "Nelitv Premium (${selectedPlan.titleSwahili})"
                                        )
                                        isSubmittingPayment = false
                                        collectRes.onSuccess { resp ->
                                            NeliSubscriptionManager.savePendingOrder(
                                                context = context,
                                                plan = selectedPlan,
                                                phone = cleanPhone,
                                                orderId = resp.orderId
                                            )
                                            isErrorFeedback = false
                                            statusFeedbackMessage = "Ombi la malipo limetumwa kwenye simu $cleanPhone! Weka PIN kwenye simu yako."
                                            checkoutStep = PremiumCheckoutStep.WAITING_VERIFICATION
                                        }.onFailure { err ->
                                            isErrorFeedback = true
                                            statusFeedbackMessage = err.message ?: "Imeshindwa kutuma USSD push. Jaribu tena."
                                        }
                                    }
                                },
                                enabled = !isSubmittingPayment,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvButtonGrow(shape = RoundedCornerShape(14.dp))
                                    .height(54.dp)
                                    .testTag("premium_pay_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta)
                            ) {
                                if (isSubmittingPayment) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Inatuma USSD Push...",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Text(
                                        text = "Lipa ${selectedPlan.priceFormatted} Sasa",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                PremiumCheckoutStep.WAITING_VERIFICATION -> {
                    val pendingPlan = SubscriptionPlanType.entries.find { it.id == subState.pendingPlanId } ?: selectedPlan
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("premium_waiting_verification_card"),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = NeliSurface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            CircularProgressIndicator(
                                color = NeliGenreCyan,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(40.dp)
                            )

                            Text(
                                text = "Thibitisha Malipo Kwenye Simu",
                                color = NeliTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = "Weka PIN yako kwenye ujumbe wa USSD uliotumwa kwenye namba ${subState.pendingPhone.ifBlank { phoneInput }} kulipia ${pendingPlan.titleSwahili} (${pendingPlan.priceFormatted}).",
                                color = NeliTextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )

                            if (!statusFeedbackMessage.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isErrorFeedback) Color(0xFF3B1219) else Color(0xFF0E2923)
                                        )
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isErrorFeedback) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isErrorFeedback) Color(0xFFF87171) else Color(0xFF34D399),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = statusFeedbackMessage!!,
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val ordId = subState.pendingOrderId
                                    if (ordId.isBlank() || isVerifyingStatus) return@Button
                                    isVerifyingStatus = true
                                    statusFeedbackMessage = "Inahakiki malipo yako..."
                                    isErrorFeedback = false
                                    coroutineScope.launch {
                                        val checkRes = paymentService.verifyOrderStatus(ordId)
                                        isVerifyingStatus = false
                                        checkRes.onSuccess { statusObj ->
                                            if (statusObj.isCompleted) {
                                                NeliSubscriptionManager.activateVerifiedSubscription(
                                                    context = context,
                                                    plan = pendingPlan,
                                                    phone = subState.pendingPhone.ifBlank { phoneInput },
                                                    verifiedOrderId = ordId
                                                )
                                                isErrorFeedback = false
                                                statusFeedbackMessage = "Malipo yamethibitishwa! Sasa wewe ni Premium Member."
                                                checkoutStep = PremiumCheckoutStep.VERIFIED_SUCCESS
                                                if (pendingChannelToResume != null) {
                                                    onPaymentCompletedContinueWatching()
                                                }
                                            } else {
                                                isErrorFeedback = true
                                                statusFeedbackMessage =
                                                    "Malipo bado hayajakamilika (${statusObj.status}). Weka PIN kwenye simu kisha bonyeza Thibitisha Malipo."
                                            }
                                        }.onFailure { err ->
                                            isErrorFeedback = true
                                            statusFeedbackMessage = err.message ?: "Imeshindikana kuhakiki malipo. Jaribu tena."
                                        }
                                    }
                                },
                                enabled = !isVerifyingStatus,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvButtonGrow(shape = RoundedCornerShape(14.dp))
                                    .height(54.dp)
                                    .testTag("premium_ready_verify_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                            ) {
                                if (isVerifyingStatus) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Inathibitisha...", color = Color.White, fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Verified,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Thibitisha Malipo",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                PremiumCheckoutStep.VERIFIED_SUCCESS -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("premium_verified_success_card"),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF280D22))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.5.dp, Color(0xFFFF2E7E), RoundedCornerShape(18.dp))
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = "Verified Tick",
                                    tint = Color(0xFFFF4DA6),
                                    modifier = Modifier.size(56.dp)
                                )
                                Text(
                                    text = "✓ VERIFIED",
                                    color = Color(0xFFFF4DA6),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "Malipo Yamethibitishwa ✓",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (!subState.isFreeForeverAccount && subState.totalPackageDays > 0) {
                                        "Jumla ya muda wa kifurushi chako sasa ni Siku ${subState.totalPackageDays} (Saa ${subState.totalPackageHours}) mpaka ${subState.formattedExpiryDate}. Sasa channels zote zimefunguliwa kwako mpaka kifurushi chako kiishe."
                                    } else {
                                        "Sasa channels zote zimefunguliwa kwako mpaka kifurushi chako kiishe. Login au Sign Up hapa chini ili uweze kutumia kifurushi chako kwenye simu au TV nyingine yoyote."
                                    },
                                    color = Color(0xFFA7F3D0),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = {
                                        phoneInput = ""
                                        checkoutStep = PremiumCheckoutStep.CHOOSE_PLAN
                                        if (pendingChannelToResume != null) {
                                            onPaymentCompletedContinueWatching()
                                        } else {
                                            onBack()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (pendingChannelToResume != null) {
                                            "Endelea Kutazama ${pendingChannelToResume.name} Sasa"
                                        } else {
                                            "Endelea Kuangalia TV"
                                        },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        phoneInput = ""
                                        statusFeedbackMessage = null
                                        checkoutStep = PremiumCheckoutStep.CHOOSE_PLAN
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("premium_add_more_days_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AddCircle,
                                        contentDescription = null,
                                        tint = NeliGenreCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Ongeza Kifurushi Kingine Mbele (+Siku)",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (!isPremiumActive) {
                            PostPaymentLoginOrSignUpCard(
                                currentUser = currentUser,
                                subState = subState,
                                isAuthLoading = isAuthLoading,
                                authErrorMessage = authErrorMessage,
                                onSignInUser = onSignInUser,
                                onSignUpUser = onSignUpUser,
                                onNavigateToAccountTab = onNavigateToLoginOrSignUp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNishalipaDialog) {
        Dialog(
            onDismissRequest = {
                if (!isCheckingNishalipa) {
                    showNishalipaDialog = false
                    nishalipaResultMessage = null
                }
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.2.dp, Color(0xFF00E5FF), RoundedCornerShape(20.dp)),
                color = Color(0xFF0F1424),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x2600E5FF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Nishalipa",
                                    tint = Color(0xFF00E5FF),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Nishalipa (Hakiki Malipo)",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "Supabase Cloud Database Sync",
                                    color = Color(0xFF00E5FF),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (!isCheckingNishalipa) {
                                    showNishalipaDialog = false
                                    nishalipaResultMessage = null
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = NeliTextSecondary
                            )
                        }
                    }

                    Text(
                        text = "Ikiwa ulishafanya malipo kwenye simu hii, kwenye app nyingine, au kwenye website (Nelitv.online), andika namba yako ya simu hapa chini. Mfumo utaangalia kumbukumbu zako kwenye Supabase na kuwasha VIP papo hapo.",
                        color = NeliTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )

                    OutlinedTextField(
                        value = nishalipaPhoneInput,
                        onValueChange = {
                            nishalipaPhoneInput = it
                            nishalipaResultMessage = null
                        },
                        label = { Text("Namba ya simu uliyolipia") },
                        placeholder = { Text("07XXXXXXXX au 06XXXXXXXX") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = Color(0xFF00E5FF)
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("nishalipa_phone_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF00E5FF),
                            unfocusedBorderColor = Color(0x4400E5FF),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    if (!nishalipaResultMessage.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (nishalipaIsSuccess) Color(0x2610B981) else Color(0x26EF4444))
                                .border(
                                    1.dp,
                                    if (nishalipaIsSuccess) Color(0xFF10B981) else Color(0xFFEF4444),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = nishalipaResultMessage.orEmpty(),
                                color = if (nishalipaIsSuccess) Color(0xFFA7F3D0) else Color(0xFFFCA5A5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showNishalipaDialog = false
                                nishalipaResultMessage = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !isCheckingNishalipa
                        ) {
                            Text("Funga", color = NeliTextSecondary)
                        }

                        Button(
                            onClick = {
                                val cleanPhone = nishalipaPhoneInput.trim()
                                if (cleanPhone.length < 9) {
                                    nishalipaResultMessage = "Tafadhali ingiza namba kamili ya simu (mfano 0712345678)"
                                    nishalipaIsSuccess = false
                                    return@Button
                                }
                                isCheckingNishalipa = true
                                nishalipaResultMessage = null
                                coroutineScope.launch {
                                    val queryResult = NeliSupabaseSyncManager.querySubscriptionByPhone(cleanPhone)
                                    isCheckingNishalipa = false
                                    queryResult.onSuccess { record ->
                                        if (record != null && record.isActive) {
                                            NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(context, record)
                                            nishalipaIsSuccess = true
                                            val fmtDate = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.US).format(java.util.Date(record.expiresAtMs))
                                            nishalipaResultMessage = "Hongera! Malipo yako ya TSh ${record.amountPaid.toInt()} yamethibitishwa kwenye Supabase. VIP yako inafanya kazi mpaka $fmtDate!"
                                        } else if (record != null) {
                                            nishalipaIsSuccess = false
                                            nishalipaResultMessage = "Malipo yalipatikana kwenye Supabase lakini kifurushi chako kiliisha tarehe ${java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US).format(java.util.Date(record.expiresAtMs))}. Tafadhali lipia kifurushi kipya."
                                        } else {
                                            nishalipaIsSuccess = false
                                            nishalipaResultMessage = "Hakuna malipo yaliyopatikana kwenye Supabase kwa namba $cleanPhone. Tafadhali hakikisha umeandika namba sahihi uliyolipia."
                                        }
                                    }.onFailure { err ->
                                        nishalipaIsSuccess = false
                                        nishalipaResultMessage = "Hitilafu ya mtandao: ${err.message ?: "Haikuweza kuunganisha na Supabase"}"
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .testTag("nishalipa_confirm_check_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                            enabled = !isCheckingNishalipa
                        ) {
                            if (isCheckingNishalipa) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Inaangalia...", color = Color.Black, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (nishalipaIsSuccess) "Imethibitishwa ✓" else "Hakiki Malipo",
                                    color = Color.Black,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Post-Payment Login or Sign Up Card:
 * Displayed right after a successful payment so the user can Log In or Sign Up and bind their
 * verified subscription & profile data across all devices and Smart TV Cast sessions.
 */
@Composable
fun PostPaymentLoginOrSignUpCard(
    currentUser: UserAccountEntity?,
    subState: com.example.data.PremiumSubscriptionState,
    isAuthLoading: Boolean,
    authErrorMessage: String?,
    onSignInUser: (email: String, password: String) -> Unit,
    onSignUpUser: (realName: String, email: String, password: String) -> Unit,
    onNavigateToAccountTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLinked = currentUser != null || subState.isLinkedToUserAccount
    var isSignUpMode by rememberSaveable { mutableStateOf(false) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var emailInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by rememberSaveable { mutableStateOf("") }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("post_payment_auth_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141B2D))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, NeliGenreCyan.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0x2600E5FF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLinked) {
                            "Akaunti Yako Imeunganishwa na VIP & Cast HD ✓"
                        } else {
                            "Login au Sign Up (Baada ya Malipo)"
                        },
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Unganisha akaunti yako ili uweze ku-login kwenye simu au TV nyingine na data zako ziwepo kwenye Cast bila kugomagoma.",
                        color = NeliTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            if (isLinked) {
                val displayName = currentUser?.realName?.ifBlank { null }
                    ?: subState.linkedUserName.ifBlank { "VIP Member" }
                val displayEmail = currentUser?.email?.ifBlank { null }
                    ?: subState.linkedUserEmail
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E2923))
                        .border(1.dp, Color(0xFF10B981), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("post_payment_synced_badge")
                ) {
                    Text(
                        text = "✓ Akaunti Imeunganishwa: $displayName ($displayEmail)\nUnaweza ku-login kwenye kifaa kingine chochote na kifurushi chako cha ${subState.planTitle} pamoja na Cast HD vitaendelea kufanya kazi!",
                        color = Color(0xFFA7F3D0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            isSignUpMode = false
                            localValidationError = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isSignUpMode) NeliMagenta else NeliSurfaceVariant
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("post_payment_login_mode_button")
                    ) {
                        Text("Login", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            isSignUpMode = true
                            localValidationError = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSignUpMode) NeliMagenta else NeliSurfaceVariant
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("post_payment_signup_mode_button")
                    ) {
                        Text("Sign Up", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (isSignUpMode) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Jina Kamili (Real Name)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = NeliTextPrimary,
                            unfocusedTextColor = NeliTextPrimary,
                            focusedBorderColor = NeliGenreCyan,
                            unfocusedBorderColor = NeliBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_payment_auth_name_input")
                    )
                }

                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("Barua Pepe (Email Address)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = NeliTextPrimary,
                        unfocusedTextColor = NeliTextPrimary,
                        focusedBorderColor = NeliGenreCyan,
                        unfocusedBorderColor = NeliBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("post_payment_auth_email_input")
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it },
                    label = { Text("Nywila (Password)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = NeliTextPrimary,
                        unfocusedTextColor = NeliTextPrimary,
                        focusedBorderColor = NeliGenreCyan,
                        unfocusedBorderColor = NeliBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("post_payment_auth_password_input")
                )

                val errToShow = localValidationError ?: authErrorMessage
                if (!errToShow.isNullOrBlank()) {
                    Text(
                        text = errToShow,
                        color = Color(0xFFF87171),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val cleanEmail = emailInput.trim()
                            val cleanPass = passwordInput.trim()
                            if (cleanEmail.isBlank() || cleanPass.length < 4) {
                                localValidationError = "Tafadhali weka Email sahihi na Password (angalau herufi 4)."
                                return@Button
                            }
                            localValidationError = null
                            if (isSignUpMode) {
                                val cleanName = nameInput.trim().ifBlank { cleanEmail.substringBefore("@") }
                                onSignUpUser(cleanName, cleanEmail, cleanPass)
                            } else {
                                onSignInUser(cleanEmail, cleanPass)
                            }
                        },
                        enabled = !isAuthLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("post_payment_auth_submit_button")
                    ) {
                        Text(
                            text = if (isSignUpMode) "Sign Up & Hifadhi Data" else "Login & Hifadhi Data",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    OutlinedButton(
                        onClick = onNavigateToAccountTab,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("post_payment_go_to_account_button")
                    ) {
                        Text(
                            text = "Fungua Account Tab",
                            color = NeliGenreCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * MINI ADMIN PANEL SCREEN:
 * - Strictly accessible ONLY when logged in with `Admin@login.com` (Password `123456`).
 * - Includes Back button (`admin_panel_back_button`) and hardware BackHandler.
 * - Allows Admin to:
 *   1) Write SMS announcements that appear on the Top Notification Bar & trigger device notifications.
 *   2) Lock / Unlock all channels or individual channels for Free Users (while Premium Members always keep access).
 *   3) Add new Live TV channels immediately to the app catalog.
 *   4) Check HarakaPay Merchant Wallet & Float balance in TZS.
 */
@Composable
fun MiniAdminPanelScreen(
    currentUser: UserAccountEntity?,
    allChannels: List<LiveChannel>,
    onBack: () -> Unit,
    onOpenFullRealtimeAdminPanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isAdmin = NeliAdminManager.isAdminUser(currentUser)

    BackHandler(onBack = onBack)

    if (!isAdmin) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(NeliBackground)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = NeliLiveRed,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "Admin Access Only",
                    color = NeliTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "Panel hii inaonekana kwa Admin pekee baada ya ku-login kwa Admin@login.com.",
                    color = NeliTextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onBack) {
                    Text("Rudi Nyuma")
                }
            }
        }
        return
    }

    val activeSmsObj by NeliAdminManager.activeAdminSms.collectAsState()
    val currentSms = activeSmsObj?.message.orEmpty()
    val bannerPlacement by NeliAdminManager.adminBannerPlacement.collectAsState()
    val lockedChannelIds by NeliAdminManager.lockedChannelIds.collectAsState()
    val hiddenChannelIds by NeliAdminManager.hiddenChannelIds.collectAsState()
    val lockAllForFree by NeliAdminManager.areAllChannelsLocked.collectAsState()
    val lockAllAzamForFree by NeliAdminManager.areAllAzamChannelsLocked.collectAsState()
    val customAddedChannels by NeliAdminManager.customAddedChannels.collectAsState()
    val adminAllChannels = remember(allChannels, customAddedChannels, hiddenChannelIds) {
        com.example.data.ChannelRepository.getAllChannelsIncludingHiddenForAdmin()
    }

    var smsInput by rememberSaveable { mutableStateOf(currentSms) }
    var sendPushNotification by rememberSaveable { mutableStateOf(true) }
    var adminFeedback by remember { mutableStateOf<String?>(null) }

    // New channel inputs
    var newChannelName by rememberSaveable { mutableStateOf("") }
    var newChannelStreamUrl by rememberSaveable { mutableStateOf("") }
    var newChannelLogoUrl by rememberSaveable { mutableStateOf("") }
    var newChannelCategory by rememberSaveable { mutableStateOf("Sports") }
    var newChannelDesc by rememberSaveable { mutableStateOf("") }
    var lockNewChannelForFree by rememberSaveable { mutableStateOf(false) }

    // HarakaPay Balance state
    var balanceState by remember { mutableStateOf<HarakaPayBalanceResponse?>(null) }
    var isLoadingBalance by remember { mutableStateOf(false) }

    val categories = remember {
        listOf("Sports", "Azam TV", "Entertainment", "Movies", "News", "Kids", "Music", "Tanzania")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("mini_admin_panel_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header with Back Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(NeliSurfaceVariant)
                        .testTag("admin_panel_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Account",
                        tint = NeliTextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mini Admin Panel",
                        color = NeliTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Logged in as ${currentUser?.email ?: "Admin@login.com"}",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // Quick Button to Open the Full Real-Time Admin Panel (Analytics, Locations, Watching, Income & 5 Free Forever Accounts)
        item {
            Button(
                onClick = onOpenFullRealtimeAdminPanel,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("mini_admin_open_full_admin_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Verified,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Fungua Admin Panel Kuu (Real-Time Data & Locations)",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        if (!adminFeedback.isNullOrBlank()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E2923))
                        .border(1.dp, Color(0xFF10B981), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = adminFeedback!!,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 1. Admin Notification Studio (In-App Banner + Push Broadcast)
        item {
            AdminNotificationComposerCard(
                onFeedback = { adminFeedback = it }
            )
        }

        // 2. Add New Live TV Channel Section
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NeliSurface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddCircle,
                            contentDescription = null,
                            tint = NeliGenreCyan
                        )
                        Text(
                            text = "2. Ongeza Channel Mpya (Add Channel)",
                            color = NeliTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    OutlinedTextField(
                        value = newChannelName,
                        onValueChange = { newChannelName = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_channel_name_input"),
                        label = { Text("Jina la Channel (Mfano: Azam Sports 4 HD)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = newChannelStreamUrl,
                        onValueChange = { newChannelStreamUrl = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_channel_stream_url_input"),
                        label = { Text("Stream URL (.m3u8 / .mpd / .mp4)") },
                        placeholder = { Text("https://example.com/live/stream.m3u8") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = newChannelLogoUrl,
                        onValueChange = { newChannelLogoUrl = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_channel_logo_url_input"),
                        label = { Text("Logo URL (Hiari)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = newChannelDesc,
                        onValueChange = { newChannelDesc = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Maelezo ya Kipindi / Channel (Hiari)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Text(
                        text = "Kategoria ya Channel:",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { cat ->
                            val selected = cat.equals(newChannelCategory, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) NeliMagenta else NeliSurfaceVariant)
                                    .clickable { newChannelCategory = cat }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cat,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Funga channel hii kwa Free Users (Premium Only)",
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = lockNewChannelForFree,
                            onCheckedChange = { lockNewChannelForFree = it },
                            modifier = Modifier.testTag("admin_new_channel_lock_switch")
                        )
                    }

                    Button(
                        onClick = {
                            val addRes = NeliAdminManager.addChannelByAdmin(
                                context = context,
                                name = newChannelName,
                                streamUrl = newChannelStreamUrl,
                                thumbnailUrl = newChannelLogoUrl,
                                category = newChannelCategory,
                                description = newChannelDesc,
                                lockForFreeUsers = lockNewChannelForFree
                            )
                            addRes.onSuccess { added ->
                                adminFeedback = "Channel '${added.name}' imeongezwa kikamilifu kwenye Live TV!"
                                newChannelName = ""
                                newChannelStreamUrl = ""
                                newChannelLogoUrl = ""
                                newChannelDesc = ""
                            }.onFailure { err ->
                                adminFeedback = err.message ?: "Weka Jina la Channel na Stream URL kwanza."
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_add_channel_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = NeliGenreCyan)
                    ) {
                        Icon(Icons.Default.AddCircle, contentDescription = null, tint = Color.Black)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Add Channel kwenye App",
                            color = Color.Black,
                            fontWeight = FontWeight.Black
                        )
                    }

                    if (customAddedChannels.isNotEmpty()) {
                        HorizontalDivider(color = NeliBorder)
                        Text(
                            text = "Channels Zilizoongezwa na Admin (${customAddedChannels.size}) — Zinaweza Kufichwa tu (Hazifutwi):",
                            color = NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        customAddedChannels.forEach { customCh ->
                            val isHidden = hiddenChannelIds.contains(customCh.id)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NeliSurfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = customCh.name,
                                        color = NeliTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isHidden) {
                                            "${customCh.category} • IMEFICHWA (Hidden)"
                                        } else {
                                            "${customCh.category} • INAONEKANA (Visible)"
                                        },
                                        color = if (isHidden) Color(0xFFFBBF24) else Color(0xFF34D399),
                                        fontSize = 11.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val nowHidden = NeliAdminManager.toggleChannelHidden(context, customCh.id)
                                        adminFeedback = if (nowHidden) {
                                            "Channel '${customCh.name}' imefichwa (Hidden)."
                                        } else {
                                            "Channel '${customCh.name}' imerudishwa hewani (Visible)."
                                        }
                                    },
                                    modifier = Modifier.testTag("admin_hide_channel_${customCh.id}")
                                ) {
                                    Icon(
                                        imageVector = if (isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (isHidden) "Onyesha Channel" else "Ficha Channel",
                                        tint = if (isHidden) Color(0xFF34D399) else Color(0xFFFBBF24),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isHidden) "Onyesha" else "Ficha",
                                        color = if (isHidden) Color(0xFF34D399) else Color(0xFFFBBF24),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Lock / Unlock Channels for Free Users Section
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NeliSurface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = NeliLiveRed
                        )
                        Text(
                            text = "3. Funga / Fungua Channels (Free vs Premium)",
                            color = NeliTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Text(
                        text = "Ukifunga channel moja au zote hapa, Free Users watalazimika kulipia Premium (state ya kulipia). Kwa Premium Members waliodhibitishwa, channels zote zitaendelea kuwa WAZI mpaka kifurushi kiishe.",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )

                    // 3A. Global Master Switch: Lock ALL channels
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeliSurfaceVariant)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Funga Channels ZOTE (Global Master Lock)",
                                color = NeliTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (lockAllForFree) {
                                    "STATE YA KULIPIA: ZIMEFUNGWA ZOTE (Premium Pekee)"
                                } else {
                                    "Ziko wazi (isipokuwa ulizofunga moja moja hapa chini)"
                                },
                                color = if (lockAllForFree) Color(0xFFEF4444) else Color(0xFF34D399),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Switch(
                            checked = lockAllForFree,
                            onCheckedChange = { enabled ->
                                NeliAdminManager.setLockAllChannels(context, enabled)
                                adminFeedback = if (enabled) {
                                    "Channels ZOTE zimefungwa kwenye Firebase! Free Users wanatakiwa kulipia."
                                } else {
                                    "Channels zimefunguliwa kwenye Firebase kwa Free Users!"
                                }
                            },
                            modifier = Modifier.testTag("admin_lock_all_channels_switch"),
                            colors = SwitchDefaults.colors(checkedThumbColor = NeliLiveRed)
                        )
                    }

                    // 3B. Dedicated Azam TV Channels Lock & Paid State Controller
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF131D33))
                            .border(1.dp, NeliGenreCyan.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Funga Channels ZOTE za AZAM TV",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF0284C7))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "AZAM TV HD",
                                        color = Color.White,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                            Text(
                                text = if (lockAllAzamForFree || lockAllForFree) {
                                    "STATE YA KULIPIA: ZIMEFUNGWA (Inahitaji Kulipia Premium)"
                                } else {
                                    "STATE YA KULIPIA: WAZI BURE (Au kufungwa moja moja chini)"
                                },
                                color = if (lockAllAzamForFree || lockAllForFree) Color(0xFFEF4444) else Color(0xFF34D399),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Channels za Azam TV zimehifadhiwa ndani ya app, lakini kufunga/kufungua na state ya kulipia inadhibitiwa papo hapo kupitia Firebase na Admin.",
                                color = NeliTextSecondary,
                                fontSize = 10.sp
                            )
                        }
                        Switch(
                            checked = lockAllAzamForFree || lockAllForFree,
                            onCheckedChange = { enabled ->
                                NeliAdminManager.setLockAllAzamChannels(context, enabled)
                                adminFeedback = if (enabled) {
                                    "Channels ZOTE za Azam TV zimefungwa kwenye Firebase! Free Users wanatakiwa kulipia Premium."
                                } else {
                                    "Channels ZOTE za Azam TV zimefunguliwa kwenye Firebase (Wazi bure)!"
                                }
                            },
                            modifier = Modifier.testTag("admin_lock_all_azam_channels_switch"),
                            colors = SwitchDefaults.colors(checkedThumbColor = NeliGenreCyan)
                        )
                    }
                }
            }
        }

        // Individual Channels Lock & Hide List (No channel can be deleted — only hidden or locked)
        items(
            items = adminAllChannels,
            key = { ch -> "admin_lock_row_${ch.id}" }
        ) { channel ->
            val isAzamChannel = NeliAdminManager.isAzamChannel(channel) || channel.isAzamTvChannel
            val isChannelLocked = NeliAdminManager.isChannelLockedByAdmin(channel.id)
            val isChannelHidden = hiddenChannelIds.contains(channel.id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliSurface)
                    .border(
                        width = 1.dp,
                        color = when {
                            isChannelHidden -> Color(0xFFF59E0B).copy(alpha = 0.6f)
                            isChannelLocked -> NeliLiveRed.copy(alpha = 0.5f)
                            isAzamChannel -> NeliGenreCyan.copy(alpha = 0.35f)
                            else -> NeliBorder
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            isChannelHidden -> Icons.Default.VisibilityOff
                            isChannelLocked -> Icons.Default.Lock
                            else -> Icons.Default.LockOpen
                        },
                        contentDescription = null,
                        tint = when {
                            isChannelHidden -> Color(0xFFF59E0B)
                            isChannelLocked -> NeliLiveRed
                            else -> Color(0xFF34D399)
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = channel.name,
                                color = NeliTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isAzamChannel) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF0284C7))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "AZAM TV",
                                        color = Color.White,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                        Text(
                            text = when {
                                isChannelHidden -> "${channel.category} • IMEFICHWA (Hidden)"
                                isChannelLocked -> "${channel.category} • STATE: IMEFUNGWA (Lipiwa Premium)"
                                else -> "${channel.category} • STATE: WAZI BURE (Free & VIP)"
                            },
                            color = when {
                                isChannelHidden -> Color(0xFFFBBF24)
                                isChannelLocked -> Color(0xFFEF4444)
                                else -> Color(0xFF34D399)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            val nowHidden = NeliAdminManager.toggleChannelHidden(context, channel.id)
                            adminFeedback = if (nowHidden) {
                                "${channel.name} imefichwa (Hidden)."
                            } else {
                                "${channel.name} inaonekana sasa (Visible)."
                            }
                        },
                        modifier = Modifier.testTag("admin_toggle_hide_${channel.id}")
                    ) {
                        Icon(
                            imageVector = if (isChannelHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (isChannelHidden) "Onyesha Channel" else "Ficha Channel",
                            tint = if (isChannelHidden) Color(0xFF34D399) else Color(0xFFFBBF24)
                        )
                    }

                    Switch(
                        checked = isChannelLocked,
                        onCheckedChange = { shouldLock ->
                            NeliAdminManager.setSingleChannelLock(context, channel.id, shouldLock)
                            adminFeedback = if (shouldLock) {
                                "${channel.name}: State ya kulipia imebadilishwa kuwa IMEFUNGWA kwenye Firebase!"
                            } else {
                                "${channel.name}: State ya kulipia imebadilishwa kuwa WAZI BURE kwenye Firebase!"
                            }
                        },
                        modifier = Modifier.testTag("admin_toggle_lock_${channel.id}"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (isAzamChannel) NeliGenreCyan else NeliLiveRed
                        )
                    )
                }
            }
        }

        // 4. HarakaPay Merchant Balance Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NeliSurface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color(0xFF34D399)
                            )
                            Text(
                                text = "4. Salio la HarakaPay (TZS)",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        IconButton(
                            onClick = {
                                if (isLoadingBalance) return@IconButton
                                isLoadingBalance = true
                                coroutineScope.launch {
                                    balanceState = HarakaPayRepository.getBalance().getOrNull()
                                    isLoadingBalance = false
                                }
                            },
                            modifier = Modifier.testTag("admin_refresh_balance_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Angalia Salio",
                                tint = NeliGenreCyan
                            )
                        }
                    }

                    if (isLoadingBalance) {
                        Text("Inaangalia salio HarakaPay...", color = NeliTextSecondary, fontSize = 12.sp)
                    } else if (balanceState != null) {
                        val bal = balanceState!!
                        if (bal.success) {
                            Text(
                                text = "Wallet Balance: TZS ${bal.walletBalance} • Float: TZS ${bal.floatBalance}",
                                color = Color(0xFF34D399),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(
                                text = bal.errorMessage.ifBlank { "Imeshindwa kusoma salio." },
                                color = NeliTextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Text(
                            text = "Gusa kitufe cha Refresh kuangalia Wallet Balance na Float Balance yako ya HarakaPay.",
                            color = NeliTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * CLEAN SMART TV CAST MODAL DIALOG:
 * Shows ONLY:
 * 1. Available TVs & their list (TV Zilizopo)
 * 2. Tafuta TV / Search button
 * 3. Wireless TV Setting button
 * 4. Cast to Play Now button (blocks casting with "Pay to Watch" if Admin locked the channel and user has not paid)
 */
@Composable
fun NeliCastModalSheet(
    availableChannels: List<LiveChannel>,
    currentChannel: LiveChannel? = null,
    currentUser: UserAccountEntity? = null,
    onDismiss: () -> Unit,
    onGoToPremium: () -> Unit = {},
    onSelectChannelToWatchAndCast: (LiveChannel) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val connectedDevice by NeliCastManager.connectedDevice.collectAsState()
    val isCasting = connectedDevice != null
    val connectedTvName = connectedDevice?.name
    val castingChannel by NeliCastManager.castingChannel.collectAsState()
    val discoveredDevices by NeliCastManager.availableDevices.collectAsState()
    val castStatusMessage by NeliCastManager.statusMessage.collectAsState()
    val isPayToWatchBlocked by NeliCastManager.isPayToWatchBlocked.collectAsState()
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val lockedChannelIds by NeliAdminManager.lockedChannelIds.collectAsState()
    val lockAllForFree by NeliAdminManager.areAllChannelsLocked.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()
    var isSearchingTv by remember { mutableStateOf(true) }

    val selectedCastChannel = castingChannel
    var castCategoryFilter by rememberSaveable { mutableStateOf("All") }

    val isChannelLockedForUser = remember(
        selectedCastChannel?.id,
        currentUser,
        subState.isActiveNow,
        lockedChannelIds,
        lockAllForFree,
        regionInfo.isTanzania
    ) {
        regionInfo.isTanzania &&
            selectedCastChannel != null &&
            selectedCastChannel.isLiveBroadcast &&
            NeliAdminManager.isChannelLockedForUser(
                channelId = selectedCastChannel.id,
                currentUser = currentUser,
                isPremiumActive = subState.isActiveNow,
                context = context
            )
    }

    val triggerTvSearch: () -> Unit = {
        coroutineScope.launch {
            isSearchingTv = true
            NeliCastManager.refreshAvailableTvDevices(context)
            delay(450L)
            isSearchingTv = false
        }
    }

    LaunchedEffect(Unit) {
        isSearchingTv = true
        NeliCastManager.refreshAvailableTvDevices(context)
        delay(450L)
        isSearchingTv = false
    }

    val isRemotePlaying by NeliCastManager.isRemotePlaying.collectAsState()
    val remoteVolume by NeliCastManager.remoteVolume.collectAsState()
    val isRemoteMuted by NeliCastManager.isRemoteMuted.collectAsState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .testTag("cast_modal_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0B0F19)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        BorderStroke(
                            1.5.dp,
                            Brush.linearGradient(
                                listOf(Color(0xFF9333EA), Color(0xFF00E5FF), Color(0xFFEC4899))
                            )
                        ),
                        RoundedCornerShape(24.dp)
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Header: NeliTv Branding + App Title + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_nelitv_app_logo_1790873809763),
                            contentDescription = "NeliTv Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.5.dp, Color(0xFF00E5FF), RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Neli",
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "Tv",
                                    color = Color(0xFFEC4899),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Text(
                                text = "Watch • Discover • Enjoy",
                                color = NeliGenreCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E293B))
                            .testTag("cast_dialog_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Smart Casting Hero Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF3B0764), Color(0xFF1E1B4B), Color(0xFF0284C7))
                            )
                        )
                        .border(1.dp, Color(0x6600E5FF), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Smart Casting Made Easy!",
                                color = Color(0xFFFDE047),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Text(
                            text = "Enjoy NeliTv on your Big Screen",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Pay to Watch Banner if locked
                if (isChannelLockedForUser || isPayToWatchBlocked) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF2B161E))
                            .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(14.dp))
                            .padding(14.dp)
                            .testTag("cast_pay_to_watch_banner"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Pay to Watch",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Pay to Watch",
                                color = Color(0xFFFBBF24),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Text(
                            text = "Channel hii imefungwa hadi ulipie kifurushi cha Premium. Casting haikubaliwi hadi malipo yakamilike.",
                            color = Color.White,
                            fontSize = 12.sp
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                onGoToPremium()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cast_pay_to_watch_button")
                        ) {
                            Text(
                                text = "Pay to Watch",
                                color = Color.Black,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                // ==========================================
                // IF NOT CONNECTED: DEVICE SELECTION & SETUP
                // ==========================================
                if (!isCasting) {
                    // Step 1 & 2 Progress
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0F2E23))
                                .border(1.dp, Color(0xFF10B981), RoundedCornerShape(10.dp))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("1", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                                Text("Open & Tap Cast ✓", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E1B4B))
                                .border(1.dp, Color(0xFF818CF8), RoundedCornerShape(10.dp))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF6366F1)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("2", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                                Text("Select Your TV", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Device Selection Title & Refresh
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cast,
                                contentDescription = null,
                                tint = NeliGenreCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Cast to Available Devices",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        IconButton(
                            onClick = triggerTvSearch,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E293B))
                                .testTag("cast_search_again_button")
                        ) {
                            if (isSearchingTv) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = NeliGenreCyan,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh",
                                    tint = NeliGenreCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // List of compatible devices
                    if (isSearchingTv) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF131B2E))
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = NeliGenreCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Inatafuta Smart TV na vifaa vya Cast kwenye Wi-Fi...",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }
                    } else if (discoveredDevices.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF131B2E))
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = null,
                                tint = Color(0xFF64748B),
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "Hakuna Smart TV iliyopatikana kwenye Wi-Fi bado",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Hakikisha Smart TV yako au kifaa cha Google Cast / Apple TV kiko kwenye mtandao (Wi-Fi) mmoja na simu hii.",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = triggerTvSearch,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = NeliGenreCyan)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tafuta Tena (Search)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            discoveredDevices.forEach { device: CastTvDevice ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF131B2E))
                                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                                    .clickable {
                                        NeliCastManager.connectToTv(device = device, context = context)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("cast_device_item_${device.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (device.isAirPlay) Color(0xFF1E1B4B) else Color(0xFF0C243B)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tv,
                                            contentDescription = null,
                                            tint = if (device.isAirPlay) Color(0xFFA78BFA) else Color(0xFF38BDF8),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = device.name,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${device.protocol} • ${device.subtitle}",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFF9333EA), Color(0xFFEC4899))
                                            )
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Connect",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Apple TV Direct IP Connect
                    var showManualIpInput by rememberSaveable { mutableStateOf(false) }
                    var manualIpText by rememberSaveable { mutableStateOf("") }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF131B2E))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showManualIpInput = !showManualIpInput },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = Color(0xFFA78BFA),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Apple TV / AirPlay Direct IP Connection",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Icon(
                                imageVector = if (showManualIpInput) Icons.Default.Close else Icons.Default.AddCircle,
                                contentDescription = null,
                                tint = NeliTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (showManualIpInput) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = manualIpText,
                                    onValueChange = { manualIpText = it },
                                    placeholder = { Text("192.168.1.50", fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.weight(1f).testTag("cast_manual_ip_input")
                                )
                                Button(
                                    onClick = {
                                        val ip = manualIpText.trim()
                                        if (ip.isNotBlank()) {
                                            NeliCastManager.connectByManualIp(
                                                ip = ip,
                                                isAirPlay = true,
                                                channel = selectedCastChannel,
                                                currentUser = currentUser,
                                                context = context
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.testTag("cast_manual_ip_connect_button")
                                ) {
                                    Text("Connect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // How It Works Card (Matching Infographic)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF101A2F))
                            .border(1.dp, Color(0xFF1E3A8A), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFFFDE047),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "How It Works",
                                color = Color(0xFFFDE047),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black
                            )
                        }

                        Text(
                            text = "Your phone becomes a remote control, and the video plays directly on TV.",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp
                        )

                        val benefits = listOf(
                            "No notifications on TV",
                            "Independent playback",
                            "Control: Play, Pause, Next, Volume",
                            "Works even if you get a call or message"
                        )
                        benefits.forEach { benefit ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color.Black,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                                Text(
                                    text = benefit,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Supported Devices Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF131B2E))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFDE047),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Supported Devices",
                                color = Color(0xFFFDE047),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Google Cast (Chromecast)",
                                "Google TV & Android TV",
                                "Apple TV (AirPlay)",
                                "NVIDIA Shield",
                                "All Smart TVs (Samsung, LG, etc.)"
                            ).forEach { devLabel ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1E293B))
                                        .border(1.dp, Color(0x3300E5FF), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = devLabel,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // System Cast Settings Button
                    OutlinedButton(
                        onClick = { NeliCastManager.openSystemCastSettings(context) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("cast_open_system_settings_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8))
                    ) {
                        Icon(
                            imageVector = Icons.Default.SettingsRemote,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Wireless TV Display Settings",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Bottom Banner: "Cast Once. Enjoy Forever! FREE FOREVER!"
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF047857), Color(0xFF0F766E), Color(0xFF1E3A8A))
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AllInclusive,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(24.dp)
                                )
                                Column {
                                    Text(
                                        text = "Cast Once. Enjoy Forever!",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                    Text(
                                        text = "100% Free Forever with Ads",
                                        color = Color(0xFF6EE7B7),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF10B981))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "FREE FOREVER!",
                                    color = Color.Black,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                } else {
                    // ==========================================
                    // IF CONNECTED: STANDBY SCREEN & PHONE REMOTE
                    // ==========================================

                    // Step 3: Connected Banner
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF064E3B), Color(0xFF065F46), Color(0xFF047857))
                                )
                            )
                            .border(1.dp, Color(0xFF10B981), RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981)),
                                    contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connected!",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = "Your TV ($connectedTvName) is ready to watch.",
                                    color = Color(0xFFA7F3D0),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.CastConnected,
                                contentDescription = null,
                                tint = Color(0xFF6EE7B7),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    // Step 4: Standby Screen Display (Styled like NeliTv Big Screen in Infographic)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp)),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF030712)),
                        border = BorderStroke(2.dp, Brush.horizontalGradient(listOf(Color(0xFF9333EA), Color(0xFF00E5FF))))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF0F172A), Color(0xFF020617))
                                    )
                                )
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Standby Screen Header
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_nelitv_app_logo_1790873809763),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Row {
                                    Text("Neli", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                                    Text("Tv", color = Color(0xFFEC4899), fontSize = 22.sp, fontWeight = FontWeight.Black)
                                }
                            }

                            Text(
                                text = "Your TV is connected!",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                text = "Play any channel or movie on your phone to start watching here.",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
                                        )
                                    )
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Watch • Discover • Enjoy",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Active streaming title
                            selectedCastChannel?.let { activeCh ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF1E293B))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Playing: ${activeCh.name}",
                                            color = NeliGenreCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "1080p Anti-Stutter HD",
                                            color = Color(0xFF34D399),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Phone Remote Control Card (Shown whenever media is streaming on TV)
                    if (selectedCastChannel != null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF111827)),
                            border = BorderStroke(1.dp, Color(0xFF374151))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PhoneAndroid,
                                            contentDescription = null,
                                            tint = Color(0xFFF472B6),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Phone Remote Control",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Black
                                        )
                                    }

                                    Text(
                                        text = if (isRemotePlaying) "Playing on TV ▶" else "Paused ⏸",
                                        color = if (isRemotePlaying) Color(0xFF34D399) else Color(0xFFFBBF24),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Playback controls row: Rewind 10s, Play/Pause, Forward 10s
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    IconButton(
                                        onClick = { NeliCastManager.seekRemote(-10) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1F2937))
                                            .testTag("remote_seek_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FastRewind,
                                            contentDescription = "Rewind 10s",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = { NeliCastManager.toggleRemotePlayPause() },
                                        modifier = Modifier
                                            .size(60.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(Color(0xFF9333EA), Color(0xFFEC4899))
                                                )
                                            )
                                            .testTag("remote_play_pause_button")
                                    ) {
                                        Icon(
                                            imageVector = if (isRemotePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isRemotePlaying) "Pause" else "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = { NeliCastManager.seekRemote(10) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1F2937))
                                            .testTag("remote_seek_forward_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FastForward,
                                            contentDescription = "Forward 10s",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }

                                // Volume Slider Row
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            IconButton(
                                                onClick = { NeliCastManager.toggleRemoteMute() },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isRemoteMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                                    contentDescription = "Mute",
                                                    tint = if (isRemoteMuted) Color(0xFFEF4444) else NeliGenreCyan,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Text(
                                                text = "TV Volume",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }

                                        Text(
                                            text = if (isRemoteMuted) "Muted" else "${(remoteVolume * 100).toInt()}%",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    Slider(
                                        value = if (isRemoteMuted) 0f else remoteVolume,
                                        onValueChange = { NeliCastManager.setRemoteVolume(it) },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color(0xFF00E5FF),
                                            activeTrackColor = Color(0xFF00E5FF),
                                            inactiveTrackColor = Color(0xFF334155)
                                        ),
                                        modifier = Modifier.fillMaxWidth().testTag("remote_volume_slider")
                                    )
                                }
                            }
                        }
                    }

                    // Complete Channel & Movie Picker Section (Automatic list to choose from)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0D1527))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = NeliGenreCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (selectedCastChannel == null) "Chagua Channel ya Kuplay kwenye TV:" else "Badilisha Channel / Movie kwenye TV:",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Category Filter Chips
                        val castCategories = listOf("All", "Sports", "Movies", "Kids", "Series", "News")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            castCategories.forEach { cat ->
                                val isSelected = castCategoryFilter.equals(cat, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSelected) Color(0xFF9333EA) else Color(0xFF1E293B)
                                        )
                                        .clickable { castCategoryFilter = cat }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = cat,
                                        color = if (isSelected) Color.White else Color(0xFF94A3B8),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Filtered Channels List
                        val filteredList = remember(availableChannels, castCategoryFilter) {
                            if (castCategoryFilter.equals("All", ignoreCase = true)) {
                                availableChannels
                            } else {
                                availableChannels.filter {
                                    it.category.contains(castCategoryFilter, ignoreCase = true) ||
                                        it.name.contains(castCategoryFilter, ignoreCase = true)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            filteredList.take(12).forEach { ch ->
                                val isCurrentlyCasting = ch.id == selectedCastChannel?.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isCurrentlyCasting) Color(0xFF1E1B4B) else Color(0xFF131B2E)
                                        )
                                        .border(
                                            1.dp,
                                            if (isCurrentlyCasting) Color(0xFF00E5FF) else Color(0xFF1E293B),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFF1F2937)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tv,
                                                contentDescription = null,
                                                tint = if (isCurrentlyCasting) Color(0xFF00E5FF) else Color(0xFF94A3B8),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        Column {
                                            Text(
                                                text = ch.name,
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${ch.category} • Anti-Stutter 1080p",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 10.sp
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            NeliCastManager.startCastingMedia(
                                                channel = ch,
                                                currentUser = currentUser,
                                                context = context
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isCurrentlyCasting) Color(0xFF10B981) else Color(0xFF9333EA)
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(34.dp).testTag("cast_play_on_tv_${ch.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isCurrentlyCasting) Icons.Default.CastConnected else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isCurrentlyCasting) "Playing on TV" else "Play on TV",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Independent playback confirmation
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "TV playback is independent of phone notifications, lock screen, and incoming phone calls.",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Bottom Disconnect & Keep Watching Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { NeliCastManager.disconnectCast() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cast_disconnect_button")
                        ) {
                            Text(
                                text = "Stop Casting",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cast_keep_watching_button")
                        ) {
                            Text(
                                text = "Keep Watching",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog displayed when a Free User clicks on a Live TV channel that has been locked by the Admin.
 * Includes a Back button at the top and bottom as well as updated subscription package prices.
 */
@Composable
fun LockedChannelPremiumDialog(
    channel: LiveChannel,
    onDismiss: () -> Unit,
    onGoToPremium: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .testTag("locked_channel_premium_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1324))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF1A1230), Color(0xFF0D1120))
                        )
                    )
                    .border(1.4.dp, Color(0xCCF59E0B), RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x2EF59E0B))
                            .border(1.dp, Color(0x88F59E0B), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "VIP CHANNEL",
                            color = Color(0xFFFDE68A),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0x22FFFFFF))
                            .testTag("locked_dialog_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Funga",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0x44F59E0B), Color(0x18FF007A))
                            )
                        )
                        .border(1.2.dp, Color(0x99FBBF24), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Channel Imefungwa",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(26.dp)
                    )
                }

                Text(
                    text = channel.name,
                    color = Color.White,
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )

                Text(
                    text = "Channel hii ni ya VIP. Lipia kifurushi sasa ufungue channel ZOTE za VIP (Azam Sports 1–4, Super Sport, EPL, Movies) papo hapo bila matangazo.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.5.sp,
                    lineHeight = 17.5.sp,
                    textAlign = TextAlign.Center
                )

                // Compact Siku / Wiki / Mwezi preview strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "Siku 1" to "1,000",
                        "Wiki 1" to "3,000",
                        "Mwezi 1" to "10,000"
                    ).forEach { (duration, price) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF171E35))
                                .border(1.dp, Color(0x33FBBF24), RoundedCornerShape(10.dp))
                                .padding(vertical = 7.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = duration,
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "$price TSh",
                                color = Color(0xFFFDE047),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                        }
                    }
                }

                Button(
                    onClick = onGoToPremium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(listOf(NeliMagenta, Color(0xFFFF7A00)))
                        )
                        .testTag("locked_dialog_go_premium_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Lipia Sasa • Fungua VIP",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}
