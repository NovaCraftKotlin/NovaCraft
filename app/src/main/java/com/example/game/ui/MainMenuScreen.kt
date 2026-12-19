package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.engine.BlockType
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.UpdateCheckResult

/**
 * Modern Minecraft Bedrock "Ore UI" (1.21+) Title Screen layered cleanly over the live OpenGL
 * still-camera 3D panorama with drifting volumetric clouds and real-time day/night lighting.
 * - Left: Floating extruded NOVACRAFT wordmark, pulsing angled splash text, Play & Settings stack
 * - Right: Sleek translucent dark Ore UI Dressing Room card with interactive 3D character
 */
@Composable
fun MainMenuScreen(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    installedVersion: String,
    updateResult: UpdateCheckResult?,
    isCheckingUpdate: Boolean,
    onPlayGame: () -> Unit,
    onChangeCharacter: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdatePrompt: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("main_menu_screen")
    ) {
        // Subtle atmospheric vignette preserving the full beauty of the live real-time sky & clouds
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x42080D14),
                            Color(0x0E080D14),
                            Color(0x5E06080C)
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
                availWidth < 380.dp -> 27.sp
                isCompactHeight -> 30.sp
                else -> 40.sp
            }
            val emblemSize = if (isCompactHeight || isNarrow) 28.dp else 36.dp

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (isCompactHeight) 16.dp else 26.dp,
                        vertical = if (isCompactHeight) 8.dp else 14.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!isNarrow) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 920.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Column: Floating Wordmark + Modern Ore UI Action Stack
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1.26f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            NovaCraftTitleLogo(
                                installedVersion = installedVersion,
                                titleSize = titleSize,
                                emblemSize = emblemSize,
                                compact = isCompactHeight
                            )

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 22.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 300.dp)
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
                                    fontSize = 14.sp,
                                    onClick = onOpenSettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("menu_settings_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

                            if (updateResult is UpdateCheckResult.UpdateAvailable) {
                                UpdateNoticeBanner(
                                    newVersion = updateResult.release.displayVersion,
                                    onClick = onOpenUpdatePrompt,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 300.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            VersionFooterTag(
                                installedVersion = installedVersion,
                                updateResult = updateResult,
                                isCheckingUpdate = isCheckingUpdate
                            )
                        }

                        // Right Column: Translucent Ore UI Character / Dressing Room Card
                        CharacterMenuCard(
                            playerName = playerName,
                            skinBitmap = skinBitmap,
                            skinRevision = skinRevision,
                            onSkinEditorClick = onChangeCharacter,
                            modifier = Modifier
                                .weight(0.74f)
                                .fillMaxHeight(0.92f)
                                .widthIn(max = 276.dp)
                        )
                    }
                } else {
                    // Portrait / Narrow stacked layout
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        NovaCraftTitleLogo(
                            installedVersion = installedVersion,
                            titleSize = titleSize,
                            emblemSize = emblemSize,
                            compact = true
                        )

                        CharacterMenuCard(
                            playerName = playerName,
                            skinBitmap = skinBitmap,
                            skinRevision = skinRevision,
                            onSkinEditorClick = onChangeCharacter,
                            compactPortrait = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 260.dp)
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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

                        if (updateResult is UpdateCheckResult.UpdateAvailable) {
                            UpdateNoticeBanner(
                                newVersion = updateResult.release.displayVersion,
                                onClick = onOpenUpdatePrompt,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 290.dp)
                            )
                        }

                        VersionFooterTag(
                            installedVersion = installedVersion,
                            updateResult = updateResult,
                            isCheckingUpdate = isCheckingUpdate
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovaCraftTitleLogo(
    installedVersion: String,
    titleSize: TextUnit,
    emblemSize: Dp,
    compact: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "splash_pulse")
    val splashScale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "splash_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = if (compact) 4.dp else 8.dp)
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IsometricBlockIcon(block = BlockType.GRASS, size = emblemSize)

                    // Floating 3D extruded Minecraft title wordmark directly over live sky
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "NOVACRAFT",
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF0A0B0D),
                            letterSpacing = 2.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.offset(x = 3.dp, y = 5.dp)
                        )
                        Text(
                            text = "NOVACRAFT",
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF282B33),
                            letterSpacing = 2.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.offset(x = 1.dp, y = 3.5.dp)
                        )
                        Text(
                            text = "NOVACRAFT",
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF8C929F),
                            letterSpacing = 2.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.offset(y = 2.dp)
                        )
                        Text(
                            text = "NOVACRAFT",
                            fontSize = titleSize,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFF8F9FC),
                            letterSpacing = 2.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IsometricBlockIcon(block = BlockType.DIAMOND_ORE, size = emblemSize)
                }

                Spacer(modifier = Modifier.height(if (compact) 4.dp else 6.dp))

                // Subtle modern Ore UI edition pill
                Box(
                    modifier = Modifier
                        .background(Color(0xB814161B))
                        .border(1.dp, Color(0x994EE0D0))
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    MinecraftShadowText(
                        text = "ORE UI  •  v$installedVersion",
                        fontSize = if (compact) 9.sp else 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        color = McColors.TextLight,
                        letterSpacing = 1.4.sp,
                        maxLines = 1
                    )
                }
            }

            // Iconic pulsing angled yellow splash badge
            Box(
                modifier = Modifier
                    .offset(x = if (compact) 4.dp else 14.dp, y = if (compact) 16.dp else 18.dp)
                    .rotate(-12f)
                    .scale(splashScale)
            ) {
                MinecraftShadowText(
                    text = "Realistic Audio!",
                    fontSize = if (compact) 10.5.sp else 12.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.SplashYellow,
                    shadowColor = Color(0xE61F1700),
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(if (compact) 12.dp else 10.dp))
    }
}

@Composable
private fun CharacterMenuCard(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    onSkinEditorClick: () -> Unit,
    compactPortrait: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Sleek translucent dark Ore UI card with signature emerald top bar
    Box(
        modifier = modifier
            .background(Color(0xCC16181C))
            .border(1.5.dp, Color(0xFF3E424B))
            .testTag("main_menu_character_card")
    ) {
        Column(
            modifier = if (compactPortrait) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Emerald accent top lip
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(McColors.EmeraldGlow)
            )

            Column(
                modifier = (if (compactPortrait) Modifier.fillMaxWidth() else Modifier.weight(1f))
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Player Nameplate
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xD9111215))
                        .border(1.dp, Color(0xFF4A4E58))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(McColors.EmeraldGlow)
                        )
                        MinecraftShadowText(
                            text = playerName,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            color = McColors.TextLight,
                            maxLines = 1,
                            modifier = Modifier.testTag("main_menu_player_name")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Interactive 3D Character Pedestal with radial spotlight
                BoxWithConstraints(
                    modifier = (if (compactPortrait) Modifier.height(152.dp) else Modifier.weight(1f))
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x88161920),
                                    Color(0xAA1D222B),
                                    Color(0xCC101216)
                                )
                            )
                        )
                        .border(1.dp, Color(0xFF33363E))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Subtle glowing floor disc beneath character feet
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .fillMaxWidth(0.56f)
                            .height(6.dp)
                            .background(Color(0x553C8527))
                    )

                    val charH = maxHeight.coerceIn(92.dp, 210.dp)
                    val charW = minOf(maxWidth, charH * 0.72f)
                    MinecraftCharacter3DView(
                        skinBitmap = skinBitmap,
                        skinRevision = skinRevision,
                        width = charW,
                        height = charH,
                        initialYawDeg = -22f,
                        initialPitchDeg = 6f,
                        animateIdle = true,
                        viewTag = "main_menu_character_3d"
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Modern Ore UI Dressing Room CTA
                MinecraftButton(
                    text = "Dressing Room",
                    style = McButtonStyle.DARK_STONE,
                    leadingIcon = Icons.Default.Face,
                    fontSize = 13.sp,
                    onClick = onSkinEditorClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("main_menu_skin_editor_button")
                )
            }
        }
    }
}

@Composable
private fun UpdateNoticeBanner(
    newVersion: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .background(McColors.OuterBorder)
            .padding(1.5.dp)
            .background(Color(0xE628210E))
            .border(1.5.dp, McColors.GoldAccent)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("main_menu_update_banner"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = stringResource(R.string.update_prompt_title),
                tint = McColors.SplashYellow,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                MinecraftShadowText(
                    text = stringResource(R.string.update_prompt_title),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.SplashYellow,
                    maxLines = 1
                )
                Text(
                    text = "GitHub v$newVersion available • Tap to update",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFEAE3C5),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VersionFooterTag(
    installedVersion: String,
    updateResult: UpdateCheckResult?,
    isCheckingUpdate: Boolean
) {
    val statusSuffix = when {
        isCheckingUpdate -> " • Checking releases..."
        updateResult is UpdateCheckResult.UpToDate -> " • Up to date"
        else -> ""
    }
    Box(
        modifier = Modifier
            .background(Color(0xB3121418))
            .border(1.dp, Color(0x554E525E))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        MinecraftShadowText(
            text = "NovaCraft v$installedVersion$statusSuffix",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = McColors.TextMuted,
            maxLines = 1
        )
    }
}
