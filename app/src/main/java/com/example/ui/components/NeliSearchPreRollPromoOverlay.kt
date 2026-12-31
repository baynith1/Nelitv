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
import java.util.concurrent.ConcurrentHashMap

const val SEARCH_PREROLL_PROMO_DURATION_SEC = 5

/**
 * Process-wide session tracker ensuring the 5-second New Year pre-roll promo overlay
 * displays AT MOST ONCE per Movie or Series session:
 * - For a Series, switching episodes (Ep 1 -> Ep 2 -> Ep 3) or returning from Fullscreen
 *   to Portrait will NEVER replay the promo overlay.
 * - For a Movie, expanding to Fullscreen and returning to Portrait at 50% will NEVER
 *   replay the promo overlay.
 */
object NeliPreRollPromoSession {
    private val shownContentKeys = ConcurrentHashMap.newKeySet<String>()

    fun hasShownForContent(contentKey: String): Boolean {
        val clean = contentKey.trim()
        if (clean.isBlank()) return false
        return shownContentKeys.contains(clean)
    }

    fun markShownForContent(contentKey: String) {
        val clean = contentKey.trim()
        if (clean.isNotBlank()) {
            shownContentKeys.add(clean)
        }
    }

    fun clearForTesting() {
        shownContentKeys.clear()
    }
}

/**
 * Determines whether the 5-second auto-skip 16:9 Happy New Year promo overlay should display
 * when opening a movie or series.
 *
 * Rules:
 * - Never shown for Live TV channels.
 * - Never shown for Shorts / 9:16 Vertical Short Dramas.
 * - Never shown for downloaded or offline content.
 * - Never shown when returning from Fullscreen to Portrait (shared player already active).
 * - Never shown a second time for the same Movie or Series in the current session (Series shows once only).
 * - Automatically expires after a 2-week campaign window (Jan 15, 2027).
 */
const val NEW_YEAR_PROMO_EXPIRY_MS = 1800000000000L // approx Jan 15, 2027 23:59:59 UTC

fun shouldShowSearchPreRollPromoOverlay(
    isLiveBroadcast: Boolean,
    isShortDrama: Boolean,
    startedNeedingBackgroundStreamLookup: Boolean,
    nowMs: Long = System.currentTimeMillis(),
    isOfflineOrDownloaded: Boolean = false,
    alreadyPlayingInSharedPlayer: Boolean = false,
    alreadyShownForContent: Boolean = false
): Boolean {
    if (isLiveBroadcast || isShortDrama) return false
    if (isOfflineOrDownloaded || alreadyPlayingInSharedPlayer || alreadyShownForContent) return false
    return nowMs <= NEW_YEAR_PROMO_EXPIRY_MS
}

/**
 * Clean 16:9 NeliPlay Pre-Roll Promo Overlay with automatic 5-second skip countdown.
 * Styled cleanly like MovieBox's pre-roll overlay:
 * - NO back button and NO "Ad" badge covering the NeliPlay logo artwork.
 * - ONLY a crisp top-right countdown pill ("Auto-skip in Xs") and hairline bottom progress bar.
 * - The player's clean Back button appears once the actual video content begins.
 */
@Composable
fun NeliSearchPreRollPromoOverlay(
    remainingSeconds: Int,
    progressFraction: Float,
    onBack: () -> Unit = {},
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
        // Full 16:9 banner artwork rendered synchronously so it appears instantaneously on Frame 0 with zero delay
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.img_neli_preroll_promo),
            contentDescription = "NeliPlay New Year Promotion",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_preroll_promo_image")
        )

        // Subtle top-right scrim strictly for countdown pill legibility without darkening the NeliPlay logo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.36f), Color.Transparent)
                    )
                )
        )

        // Top-right ONLY: Clean frosted countdown pill (no Back button, no "Ad" text anywhere on the artwork)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 10.dp, top = 10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC090E1C))
                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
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
                text = "Skip in ${safeRemaining}s",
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
