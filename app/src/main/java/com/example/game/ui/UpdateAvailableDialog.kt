package com.example.game.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.game.engine.GitHubReleaseInfo
import com.example.game.engine.GitHubUpdateChecker

/**
 * Minecraft Bedrock beveled modal notifying the player when a newer release drops
 * on GitHub Releases (`NovaCraftKotlin/NovaCraft`).
 */
@Composable
fun UpdateAvailableDialog(
    currentVersion: String,
    release: GitHubReleaseInfo,
    onOpenReleasePage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB806080C))
                .safeDrawingPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("update_available_dialog"),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 500.dp)
                    .padding(12.dp)
            ) {
                val isCompactHeight = maxHeight < 380.dp

                MinecraftBeveledPanel(
                    darkTheme = true,
                    borderWidth = 2.dp,
                    bevelWidth = 3.dp,
                    contentPadding = if (isCompactHeight) 10.dp else 14.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 12.dp)
                    ) {
                        // Header bar with update badge & close button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(McColors.GreenBase)
                                    .border(1.5.dp, McColors.GreenLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SystemUpdate,
                                    contentDescription = stringResource(R.string.update_prompt_title),
                                    tint = McColors.SplashYellow,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                MinecraftShadowText(
                                    text = stringResource(R.string.update_prompt_title),
                                    fontSize = if (isCompactHeight) 16.sp else 18.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.SplashYellow,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("update_dialog_title")
                                )
                                Text(
                                    text = "GitHub • ${GitHubUpdateChecker.REPO_SLUG}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            MinecraftCloseButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("update_close_button")
                            )
                        }

                        // Version comparison pill row
                        MinecraftInsetBox(
                            backgroundColor = McColors.DarkInsetBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Installed: v$currentVersion",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = McColors.TextMuted
                                    )
                                    Text(
                                        text = "New: v${release.displayVersion}",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF66E25A),
                                        modifier = Modifier.testTag("update_new_version_label")
                                    )
                                }
                                if (release.releaseTitle.isNotBlank()) {
                                    Text(
                                        text = release.releaseTitle,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = McColors.TextLight,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Optional summarized release notes
                        if (release.notesSummary.isNotBlank()) {
                            MinecraftInsetBox(
                                backgroundColor = Color(0xFF151619),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = if (isCompactHeight) 84.dp else 132.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = release.notesSummary,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp,
                                        color = Color(0xFFD5D8E0)
                                    )
                                }
                            }
                        }

                        // Action buttons (>= 48dp touch targets via MinecraftButton)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MinecraftButton(
                                text = stringResource(R.string.update_action_later),
                                style = McButtonStyle.STONE,
                                fontSize = 13.sp,
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .testTag("update_later_button")
                            )

                            MinecraftButton(
                                text = stringResource(R.string.update_action_open),
                                style = McButtonStyle.PRIMARY_GREEN,
                                leadingIcon = Icons.Default.SystemUpdate,
                                fontSize = 13.sp,
                                onClick = { onOpenReleasePage(release.htmlUrl) },
                                modifier = Modifier
                                    .weight(1.25f)
                                    .testTag("update_now_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }
            }
        }
    }
}
