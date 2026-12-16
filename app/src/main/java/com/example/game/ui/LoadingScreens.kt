package com.example.game.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

enum class WorldLoadMode {
    GENERATING,
    LOADING
}

/**
 * Mojang-inspired fullscreen boot splash screen for Astara Studios.
 * Shown immediately on app launch while atlases, skins, and engine caches load.
 */
@Composable
fun AstaraSplashScreen(
    progress: Float,
    statusText: String = "Loading NovaCraft..."
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180),
        label = "splash_progress"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFDF1F2D),
                        Color(0xFFD01925),
                        Color(0xFFB3131E)
                    )
                )
            )
            .safeDrawingPadding()
            .testTag("astara_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Center Astara Studios Isometric Cube + Star Emblem + Bold Wordmark
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Canvas(modifier = Modifier.size(64.dp)) {
                        val w = size.width
                        val h = size.height
                        val cx = w / 2f
                        val cy = h / 2f

                        // Outer rotated diamond/square crest
                        val frame = Path().apply {
                            moveTo(cx, h * 0.04f)
                            lineTo(w * 0.96f, cy)
                            lineTo(cx, h * 0.96f)
                            lineTo(w * 0.04f, cy)
                            close()
                        }
                        drawPath(frame, color = Color.White)

                        // Inner crimson cutout
                        val inner = Path().apply {
                            moveTo(cx, h * 0.16f)
                            lineTo(w * 0.84f, cy)
                            lineTo(cx, h * 0.84f)
                            lineTo(w * 0.16f, cy)
                            close()
                        }
                        drawPath(inner, color = Color(0xFFD01925))

                        // Bold 4-point Astara Star / Voxel Spark inside crest
                        val star = Path().apply {
                            moveTo(cx, h * 0.23f)
                            lineTo(cx + w * 0.09f, cy - h * 0.09f)
                            lineTo(w * 0.77f, cy)
                            lineTo(cx + w * 0.09f, cy + h * 0.09f)
                            lineTo(cx, h * 0.77f)
                            lineTo(cx - w * 0.09f, cy + h * 0.09f)
                            lineTo(w * 0.23f, cy)
                            lineTo(cx - w * 0.09f, cy - h * 0.09f)
                            close()
                        }
                        drawPath(star, color = Color.White)
                    }

                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = "ASTARA",
                            color = Color.White,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 5.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "S T U D I O S",
                            color = Color(0xFFFFD8DB),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            // Bottom Mojang-style Crisp White Progress Bar
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(0.76f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(Color.White)
                        .padding(2.dp)
                        .background(Color(0xFFC81824))
                        .padding(2.dp)
                        .testTag("astara_splash_progress")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress.coerceAtLeast(0.03f))
                            .background(Color.White)
                    )
                }

                Text(
                    text = statusText,
                    color = Color(0xFFFFE5E7),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Authentic Minecraft dirt-backdrop World Generating & World Loading screen
 * with a live 5x5 chunk grid map animation and green progress bar.
 */
@Composable
fun WorldLoadingScreen(
    mode: WorldLoadMode,
    worldName: String,
    progress: Float,
    stageLabel: String
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 120),
        label = "world_load_progress"
    )

    val headline = when (mode) {
        WorldLoadMode.GENERATING -> "Generating World"
        WorldLoadMode.LOADING -> "Loading World"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("world_loading_screen"),
        contentAlignment = Alignment.Center
    ) {
        // Classic repeating tiled Minecraft dirt wall background
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tileSize = 48.dp.toPx()
            val sub = tileSize / 4f
            val cols = ceil(size.width / tileSize).toInt() + 1
            val rows = ceil(size.height / tileSize).toInt() + 1

            drawRect(color = Color(0xFF3E291A))

            val palette = arrayOf(
                Color(0xFF47301F),
                Color(0xFF382517),
                Color(0xFF543926),
                Color(0xFF2F1E12)
            )

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val baseX = c * tileSize
                    val baseY = r * tileSize
                    for (sy in 0 until 4) {
                        for (sx in 0 until 4) {
                            val hash = ((c * 31 + sx * 17) xor (r * 23 + sy * 13)) and 3
                            drawRect(
                                color = palette[hash],
                                topLeft = Offset(baseX + sx * sub, baseY + sy * sub),
                                size = Size(sub + 0.5f, sub + 0.5f)
                            )
                        }
                    }
                }
            }

            // Dark readability scrim
            drawRect(color = Color(0x88080A0E))
        }

        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.84f)
                .safeDrawingPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MinecraftShadowText(
                text = headline,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = Color.White,
                maxLines = 1
            )

            if (worldName.isNotBlank()) {
                Text(
                    text = worldName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.SplashYellow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            // Classic Minecraft 5x5 Chunk Map Generation Square
            ChunkGridProgressMap(
                progress = animatedProgress,
                modifier = Modifier.size(92.dp)
            )

            Text(
                text = stageLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFD6DAE2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            // Green Pixel Progress Bar + Percentage
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .background(Color(0xFF1A1B1E))
                        .padding(1.5.dp)
                        .background(Color(0xFF3A3D42))
                        .padding(1.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress.coerceAtLeast(0.02f))
                            .background(Color(0xFF70DF3C))
                    )
                }

                Text(
                    text = "${(animatedProgress * 100).toInt()}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFB7C0CC),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Draws the iconic Minecraft spiral chunk-loading 5x5 grid that fills from the center outward.
 */
@Composable
private fun ChunkGridProgressMap(
    progress: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val grid = 5
        val border = 3.dp.toPx()
        drawRect(color = Color(0xFF141518))
        drawRect(
            color = Color(0xFF2B2D33),
            topLeft = Offset(border, border),
            size = Size(size.width - border * 2, size.height - border * 2)
        )

        val innerSize = size.width - border * 2
        val cell = innerSize / grid
        val gap = 1.5.dp.toPx()

        // Order cells from center chunk (2,2) outward by Euclidean squared distance
        val orderedCells = ArrayList<Pair<Int, Int>>(25)
        for (r in 0 until grid) {
            for (c in 0 until grid) {
                orderedCells.add(r to c)
            }
        }
        orderedCells.sortBy { (r, c) ->
            val dr = r - 2
            val dc = c - 2
            dr * dr + dc * dc
        }

        val litCount = (progress.coerceIn(0f, 1f) * 25f).toInt().coerceIn(1, 25)
        val terrainColors = arrayOf(
            Color(0xFF5FA648), // Grass
            Color(0xFF4F8E3B), // Forest
            Color(0xFF3D74C4), // Water
            Color(0xFF8C9096)  // Stone peak
        )

        for (i in 0 until 25) {
            val (r, c) = orderedCells[i]
            val isBuilt = i < litCount
            val color = if (isBuilt) {
                if (r == 2 && c == 2) Color(0xFF7AE852)
                else terrainColors[(r * 7 + c * 3) and 3]
            } else {
                Color(0xFF3D4047)
            }
            drawRect(
                color = color,
                topLeft = Offset(border + c * cell + gap / 2f, border + r * cell + gap / 2f),
                size = Size(cell - gap, cell - gap)
            )
        }
    }
}
