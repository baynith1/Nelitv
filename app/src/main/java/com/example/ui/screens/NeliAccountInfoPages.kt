package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NeliBlackBlueGlow
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMainBackgroundBrush
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSunsetCoral
import com.example.ui.theme.NeliTextMuted
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange

const val NELIPLAY_WEB_URL = "https://neliplay.ai.studio/"
const val NELIPLAY_PRIVACY_URL = "https://neliplay.ai.studio/privacy-policy"
const val NELIPLAY_TERMS_URL = "https://neliplay.ai.studio/terms-of-service"
const val NELIPLAY_SUPPORT_EMAIL = "neliplay.contact@gmail.com"

enum class AccountInfoPageType(val title: String) {
    ABOUT_NELIPLAY("About NeliPlay"),
    HELP_FAQ("Help Center & FAQ"),
    PRIVACY_TERMS("Privacy Policy & Terms")
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Open in browser: $url", Toast.LENGTH_LONG).show()
    }
}

private fun openSupportEmail(context: android.content.Context, subject: String) {
    try {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$NELIPLAY_SUPPORT_EMAIL?subject=${Uri.encode(subject)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Contact: $NELIPLAY_SUPPORT_EMAIL", Toast.LENGTH_LONG).show()
    }
}

/**
 * Reusable Account Info Card (About NeliPlay, Help Center & FAQ, Privacy Policy & Terms)
 * in NeliPlay's cohesive Pink + Warm Orange + Subtle Black-Blue design language.
 */
@Composable
fun AccountInfoPagesCard(
    onOpenPage: (AccountInfoPageType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = NeliThemeManager.isLightMode
    val cardBg = if (isLight) Color.White else Color(0xFF0C1428)
    val cardBorder = if (isLight) NeliPink.copy(alpha = 0.16f) else Color(0xFF1F3058)
    val dividerColor = if (isLight) Color(0x14FF2A85) else Color.White.copy(alpha = 0.08f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MeSectionTitleLabel(title = "SUPPORT & LEGAL")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                .testTag("account_info_pages_card")
        ) {
            AccountInfoLinkRow(
                icon = Icons.Default.Info,
                iconTint = NeliPink,
                title = "About NeliPlay",
                subtitle = "Platform features, mission & global streaming overview",
                testTag = "about_neliplay_page_button",
                onClick = { onOpenPage(AccountInfoPageType.ABOUT_NELIPLAY) }
            )
            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
            AccountInfoLinkRow(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = NeliWarmOrange,
                title = "Help Center & FAQ",
                subtitle = "Quick answers on playback, downloads, accounts & TV mode",
                testTag = "faq_page_button",
                onClick = { onOpenPage(AccountInfoPageType.HELP_FAQ) }
            )
            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
            AccountInfoLinkRow(
                icon = Icons.Default.Policy,
                iconTint = NeliSunsetCoral,
                title = "Privacy Policy & Terms",
                subtitle = "Data protection, offline storage & user agreement",
                testTag = "privacy_terms_page_button",
                onClick = { onOpenPage(AccountInfoPageType.PRIVACY_TERMS) }
            )
        }
    }
}

@Composable
private fun AccountInfoLinkRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MeColoredIconBadge(icon = icon, accent = iconTint)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 11.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NeliTextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Full-screen Detail Sub-Page for About NeliPlay, Help Center & FAQ, and Privacy Policy & Terms.
 * Unified with NeliPlay's signature Pink + Warm Orange + Subtle Black-Blue visual system.
 */
@Composable
fun AccountInfoDetailScreen(
    pageType: AccountInfoPageType,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val isLight = NeliThemeManager.isLightMode
    val cardBg = if (isLight) Color.White else Color(0xFF0C1428)
    val cardBorder = if (isLight) NeliPink.copy(alpha = 0.16f) else Color(0xFF1F3058)
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = maxOf(cutoutTop, statusTop, 16.dp) + 8.dp

    val pageSubtitle = when (pageType) {
        AccountInfoPageType.ABOUT_NELIPLAY -> "Our platform, story & capabilities"
        AccountInfoPageType.HELP_FAQ -> "Troubleshooting & streaming guides"
        AccountInfoPageType.PRIVACY_TERMS -> "Your privacy & service agreement"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush),
        contentAlignment = Alignment.TopCenter
    ) {
        if (!isLight) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NeliPink.copy(alpha = 0.18f),
                                NeliWarmOrange.copy(alpha = 0.09f),
                                Color.Transparent
                            ),
                            center = Offset(220f, 70f),
                            radius = 620f
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(top = safeTop)
                .testTag("account_info_detail_screen")
        ) {
            // Top Bar with 48dp Back Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("info_page_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(cardBg)
                            .border(1.dp, cardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Me",
                            tint = NeliTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pageType.title,
                        color = NeliTextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pageSubtitle,
                        color = NeliTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 108.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (pageType) {
                    AccountInfoPageType.ABOUT_NELIPLAY -> {
                        item(key = "about_hero") {
                            InfoPageHeroBanner(
                                icon = Icons.Default.Info,
                                badgeText = "NELIPLAY STREAMING",
                                title = "NeliPlay",
                                subtitle = "Fast, reliable Live TV, Movies, Series, ShortTV, and offline entertainment built for phones, tablets, and Android TV.",
                                isLight = isLight
                            )
                        }
                        item(key = "about_what") {
                            InfoCardBlock(
                                badge = "OUR PLATFORM",
                                title = "What is NeliPlay?",
                                body = "NeliPlay is an all-in-one digital streaming platform designed to make watching live television channels, full movies, multi-season series, short dramas, and curated African & international entertainment effortless on every screen.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "about_features") {
                            InfoCardBlock(
                                badge = "KEY FEATURES",
                                title = "Built for Smooth Viewing",
                                body = "• Live TV & Sports: Curated African, Swahili, News, Kids, and International channels with instant switching.\n" +
                                    "• Movies, Series & ShortTV: Organized library with watch history, resume playback, and personal My List.\n" +
                                    "• Offline Downloads: Save episodes and movies on your device so you can watch anytime without internet.\n" +
                                    "• Adaptive Streaming: Smart quality control (Auto, Data Saver, HD 1080p) plus Picture-in-Picture miniplayer.\n" +
                                    "• Cross-Device Support: Optimized for Android mobile, tablets, Smart TVs, and Web.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "about_contact") {
                            InfoCardBlock(
                                badge = "OFFICIAL LINKS",
                                title = "Website & Support",
                                body = "Official Website: $NELIPLAY_WEB_URL\nSupport Email: $NELIPLAY_SUPPORT_EMAIL\n\nThank you for streaming with NeliPlay.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "about_actions") {
                            InfoExternalLinksRow(
                                primaryLabel = "Open NeliPlay Web",
                                primaryIcon = Icons.Default.Language,
                                onPrimaryClick = { openExternalUrl(context, NELIPLAY_WEB_URL) },
                                secondaryLabel = "Email Support",
                                secondaryIcon = Icons.Default.Email,
                                onSecondaryClick = { openSupportEmail(context, "NeliPlay App Inquiry") }
                            )
                        }
                    }

                    AccountInfoPageType.HELP_FAQ -> {
                        item(key = "faq_hero") {
                            InfoPageHeroBanner(
                                icon = Icons.Default.SupportAgent,
                                badgeText = "HELP CENTER",
                                title = "How can we help?",
                                subtitle = "Find quick answers about video playback, offline downloads, account sign-in, and device setup.",
                                isLight = isLight
                            )
                        }
                        item(key = "faq_1") {
                            InfoCardBlock(
                                badge = "01 • PLAYBACK",
                                title = "Why is a video or live channel buffering?",
                                body = "Buffering usually comes from a temporary drop in mobile data or Wi-Fi speed. Open Me → Settings → Playback Quality and switch to Auto or Data Saver, or tap Reload inside the player.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "faq_2") {
                            InfoCardBlock(
                                badge = "02 • DOWNLOADS",
                                title = "How do Offline Downloads work?",
                                body = "Tap the Download button on any supported movie or series episode. Once completed, open Library → Downloads to watch even with zero internet connection.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "faq_3") {
                            InfoCardBlock(
                                badge = "03 • ACCOUNT",
                                title = "How do I sign in or change my profile name?",
                                body = "Go to the Me tab and choose Google Sign-In or Email & Password. After signing in, tap the pink Edit icon next to your name anytime to update how your display name appears.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "faq_4") {
                            InfoCardBlock(
                                badge = "04 • SECURITY",
                                title = "How do I lock or reset Midnight 18+ access?",
                                body = "Open Me → Settings → Midnight 18+ Security to adjust your Auto-Lock timeout, update your custom Midnight PIN, or reset a forgotten PIN using your registered birthday.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "faq_5") {
                            InfoCardBlock(
                                badge = "05 • TV & PC",
                                title = "Can I watch NeliPlay on Smart TV or Web?",
                                body = "Yes! NeliPlay adapts automatically to Android TV with full D-pad remote support. You can also visit $NELIPLAY_WEB_URL from any desktop browser.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "faq_actions") {
                            InfoExternalLinksRow(
                                primaryLabel = "Contact Support",
                                primaryIcon = Icons.Default.Email,
                                onPrimaryClick = { openSupportEmail(context, "NeliPlay Help & Support Request") },
                                secondaryLabel = "Visit Website",
                                secondaryIcon = Icons.Default.Language,
                                onSecondaryClick = { openExternalUrl(context, NELIPLAY_WEB_URL) }
                            )
                        }
                    }

                    AccountInfoPageType.PRIVACY_TERMS -> {
                        item(key = "legal_hero") {
                            InfoPageHeroBanner(
                                icon = Icons.Default.Security,
                                badgeText = "PRIVACY & LEGAL",
                                title = "Privacy & Terms",
                                subtitle = "We protect your account data, respect your viewing privacy, and keep our terms clear and transparent.",
                                isLight = isLight
                            )
                        }
                        item(key = "legal_1") {
                            InfoCardBlock(
                                badge = "PRIVACY POLICY",
                                title = "1. Information We Collect",
                                body = "When you use NeliPlay, we only collect information needed to deliver your streaming experience: your account profile details (display name and email when you sign in), personal watchlist, watch history progress, and playback preferences. Guest browsing stays on your device.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "legal_2") {
                            InfoCardBlock(
                                badge = "DATA USAGE",
                                title = "2. How Your Data Is Used",
                                body = "Your data is strictly used to sync your My List and Watch History, remember your preferred theme and quality settings, protect Midnight 18+ privacy locks, and improve app stability. NeliPlay does not sell your personal information to third parties.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "legal_3") {
                            InfoCardBlock(
                                badge = "OFFLINE & PERMISSIONS",
                                title = "3. Local Storage & Permissions",
                                body = "Downloaded media is stored securely in NeliPlay's private app storage on your device. Optional permissions such as Notifications are only requested when needed and can be toggled anytime in Settings.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "legal_4") {
                            InfoCardBlock(
                                badge = "TERMS OF SERVICE",
                                title = "4. Acceptable Use",
                                body = "NeliPlay is provided for personal, non-commercial viewing. Users agree not to misuse streaming infrastructure, redistribute protected media, or attempt unauthorized access to platform services.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "legal_5") {
                            InfoCardBlock(
                                badge = "YOUR RIGHTS",
                                title = "5. Account & Data Control",
                                body = "You may update your profile name, clear your local watch history, remove downloaded files, or sign out at any time from the Me tab. For account deletion or privacy questions, contact $NELIPLAY_SUPPORT_EMAIL.",
                                cardBg = cardBg,
                                cardBorder = cardBorder
                            )
                        }
                        item(key = "legal_actions") {
                            InfoExternalLinksRow(
                                primaryLabel = "Privacy Policy Web",
                                primaryIcon = Icons.Default.Policy,
                                onPrimaryClick = { openExternalUrl(context, NELIPLAY_PRIVACY_URL) },
                                secondaryLabel = "Terms Web",
                                secondaryIcon = Icons.Default.Language,
                                onSecondaryClick = { openExternalUrl(context, NELIPLAY_TERMS_URL) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoPageHeroBanner(
    icon: ImageVector,
    badgeText: String,
    title: String,
    subtitle: String,
    isLight: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (isLight) {
                    Brush.linearGradient(listOf(Color.White, Color(0xFFFFEFE9)))
                } else {
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF161F3E),
                            Color(0xFF0E162D),
                            Color(0xFF1F122A)
                        )
                    )
                }
            )
            .border(
                1.dp,
                Brush.horizontalGradient(
                    listOf(
                        NeliPink.copy(alpha = 0.55f),
                        NeliWarmOrange.copy(alpha = 0.45f),
                        NeliBlackBlueGlow.copy(alpha = 0.30f)
                    )
                ),
                RoundedCornerShape(24.dp)
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(NeliLogoGradientBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(NeliPink.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = NeliWarmOrange,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp
                    )
                }
                Text(
                    text = title,
                    color = NeliTextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        Text(
            text = subtitle,
            color = NeliTextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
    }
}

@Composable
private fun InfoCardBlock(
    badge: String,
    title: String,
    body: String,
    cardBg: Color,
    cardBorder: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            NeliPink.copy(alpha = 0.18f),
                            NeliWarmOrange.copy(alpha = 0.16f)
                        )
                    )
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = badge,
                color = NeliWarmOrange,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp
            )
        }
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = body,
            color = NeliTextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.5.sp
        )
    }
}

@Composable
private fun InfoExternalLinksRow(
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    secondaryIcon: ImageVector,
    onSecondaryClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(NeliLogoButtonBrush)
                .clickable(onClick = onPrimaryClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = primaryIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = primaryLabel,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        OutlinedButton(
            onClick = onSecondaryClick,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, NeliWarmOrange.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = NeliWarmOrange.copy(alpha = 0.10f)
            ),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = secondaryIcon,
                contentDescription = null,
                tint = NeliWarmOrange,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = secondaryLabel,
                color = NeliTextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
