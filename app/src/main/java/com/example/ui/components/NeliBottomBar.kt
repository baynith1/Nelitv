package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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

    val barBgColor = if (isLightMode) Color(0xFFFFFFFF) else Color(0xFF0A0A0D)
    val dividerColor = if (isLightMode) Color(0x1A000000) else Color(0xFF1E1E24)
    val activeAccent = NeliMagenta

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
            HorizontalDivider(
                thickness = 0.75.dp,
                color = dividerColor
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
            isLightMode -> Color(0xFF6B5D75)
            else -> Color(0xFFA3A3AD)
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
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                    tint = itemColor,
                    modifier = Modifier.size(23.dp)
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
