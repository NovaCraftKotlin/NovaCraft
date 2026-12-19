package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.engine.BlockType
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.UpdateCheckResult

/**
 * Minecraft-styled Title Screen layered cleanly over the live OpenGL still-camera 3D map
 * with drifting volumetric clouds and real-time day/night lighting.
 * - Left: NOVACRAFT chiseled title plaque + Play, Settings & GitHub Update prompt
 * - Right: Live 3D Player Character showcase with player name on top & Skin Editor below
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
        // Light atmospheric edge scrim over the live 3D still-camera world & moving clouds
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x3608101C),
                            Color(0x1408101C),
                            Color(0x54060A10)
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

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isCompactHeight) 16.dp else 24.dp, vertical = if (isCompactHeight) 8.dp else 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isNarrow) {
                    // Wide / Landscape two-column showcase: Menu Controls (Left) + 3D Character Card (Right)
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 880.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left Column: Title & Core Actions
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1.22f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            TitlePlaque(
                                installedVersion = installedVersion,
                                titleSize = titleSize,
                                emblemSize = emblemSize,
                                compact = isCompactHeight
                            )

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 18.dp))

                            Column(
                                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 10.dp),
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

                            Spacer(modifier = Modifier.height(if (isCompactHeight) 8.dp else 12.dp))

                            if (updateResult is UpdateCheckResult.UpdateAvailable) {
                                UpdateNoticeBanner(
                                    newVersion = updateResult.release.displayVersion,
                                    onClick = onOpenUpdatePrompt,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 290.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            VersionFooterTag(
                                installedVersion = installedVersion,
                                updateResult = updateResult,
                                isCheckingUpdate = isCheckingUpdate
                            )
                        }

                        // Right Column: Standing 3D Character Showcase (Name top, 3D model center, Skin Editor bottom)
                        CharacterMenuCard(
                            playerName = playerName,
                            skinBitmap = skinBitmap,
                            skinRevision = skinRevision,
                            onSkinEditorClick = onChangeCharacter,
                            modifier = Modifier
                                .weight(0.78f)
                                .fillMaxHeight(0.92f)
                                .widthIn(max = 270.dp)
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
                        TitlePlaque(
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
                                .widthIn(max = 250.dp)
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
                                    .widthIn(max = 280.dp)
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
private fun TitlePlaque(
    installedVersion: String,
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
                    text = "REDSTONE, 3D & UI • $installedVersion",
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
    onSkinEditorClick: () -> Unit,
    compactPortrait: Boolean = false,
    modifier: Modifier = Modifier
) {
    MinecraftBeveledPanel(
        darkTheme = true,
        borderWidth = 2.dp,
        bevelWidth = 2.5.dp,
        contentPadding = 10.dp,
        modifier = modifier.testTag("main_menu_character_card")
    ) {
        Column(
            modifier = if (compactPortrait) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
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

            // Standing Interactive 3D Character Pedestal
            BoxWithConstraints(
                modifier = (if (compactPortrait) Modifier.height(152.dp) else Modifier.weight(1f))
                    .fillMaxWidth()
                    .background(Color(0xFF18181A))
                    .border(1.5.dp, Color(0xFF3C3D42))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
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

            Spacer(modifier = Modifier.height(6.dp))

            // Bottom Skin Editor Button
            MinecraftButton(
                text = "Skin Editor",
                style = McButtonStyle.STONE,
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
            .background(Color(0xFF2B2410))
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
                    color = Color(0xFFE7E2C6),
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
            .background(Color(0x99141517))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        MinecraftShadowText(
            text = "NovaCraft v$installedVersion$statusSuffix",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1
        )
    }
}
