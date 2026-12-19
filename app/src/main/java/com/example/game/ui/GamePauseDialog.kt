package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.game.engine.BlockType
import com.example.game.engine.CameraPerspective

/**
 * Modern Minecraft Bedrock "Ore UI" In-Game Pause Menu:
 * - Left column floating Ore UI action stack: Resume, Settings, Save & Quit
 * - Right side world info summary + animated Player Paper Doll showcase
 */
@Composable
fun GamePauseDialog(
    worldName: String,
    worldType: String,
    worldSeed: Long,
    cameraPerspective: CameraPerspective,
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    onResume: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitToTitle: () -> Unit
) {
    val isFlat = worldType.equals("flat", ignoreCase = true)

    Dialog(
        onDismissRequest = onResume,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA608090C))
                .safeDrawingPadding()
                .testTag("game_pause_dialog"),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val isCompactWidth = maxWidth < 520.dp
                val leftColWidth = if (isCompactWidth) 174.dp else 218.dp
                val dollHeight = (maxHeight * 0.48f).coerceIn(104.dp, 174.dp)
                val dollWidth = dollHeight * 0.56f

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 860.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // ==========================================
                    // 1. LEFT MENU: ORE UI ACTION STACK
                    // ==========================================
                    MinecraftBeveledPanel(
                        darkTheme = false,
                        borderWidth = 2.dp,
                        bevelWidth = 2.dp,
                        contentPadding = 14.dp,
                        accentTopBarColor = McColors.EmeraldGlow,
                        modifier = Modifier
                            .width(leftColWidth)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MinecraftShadowText(
                                text = "GAME PAUSED",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextLight,
                                letterSpacing = 0.8.sp,
                                maxLines = 1
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(McColors.OreDivider)
                            )

                            MinecraftButton(
                                text = "Resume Game",
                                style = McButtonStyle.PRIMARY_GREEN,
                                leadingIcon = Icons.Default.PlayArrow,
                                fontSize = 14.5.sp,
                                onClick = onResume,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("resume_game_button")
                            )

                            MinecraftButton(
                                text = "Settings",
                                style = McButtonStyle.STONE,
                                leadingIcon = Icons.Default.Settings,
                                fontSize = 14.5.sp,
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pause_settings_button")
                            )

                            MinecraftButton(
                                text = "Save & Quit",
                                style = McButtonStyle.DANGER,
                                leadingIcon = Icons.AutoMirrored.Filled.ExitToApp,
                                fontSize = 14.sp,
                                onClick = onExitToTitle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quit_to_title_button")
                            )
                        }
                    }

                    // ==========================================
                    // 2. RIGHT SIDE: WORLD SUMMARY + CHARACTER
                    // ==========================================
                    MinecraftBeveledPanel(
                        darkTheme = true,
                        borderWidth = 2.dp,
                        bevelWidth = 2.dp,
                        contentPadding = 14.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.15f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MinecraftInsetBox(
                                        backgroundColor = Color(0xFF191B20),
                                        bevelWidth = 1.5.dp,
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        IsometricBlockIcon(
                                            block = if (isFlat) BlockType.BEDROCK else BlockType.GRASS,
                                            size = 34.dp
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        MinecraftShadowText(
                                            text = worldName,
                                            fontSize = 16.5.sp,
                                            fontWeight = FontWeight.Black,
                                            color = McColors.TextLight,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = "${if (isFlat) "Flat" else "Infinite"}  •  Seed $worldSeed",
                                            fontSize = 11.sp,
                                            color = McColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                MinecraftOreSectionTitle(text = "SESSION INFO", accentColor = McColors.EmeraldGlow)

                                MinecraftInsetBox(
                                    backgroundColor = McColors.DarkInsetBg,
                                    bevelWidth = 1.5.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(11.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        PauseInfoRow(label = "Camera", value = cameraPerspective.label)
                                        PauseInfoRow(label = "Version", value = "NovaCraft v${BuildConfig.VERSION_NAME}")
                                        PauseInfoRow(label = "Storage", value = "Auto-saved on Exit")
                                    }
                                }

                                Text(
                                    text = "Tip: Open Settings to switch between First Person, Third Person Back, and Third Person Front views.",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = McColors.TextSubtle,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Rightmost Player Paper Doll Pedestal
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0xFF17191E),
                                                Color(0xFF1E222A),
                                                Color(0xFF131518)
                                            )
                                        )
                                    )
                                    .border(1.dp, McColors.OreDivider)
                                    .padding(8.dp)
                                    .testTag("pause_character_panel"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 14.dp)
                                        .fillMaxWidth(0.55f)
                                        .height(6.dp)
                                        .background(Color(0x4D3C8527))
                                )
                                MinecraftCharacterPaperDoll(
                                    skinBitmap = skinBitmap,
                                    skinRevision = skinRevision,
                                    width = dollWidth,
                                    height = dollHeight,
                                    playerName = playerName,
                                    animateIdle = true
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PauseInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = McColors.TextMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFF9DF284),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
