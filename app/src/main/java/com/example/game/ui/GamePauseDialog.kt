package com.example.game.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.BlockType
import com.example.game.engine.CameraPerspective

/**
 * MCPE-styled In-Game Pause Menu:
 * - Left column with 3 primary buttons: Resume, Settings, Exit
 * - Right side world & controls info card with zero overflow
 */
@Composable
fun GamePauseDialog(
    worldName: String,
    worldType: String,
    worldSeed: Long,
    cameraPerspective: CameraPerspective,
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
                .background(Color(0x9906090F))
                .safeDrawingPadding()
                .testTag("game_pause_dialog"),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                val isCompactWidth = maxWidth < 520.dp
                val leftColWidth = if (isCompactWidth) 170.dp else 215.dp

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 780.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // ==========================================
                    // 1. LEFT MENU: 3 BUTTONS (RESUME, SETTINGS, EXIT)
                    // ==========================================
                    MinecraftBeveledPanel(
                        darkTheme = false,
                        borderWidth = 2.dp,
                        bevelWidth = 2.5.dp,
                        contentPadding = 12.dp,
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
                                color = McColors.TextDark,
                                shadowColor = Color(0x66FFFFFF),
                                maxLines = 1
                            )

                            MinecraftButton(
                                text = "Resume",
                                style = McButtonStyle.PRIMARY_GREEN,
                                leadingIcon = Icons.Default.PlayArrow,
                                fontSize = 15.sp,
                                onClick = onResume,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("resume_game_button")
                            )

                            MinecraftButton(
                                text = "Settings",
                                style = McButtonStyle.STONE,
                                leadingIcon = Icons.Default.Settings,
                                fontSize = 15.sp,
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pause_settings_button")
                            )

                            MinecraftButton(
                                text = "Exit",
                                style = McButtonStyle.DANGER,
                                leadingIcon = Icons.AutoMirrored.Filled.ExitToApp,
                                fontSize = 15.sp,
                                onClick = onExitToTitle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quit_to_title_button")
                            )
                        }
                    }

                    // ==========================================
                    // 2. RIGHT SIDE: WORLD SUMMARY CARD
                    // ==========================================
                    MinecraftBeveledPanel(
                        darkTheme = true,
                        borderWidth = 2.dp,
                        bevelWidth = 2.5.dp,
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
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                MinecraftInsetBox(
                                    backgroundColor = Color(0xFF3E4147),
                                    bevelWidth = 2.dp,
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    IsometricBlockIcon(
                                        block = if (isFlat) BlockType.BEDROCK else BlockType.GRASS,
                                        size = 34.dp
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    MinecraftShadowText(
                                        text = worldName,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${if (isFlat) "Flat" else "Infinite"} • Seed $worldSeed",
                                        fontSize = 11.sp,
                                        color = McColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            MinecraftInsetBox(
                                backgroundColor = McColors.DarkInsetBg,
                                bevelWidth = 2.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PauseInfoRow(label = "Camera", value = cameraPerspective.label)
                                    PauseInfoRow(label = "Version", value = "NovaCraft v0.1.0")
                                    PauseInfoRow(label = "Save", value = "Auto-saved on Exit")
                                }
                            }

                            Text(
                                text = "Tip: Open Settings to switch between First Person, Third Person Back, and Third Person Front camera styles.",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = McColors.TextMuted,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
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
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = McColors.TextMuted,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = McColors.SplashYellow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
