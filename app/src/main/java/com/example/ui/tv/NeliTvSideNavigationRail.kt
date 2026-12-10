package com.example.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.BottomNavTab
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary

data class TvNavItem(
    val tab: BottomNavTab,
    val title: String,
    val icon: ImageVector,
    val tag: String
)

val TvNavItems = listOf(
    TvNavItem(BottomNavTab.HOME, "Home", Icons.Default.Home, "tv_nav_home"),
    TvNavItem(BottomNavTab.LIVE_TV, "Live TV", Icons.Default.LiveTv, "tv_nav_live_tv"),
    TvNavItem(BottomNavTab.DISCOVERY, "Discovery", Icons.Default.Explore, "tv_nav_discovery"),
    TvNavItem(BottomNavTab.LIBRARY, "Library", Icons.Default.VideoLibrary, "tv_nav_library"),
    TvNavItem(BottomNavTab.ACCOUNT, "Account", Icons.Default.Person, "tv_nav_account")
)

/**
 * Smart TV Side Navigation Rail:
 * - Pure OLED dark surface tuned for crisp D-Pad remote navigation.
 * - Cleanly displays Home, Discovery, Search, and Downloads with zero AI clutter.
 */
@Composable
fun NeliTvSideNavigationRail(
    selectedTab: BottomNavTab,
    onTabSelected: (BottomNavTab) -> Unit,
    activeDownloadCount: Int = 0,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF06080F),
        modifier = modifier
            .width(232.dp)
            .fillMaxHeight()
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
            )
            .testTag("tv_side_navigation_rail")
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(vertical = 24.dp, horizontal = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // TV Brand Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.neli_logo),
                        contentDescription = "Neliplay Logo",
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.2.dp, NeliLogoGradientBrush, RoundedCornerShape(10.dp))
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Neli",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "play",
                                style = TextStyle(
                                    brush = NeliLogoGradientBrush,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Black
                                )
                            )
                        }
                        Text(
                            text = "ANDROID TV • HD",
                            color = NeliGenreCyan,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Navigation Items: Home, Live TV, Discovery, Library
                TvNavItems.forEach { item ->
                    val isSelected = selectedTab == item.tab
                    val itemBgColor by animateColorAsState(
                        targetValue = if (isSelected) Color(0x30FF0080) else Color.White.copy(alpha = 0.03f),
                        label = "tv_nav_bg"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) NeliMagenta else NeliTextSecondary,
                        label = "tv_nav_icon"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(itemBgColor)
                            .then(
                                if (isSelected) {
                                    Modifier.border(
                                        width = 1.2.dp,
                                        color = NeliMagenta.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                } else {
                                    Modifier.border(
                                        width = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.06f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                }
                            )
                            .tvGeminiFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusScale = 1.03f,
                                onClick = { onTabSelected(item.tab) }
                            )
                            .clickable { onTabSelected(item.tab) }
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                            .testTag(item.tag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isSelected) NeliMagenta else Color.Transparent)
                        )
                        if (item.tab == BottomNavTab.LIBRARY && activeDownloadCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(containerColor = NeliMagenta) {
                                        Text(
                                            text = "$activeDownloadCount",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.title,
                                    tint = iconTint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title,
                                tint = iconTint,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Text(
                            text = item.title,
                            color = if (isSelected) NeliTextPrimary else NeliTextSecondary,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                    }
                }
            }

            // Bottom TV status footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Neliplay Cinema TV",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "D-Pad Remote Ready",
                    color = NeliGenreCyan.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
