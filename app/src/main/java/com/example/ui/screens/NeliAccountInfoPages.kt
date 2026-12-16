package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary

enum class AccountInfoPageType(val title: String) {
    ABOUT_NELIPLAY("About NeliPlay"),
    ABOUT_BAYNITH_ALEX("About Baynith Alex"),
    ABOUT_NELSON_BETRAM("About Nelson Betram"),
    HELP_FAQ("Help Center & FAQ"),
    PRIVACY_TERMS("Privacy Policy & Terms")
}

const val APP_BRAND_NAME = "NeliPlay"
const val NELIPLAY_WEB_URL = "https://neliplay.ai.studio"
const val NELIPLAY_GITHUB_URL = "https://github.com/baynith1/Nelitv"
const val BAYNITH_GITHUB_URL = "https://github.com/baynith1"
const val BAYNITH_EMAIL = "alexbaineth@gmail.com"

private fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
    }
}

private fun openEmailIntent(context: Context, email: String, subject: String) {
    try {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Displays About NeliPlay, About Baynith Alex, About Nelson Betram, Help Center & FAQ,
 * and Privacy Policy & Terms inside the Me ("Account") tab.
 */
@Composable
fun NeliAccountSupportAndPagesSection(
    onOpenPage: (AccountInfoPageType) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("account_support_and_pages_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(NeliSurface)
                .border(1.dp, NeliBorder, RoundedCornerShape(20.dp))
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "About & Information",
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            AccountPageLinkRow(
                icon = Icons.Default.Info,
                iconTint = NeliMagenta,
                title = "About NeliPlay",
                subtitle = "Streaming Movies, Series, Short TV & Live TV",
                testTag = "about_neliplay_page_button",
                onClick = { onOpenPage(AccountInfoPageType.ABOUT_NELIPLAY) }
            )

            AccountPageLinkRow(
                icon = Icons.Default.Code,
                iconTint = NeliGenreCyan,
                title = "About Baynith Alex",
                subtitle = "Co-Founder & Lead Developer • Profile & Links",
                testTag = "about_baynith_alex_page_button",
                onClick = { onOpenPage(AccountInfoPageType.ABOUT_BAYNITH_ALEX) }
            )

            AccountPageLinkRow(
                icon = Icons.Default.Person,
                iconTint = Color(0xFFA855F7),
                title = "About Nelson Betram",
                subtitle = "Co-Founder & Director • Profile & Links",
                testTag = "about_nelson_betram_page_button",
                onClick = { onOpenPage(AccountInfoPageType.ABOUT_NELSON_BETRAM) }
            )

            AccountPageLinkRow(
                icon = Icons.AutoMirrored.Filled.HelpOutline,
                iconTint = Color(0xFFF59E0B),
                title = "Help Center & FAQ",
                subtitle = "Download limits (5/24h), Direct App Links & Streaming",
                testTag = "faq_page_button",
                onClick = { onOpenPage(AccountInfoPageType.HELP_FAQ) }
            )

            AccountPageLinkRow(
                icon = Icons.Default.Policy,
                iconTint = Color(0xFF22C55E),
                title = "Privacy Policy & Terms",
                subtitle = "Data protection, streaming & usage terms",
                testTag = "privacy_terms_page_button",
                onClick = { onOpenPage(AccountInfoPageType.PRIVACY_TERMS) }
            )
        }
    }
}

@Composable
private fun AccountPageLinkRow(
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
            .defaultMinSize(minHeight = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(NeliSurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 11.5.sp
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NeliTextSecondary
        )
    }
}

/**
 * Full-screen detail view for About NeliPlay, About Baynith Alex, About Nelson Betram,
 * Help Center & FAQ, and Privacy Policy & Terms inside the Me tab.
 */
@Composable
fun AccountInfoDetailScreen(
    pageType: AccountInfoPageType,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("account_info_detail_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(NeliSurfaceVariant)
                    .testTag("account_info_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NeliTextPrimary
                )
            }

            Text(
                text = pageType.title,
                color = NeliTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 100.dp)
        ) {
            when (pageType) {
                AccountInfoPageType.ABOUT_NELIPLAY -> {
                    item {
                        ProfileHeroHeaderCard(
                            badge = "OFFICIAL STREAMING PLATFORM",
                            title = "NeliPlay",
                            subtitle = "Movies • Series • Anime • Short TV • Live TV",
                            icon = Icons.Default.VerifiedUser,
                            accentColor = NeliMagenta
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "ABOUT NELIPLAY",
                            title = "Next-Generation Entertainment",
                            body = "NeliPlay is a fast, lightweight entertainment platform bringing Movies, TV Series, Anime, vertical Short TV dramas, and Live TV together in one sleek mobile and Android TV experience.\n\n" +
                                "Engineered for smooth scrolling, instant playback, smart search recommendations, offline downloads, and direct WhatsApp in-app sharing."
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "KEY FEATURES",
                            title = "Built for Everyday Viewing",
                            body = "• Smart Search & Discovery: Instant suggestions with typo-tolerant matching across titles, years, genres, and cast.\n" +
                                "• Offline Downloads: Save up to 5 movies or episodes every 24 hours for free, or watch a quick rewarded ad for extra downloads anytime.\n" +
                                "• Direct In-App Sharing: Share any title to WhatsApp or send the NeliPlay APK directly to friends.\n" +
                                "• Adaptive Quality & Low Bando Mode: Smooth HD and data-saving playback on Wi-Fi or mobile data."
                        )
                    }
                    item {
                        ExternalLinkActionCard(
                            heading = "Official NeliPlay Links",
                            links = listOf(
                                ExternalLinkItem(
                                    label = "Open NeliPlay Official Website",
                                    sublabel = NELIPLAY_WEB_URL,
                                    icon = Icons.Default.Language,
                                    primary = true,
                                    testTag = "neliplay_website_link_button",
                                    onClick = { openExternalUrl(context, NELIPLAY_WEB_URL) }
                                ),
                                ExternalLinkItem(
                                    label = "Official APK Releases (GitHub)",
                                    sublabel = NELIPLAY_GITHUB_URL,
                                    icon = Icons.Default.Code,
                                    primary = false,
                                    testTag = "neliplay_github_link_button",
                                    onClick = { openExternalUrl(context, NELIPLAY_GITHUB_URL) }
                                )
                            )
                        )
                    }
                }

                AccountInfoPageType.ABOUT_BAYNITH_ALEX -> {
                    item {
                        ProfileHeroHeaderCard(
                            badge = "CO-FOUNDER & LEAD DEVELOPER",
                            title = "Baynith Alex",
                            subtitle = "Creator & Chief Architect of NeliPlay",
                            icon = Icons.Default.Code,
                            accentColor = NeliGenreCyan
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "PROFILE",
                            title = "Building Modern Media Experiences",
                            body = "Baynith Alex is the Co-Founder and Lead Developer behind NeliPlay, specializing in high-performance Android streaming architecture, adaptive video players, cloud catalog synchronization, and responsive user interfaces."
                        )
                    }
                    item {
                        ExternalLinkActionCard(
                            heading = "Connect with Baynith Alex",
                            links = listOf(
                                ExternalLinkItem(
                                    label = "GitHub Profile",
                                    sublabel = BAYNITH_GITHUB_URL,
                                    icon = Icons.Default.Code,
                                    primary = true,
                                    testTag = "baynith_github_button",
                                    onClick = { openExternalUrl(context, BAYNITH_GITHUB_URL) }
                                ),
                                ExternalLinkItem(
                                    label = "NeliPlay Platform",
                                    sublabel = NELIPLAY_WEB_URL,
                                    icon = Icons.Default.Language,
                                    primary = false,
                                    testTag = "baynith_web_button",
                                    onClick = { openExternalUrl(context, NELIPLAY_WEB_URL) }
                                ),
                                ExternalLinkItem(
                                    label = "Email Baynith Alex",
                                    sublabel = BAYNITH_EMAIL,
                                    icon = Icons.Default.Email,
                                    primary = false,
                                    testTag = "baynith_email_button",
                                    onClick = { openEmailIntent(context, BAYNITH_EMAIL, "Hello from NeliPlay") }
                                )
                            )
                        )
                    }
                }

                AccountInfoPageType.ABOUT_NELSON_BETRAM -> {
                    item {
                        ProfileHeroHeaderCard(
                            badge = "CO-FOUNDER & DIRECTOR",
                            title = "Nelson Betram",
                            subtitle = "Co-Founder, Strategy & Content Operations at NeliPlay",
                            icon = Icons.Default.Person,
                            accentColor = Color(0xFFA855F7)
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "PROFILE",
                            title = "Vision, Content & Community Growth",
                            body = "Nelson Betram is Co-Founder and Director at NeliPlay, driving platform vision, curated cinema & series programming, user experience direction, and community partnerships to make quality entertainment accessible everywhere."
                        )
                    }
                    item {
                        ExternalLinkActionCard(
                            heading = "Connect & Official Links",
                            links = listOf(
                                ExternalLinkItem(
                                    label = "NeliPlay Official Website",
                                    sublabel = NELIPLAY_WEB_URL,
                                    icon = Icons.Default.Language,
                                    primary = true,
                                    testTag = "nelson_web_button",
                                    onClick = { openExternalUrl(context, NELIPLAY_WEB_URL) }
                                ),
                                ExternalLinkItem(
                                    label = "NeliPlay Official Project",
                                    sublabel = NELIPLAY_GITHUB_URL,
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    primary = false,
                                    testTag = "nelson_project_button",
                                    onClick = { openExternalUrl(context, NELIPLAY_GITHUB_URL) }
                                )
                            )
                        )
                    }
                }

                AccountInfoPageType.HELP_FAQ -> {
                    item {
                        InfoCardBlock(
                            badge = "FAQ #1 • DAILY DOWNLOAD LIMIT",
                            title = "How does the 5 downloads per 24 hours limit work?",
                            body = "Every user gets 5 free downloads per 24-hour window across any combination of movies, series, or episodes. Once you use all 5 free downloads, you can watch one short rewarded ad per additional download, and your 5 free downloads automatically reset after 24 hours."
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "FAQ #2 • WHATSAPP DEEP LINKS",
                            title = "How do shared links open directly inside NeliPlay?",
                            body = "When someone shares a movie or series link on WhatsApp, tapping it opens the title directly inside NeliPlay instead of a browser. If your phone asks which app to use, go to Me -> Share NeliPlay -> Enable Direct In-App Links and allow supported links."
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "FAQ #3 • LOW BANDO SAVER",
                            title = "How does Low Bando Saver save mobile data?",
                            body = "In Me -> Auto Quality & Mobile Data, select 'Low Bando'. The player automatically optimizes video bitrate so you can watch full movies, series, and matches smoothly using minimal mobile data."
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "FAQ #4 • PICTURE-IN-PICTURE (PiP)",
                            title = "How does Picture-in-Picture work?",
                            body = "PiP works when you leave the app while watching a movie or live stream. Pressing the Back button from fullscreen landscape cleanly returns you to the portrait player page."
                        )
                    }
                }

                AccountInfoPageType.PRIVACY_TERMS -> {
                    item {
                        InfoCardBlock(
                            badge = "PRIVACY POLICY",
                            title = "Your Privacy & Data Security",
                            body = "NeliPlay respects your privacy. Your account profile, watchlist, search history, and offline downloads are stored securely on your device and synced only with your signed-in account. We never sell your personal information to third-party data brokers."
                        )
                    }
                    item {
                        InfoCardBlock(
                            badge = "TERMS OF SERVICE",
                            title = "NeliPlay Usage & Streaming Terms",
                            body = "By using NeliPlay, you agree to use the app for personal, non-commercial entertainment. App updates, shared APK files, and official links are provided exclusively through NeliPlay's official distribution channels."
                        )
                    }
                }
            }
        }
    }
}

private data class ExternalLinkItem(
    val label: String,
    val sublabel: String,
    val icon: ImageVector,
    val primary: Boolean,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun ProfileHeroHeaderCard(
    badge: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF171A34), Color(0xFF21122E))
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.18f))
                .border(1.dp, accentColor.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accentColor,
                modifier = Modifier.size(28.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = badge,
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun ExternalLinkActionCard(
    heading: String,
    links: List<ExternalLinkItem>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = heading,
            color = NeliTextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold
        )
        links.forEach { link ->
            if (link.primary) {
                Button(
                    onClick = link.onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag(link.testTag)
                ) {
                    Icon(
                        imageVector = link.icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link.label,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = link.sublabel,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                OutlinedButton(
                    onClick = link.onClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag(link.testTag)
                ) {
                    Icon(
                        imageVector = link.icon,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link.label,
                            color = NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = link.sublabel,
                            color = NeliTextSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoCardBlock(
    badge: String,
    title: String,
    body: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = badge,
            color = NeliGenreCyan,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = body,
            color = NeliTextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
    }
}
