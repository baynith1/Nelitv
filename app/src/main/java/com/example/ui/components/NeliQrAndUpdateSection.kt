package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import com.example.widget.NeliHomeWidgetProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.NeliAppUpdateManager
import androidx.compose.foundation.BorderStroke
import com.example.ui.theme.NeliBlackBlueGlow
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliCardPurple
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.tvButtonGrow
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * ISO/IEC 18004 compliant QR Code Generator (Byte Mode, Error Correction Level L)
 * for generating real, scannable QR codes offline and online.
 */
object NeliQrCodeGenerator {

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val numBlocks: Int,
        val alignmentPositions: IntArray
    ) {
        val size: Int get() = version * 4 + 17
        val dataCodewords: Int get() = totalCodewords - ecCodewordsPerBlock * numBlocks
        val maxBytePayload: Int get() = dataCodewords - 2 // 4-bit mode + 8-bit length + 4-bit terminator = 2 bytes
    }

    private val versionSpecs = listOf(
        VersionSpec(1, 26, 7, 1, intArrayOf()),
        VersionSpec(2, 44, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 70, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 100, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 134, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 172, 18, 2, intArrayOf(6, 34))
    )

    fun encodeUrlToMatrix(content: String): Array<BooleanArray> {
        val payloadBytes = content.toByteArray(Charsets.UTF_8)
        val spec = versionSpecs.firstOrNull { payloadBytes.size <= it.maxBytePayload }
            ?: versionSpecs.last()
        val usableBytes = if (payloadBytes.size > spec.maxBytePayload) {
            payloadBytes.copyOf(spec.maxBytePayload)
        } else {
            payloadBytes
        }

        // 1. Build bit stream in Byte mode (0100) + 8-bit length + bytes + terminator + pad bytes
        val dataCodewords = ByteArray(spec.dataCodewords)
        var bitLen = 0
        fun appendBits(value: Int, numBits: Int) {
            for (i in numBits - 1 downTo 0) {
                val bit = (value ushr i) and 1
                val byteIdx = bitLen ushr 3
                val bitIdx = 7 - (bitLen and 7)
                if (byteIdx < dataCodewords.size && bit != 0) {
                    dataCodewords[byteIdx] = (dataCodewords[byteIdx].toInt() or (1 shl bitIdx)).toByte()
                }
                bitLen++
            }
        }

        appendBits(0b0100, 4) // Byte mode indicator
        appendBits(usableBytes.size, 8)
        for (b in usableBytes) {
            appendBits(b.toInt() and 0xFF, 8)
        }
        val capacityBits = spec.dataCodewords * 8
        appendBits(0, minOf(4, capacityBits - bitLen))
        while (bitLen % 8 != 0) {
            appendBits(0, 1)
        }
        var padIndex = 0
        while (bitLen < capacityBits) {
            appendBits(if (padIndex % 2 == 0) 0xEC else 0x11, 8)
            padIndex++
        }

        // 2. Compute Reed-Solomon error correction and interleave blocks if numBlocks > 1
        val divisor = reedSolomonComputeDivisor(spec.ecCodewordsPerBlock)
        val allCodewords = ByteArray(spec.totalCodewords)
        if (spec.numBlocks == 1) {
            System.arraycopy(dataCodewords, 0, allCodewords, 0, dataCodewords.size)
            val ec = reedSolomonComputeRemainder(dataCodewords, divisor)
            System.arraycopy(ec, 0, allCodewords, dataCodewords.size, ec.size)
        } else {
            val blockDataSize = spec.dataCodewords / spec.numBlocks
            val dataBlocks = Array(spec.numBlocks) { b ->
                dataCodewords.copyOfRange(b * blockDataSize, (b + 1) * blockDataSize)
            }
            val ecBlocks = Array(spec.numBlocks) { b ->
                reedSolomonComputeRemainder(dataBlocks[b], divisor)
            }
            var outIdx = 0
            for (i in 0 until blockDataSize) {
                for (b in 0 until spec.numBlocks) {
                    allCodewords[outIdx++] = dataBlocks[b][i]
                }
            }
            for (i in 0 until spec.ecCodewordsPerBlock) {
                for (b in 0 until spec.numBlocks) {
                    allCodewords[outIdx++] = ecBlocks[b][i]
                }
            }
        }

        // 3. Initialize matrix & function module mask
        val size = spec.size
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun setFunctionModule(x: Int, y: Int, isDark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = isDark
                isFunction[y][x] = true
            }
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunctionModule(6, i, i % 2 == 0)
            setFunctionModule(i, 6, i % 2 == 0)
        }

        // Finder patterns (3 corners)
        fun drawFinderPattern(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(abs(dx), abs(dy))
                    setFunctionModule(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }
        drawFinderPattern(3, 3)
        drawFinderPattern(size - 4, 3)
        drawFinderPattern(3, size - 4)

        // Alignment patterns
        val align = spec.alignmentPositions
        val numAlign = align.size
        for (i in 0 until numAlign) {
            for (j in 0 until numAlign) {
                if ((i == 0 && j == 0) || (i == 0 && j == numAlign - 1) || (i == numAlign - 1 && j == 0)) {
                    continue
                }
                val cx = align[i]
                val cy = align[j]
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFunctionModule(cx + dx, cy + dy, maxOf(abs(dx), abs(dy)) != 1)
                    }
                }
            }
        }

        // Reserve format info bits & Dark Module (with Mask 0)
        fun getBit(value: Int, bitIndex: Int): Boolean = ((value ushr bitIndex) and 1) != 0
        fun drawFormatBits(mask: Int) {
            val data = (0b01 shl 3) or mask // Level L = 01
            var rem = data
            for (i in 0 until 10) {
                rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
            }
            val bits = ((data shl 10) or rem) xor 0x5412
            for (i in 0..5) setFunctionModule(8, i, getBit(bits, i))
            setFunctionModule(8, 7, getBit(bits, 6))
            setFunctionModule(8, 8, getBit(bits, 7))
            setFunctionModule(7, 8, getBit(bits, 8))
            for (i in 9..14) setFunctionModule(14 - i, 8, getBit(bits, i))
            for (i in 0..7) setFunctionModule(size - 1 - i, 8, getBit(bits, i))
            for (i in 8..14) setFunctionModule(8, size - 15 + i, getBit(bits, i))
            setFunctionModule(8, size - 8, true)
        }
        drawFormatBits(0)

        // 4. Zig-zag codeword placement
        var bitIdx = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0 until 2) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x] && bitIdx < allCodewords.size * 8) {
                        val byteVal = allCodewords[bitIdx ushr 3].toInt() and 0xFF
                        modules[y][x] = getBit(byteVal, 7 - (bitIdx and 7))
                        bitIdx++
                    }
                }
            }
            right -= 2
        }

        // 5. Apply Mask 0 ((x + y) % 2 == 0)
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (!isFunction[y][x] && (x + y) % 2 == 0) {
                    modules[y][x] = !modules[y][x]
                }
            }
        }
        drawFormatBits(0)

        return modules
    }

    private fun reedSolomonComputeDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = reedSolomonMultiply(result[j].toInt() and 0xFF, root).toByte()
                if (j + 1 < degree) {
                    result[j] = (result[j].toInt() xor result[j + 1].toInt()).toByte()
                }
            }
            root = reedSolomonMultiply(root, 0x02)
        }
        return result
    }

    private fun reedSolomonComputeRemainder(data: ByteArray, divisor: ByteArray): ByteArray {
        val result = ByteArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() xor result[0].toInt()) and 0xFF
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in divisor.indices) {
                result[i] = (
                    result[i].toInt() xor
                        reedSolomonMultiply(divisor[i].toInt() and 0xFF, factor)
                    ).toByte()
            }
        }
        return result
    }

    private fun reedSolomonMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }
}

@Composable
fun NeliQrCodeCanvas(
    url: String,
    qrSize: Dp = 180.dp,
    modifier: Modifier = Modifier
) {
    val matrix = remember(url) { NeliQrCodeGenerator.encodeUrlToMatrix(url) }

    Box(
        modifier = modifier
            .size(qrSize)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(2.dp, NeliGenreCyan, RoundedCornerShape(16.dp))
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val moduleCount = matrix.size
            val quietZone = 2
            val totalUnits = moduleCount + quietZone * 2
            val cellSize = minOf(size.width, size.height) / totalUnits.toFloat()
            val offsetX = (size.width - cellSize * totalUnits) / 2f
            val offsetY = (size.height - cellSize * totalUnits) / 2f

            for (row in 0 until moduleCount) {
                for (col in 0 until moduleCount) {
                    if (matrix[row][col]) {
                        drawRect(
                            color = Color(0xFF090B10),
                            topLeft = Offset(
                                x = offsetX + (col + quietZone) * cellSize,
                                y = offsetY + (row + quietZone) * cellSize
                            ),
                            size = Size(cellSize + 0.4f, cellSize + 0.4f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Account page section containing:
 * 1. Share Neli TV APK (Scan QR Code to Download APK + Share by Link)
 *    using `https://github.com/baynith1/Nelitv/releases/download/v1.0.0/Nelitv.apk`
 * 2. Check for New Update & Automatic Update Every Time New Update Appears
 *    with What's New from `https://github.com/baynith1/Nelitv/releases/tag/v1.0.0`
 */
@Composable
fun NeliFullscreenApkQrDialog(
    apkDownloadUrl: String,
    versionTag: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isLight = NeliThemeManager.isLightMode
    val dialogSurface = if (isLight) Color.White else NeliBlackBlueSurface
    val cardBorder = if (isLight) NeliPink.copy(alpha = 0.25f) else Color(0xFF1F3058)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(dialogSurface)
                .border(
                    1.2.dp,
                    Brush.horizontalGradient(listOf(NeliPink.copy(alpha = 0.65f), NeliWarmOrange.copy(alpha = 0.55f))),
                    RoundedCornerShape(24.dp)
                )
                .padding(20.dp)
                .testTag("fullscreen_apk_qr_dialog"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeliLogoGradientBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "Scan to Download NeliPlay",
                        color = NeliTextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(NeliSurfaceVariant)
                            .border(1.dp, cardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close QR Scanner",
                            tint = NeliTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            NeliQrCodeCanvas(
                url = apkDownloadUrl,
                qrSize = 240.dp,
                modifier = Modifier.testTag("fullscreen_qr_code_canvas")
            )

            Text(
                text = "Point any phone camera or QR scanner at this code to download NeliPlay ($versionTag) immediately.",
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            Text(
                text = apkDownloadUrl,
                color = NeliWarmOrange,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliLogoButtonBrush)
                        .clickable { NeliAppUpdateManager.shareApkByLink(context) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Share Link",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, NeliWarmOrange.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = "Done",
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun NeliShareApkAndAutoUpdateSection(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val isCheckingUpdate by NeliAppUpdateManager.isCheckingUpdate.collectAsState()
    val autoUpdateEnabled by NeliAppUpdateManager.autoUpdateEnabled.collectAsState()
    val statusBannerMessage by NeliAppUpdateManager.apkDownloadStatusMessage.collectAsState()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        NeliAppUpdateManager.reconcileInstalledPackageState(context)
    }

    var showFullscreenQrDialog by rememberSaveable { mutableStateOf(false) }

    if (showFullscreenQrDialog) {
        NeliFullscreenApkQrDialog(
            apkDownloadUrl = releaseInfo.apkDownloadUrl,
            versionTag = releaseInfo.versionTag,
            onDismiss = { showFullscreenQrDialog = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("share_apk_and_update_section"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Share APK by Scan to Download QR & Share by Link Card
        val isLightShare = NeliThemeManager.isLightMode
        val innerCardBg = if (isLightShare) Color(0xFFFFF6F3) else Color(0xFF0E1730)
        val innerBorder = if (isLightShare) NeliPink.copy(alpha = 0.20f) else Color(0xFF1F3058)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isLightShare) {
                        Brush.linearGradient(colors = listOf(Color.White, Color(0xFFFFEFE9)))
                    } else {
                        Brush.linearGradient(colors = listOf(Color(0xFF151E3B), Color(0xFF0B1328)))
                    }
                )
                .border(
                    1.dp,
                    Brush.horizontalGradient(listOf(NeliPink.copy(alpha = 0.50f), NeliWarmOrange.copy(alpha = 0.45f))),
                    RoundedCornerShape(20.dp)
                )
                .padding(16.dp)
                .testTag("share_apk_qr_card"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeliLogoGradientBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(25.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share APK • Scan & Link",
                        color = NeliTextPrimary,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Scan QR with any camera or send direct APK download link",
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            // QR Code + Direct Link Preview Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(innerCardBg)
                    .border(0.8.dp, innerBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NeliQrCodeCanvas(
                    url = releaseInfo.apkDownloadUrl,
                    qrSize = 124.dp,
                    modifier = Modifier
                        .clickable { showFullscreenQrDialog = true }
                        .testTag("apk_qr_code_preview")
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "SCAN TO DOWNLOAD APK",
                        color = NeliWarmOrange,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "NeliPlay (${releaseInfo.versionTag}) Android APK",
                        color = NeliTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = releaseInfo.apkDownloadUrl,
                        color = NeliTextSecondary,
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    OutlinedButton(
                        onClick = { showFullscreenQrDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NeliWarmOrange.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("expand_qr_code_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = NeliWarmOrange,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Enlarge QR",
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Direct APK File Share (WhatsApp / Bluetooth / Nearby Share)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeliLogoButtonBrush)
                    .clickable { NeliAppUpdateManager.shareInstalledApkFile(context) }
                    .padding(horizontal = 12.dp)
                    .testTag("send_apk_file_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Send APK File (WhatsApp / Share)",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Share by Link & Copy APK Link Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { NeliAppUpdateManager.shareApkByLink(context) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, innerBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("share_apk_link_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = NeliPink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share by Link",
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = { NeliAppUpdateManager.copyApkDownloadLink(context) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, innerBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("copy_apk_link_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Copy APK Link",
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Enable Direct In-App Links so shared WhatsApp movie links open inside NeliPlay instead of browser
            OutlinedButton(
                onClick = { com.example.data.NeliDeepLinkManager.openAppLinksDefaultSettings(context) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, NeliWarmOrange.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("enable_direct_app_links_button")
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInBrowser,
                    contentDescription = null,
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Enable Direct In-App Links (WhatsApp)",
                    color = NeliTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 2. Check for New Update & Automatic Update Card (GitHub Release + What's New)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(NeliSurface)
                .border(1.dp, innerBorder, RoundedCornerShape(20.dp))
                .padding(16.dp)
                .testTag("app_update_and_whats_new_card"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeliCardPurple),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "App Update & What's New",
                            color = NeliTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = releaseInfo.statusMessage,
                            color = if (releaseInfo.isNewUpdateAvailable) Color(0xFFF59E0B) else Color(0xFF10B981),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (releaseInfo.isNewUpdateAvailable) Color(0x33F59E0B) else Color(0x2610B981)
                        )
                        .border(
                            1.dp,
                            if (releaseInfo.isNewUpdateAvailable) Color(0xFFF59E0B) else Color(0xFF10B981),
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = releaseInfo.versionTag,
                        color = if (releaseInfo.isNewUpdateAvailable) Color(0xFFFDE68A) else Color(0xFF10B981),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Automatic Update Toggle Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeliSurfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoMode,
                        contentDescription = null,
                        tint = NeliMagenta,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Automatic App Updates",
                            color = NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Update automatically every time a new update appears on GitHub",
                            color = NeliTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                Switch(
                    checked = autoUpdateEnabled,
                    onCheckedChange = { enabled ->
                        NeliAppUpdateManager.setAutoUpdateEnabled(context, enabled)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = NeliMagenta
                    ),
                    modifier = Modifier.testTag("auto_update_switch")
                )
            }

            // What's New in App Box (from https://github.com/baynith1/Nelitv/releases/tag/v1.0.0)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeliSurfaceVariant)
                    .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.NewReleases,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "What's New in ${releaseInfo.releaseTitle}",
                        color = NeliGenreCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Text(
                    text = releaseInfo.whatsNewNotes,
                    color = NeliTextPrimary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )

                Text(
                    text = "GitHub Release: ${releaseInfo.releasePageUrl}",
                    color = NeliTextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val accountDownloadProgress by NeliAppUpdateManager.inAppDownloadProgress.collectAsState()
            val accountDownloadBytes by NeliAppUpdateManager.inAppDownloadBytesInfo.collectAsState()
            val accountDownloadStage by NeliAppUpdateManager.inAppDownloadStageLabel.collectAsState()
            val accountDownloadComplete by NeliAppUpdateManager.isInAppDownloadComplete.collectAsState()

            // Live In-App Download & Processing Progress Bar (right inside Account Update Card)
            if (accountDownloadProgress != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141414))
                        .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("account_in_app_update_progress_box"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = accountDownloadStage.ifBlank {
                                if (accountDownloadComplete) "Download Complete" else "Downloading Update..."
                            },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${((accountDownloadProgress ?: 0f) * 100).toInt()}%",
                            color = if (accountDownloadComplete) Color(0xFF22C55E) else Color(0xFFE50914),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (accountDownloadProgress ?: 0f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (accountDownloadComplete) Color(0xFF22C55E) else Color(0xFFE50914),
                        trackColor = Color(0xFF2A2A2A)
                    )
                    if (accountDownloadBytes.isNotBlank()) {
                        Text(
                            text = accountDownloadBytes,
                            color = NeliTextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (!statusBannerMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x2210B981))
                        .border(1.dp, Color(0xFF10B981), RoundedCornerShape(10.dp))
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
                        text = statusBannerMessage!!,
                        color = Color(0xFFA7F3D0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Action Buttons: Check for New Update & Download/Install APK 100% Inside App
            if (accountDownloadComplete) {
                Button(
                    onClick = {
                        NeliAppUpdateManager.installDownloadedApkNow(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_install_downloaded_apk_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "UPDATE NOW (${releaseInfo.versionTag})",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = true)
                        }
                    },
                    enabled = !isCheckingUpdate,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("check_for_update_button")
                ) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCheckingUpdate) "Checking..." else "Check Update",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                val isActivelyDownloading = accountDownloadProgress != null && !accountDownloadComplete
                OutlinedButton(
                    onClick = {
                        NeliAppUpdateManager.downloadApkWithProgress(
                            context = context,
                            apkUrl = releaseInfo.apkDownloadUrl,
                            versionTag = releaseInfo.versionTag
                        )
                    },
                    enabled = !isActivelyDownloading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("download_latest_apk_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = Color(0xFFE50914),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isActivelyDownloading -> "${((accountDownloadProgress ?: 0f) * 100).toInt()}%"
                            releaseInfo.isNewUpdateAvailable -> "Update Now"
                            else -> "Download APK"
                        },
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    NeliAppUpdateManager.resolvePackageConflictAndUpdate(context)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fix_package_conflict_update_button")
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Fix Package Conflict & Sync Channels In-App (${releaseInfo.versionTag})",
                    color = Color(0xFFA7F3D0),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

/**
 * Account page Widget Setup Card:
 * Allows the user to tap once to set/pin the Nelitv Home Screen Widget and immediately
 * see it on their phone's Home Screen.
 */
@Composable
fun NeliHomeWidgetAccountSetupCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isPinnedFlow by NeliHomeWidgetProvider.isWidgetPinnedFlow.collectAsState()
    val widgetStatusMessage by NeliHomeWidgetProvider.widgetSetupStatusMessage.collectAsState()
    var isPinnedLocal by remember { mutableStateOf(NeliHomeWidgetProvider.isWidgetPinned(context)) }
    val isWidgetActive = isPinnedFlow || isPinnedLocal

    androidx.compose.runtime.LaunchedEffect(Unit) {
        isPinnedLocal = NeliHomeWidgetProvider.isWidgetPinned(context)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF141E38), Color(0xFF1A0F2E))
                )
            )
            .border(1.dp, NeliGenreCyan.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .clickable {
                NeliHomeWidgetProvider.setAndShowWidgetOnHomeScreen(
                    context = context,
                    navigateToHomeScreen = true
                )
                isPinnedLocal = true
            }
            .padding(16.dp)
            .testTag("account_widget_setup_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeliMagenta),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Widgets,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column {
                    Text(
                        text = "Home Screen Widget (Weka Widget)",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Binya kuweka Widget ya Azam TV Live & Sinema 2026 ionekane kwenye Home Screen",
                        color = NeliTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isWidgetActive) Color(0x2610B981) else Color(0x33F41B54))
                    .border(
                        1.dp,
                        if (isWidgetActive) Color(0xFF10B981) else NeliMagenta,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isWidgetActive) "ACTIVE ✓" else "SET WIDGET",
                    color = if (isWidgetActive) Color(0xFF10B981) else Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        // Interactive Widget Preview (Tapping the preview also sets & opens the widget on Home Screen)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C101C))
                .border(1.dp, Color(0x4400D2FF), RoundedCornerShape(16.dp))
                .clickable {
                    NeliHomeWidgetProvider.setAndShowWidgetOnHomeScreen(
                        context = context,
                        navigateToHomeScreen = true
                    )
                    isPinnedLocal = true
                }
                .padding(12.dp)
                .testTag("account_widget_preview_box"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NELITV HOME WIDGET PREVIEW",
                    color = NeliGenreCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Tap to Add to Home Screen →",
                    color = NeliMagenta,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Azam Sports 1 HD", "Azam Two", "WWE Live 24/7").forEach { chTitle ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF181236))
                            .border(1.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "LIVE TV",
                                color = NeliMagenta,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = chTitle,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("2026 Swahili HD", "2026 Action HD", "2026 Series HD").forEach { movLabel ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF101B2E))
                            .border(1.dp, NeliGenreCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(vertical = 6.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = movLabel,
                            color = NeliGenreCyan,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (!widgetStatusMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x2210B981))
                    .border(1.dp, Color(0xFF10B981), RoundedCornerShape(10.dp))
                    .padding(10.dp)
                    .testTag("account_widget_status_banner"),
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
                    text = widgetStatusMessage!!,
                    color = Color(0xFFA7F3D0),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    NeliHomeWidgetProvider.setAndShowWidgetOnHomeScreen(
                        context = context,
                        navigateToHomeScreen = true
                    )
                    isPinnedLocal = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("account_set_widget_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Widgets,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Set & Show Widget",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            OutlinedButton(
                onClick = {
                    NeliHomeWidgetProvider.updateAllWidgets(context)
                    NeliHomeWidgetProvider.openDeviceHomeScreen(context)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("account_open_home_widget_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = NeliGenreCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "View on Home Screen",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Automatic Homepage Popup Dialog whenever a new update arrives on GitHub (`baynith1/Nelitv`).
 * Allows the user to immediately update the app or toggle Auto-Updates for all future GitHub releases.
 */
@Composable
fun NeliHomepageAutoUpdatePopupDialog() {
    val context = LocalContext.current
    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val showPopup by NeliAppUpdateManager.showHomepageUpdatePopup.collectAsState()
    val statusBannerMessage by NeliAppUpdateManager.apkDownloadStatusMessage.collectAsState()
    val isUserTriggeredPopup by NeliAppUpdateManager.isUserTriggeredPopup.collectAsState()
    val inAppProgress by NeliAppUpdateManager.inAppDownloadProgress.collectAsState()
    val isDownloadComplete by NeliAppUpdateManager.isInAppDownloadComplete.collectAsState()
    val isTvDevice = remember(context) { NeliTvDetector.isTelevision(context) }
    val downloadFocusRequester = remember { FocusRequester() }
    val installFocusRequester = remember { FocusRequester() }

    val isSimulatorOrEmulator = remember { NeliAppUpdateManager.isRunningOnSimulatorOrEmulator() }
    if (!releaseInfo.isNewUpdateAvailable || !showPopup) return
    if (isSimulatorOrEmulator && !isUserTriggeredPopup) return

    // Auto-focus the Download or Install button on Android TV so remote growing halo appears immediately
    LaunchedEffect(releaseInfo.isNewUpdateAvailable, showPopup, isDownloadComplete, inAppProgress, isTvDevice) {
        if (isTvDevice) {
            for (waitMs in listOf(120L, 260L)) {
                delay(waitMs)
                try {
                    if (isDownloadComplete) {
                        installFocusRequester.requestFocus()
                    } else if (inAppProgress == null) {
                        downloadFocusRequester.requestFocus()
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    val isActivelyDownloading = inAppProgress != null && !isDownloadComplete

    // STRICT MANDATORY UPDATE: No Close, No "Later", No Back-press bypass, No tap-outside dismiss.
    // Users MUST update NeliPlay before they can continue using the app.
    Dialog(
        onDismissRequest = { /* Mandatory update — cannot be dismissed */ },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        androidx.activity.compose.BackHandler(enabled = true) {
            // Swallow Back press so mandatory update screen stays locked until updated
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE8040712)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 22.dp, vertical = 16.dp)
                    .fillMaxWidth()
                    .widthIn(max = if (isTvDevice) 540.dp else 440.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0A1022))
                    .border(1.5.dp, com.example.ui.theme.NeliPinkOrangeBrush, RoundedCornerShape(22.dp))
                    .padding(20.dp)
                    .testTag("mandatory_in_app_update_dialog"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "MANDATORY UPDATE REQUIRED",
                        color = com.example.ui.theme.NeliWarmOrange,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "Update NeliPlay to ${releaseInfo.versionTag}",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isDownloadComplete) {
                            "Update is downloaded and ready. Tap Install (Sanikisha) to update and open NeliPlay."
                        } else if (isActivelyDownloading) {
                            "Downloading in background — you can leave the app. You'll be prompted to install (Sanikisha) as soon as it finishes."
                        } else {
                            "You must update to continue using NeliPlay. Download runs in background and opens the installer automatically when complete."
                        },
                        color = NeliTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }

                // What's New notes directly from GitHub Release
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliSurfaceVariant)
                        .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "What's New",
                        color = NeliGenreCyan,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = releaseInfo.whatsNewNotes,
                            color = NeliTextPrimary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }

                if (inAppProgress != null) {
                    val dialogBytesInfo by NeliAppUpdateManager.inAppDownloadBytesInfo.collectAsState()
                    val dialogStageLabel by NeliAppUpdateManager.inAppDownloadStageLabel.collectAsState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0F1830))
                            .border(1.dp, Color(0xFF1F3058), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dialogStageLabel.ifBlank {
                                    if (isDownloadComplete) "Ready to Install (Sanikisha)" else "Downloading in Background..."
                                },
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${((inAppProgress ?: 0f) * 100).toInt()}%",
                                color = if (isDownloadComplete) Color(0xFF22C55E) else NeliMagenta,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (inAppProgress ?: 0f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (isDownloadComplete) Color(0xFF22C55E) else NeliMagenta,
                            trackColor = Color(0xFF1E2D50)
                        )
                        if (dialogBytesInfo.isNotBlank()) {
                            Text(
                                text = dialogBytesInfo,
                                color = NeliTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                if (!statusBannerMessage.isNullOrBlank()) {
                    Text(
                        text = statusBannerMessage!!,
                        color = Color(0xFF10B981),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 16.sp
                    )
                }

                if (isDownloadComplete) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                NeliAppUpdateManager.installDownloadedApkNow(context)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .focusRequester(installFocusRequester)
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(14.dp),
                                    focusScale = 1.06f,
                                    onClick = {
                                        NeliAppUpdateManager.installDownloadedApkNow(context)
                                    }
                                )
                                .testTag("mandatory_install_update_button")
                        ) {
                            Text(
                                text = "Install Update (Sanikisha)",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .tvGeminiFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = {
                                        NeliAppUpdateManager.downloadApkWithProgress(
                                            context = context,
                                            apkUrl = releaseInfo.apkDownloadUrl,
                                            versionTag = releaseInfo.versionTag
                                        )
                                    }
                                )
                                .clickable {
                                    NeliAppUpdateManager.downloadApkWithProgress(
                                        context = context,
                                        apkUrl = releaseInfo.apkDownloadUrl,
                                        versionTag = releaseInfo.versionTag
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("mandatory_redownload_update_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Download Again",
                                color = NeliGenreCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "The downloaded APK is deleted automatically after updating to save storage.",
                            color = NeliTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                } else if (isActivelyDownloading) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { },
                            enabled = false,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = NeliMagenta.copy(alpha = 0.55f),
                                disabledContentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("downloading_progress_button")
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Downloading... ${((inAppProgress ?: 0f) * 100).toInt()}%",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "You can leave NeliPlay while downloading — install prompt appears automatically when done.",
                            color = NeliTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(com.example.ui.theme.NeliPinkOrangeBrush)
                                .focusRequester(downloadFocusRequester)
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(14.dp),
                                    focusScale = 1.06f,
                                    onClick = {
                                        NeliAppUpdateManager.downloadApkWithProgress(
                                            context = context,
                                            apkUrl = releaseInfo.apkDownloadUrl,
                                            versionTag = releaseInfo.versionTag
                                        )
                                    }
                                )
                                .clickable {
                                    NeliAppUpdateManager.downloadApkWithProgress(
                                        context = context,
                                        apkUrl = releaseInfo.apkDownloadUrl,
                                        versionTag = releaseInfo.versionTag
                                    )
                                }
                                .testTag("mandatory_download_update_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Install Update Now",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = "Installer opens automatically when download finishes • APK auto-deleted after install.",
                            color = NeliTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Branded Me-Page Share APK Bottom Sheet (styled identically to NeliMeAuthBottomSheet):
 * - Centered NeliPlay Logo emblem at top
 * - Crisp scannable QR Code for the latest APK release
 * - Primary gradient "Share Link" button
 * - Crisp high-contrast "Download Latest Update" button (with live in-app download progress & 1-tap install)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeliMeShareApkBottomSheet(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLight = NeliThemeManager.isLightMode
    val sheetBg = if (isLight) Color(0xFFFFFBF9) else Color(0xFF141B2D)
    val sheetSurface = if (isLight) Color.White else Color(0xFF1C253D)
    val sheetBorder = if (isLight) NeliPink.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.12f)

    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val isCheckingUpdate by NeliAppUpdateManager.isCheckingUpdate.collectAsState()
    val downloadProgress by NeliAppUpdateManager.inAppDownloadProgress.collectAsState()
    val downloadBytesInfo by NeliAppUpdateManager.inAppDownloadBytesInfo.collectAsState()
    val downloadStageLabel by NeliAppUpdateManager.inAppDownloadStageLabel.collectAsState()
    val isDownloadComplete by NeliAppUpdateManager.isInAppDownloadComplete.collectAsState()

    LaunchedEffect(Unit) {
        NeliAppUpdateManager.reconcileInstalledPackageState(context)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isActivelyDownloading = downloadProgress != null && !isDownloadComplete

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = NeliTextPrimary,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("me_share_apk_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 12.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle drag pill indicator (matching NeliMeAuthBottomSheet)
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(if (isLight) Color(0x260F172A) else Color.White.copy(alpha = 0.22f))
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Top-right Close button (48dp touch target)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("me_share_apk_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Share APK sheet",
                        tint = NeliTextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Branded NeliPlay Logo Emblem at top (identical to Sign-In bottom sheet)
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(NeliLogoGradientBrush)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0A1022)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.neli_logo),
                    contentDescription = "NeliPlay Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(15.dp))
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Share NeliPlay APK",
                color = NeliTextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Scan QR code to install or share the latest ${releaseInfo.versionTag} update",
                color = NeliTextSecondary,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Crisp Scannable QR Code Card
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(NeliPink.copy(alpha = 0.22f), NeliWarmOrange.copy(alpha = 0.22f))
                        )
                    )
                    .border(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(listOf(NeliPink.copy(alpha = 0.65f), NeliWarmOrange.copy(alpha = 0.65f))),
                        shape = RoundedCornerShape(22.dp)
                    )
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                NeliQrCodeCanvas(
                    url = releaseInfo.apkDownloadUrl,
                    qrSize = 186.dp,
                    modifier = Modifier.testTag("me_share_apk_sheet_qr_code")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = releaseInfo.apkDownloadUrl,
                color = NeliTextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            // Live In-App Download Progress (shown while downloading latest update)
            if (downloadProgress != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(sheetSurface)
                        .border(1.dp, sheetBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                        .testTag("me_share_apk_download_progress_box"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = downloadStageLabel.ifBlank {
                                if (isDownloadComplete) "Update Ready to Install" else "Downloading Latest Update..."
                            },
                            color = NeliTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${((downloadProgress ?: 0f) * 100).toInt()}%",
                            color = if (isDownloadComplete) Color(0xFF22C55E) else NeliPink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (downloadProgress ?: 0f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (isDownloadComplete) Color(0xFF22C55E) else NeliPink,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                    if (downloadBytesInfo.isNotBlank()) {
                        Text(
                            text = downloadBytesInfo,
                            color = NeliTextSecondary,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 1. Primary Gradient Pill: Share Link
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(NeliLogoButtonBrush)
                    .clickable { NeliAppUpdateManager.shareApkByLink(context) }
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("me_share_apk_sheet_share_link_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Share Link",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Crisp High-Contrast Pill: Download Latest Update (matches "Continue with Google" CTA)
            Button(
                onClick = {
                    if (isDownloadComplete) {
                        NeliAppUpdateManager.installDownloadedApkNow(context)
                    } else if (!isActivelyDownloading) {
                        scope.launch {
                            runCatching {
                                NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = true)
                            }
                            val latest = NeliAppUpdateManager.releaseInfo.value
                            NeliAppUpdateManager.downloadAndInstallApk(
                                context = context,
                                apkUrl = latest.apkDownloadUrl,
                                versionTag = latest.versionTag
                            )
                        }
                    }
                },
                enabled = !isActivelyDownloading && !isCheckingUpdate,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDownloadComplete) Color(0xFF16A34A) else Color.White,
                    contentColor = if (isDownloadComplete) Color.White else Color(0xFF111827),
                    disabledContainerColor = Color.White.copy(alpha = 0.78f),
                    disabledContentColor = Color(0xFF111827).copy(alpha = 0.65f)
                ),
                shape = RoundedCornerShape(15.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .border(
                        width = if (isLight && !isDownloadComplete) 1.dp else 0.dp,
                        color = if (isLight) Color(0x220F172A) else Color.Transparent,
                        shape = RoundedCornerShape(15.dp)
                    )
                    .testTag("me_share_apk_sheet_download_update_button")
            ) {
                if (isActivelyDownloading || isCheckingUpdate) {
                    CircularProgressIndicator(
                        color = NeliPink,
                        strokeWidth = 2.4.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isCheckingUpdate) {
                            "Checking Latest Release..."
                        } else {
                            "Downloading ${((downloadProgress ?: 0f) * 100).toInt()}%..."
                        },
                        color = Color(0xFF111827),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = if (isDownloadComplete) Icons.Default.SystemUpdate else Icons.Default.Download,
                        contentDescription = null,
                        tint = if (isDownloadComplete) Color.White else NeliPink,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isDownloadComplete) {
                            "Install Latest Update (${releaseInfo.versionTag})"
                        } else {
                            "Download Latest Update"
                        },
                        color = if (isDownloadComplete) Color.White else Color(0xFF111827),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. Secondary Quick Utilities: Copy Link & Send APK File
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { NeliAppUpdateManager.copyApkDownloadLink(context) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, sheetBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("me_share_apk_sheet_copy_link_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Copy Link",
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = { NeliAppUpdateManager.shareInstalledApkFile(context) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, sheetBorder),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("me_share_apk_sheet_send_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = NeliPink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Send APK",
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

