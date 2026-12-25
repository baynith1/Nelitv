package com.example.celebration

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.cos
import kotlin.math.sin

/**
 * Dynamic NeliPlay Brand Logo Foundation:
 * - Always renders the EXACT official NeliPlay N logo supplied in `R.drawable.neli_brand_logo_official`.
 * - Preserves original N shape, gradient, and proportions.
 * - Layers holiday-specific seasonal accents only when a celebration is active.
 * - Automatically restores the 100% unmodified original logo when themeId == DEFAULT!
 */
@Composable
fun NeliDynamicBrandLogo(
    size: Dp,
    themeId: CelebrationThemeId,
    cornerRadius: Dp = (size.value * 0.24f).dp,
    contentDescription: String = "NeliPlay Logo",
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .testTag("neli_dynamic_logo_${themeId.key}"),
        contentAlignment = Alignment.Center
    ) {
        // Exact official NeliPlay N logo (never redesigned or replaced!)
        Image(
            painter = painterResource(id = R.drawable.neli_brand_logo_official),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .then(
                    if (themeId != CelebrationThemeId.DEFAULT) {
                        Modifier.border(
                            width = (size.value * 0.045f).coerceIn(1.2f, 3.dp.value).dp,
                            brush = Brush.linearGradient(
                                listOf(Color(themeId.accentHex), Color(themeId.secondaryHex))
                            ),
                            shape = shape
                        )
                    } else Modifier
                )
        )

        // Seasonal holiday decorations cleanly layered over the icon frame (zero overlay when DEFAULT!)
        if (themeId != CelebrationThemeId.DEFAULT) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                when (themeId) {
                    CelebrationThemeId.CHRISTMAS -> {
                        // Santa hat perched on top-right corner + tiny snow dots
                        val hat = Path().apply {
                            moveTo(w * 0.50f, h * 0.16f)
                            quadraticTo(w * 0.78f, -h * 0.08f, w * 1.02f, h * 0.22f)
                            lineTo(w * 0.88f, h * 0.26f)
                            close()
                        }
                        drawPath(hat, color = Color(0xFFDC2626))
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(w * 0.46f, h * 0.11f),
                            size = Size(w * 0.44f, h * 0.12f),
                            cornerRadius = CornerRadius(h * 0.06f, h * 0.06f)
                        )
                        drawCircle(color = Color.White, radius = w * 0.075f, center = Offset(w * 0.96f, h * 0.24f))
                        // Tiny fairy lights along top-left edge
                        drawCircle(Color(0xFFFDE047), w * 0.035f, Offset(w * 0.14f, h * 0.12f))
                        drawCircle(Color(0xFF22C55E), w * 0.035f, Offset(w * 0.26f, h * 0.09f))
                    }
                    CelebrationThemeId.NEW_YEAR -> {
                        // Golden crown + firework starburst accents
                        val crown = Path().apply {
                            moveTo(w * 0.12f, h * 0.18f)
                            lineTo(w * 0.16f, h * 0.02f)
                            lineTo(w * 0.26f, h * 0.11f)
                            lineTo(w * 0.34f, -h * 0.01f)
                            lineTo(w * 0.42f, h * 0.16f)
                            close()
                        }
                        drawPath(crown, color = Color(0xFFFACC15))
                        drawCircle(Color(0xFFFDE047), w * 0.045f, Offset(w * 0.86f, h * 0.14f))
                        drawCircle(Color(0xFFF97316), w * 0.03f, Offset(w * 0.91f, h * 0.26f))
                    }
                    CelebrationThemeId.EID -> {
                        // Golden crescent moon + warm lantern glow
                        drawCircle(Color(0xFFFBBF24), w * 0.11f, Offset(w * 0.20f, h * 0.18f))
                        drawCircle(Color(0xFF05241C), w * 0.09f, Offset(w * 0.24f, h * 0.16f))
                        drawCircle(Color(0xFF10B981).copy(alpha = 0.85f), w * 0.055f, Offset(w * 0.84f, h * 0.18f))
                    }
                    CelebrationThemeId.EASTER -> {
                        // Spring blossom accent & warm sunrise halo
                        drawCircle(Color(0xFFFDE047), w * 0.06f, Offset(w * 0.84f, h * 0.16f))
                        drawCircle(Color(0xFFF472B6), w * 0.045f, Offset(w * 0.18f, h * 0.84f))
                        drawCircle(Color(0xFFA855F7), w * 0.04f, Offset(w * 0.26f, h * 0.88f))
                    }
                    CelebrationThemeId.VALENTINE -> {
                        // Subtle ruby heart glow
                        drawCircle(Color(0xFFEC4899), w * 0.07f, Offset(w * 0.84f, h * 0.16f))
                        drawCircle(Color(0xFFE11D48), w * 0.05f, Offset(w * 0.16f, h * 0.18f))
                    }
                    CelebrationThemeId.TANZANIA_INDEPENDENCE -> {
                        // Tanzania national colors ribbon strip at bottom + diagonal tint preserving N silhouette
                        drawRect(Color(0xFF1EB53A), Offset(w * 0.06f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                        drawRect(Color(0xFFFCD116), Offset(w * 0.36f, h * 0.87f), Size(w * 0.28f, h * 0.09f))
                        drawRect(Color(0xFF00A3DD), Offset(w * 0.64f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                    }
                    CelebrationThemeId.KENYA_NATIONAL -> {
                        drawRect(Color(0xFF111111), Offset(w * 0.06f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                        drawRect(Color(0xFFBB0000), Offset(w * 0.36f, h * 0.87f), Size(w * 0.28f, h * 0.09f))
                        drawRect(Color(0xFF006600), Offset(w * 0.64f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                    }
                    CelebrationThemeId.UGANDA_INDEPENDENCE -> {
                        drawRect(Color(0xFF111111), Offset(w * 0.06f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                        drawRect(Color(0xFFFCDC04), Offset(w * 0.36f, h * 0.87f), Size(w * 0.28f, h * 0.09f))
                        drawRect(Color(0xFFD90000), Offset(w * 0.64f, h * 0.87f), Size(w * 0.30f, h * 0.09f))
                    }
                    CelebrationThemeId.DIWALI, CelebrationThemeId.CHINESE_NEW_YEAR -> {
                        drawCircle(Color(0xFFFACC15), w * 0.07f, Offset(w * 0.84f, h * 0.16f))
                        drawCircle(Color(0xFFEF4444), w * 0.055f, Offset(w * 0.16f, h * 0.16f))
                    }
                    else -> {
                        drawCircle(Color(themeId.secondaryHex), w * 0.06f, Offset(w * 0.84f, h * 0.16f))
                    }
                }
            }
        }
    }
}

/**
 * Non-blocking Festive Atmosphere Overlay (Mobile & Android TV):
 * - NEVER intercepts touches, clicks, scrolling, or D-pad navigation.
 * - Renders holiday-unique decorations & lightweight GPU-friendly animated particles:
 *   * Christmas: gentle falling snow + twinkling top festive string lights
 *   * New Year: golden celebratory fireworks & shimmer particles
 *   * Eid: glowing crescent + hanging golden lanterns + emerald top shimmer
 *   * Easter: floating spring petals + soft sunrise glow
 *   * Tanzania/Kenya/Uganda/National: crisp national color ribbon shimmer + celebration stars
 *   * Diwali: glowing warm diya sparkles
 *   * Chinese New Year: red & gold floating lanterns
 * - Respects system reduced-motion setting & user `festiveAnimationsEnabled` toggle.
 * - Unmounts 100% when `effectiveThemeId == DEFAULT` so original UI has ZERO residual styling!
 */
@Composable
fun NeliFestiveAtmosphereOverlay(
    state: CelebrationRuntimeState,
    modifier: Modifier = Modifier
) {
    val themeId = state.effectiveThemeId
    if (themeId == CelebrationThemeId.DEFAULT) return

    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val animate = state.preferences.festiveAnimationsEnabled && !systemReducedMotion

    val progress = if (animate) {
        val transition = rememberInfiniteTransition(label = "neli_festive_particles")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "particle_cycle"
        )
        value
    } else {
        0.25f
    }

    val ambientTopColor = remember(themeId) { Color(themeId.accentHex).copy(alpha = 0.14f) }
    val ambientMidColor = remember(themeId) { Color(themeId.secondaryHex).copy(alpha = 0.05f) }
    val accentColor = remember(themeId) { Color(themeId.accentHex) }
    val secondaryColor = remember(themeId) { Color(themeId.secondaryHex) }

    // Purely visual Canvas — zero pointerInput/clickable so interactions pass straight through!
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { }
            .testTag("festive_atmosphere_${themeId.key}")
    ) {
        val w = size.width
        val h = size.height

        // Subtle festive top ambient wash (never hides posters or navigation)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    ambientTopColor,
                    ambientMidColor,
                    Color.Transparent
                ),
                startY = 0f,
                endY = h * 0.28f
            ),
            size = Size(w, h * 0.28f)
        )

        when (themeId) {
            CelebrationThemeId.CHRISTMAS -> {
                // Festive string lights across top edge
                val bulbCount = 12
                for (i in 0 until bulbCount) {
                    val bx = (w / (bulbCount + 1)) * (i + 1)
                    val twinkle = 0.55f + 0.45f * sin((progress * 6.28f * 3f) + i).toFloat()
                    val col = ChristmasBulbColors[i % ChristmasBulbColors.size]
                    drawCircle(col.copy(alpha = twinkle * 0.28f), radius = 16f, center = Offset(bx, 18f))
                    drawCircle(col.copy(alpha = twinkle * 0.85f), radius = 5f, center = Offset(bx, 18f))
                }
                // Gentle falling snowflakes
                for (i in 0 until 24) {
                    val speed = 0.7f + (i % 4) * 0.25f
                    val y = ((progress * speed + (i * 0.137f)) % 1f) * h
                    val drift = sin((progress * 6.28f) + i * 1.1f).toFloat() * 18f
                    val x = ((i * 73.1f) % w) + drift
                    val r = 2.5f + (i % 3) * 1.8f
                    drawCircle(Color.White.copy(alpha = 0.48f), radius = r, center = Offset(x.coerceIn(0f, w), y))
                }
            }
            CelebrationThemeId.NEW_YEAR -> {
                // Golden celebratory firework starbursts near top corners (zero per-frame list allocations)
                for (idx in 0 until 2) {
                    val cx = if (idx == 0) w * 0.18f else w * 0.82f
                    val cy = if (idx == 0) h * 0.14f else h * 0.16f
                    val c = Offset(cx, cy)
                    val burst = ((progress * 2f + idx * 0.5f) % 1f)
                    val radius = 20f + burst * 85f
                    val alpha = (1f - burst).coerceIn(0f, 1f) * 0.55f
                    for (ray in 0 until 10) {
                        val angle = (ray * 36.0) * Math.PI / 180.0
                        val end = Offset(cx + (cos(angle) * radius).toFloat(), cy + (sin(angle) * radius).toFloat())
                        drawLine(Color(0xFFFDE047).copy(alpha = alpha), c, end, strokeWidth = 2.4f)
                    }
                }
                // Shimmering gold confetti particles
                for (i in 0 until 18) {
                    val y = ((progress + i * 0.19f) % 1f) * h
                    val x = (i * 97.3f) % w
                    val col = if (i % 2 == 0) Color(0xFFFDE047) else Color(0xFFF97316)
                    drawCircle(col.copy(alpha = 0.42f), radius = 3.5f, center = Offset(x, y))
                }
            }
            CelebrationThemeId.EID -> {
                // Respectful crescent moon + glowing emerald & gold lanterns at top-right
                val moonCenter = Offset(w * 0.88f, h * 0.09f)
                drawCircle(Color(0xFFFBBF24).copy(alpha = 0.65f), 26f, moonCenter)
                drawCircle(Color(0xFF05241C), 21f, Offset(moonCenter.x + 8f, moonCenter.y - 4f))
                for (i in 0 until 3) {
                    val lx = w * (0.12f + i * 0.08f)
                    val ly = 36f + (i % 2) * 18f
                    drawLine(Color(0xFFFBBF24).copy(alpha = 0.5f), Offset(lx, 0f), Offset(lx, ly), strokeWidth = 2f)
                    drawCircle(Color(0xFFFBBF24).copy(alpha = 0.25f), 16f, Offset(lx, ly + 8f))
                    drawCircle(Color(0xFF10B981).copy(alpha = 0.7f), 7f, Offset(lx, ly + 8f))
                }
            }
            CelebrationThemeId.TANZANIA_INDEPENDENCE,
            CelebrationThemeId.KENYA_NATIONAL,
            CelebrationThemeId.UGANDA_INDEPENDENCE,
            CelebrationThemeId.AFRICA_DAY,
            CelebrationThemeId.NATIONAL_DAY -> {
                // Crisp top national accent stripe + subtle rising celebration stars
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color(themeId.accentHex), Color(0xFFFCD116), Color(themeId.secondaryHex))
                    ),
                    start = Offset(0f, 3f),
                    end = Offset(w, 3f),
                    strokeWidth = 6f
                )
                for (i in 0 until 14) {
                    val y = h - (((progress + i * 0.17f) % 1f) * h * 0.45f)
                    val x = (i * 111.7f) % w
                    val col = if (i % 2 == 0) accentColor else secondaryColor
                    drawCircle(col.copy(alpha = 0.35f), 3.5f, Offset(x, y))
                }
            }
            else -> {
                // Gentle holiday-colored floating sparkles (Easter, Valentine, Diwali, Chinese New Year, Thanksgiving)
                for (i in 0 until 18) {
                    val y = ((progress + i * 0.14f) % 1f) * h
                    val x = (i * 89.3f) % w
                    val col = if (i % 2 == 0) accentColor else secondaryColor
                    drawCircle(col.copy(alpha = 0.35f), 4f, Offset(x, y))
                }
            }
        }
    }
}

private val ChristmasBulbColors = arrayOf(
    Color(0xFFEF4444),
    Color(0xFF22C55E),
    Color(0xFFFACC15),
    Color(0xFF38BDF8)
)
