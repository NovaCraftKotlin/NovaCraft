package com.example.game.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.PlayerProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modern Minecraft Bedrock "Ore UI" Dressing Room / Skin Studio:
 * - Dark beveled Ore UI panel with emerald top accent stripe
 * - Radial spotlight pedestal stage behind interactive 3D character model
 * - High-contrast light typography, recessed dark name box, triple-layer `.txt` backups
 */
@Composable
fun ChangeCharacterDialog(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    hasCustomSkin: Boolean,
    onNameSaved: (String) -> Unit,
    onSkinImported: (Bitmap) -> Unit,
    onSkinReset: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var editableName by remember(playerName) { mutableStateOf(playerName) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }

    val skinPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && !isImporting) {
            isImporting = true
            isErrorStatus = false
            statusMessage = "Saving skin backup..."
            coroutineScope.launch {
                val result = withContext(Dispatchers.IO) {
                    PlayerProfileManager.importSkinFromUri(context, uri)
                }
                isImporting = false
                result.onSuccess { newBmp ->
                    isErrorStatus = false
                    statusMessage = "Skin saved & backed up!"
                    onSkinImported(newBmp)
                }.onFailure { err ->
                    isErrorStatus = true
                    statusMessage = err.message ?: "Invalid skin image."
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB306080C))
                .safeDrawingPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.92f)
                    .widthIn(max = 700.dp)
            ) {
                val compactH = maxHeight < 340.dp
                val isWide = maxWidth >= 470.dp
                val previewHeight = (maxHeight * if (isWide) 0.56f else 0.34f).coerceIn(110.dp, 200.dp)
                val previewWidth = (previewHeight * 0.66f).coerceIn(76.dp, 140.dp)

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 12.dp,
                    accentTopBarColor = McColors.EmeraldGlow,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Ore UI Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 4.dp, height = 18.dp)
                                        .background(McColors.EmeraldGlow)
                                )
                                MinecraftShadowText(
                                    text = "Dressing Room",
                                    color = McColors.TextLight,
                                    fontSize = if (compactH) 15.sp else 18.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                            }

                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 34.dp,
                                modifier = Modifier.testTag("character_close_button")
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        if (isWide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OreCharacterViewport(
                                    playerName = editableName.trim().ifEmpty { PlayerProfileManager.DEFAULT_PLAYER_NAME },
                                    skinBitmap = skinBitmap,
                                    skinRevision = skinRevision,
                                    previewWidth = previewWidth,
                                    previewHeight = previewHeight,
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .fillMaxHeight()
                                )

                                OreCharacterControls(
                                    editableName = editableName,
                                    onNameChange = { editableName = it },
                                    hasCustomSkin = hasCustomSkin,
                                    isImporting = isImporting,
                                    statusMessage = statusMessage,
                                    isErrorStatus = isErrorStatus,
                                    onPickSkin = {
                                        skinPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onResetSkin = {
                                        coroutineScope.launch(Dispatchers.IO) {
                                            PlayerProfileManager.resetSkin(context)
                                        }
                                        isErrorStatus = false
                                        statusMessage = "Restored classic Steve skin."
                                        onSkinReset()
                                    },
                                    onCancel = onDismiss,
                                    onSave = {
                                        val saved = PlayerProfileManager.savePlayerName(context, editableName)
                                        onNameSaved(saved)
                                        onDismiss()
                                    },
                                    modifier = Modifier
                                        .weight(0.58f)
                                        .fillMaxHeight()
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                OreCharacterViewport(
                                    playerName = editableName.trim().ifEmpty { PlayerProfileManager.DEFAULT_PLAYER_NAME },
                                    skinBitmap = skinBitmap,
                                    skinRevision = skinRevision,
                                    previewWidth = previewWidth,
                                    previewHeight = previewHeight,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(previewHeight + 62.dp)
                                )

                                OreCharacterControls(
                                    editableName = editableName,
                                    onNameChange = { editableName = it },
                                    hasCustomSkin = hasCustomSkin,
                                    isImporting = isImporting,
                                    statusMessage = statusMessage,
                                    isErrorStatus = isErrorStatus,
                                    onPickSkin = {
                                        skinPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    onResetSkin = {
                                        coroutineScope.launch(Dispatchers.IO) {
                                            PlayerProfileManager.resetSkin(context)
                                        }
                                        isErrorStatus = false
                                        statusMessage = "Restored classic Steve skin."
                                        onSkinReset()
                                    },
                                    onCancel = onDismiss,
                                    onSave = {
                                        val saved = PlayerProfileManager.savePlayerName(context, editableName)
                                        onNameSaved(saved)
                                        onDismiss()
                                    },
                                    modifier = Modifier.fillMaxWidth()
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
private fun OreCharacterViewport(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    previewWidth: Dp,
    previewHeight: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF14161B),
                        Color(0xFF1E222B),
                        Color(0xFF101216)
                    )
                )
            )
            .border(1.5.dp, McColors.OreDivider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .background(Color(0xCC0D0E12))
                    .border(1.dp, McColors.OreHighlight)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                MinecraftShadowText(
                    text = playerName,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = McColors.TextLight,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .fillMaxWidth(0.58f)
                        .height(6.dp)
                        .background(Color(0x553C8527))
                )
                MinecraftCharacter3DView(
                    skinBitmap = skinBitmap,
                    skinRevision = skinRevision,
                    width = previewWidth,
                    height = previewHeight,
                    animateIdle = true
                )
            }

            Text(
                text = "Drag to rotate",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = McColors.TextSubtle,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OreCharacterControls(
    editableName: String,
    onNameChange: (String) -> Unit,
    hasCustomSkin: Boolean,
    isImporting: Boolean,
    statusMessage: String?,
    isErrorStatus: Boolean,
    onPickSkin: () -> Unit,
    onResetSkin: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(McColors.OreBgDeep)
                    .border(1.dp, McColors.OreDivider)
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MinecraftOreSectionTitle(text = "PLAYER NAME", accentColor = McColors.DiamondAccent)

                MinecraftInsetBox(
                    backgroundColor = McColors.DarkInsetBg,
                    bevelWidth = 1.5.dp,
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 11.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = editableName,
                            onValueChange = { incoming ->
                                onNameChange(
                                    incoming
                                        .replace("\n", "")
                                        .take(PlayerProfileManager.MAX_NAME_LENGTH)
                                )
                            },
                            singleLine = true,
                            cursorBrush = SolidColor(McColors.EmeraldGlow),
                            textStyle = TextStyle(
                                color = McColors.TextLight,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("character_name_input")
                        )
                        if (editableName.isEmpty()) {
                            Text(
                                text = "Player1",
                                color = McColors.TextSubtle,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(McColors.OreBgDeep)
                    .border(1.dp, McColors.OreDivider)
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MinecraftOreSectionTitle(text = "SKIN FILE", accentColor = McColors.EmeraldGlow)
                    Box(
                        modifier = Modifier
                            .background(Color(0xFF1B3A14))
                            .border(1.dp, McColors.EmeraldGlow.copy(alpha = 0.7f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "BACKUP ON",
                            color = Color(0xFF9DF284),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MinecraftButton(
                        text = if (isImporting) "Saving..." else "Choose Skin",
                        leadingIcon = Icons.Default.Image,
                        style = McButtonStyle.PRIMARY_GREEN,
                        fontSize = 13.sp,
                        enabled = !isImporting,
                        modifier = Modifier
                            .weight(1.25f)
                            .testTag("upload_skin_button"),
                        onClick = onPickSkin
                    )
                    MinecraftButton(
                        text = "Steve",
                        leadingIcon = Icons.Default.Refresh,
                        style = McButtonStyle.STONE,
                        fontSize = 13.sp,
                        enabled = !isImporting,
                        modifier = Modifier
                            .weight(0.85f)
                            .testTag("reset_skin_button"),
                        onClick = onResetSkin
                    )
                }

                MinecraftInsetBox(
                    backgroundColor = if (isErrorStatus) Color(0xFF471919) else McColors.DarkInsetBg,
                    bevelWidth = 1.5.dp,
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage
                            ?: if (hasCustomSkin) {
                                "Custom skin active & backed up locally + Auto Backup."
                            } else {
                                "Classic Steve active. Pick a 64x64, 64x32, or 128x128 PNG skin."
                            },
                        color = if (isErrorStatus) Color(0xFFFFB0B0) else McColors.TextMuted,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MinecraftButton(
                text = "Cancel",
                style = McButtonStyle.DARK_STONE,
                fontSize = 13.5.sp,
                modifier = Modifier
                    .weight(0.85f)
                    .testTag("character_cancel_button"),
                onClick = onCancel
            )
            MinecraftButton(
                text = "Save",
                leadingIcon = Icons.Default.Check,
                style = McButtonStyle.PRIMARY_GREEN,
                fontSize = 13.5.sp,
                modifier = Modifier
                    .weight(1.15f)
                    .testTag("character_save_button"),
                onClick = onSave
            )
        }
    }
}
