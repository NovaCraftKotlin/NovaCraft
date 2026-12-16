package com.example.game.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.engine.BlockType

/**
 * Minecraft-styled Title Screen over a Smoothly Panning In-Game Screenshot Panorama.
 * Uses adaptive spacing and vertical scroll fallback so it never overflows on any display.
 */
@Composable
fun MainMenuScreen(
    onPlayGame: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "panorama_pan")
    val panProgress by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "panorama_offset"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("main_menu_screen")
    ) {
        // Smooth horizontal Minecraft-style in-game screenshot panorama
        Image(
            painter = painterResource(id = R.drawable.img_menu_panorama_1797171355572),
            contentDescription = "In-game world panorama screenshot",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.28f
                    scaleY = 1.28f
                    translationX = panProgress * (size.width * 0.11f)
                }
        )

        // Subtle atmospheric scrim for legible title plaque & buttons
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x5208101C),
                            Color(0x2808101C),
                            Color(0x7A060A10)
                        )
                    )
                )
                .safeDrawingPadding()
        ) {
            val isCompactHeight = this@BoxWithConstraints.maxHeight < 390.dp
            val isCompactWidth = this@BoxWithConstraints.maxWidth < 380.dp
        val titleSize = when {
            isCompactWidth -> 24.sp
            isCompactHeight -> 28.sp
            else -> 34.sp
        }
        val emblemSize = if (isCompactHeight || isCompactWidth) 30.dp else 38.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = if (isCompactHeight) 10.dp else 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.widthIn(max = 520.dp)
            ) {
                // ---------------- MINECRAFT CHISELED STONE TITLE PLAQUE ----------------
                MinecraftBeveledPanel(
                    darkTheme = true,
                    borderWidth = 2.dp,
                    bevelWidth = 3.dp,
                    contentPadding = if (isCompactHeight) 10.dp else 14.dp
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = if (isCompactWidth) 6.dp else 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 8.dp else 12.dp)
                        ) {
                            IsometricBlockIcon(block = BlockType.GRASS, size = emblemSize)

                            // Layered 3D Chiseled Minecraft Title
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "NOVACRAFT",
                                    fontSize = titleSize,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF0A0B0D),
                                    letterSpacing = 2.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.offset(x = 2.dp, y = 3.dp)
                                )
                                Text(
                                    text = "NOVACRAFT",
                                    fontSize = titleSize,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF8C929C),
                                    letterSpacing = 2.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.offset(y = 1.5.dp)
                                )
                                Text(
                                    text = "NOVACRAFT",
                                    fontSize = titleSize,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFFF6F7FA),
                                    letterSpacing = 2.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IsometricBlockIcon(block = BlockType.DIAMOND_ORE, size = emblemSize)
                        }

                        Spacer(modifier = Modifier.height(if (isCompactHeight) 6.dp else 8.dp))

                        // Classic Yellow Splash Edition Banner
                        Box(
                            modifier = Modifier
                                .background(McColors.OuterBorder)
                                .padding(1.5.dp)
                                .background(Color(0xFF2B2410))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            MinecraftShadowText(
                                text = "VULKAN EDITION • 1.1.0",
                                fontSize = if (isCompactHeight) 10.sp else 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.SplashYellow,
                                letterSpacing = 0.8.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 22.dp))

                // ---------------- MINECRAFT MENU BUTTONS ----------------
                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 280.dp)
                ) {
                    MinecraftButton(
                        text = "Play",
                        style = McButtonStyle.PRIMARY_GREEN,
                        leadingIcon = Icons.Default.PlayArrow,
                        fontSize = 16.sp,
                        onClick = onPlayGame,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("play_game_button")
                    )

                    MinecraftButton(
                        text = "Settings",
                        style = McButtonStyle.STONE,
                        leadingIcon = Icons.Default.Settings,
                        fontSize = 15.sp,
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("menu_settings_button")
                    )
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 18.dp))

                // ---------------- VERSION FOOTER TAG ----------------
                Box(
                    modifier = Modifier
                        .background(Color(0x99141517))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    MinecraftShadowText(
                        text = "NovaCraft v1.1.0",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
}
