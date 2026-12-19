package com.example.game.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

enum class WorldLoadMode {
    GENERATING,
    LOADING
}

/**
 * Mojang-inspired fullscreen boot splash screen for Astara Studios
 * with clean geometric emblem and crisp white modern progress bar.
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

                        val frame = Path().apply {
                            moveTo(cx, h * 0.04f)
                            lineTo(w * 0.96f, cy)
                            lineTo(cx, h * 0.96f)
                            lineTo(w * 0.04f, cy)
                            close()
                        }
                        drawPath(frame, color = Color.White)

                        val inner = Path().apply {
                            moveTo(cx, h * 0.16f)
                            lineTo(w * 0.84f, cy)
                            lineTo(cx, h * 0.84f)
                            lineTo(w * 0.16f, cy)
                            close()
                        }
                        drawPath(inner, color = Color(0xFFD01925))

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
                        .height(16.dp)
                        .background(Color.White)
                        .padding(2.dp)
                        .background(Color(0xFFC21622))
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
 * Modern Minecraft Bedrock "Ore UI" World Generating & World Loading screen
 * with deepslate mosaic backdrop, 5x5 spiral chunk map, and emerald progress bar.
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

    MinecraftTiledBackdrop(
        modifier = Modifier.testTag("world_loading_screen")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            MinecraftBeveledPanel(
                darkTheme = false,
                borderWidth = 2.dp,
                bevelWidth = 2.dp,
                contentPadding = 22.dp,
                accentTopBarColor = McColors.EmeraldGlow,
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth(0.9f)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinecraftShadowText(
                        text = headline,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = McColors.TextLight,
                        maxLines = 1
                    )

                    if (worldName.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .background(Color(0xFF1A2B16))
                                .border(1.dp, McColors.EmeraldGlow.copy(alpha = 0.7f))
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = worldName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF9DF284),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // 5x5 Spiral Chunk Loading Map
                    ChunkGridProgressMap(
                        progress = animatedProgress,
                        modifier = Modifier.size(94.dp)
                    )

                    Text(
                        text = stageLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = McColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )

                    // Crisp Modern Ore UI Emerald Progress Bar + Percentage
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(McColors.OuterBorder)
                                .padding(1.5.dp)
                                .background(Color(0xFF141518))
                                .padding(1.5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedProgress.coerceAtLeast(0.02f))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(McColors.GreenBase, McColors.EmeraldGlow)
                                        )
                                    )
                            )
                        }

                        Text(
                            text = "${(animatedProgress * 100).toInt()}%",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = McColors.TextLight,
                            maxLines = 1
                        )
                    }
                }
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
        drawRect(color = McColors.OuterBorder)
        drawRect(
            color = Color(0xFF18191D),
            topLeft = Offset(border, border),
            size = Size(size.width - border * 2, size.height - border * 2)
        )

        val innerSize = size.width - border * 2
        val cell = innerSize / grid
        val gap = 1.5.dp.toPx()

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
            Color(0xFF5FA648),
            Color(0xFF4F8E3B),
            Color(0xFF3D74C4),
            Color(0xFF8C9096)
        )

        for (i in 0 until 25) {
            val (r, c) = orderedCells[i]
            val isBuilt = i < litCount
            val color = if (isBuilt) {
                if (r == 2 && c == 2) Color(0xFF7AE852)
                else terrainColors[(r * 7 + c * 3) and 3]
            } else {
                Color(0xFF2D3037)
            }
            drawRect(
                color = color,
                topLeft = Offset(border + c * cell + gap / 2f, border + r * cell + gap / 2f),
                size = Size(cell - gap, cell - gap)
            )
        }
    }
}
