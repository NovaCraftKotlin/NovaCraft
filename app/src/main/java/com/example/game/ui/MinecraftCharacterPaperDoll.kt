package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Crisp pixel-art 2D character paper doll driven directly from any 64x64 Minecraft skin bitmap.
 * Renders base limbs + outer armor/hat overlays cleanly with nearest-neighbor sampling.
 */
@Composable
fun MinecraftCharacterPaperDoll(
    skinBitmap: Bitmap,
    skinRevision: Int,
    modifier: Modifier = Modifier,
    width: Dp = 84.dp,
    height: Dp = 148.dp,
    playerName: String? = null,
    animateIdle: Boolean = true
) {
    val imageBitmap = remember(skinRevision, skinBitmap) {
        skinBitmap.asImageBitmap()
    }
    val hasLeftArm = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 36, 52, 4, 12)
    }
    val hasLeftLeg = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 20, 52, 4, 12)
    }
    val hasHatOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 40, 8, 8, 8)
    }
    val hasJacketOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 20, 36, 8, 12)
    }
    val hasRightSleeveOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 44, 36, 4, 12)
    }
    val hasLeftSleeveOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 52, 52, 4, 12)
    }
    val hasRightPantsOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 4, 36, 4, 12)
    }
    val hasLeftPantsOverlay = remember(skinRevision, skinBitmap) {
        hasOpaquePixel(skinBitmap, 4, 52, 4, 12)
    }

    val idlePhase = if (animateIdle) {
        val transition = rememberInfiniteTransition(label = "character_idle")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "idle_breath"
        )
        phase
    } else {
        0f
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (!playerName.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .background(Color(0xA8111318))
                    .border(1.dp, Color(0x66494D58))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = playerName,
                    color = Color(0xFFFFFFFF),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        Box(modifier = Modifier.size(width = width, height = height)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cellW = size.width / 16f
                val cellH = size.height / 33f
                val bobPx = if (animateIdle) (sin(idlePhase) * 0.28f * cellH) else 0f

                // Subtle ground shadow ellipse under boots
                drawOval(
                    color = Color(0x55000000),
                    topLeft = Offset(2.2f * cellW, 31.3f * cellH),
                    size = Size(11.6f * cellW, 1.5f * cellH)
                )

                fun DrawScope.drawRegion(
                    sx: Int, sy: Int, sw: Int, sh: Int,
                    gx: Float, gy: Float, gw: Float, gh: Float
                ) {
                    val left = (gx * cellW).roundToInt()
                    val top = (gy * cellH + bobPx).roundToInt()
                    val right = ((gx + gw) * cellW).roundToInt()
                    val bottom = ((gy + gh) * cellH + bobPx).roundToInt()
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(sx, sy),
                        srcSize = IntSize(sw, sh),
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize((right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1)),
                        filterQuality = FilterQuality.None
                    )
                }

                // Right Leg (viewer left) & Left Leg (viewer right)
                drawRegion(4, 20, 4, 12, 4f, 20f, 4f, 12f)
                if (hasRightPantsOverlay) {
                    drawRegion(4, 36, 4, 12, 3.85f, 19.9f, 4.3f, 12.2f)
                }
                if (hasLeftLeg) {
                    drawRegion(20, 52, 4, 12, 8f, 20f, 4f, 12f)
                } else {
                    drawRegion(4, 20, 4, 12, 8f, 20f, 4f, 12f)
                }
                if (hasLeftPantsOverlay) {
                    drawRegion(4, 52, 4, 12, 7.85f, 19.9f, 4.3f, 12.2f)
                }

                // Torso
                drawRegion(20, 20, 8, 12, 4f, 8f, 8f, 12f)
                if (hasJacketOverlay) {
                    drawRegion(20, 36, 8, 12, 3.8f, 7.85f, 8.4f, 12.3f)
                }

                // Right Arm (viewer left) & Left Arm (viewer right)
                drawRegion(44, 20, 4, 12, 0f, 8f, 4f, 12f)
                if (hasRightSleeveOverlay) {
                    drawRegion(44, 36, 4, 12, -0.15f, 7.85f, 4.3f, 12.3f)
                }
                if (hasLeftArm) {
                    drawRegion(36, 52, 4, 12, 12f, 8f, 4f, 12f)
                } else {
                    drawRegion(44, 20, 4, 12, 12f, 8f, 4f, 12f)
                }
                if (hasLeftSleeveOverlay) {
                    drawRegion(52, 52, 4, 12, 11.85f, 7.85f, 4.3f, 12.3f)
                }

                // Head + Hat overlay
                drawRegion(8, 8, 8, 8, 4f, 0f, 8f, 8f)
                if (hasHatOverlay) {
                    drawRegion(40, 8, 8, 8, 3.65f, -0.35f, 8.7f, 8.7f)
                }
            }
        }
    }
}

private fun hasOpaquePixel(bmp: Bitmap, startX: Int, startY: Int, w: Int, h: Int): Boolean {
    val maxX = (startX + w).coerceAtMost(bmp.width)
    val maxY = (startY + h).coerceAtMost(bmp.height)
    for (y in startY until maxY) {
        for (x in startX until maxX) {
            if (((bmp.getPixel(x, y) ushr 24) and 0xFF) > 20) {
                return true
            }
        }
    }
    return false
}
