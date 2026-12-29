package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.tv.LocalTvConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.AdminTopSmsNotificationBanner
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager

/**
 * Redesigned Non-Overlapping Direct Top Header Bar:
 * - Displays Admin SMS Notification Bar at the top when published by Admin.
 * - Header contains: Left = Brand Logo, Right = Search Button + Cast to Large TV Button.
 */
@Composable
fun TopNavBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSearchOpen: Boolean,
    onToggleSearch: () -> Unit,
    activeTabLabel: String = "Live TV",
    isOfflineMode: Boolean = false,
    onOfflineClick: () -> Unit = {},
    onBrandClick: () -> Unit = {},
    showScanToCastCamIcon: Boolean = true,
    isScanToCastActive: Boolean = false,
    onScanToCastCamClick: () -> Unit = {},
    isCastActive: Boolean = false,
    onCastClick: () -> Unit = {},
    onPremiumClick: () -> Unit = {},
    isActiveMember: Boolean = false,
    onOpenNeliAi: () -> Unit = {},
    adminSmsMessage: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val isLightMode = NeliThemeManager.isLightMode
    val headerBgColor = if (isLightMode) Color(0xFFFFFFFF) else Color(0xFF060B1A)
    val isTvDevice = LocalTvConfiguration.current.isTvDevice

    // Always sit cleanly below the visible Android status bar & display cutout with breathing room
    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTopPadding = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 20.dp) + 10.dp

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(headerBgColor)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(top = safeTopPadding)
            .testTag("top_nav_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Clean Brand Logo (Neliplay)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onBrandClick() }
                    .padding(vertical = 4.dp)
                    .testTag("header_brand_logo")
            ) {
                val celebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
                com.example.celebration.NeliDynamicBrandLogo(
                    size = 34.dp,
                    themeId = celebrationState.effectiveLogoId,
                    cornerRadius = 8.dp,
                    contentDescription = "Neliplay Logo"
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Neli",
                        color = if (isLightMode) Color(0xFF0E1529) else Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "play",
                        style = androidx.compose.ui.text.TextStyle(
                            brush = com.example.ui.theme.NeliLogoGradientBrush,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.5).sp
                        )
                    )
                }
            }

            // Right: Activated Neli AI (GLOBAL LINK) Quick Entry Pill (48dp min touch target)
            if (com.example.ai.NeliAiFeatureFlags.IS_AI_ENABLED) {
                Surface(
                    onClick = onOpenNeliAi,
                    shape = CircleShape,
                    color = if (isLightMode) Color(0xFFF1F5F9) else Color(0xFF131B33),
                    border = BorderStroke(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                            listOf(NeliGenreCyan, NeliMagenta)
                        )
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("top_nav_neli_ai_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Default.Verified,
                            contentDescription = "Open Neli AI Assistant",
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Neli AI",
                            color = if (isLightMode) Color(0xFF0E1529) else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isSearchOpen,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .focusRequester(focusRequester)
                        .testTag("search_text_field"),
                    placeholder = {
                        Text(
                            text = "Search Neliplay movies & series...",
                            color = NeliTextSecondary,
                            fontSize = 14.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = NeliGenreCyan
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear search",
                                    tint = NeliTextSecondary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = NeliSurface,
                        unfocusedContainerColor = NeliSurface,
                        focusedBorderColor = NeliMagenta,
                        unfocusedBorderColor = NeliBorder,
                        focusedTextColor = NeliTextPrimary,
                        unfocusedTextColor = NeliTextPrimary,
                        cursorColor = NeliMagenta
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.2.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(
                            com.example.ui.theme.NeliPink.copy(alpha = 0.7f),
                            com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.7f),
                            com.example.ui.theme.NeliBlackBlueAccent.copy(alpha = 0.5f)
                        )
                    )
                )
        )
    }
}
