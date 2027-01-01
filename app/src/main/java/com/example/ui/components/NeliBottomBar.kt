package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.rememberNeliScreenProfile

enum class BottomNavTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_tab_home"),
    LIVE_TV("Live TV", Icons.Filled.LiveTv, Icons.Outlined.LiveTv, "nav_tab_live_tv"),
    DISCOVERY("Discovery", Icons.Filled.Explore, Icons.Outlined.Explore, "nav_tab_discovery"),
    LIBRARY("Library", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_tab_library"),
    ACCOUNT("Me", Icons.Filled.Person, Icons.Outlined.Person, "nav_tab_account");

    companion object {
        val SEARCH: BottomNavTab get() = DISCOVERY
        val DOWNLOAD: BottomNavTab get() = LIBRARY
    }
}

/**
 * Clean Docked Bottom Navigation Bar in NeliPlay's Signature OLED & Magenta Palette:
 * - Exact 5 destinations: Home, Live TV, Discovery, Library, Me.
 * - Red/Magenta dot badge on Library while downloads are active, and on Me when an app update exists.
 * - Respects Android WindowInsets.navigationBars cleanly so bottom items are never cut off.
 */
@Composable
fun NeliBottomBar(
    selectedTab: BottomNavTab,
    onTabSelected: (BottomNavTab) -> Unit,
    activeDownloadCount: Int = 0,
    hasAppUpdateAvailable: Boolean = false,
    @Suppress("UNUSED_PARAMETER") shortsPreviewPosterUrl: String = "",
    @Suppress("UNUSED_PARAMETER") onOpenShorts: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val screenProfile = rememberNeliScreenProfile()
    val isNarrow = screenProfile.isSmallPhone || screenProfile.widthDp < 360

    val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
    val holidayTheme = celebrationState.effectiveThemeId
    val isHolidayActive = holidayTheme != com.example.celebration.CelebrationThemeId.DEFAULT

    val barBgColor = when {
        isLightMode -> Color(0xFFFFFFFF)
        isHolidayActive -> Color(holidayTheme.bannerStartHex)
        else -> Color(0xFF070C1B)
    }
    val activeAccent = if (isHolidayActive) Color(holidayTheme.accentHex) else NeliMagenta
    val pinkOrangeAccentBrush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        if (isHolidayActive) {
            listOf(
                Color(holidayTheme.accentHex),
                Color(holidayTheme.secondaryHex),
                Color(holidayTheme.accentHex)
            )
        } else {
            listOf(
                com.example.ui.theme.NeliPink,
                com.example.ui.theme.NeliWarmOrange,
                com.example.ui.theme.NeliBlackBlueAccent
            )
        }
    )

    Surface(
        color = barBgColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("neli_bottom_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.2.dp)
                    .background(
                        if (isLightMode) {
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(
                                    com.example.ui.theme.NeliPink.copy(alpha = 0.35f),
                                    com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.35f)
                                )
                            )
                        } else {
                            pinkOrangeAccentBrush
                        }
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val showDot = when (tab) {
                        BottomNavTab.LIBRARY -> activeDownloadCount > 0
                        BottomNavTab.ACCOUNT -> hasAppUpdateAvailable
                        else -> false
                    }
                    BottomNavItemCell(
                        tab = tab,
                        isSelected = selectedTab == tab,
                        isNarrow = isNarrow,
                        isLightMode = isLightMode,
                        activeAccent = activeAccent,
                        showBadgeDot = showDot,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavItemCell(
    tab: BottomNavTab,
    isSelected: Boolean,
    isNarrow: Boolean,
    isLightMode: Boolean,
    activeAccent: Color,
    showBadgeDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val itemColor by animateColorAsState(
        targetValue = when {
            isSelected -> activeAccent
            isLightMode -> Color(0xFF4B556E)
            else -> Color(0xFF93A3C2)
        },
        label = "neli_bottom_nav_tint"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .testTag(tab.tag)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (isSelected) {
                            Modifier.background(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    listOf(
                                        com.example.ui.theme.NeliPink.copy(alpha = if (isLightMode) 0.16f else 0.24f),
                                        com.example.ui.theme.NeliWarmOrange.copy(alpha = if (isLightMode) 0.16f else 0.24f)
                                    )
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                    tint = if (isSelected) com.example.ui.theme.NeliWarmOrange else itemColor,
                    modifier = Modifier.size(22.dp)
                )
                if (showBadgeDot) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-1).dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(NeliLiveRed)
                    )
                }
            }

            Text(
                text = tab.label,
                color = itemColor,
                fontSize = if (isNarrow) 9.5.sp else 10.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Adaptive Tablet Navigation Rail for Medium (`>= 600.dp`) and Expanded (`>= 900.dp`) tablets.
 * Replaces the phone bottom bar with an ergonomic left-side rail featuring NeliPlay branding,
 * glowing active pill indicators, badge dots, and >= 52.dp touch targets.
 */
@Composable
fun NeliTabletNavigationRail(
    selectedTab: BottomNavTab,
    onTabSelected: (BottomNavTab) -> Unit,
    activeDownloadCount: Int = 0,
    hasAppUpdateAvailable: Boolean = false,
    isExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val railBgColor = if (isLightMode) Color(0xFFFFFFFF) else Color(0xFF070C1C)
    val dividerColor = if (isLightMode) Color(0x1A000000) else Color(0xFF1D2C4F)
    val activePillBrush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        listOf(
            com.example.ui.theme.NeliPink.copy(alpha = if (isLightMode) 0.15f else 0.22f),
            com.example.ui.theme.NeliWarmOrange.copy(alpha = if (isLightMode) 0.15f else 0.22f)
        )
    )
    val railWidth = if (isExpanded) 204.dp else 84.dp

    Row(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(railBgColor)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Vertical))
            .testTag("neli_tablet_nav_rail")
    ) {
        Column(
            modifier = Modifier
                .width(railWidth - 1.dp)
                .fillMaxHeight()
                .padding(top = 24.dp, bottom = 16.dp, start = 10.dp, end = 10.dp),
            horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // NeliPlay Brand Header in Tablet Rail (Pink & Orange main emblem)
            Row(
                modifier = Modifier
                    .padding(horizontal = if (isExpanded) 8.dp else 0.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    com.example.ui.theme.NeliPink,
                                    com.example.ui.theme.NeliWarmOrange
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "N",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                if (isExpanded) {
                    Column {
                        Text(
                            text = "NeliPlay",
                            color = if (isLightMode) Color(0xFF0E1529) else Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "Tablet Cinema",
                            color = if (isLightMode) Color(0xFF4B556E) else Color(0xFF8FA3C8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            HorizontalDivider(
                color = dividerColor,
                thickness = 0.75.dp,
                modifier = Modifier
                    .width(railWidth - 24.dp)
                    .padding(vertical = 4.dp)
            )

            BottomNavTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val showDot = when (tab) {
                    BottomNavTab.LIBRARY -> activeDownloadCount > 0
                    BottomNavTab.ACCOUNT -> hasAppUpdateAvailable
                    else -> false
                }
                val itemColor by animateColorAsState(
                    targetValue = when {
                        isSelected -> NeliMagenta
                        isLightMode -> Color(0xFF4B556E)
                        else -> Color(0xFF93A3C2)
                    },
                    label = "tablet_rail_tint_${tab.name}"
                )

                if (isExpanded) {
                    Row(
                        modifier = Modifier
                            .size(width = railWidth - 20.dp, height = 52.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .then(
                                if (isSelected) Modifier.background(activePillBrush)
                                else Modifier
                            )
                            .clickable { onTabSelected(tab) }
                            .padding(horizontal = 14.dp)
                            .testTag("tablet_${tab.tag}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) com.example.ui.theme.NeliWarmOrange else itemColor,
                                modifier = Modifier.size(24.dp)
                            )
                            if (showDot) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-1).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(NeliLiveRed)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            color = itemColor,
                            fontSize = 14.5.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .size(width = railWidth - 20.dp, height = 58.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .then(
                                if (isSelected) Modifier.background(activePillBrush)
                                else Modifier
                            )
                            .clickable { onTabSelected(tab) }
                            .testTag("tablet_${tab.tag}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) com.example.ui.theme.NeliWarmOrange else itemColor,
                                modifier = Modifier.size(24.dp)
                            )
                            if (showDot) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-1).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(NeliLiveRed)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            color = itemColor,
                            fontSize = 10.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(dividerColor)
        )
    }
}

/**
 * Floating Centered Pill Navigation Bar for Tablet Portrait mode:
 * Groups all 5 navigation items together in a sleek centered floating capsule above the system bar
 * (never stretched edge-to-edge like a phone bottom bar).
 */
@Composable
fun NeliTabletFloatingBottomNav(
    selectedTab: BottomNavTab,
    onTabSelected: (BottomNavTab) -> Unit,
    activeDownloadCount: Int = 0,
    hasAppUpdateAvailable: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isLightMode = NeliThemeManager.isLightMode
    val pillBgColor = if (isLightMode) Color(0xF7FFFFFF) else Color(0xF00B1328)
    val pillBorderBrush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        listOf(
            com.example.ui.theme.NeliPink.copy(alpha = if (isLightMode) 0.30f else 0.45f),
            com.example.ui.theme.NeliWarmOrange.copy(alpha = if (isLightMode) 0.30f else 0.45f),
            com.example.ui.theme.NeliBlackBlueGlow.copy(alpha = if (isLightMode) 0.22f else 0.35f)
        )
    )
    val activePillBrush = androidx.compose.ui.graphics.Brush.horizontalGradient(
        listOf(
            com.example.ui.theme.NeliPink.copy(alpha = if (isLightMode) 0.16f else 0.25f),
            com.example.ui.theme.NeliWarmOrange.copy(alpha = if (isLightMode) 0.16f else 0.25f)
        )
    )

    Box(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = pillBgColor,
            shape = RoundedCornerShape(34.dp),
            tonalElevation = 6.dp,
            shadowElevation = 14.dp,
            modifier = Modifier
                .wrapContentWidth()
                .border(1.dp, pillBorderBrush, RoundedCornerShape(34.dp))
                .testTag("neli_tablet_floating_nav")
        ) {
            Row(
                modifier = Modifier
                    .wrapContentWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val showDot = when (tab) {
                        BottomNavTab.LIBRARY -> activeDownloadCount > 0
                        BottomNavTab.ACCOUNT -> hasAppUpdateAvailable
                        else -> false
                    }
                    val itemColor by animateColorAsState(
                        targetValue = when {
                            isSelected -> NeliMagenta
                            isLightMode -> Color(0xFF4B556E)
                            else -> Color(0xFFA0B0CE)
                        },
                        label = "tablet_floating_tint_${tab.name}"
                    )

                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .then(
                                if (isSelected) Modifier.background(activePillBrush)
                                else Modifier
                            )
                            .clickable { onTabSelected(tab) }
                            .padding(horizontal = 16.dp)
                            .testTag("tablet_floating_${tab.tag}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label,
                                tint = if (isSelected) com.example.ui.theme.NeliWarmOrange else itemColor,
                                modifier = Modifier.size(22.dp)
                            )
                            if (showDot) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 2.dp, y = (-1).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(NeliLiveRed)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            color = itemColor,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}


