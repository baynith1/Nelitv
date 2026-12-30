package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush

const val SEARCH_PREROLL_PROMO_DURATION_SEC = 5

/**
 * Determines whether the 5-second auto-skip 16:9 Happy New Year promo overlay should display
 * when playing any movie or series.
 *
 * Rules:
 * - Never shown for Live TV channels.
 * - Never shown for Shorts / 9:16 Vertical Short Dramas.
 * - Shown for all regular Movies & Series.
 * - Automatically expires after a 2-week campaign window (Jan 15, 2027).
 */
fun shouldShowSearchPreRollPromoOverlay(
    isLiveBroadcast: Boolean,
    isShortDrama: Boolean,
    startedNeedingBackgroundStreamLookup: Boolean
): Boolean {
    // 2-week New Year promo expiration timestamp (approx Jan 15, 2027 23:59:59 UTC)
    val newYearPromoExpiryMs = 1800000000000L
    val isWithinTwoWeeksWindow = System.currentTimeMillis() <= newYearPromoExpiryMs

    return !isLiveBroadcast && !isShortDrama && isWithinTwoWeeksWindow
}

/**
 * Clean 16:9 NeliPlay Pre-Roll Promo Overlay with automatic 5-second skip countdown.
 * Displays full 16:9 festive artwork clearly & legibly while streaming links resolve
 * and pre-buffer silently in the background.
 */
@Composable
fun NeliSearchPreRollPromoOverlay(
    remainingSeconds: Int,
    progressFraction: Float,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeRemaining = remainingSeconds.coerceIn(1, SEARCH_PREROLL_PROMO_DURATION_SEC)
    val safeProgress = progressFraction.coerceIn(0f, 1f)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_neli_preroll_promo)
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color(0xFF040A1E))
            .testTag("search_preroll_promo_overlay")
    ) {
        // Full 16:9 banner artwork rendered with ContentScale.Fit so every word stays crisp & uncropped
        AsyncImage(
            model = R.drawable.img_neli_preroll_promo,
            contentDescription = "NeliPlay Festive Promotion",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_preroll_promo_image")
        )

        // Subtle top scrim strictly for corner badge readability (leaves artwork clear & bright)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)
                    )
                )
        )

        // Top-left: 48dp accessible Back button + subtle "Ad" pill
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("search_preroll_back_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .border(0.7.dp, NeliGold.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "Ad",
                    color = NeliGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        // Top-right: Crisp 5-second auto-skip countdown badge
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC090E1C))
                .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                .padding(horizontal = 11.dp, vertical = 5.dp)
                .testTag("search_preroll_countdown_badge"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(NeliGold)
            )
            Text(
                text = "Auto-skip in ${safeRemaining}s",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Bottom hairline progress indicator for the 5-second auto-skip countdown
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.18f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safeProgress)
                    .height(3.dp)
                    .background(NeliLogoButtonBrush)
            )
        }
    }
}
