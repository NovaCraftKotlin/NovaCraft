package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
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
 * Minecraft-styled Title Screen over a Smoothly Panning In-Game Screenshot Panorama:
 * - Left: NOVACRAFT chiseled title plaque + Play, Change Character, and Settings buttons
 * - Right: Live Player Character showcase with player name ("Player1") displayed at the top
 */
@Composable
fun MainMenuScreen(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    onPlayGame: () -> Unit,
    onChangeCharacter: () -> Unit,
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

        // Subtle atmospheric scrim for legible title plaque, buttons & character card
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
            val availWidth = this@BoxWithConstraints.maxWidth
            val availHeight = this@BoxWithConstraints.maxHeight
            val isCompactHeight = availHeight < 390.dp
            val isNarrow = availWidth < 500.dp
            val titleSize = when {
                availWidth < 380.dp -> 22.sp
                isCompactHeight -> 25.sp
                else -> 32.sp
            }
            val emblemSize = if (isCompactHeight || isNarrow) 28.dp else 34.dp
            val dollHeight = (availHeight * if (isCompactHeight) 0.44f else 0.48f).coerceIn(106.dp, 190.dp)
            val dollWidth = dollHeight * 0.56f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isCompactHeight) 16.dp else 24.dp, vertical = if (isCompactHeight) 8.dp else 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isNarrow) {
                    // Wide / Landscape two-column showcase: Menu Controls (Left) + Character Card (Right)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 880.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Column: Title & Actions
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1.25f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            TitlePlaque(titleSize = titleSize, emblemSize = emblemSize, compact = isCompactHeight)

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 16.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 7.dp else 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 290.dp)
                            ) {
                                MinecraftButton(
                                    text = "Play",
                                    style = McButtonStyle.PRIMARY_GREEN,
                                    leadingIcon = Icons.Default.PlayArrow,
                                    fontSize = 15.sp,
                                    onClick = onPlayGame,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("play_game_button")
                                )

                                MinecraftButton(
                                    text = "Change Character",
                                    style = McButtonStyle.STONE,
                                    leadingIcon = Icons.Default.Face,
                                    fontSize = 14.sp,
                                    onClick = onChangeCharacter,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("change_character_button")
                                )

                                MinecraftButton(
                                    text = "Settings",
                                    style = McButtonStyle.STONE,
                                    leadingIcon = Icons.Default.Settings,
                                    fontSize = 14.sp,
                                    onClick = onOpenSettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("menu_settings_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

                            VersionFooterTag()
                        }

                        // Right Column: Character Showcase with Name at Top
                        CharacterMenuCard(
                            playerName = playerName,
                            skinBitmap = skinBitmap,
                            skinRevision = skinRevision,
                            dollWidth = dollWidth,
                            dollHeight = dollHeight,
                            onClick = onChangeCharacter,
                            modifier = Modifier
                                .weight(0.75f)
                                .fillMaxHeight(0.86f)
                                .widthIn(max = 260.dp)
                        )
                    }
                } else {
                    // Portrait / Narrow responsive stacked fallback
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        TitlePlaque(titleSize = titleSize, emblemSize = emblemSize, compact = true)

                        CharacterMenuCard(
                            playerName = playerName,
                            skinBitmap = skinBitmap,
                            skinRevision = skinRevision,
                            dollWidth = 76.dp,
                            dollHeight = 136.dp,
                            onClick = onChangeCharacter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 240.dp)
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 280.dp)
                        ) {
                            MinecraftButton(
                                text = "Play",
                                style = McButtonStyle.PRIMARY_GREEN,
                                leadingIcon = Icons.Default.PlayArrow,
                                fontSize = 15.sp,
                                onClick = onPlayGame,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("play_game_button")
                            )

                            MinecraftButton(
                                text = "Change Character",
                                style = McButtonStyle.STONE,
                                leadingIcon = Icons.Default.Face,
                                fontSize = 14.sp,
                                onClick = onChangeCharacter,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("change_character_button")
                            )

                            MinecraftButton(
                                text = "Settings",
                                style = McButtonStyle.STONE,
                                leadingIcon = Icons.Default.Settings,
                                fontSize = 14.sp,
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("menu_settings_button")
                            )
                        }

                        VersionFooterTag()
                    }
                }
            }
        }
    }
}

@Composable
private fun TitlePlaque(
    titleSize: androidx.compose.ui.unit.TextUnit,
    emblemSize: androidx.compose.ui.unit.Dp,
    compact: Boolean
) {
    MinecraftBeveledPanel(
        darkTheme = true,
        borderWidth = 2.dp,
        bevelWidth = 3.dp,
        contentPadding = if (compact) 8.dp else 12.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = if (compact) 6.dp else 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IsometricBlockIcon(block = BlockType.GRASS, size = emblemSize)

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

            Spacer(modifier = Modifier.height(if (compact) 5.dp else 7.dp))

            Box(
                modifier = Modifier
                    .background(McColors.OuterBorder)
                    .padding(1.5.dp)
                    .background(Color(0xFF2B2410))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                MinecraftShadowText(
                    text = "REDSTONE & 3D UI UPDATE • 1.1.3",
                    fontSize = if (compact) 9.5.sp else 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.SplashYellow,
                    letterSpacing = 0.8.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CharacterMenuCard(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    dollWidth: androidx.compose.ui.unit.Dp,
    dollHeight: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    MinecraftBeveledPanel(
        darkTheme = true,
        borderWidth = 2.dp,
        bevelWidth = 2.5.dp,
        contentPadding = 12.dp,
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("main_menu_character_card")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Player Nameplate
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F1F22))
                    .border(1.5.dp, Color(0xFF4A4B50))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                MinecraftShadowText(
                    text = playerName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.SplashYellow,
                    maxLines = 1,
                    modifier = Modifier.testTag("main_menu_player_name")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Character Pedestal
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .background(Color(0xFF18181A))
                    .border(1.5.dp, Color(0xFF3C3D42))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                MinecraftCharacterPaperDoll(
                    skinBitmap = skinBitmap,
                    skinRevision = skinRevision,
                    width = dollWidth,
                    height = dollHeight,
                    playerName = null,
                    animateIdle = true
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Tap to customize skin",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = McColors.TextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VersionFooterTag() {
    Box(
        modifier = Modifier
            .background(Color(0x99141517))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        MinecraftShadowText(
            text = "NovaCraft v1.1.3",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1
        )
    }
}
