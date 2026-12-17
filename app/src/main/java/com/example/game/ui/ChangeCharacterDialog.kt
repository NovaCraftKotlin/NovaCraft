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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.PlayerProfileManager

/**
 * Character customization modal allowing players to rename their character
 * (default "Player1") and upload a custom Minecraft skin PNG texture via Android Photo Picker.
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
    var editableName by remember(playerName) { mutableStateOf(playerName) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }

    val skinPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val result = PlayerProfileManager.importSkinFromUri(context, uri)
            result.onSuccess { newBmp ->
                isErrorStatus = false
                statusMessage = "Custom skin applied!"
                onSkinImported(newBmp)
            }.onFailure { err ->
                isErrorStatus = true
                statusMessage = err.message ?: "Invalid skin image."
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
                .background(Color(0xB8000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.90f)
                    .widthIn(max = 660.dp)
            ) {
                val compactH = maxHeight < 340.dp
                val previewHeight = (maxHeight * 0.50f).coerceIn(112.dp, 180.dp)
                val previewWidth = previewHeight * 0.56f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFC6C6C6))
                        .drawBehind {
                            val b = 3.dp.toPx()
                            drawRect(Color(0xFF222222))
                            drawRect(Color(0xFFC6C6C6), Offset(b, b), Size(size.width - b * 2, size.height - b * 2))
                            drawRect(Color(0xFFFFFFFF), Offset(b, b), Size(size.width - b * 2, b))
                            drawRect(Color(0xFFFFFFFF), Offset(b, b), Size(b, size.height - b * 2))
                            drawRect(Color(0xFF555555), Offset(b, size.height - b * 2), Size(size.width - b * 2, b))
                            drawRect(Color(0xFF555555), Offset(size.width - b * 2, b), Size(b, size.height - b * 2))
                        }
                        .padding(14.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Title header + close button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Change Character",
                                color = Color(0xFF333333),
                                fontSize = if (compactH) 15.sp else 18.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("character_close_button")
                                    .background(Color(0xFFA0A0A0))
                                    .border(2.dp, Color(0xFF454545))
                                    .clickable { onDismiss() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close character customization",
                                    tint = Color(0xFF1F1F1F),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Left: Live Character Stage
                            Box(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight()
                                    .background(Color(0xFF141821))
                                    .border(2.dp, Color(0xFF3D434F))
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                MinecraftCharacterPaperDoll(
                                    skinBitmap = skinBitmap,
                                    skinRevision = skinRevision,
                                    width = previewWidth,
                                    height = previewHeight,
                                    playerName = editableName.trim().ifEmpty { PlayerProfileManager.DEFAULT_PLAYER_NAME },
                                    animateIdle = true
                                )
                            }

                            // Right: Name editor + Skin Upload + Actions
                            Column(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Player Name",
                                        color = Color(0xFF2B2B2B),
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .background(Color(0xFF1D1F25))
                                            .border(2.dp, Color(0xFF4F5562))
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        BasicTextField(
                                            value = editableName,
                                            onValueChange = { incoming ->
                                                editableName = incoming
                                                    .replace("\n", "")
                                                    .take(PlayerProfileManager.MAX_NAME_LENGTH)
                                            },
                                            singleLine = true,
                                            cursorBrush = SolidColor(Color(0xFF6CD94E)),
                                            textStyle = TextStyle(
                                                color = Color(0xFFF3F6F9),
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
                                                color = Color(0xFF7B8291),
                                                fontSize = 14.sp,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                    }

                                    Text(
                                        text = "Minecraft Skin Texture (.PNG)",
                                        color = Color(0xFF2B2B2B),
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        MinecraftDialogButton(
                                            label = "Upload Skin",
                                            accent = Color(0xFF3E8C2E),
                                            icon = Icons.Default.Image,
                                            modifier = Modifier
                                                .weight(1.25f)
                                                .testTag("upload_skin_button"),
                                            onClick = {
                                                skinPickerLauncher.launch(
                                                    PickVisualMediaRequest(
                                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                                    )
                                                )
                                            }
                                        )
                                        MinecraftDialogButton(
                                            label = "Steve",
                                            accent = if (hasCustomSkin) Color(0xFF6B717C) else Color(0xFF4B4F57),
                                            icon = Icons.Default.Refresh,
                                            modifier = Modifier
                                                .weight(0.85f)
                                                .testTag("reset_skin_button"),
                                            onClick = {
                                                PlayerProfileManager.resetSkin(context)
                                                isErrorStatus = false
                                                statusMessage = "Restored classic Steve skin."
                                                onSkinReset()
                                            }
                                        )
                                    }

                                    Text(
                                        text = statusMessage
                                            ?: if (hasCustomSkin) "Custom skin active (64x64)" else "Classic Steve skin active",
                                        color = if (isErrorStatus) Color(0xFFAA1E1E) else Color(0xFF2F5E24),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MinecraftDialogButton(
                                        label = "Cancel",
                                        accent = Color(0xFF6E7177),
                                        icon = null,
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .testTag("character_cancel_button"),
                                        onClick = onDismiss
                                    )
                                    MinecraftDialogButton(
                                        label = "Save",
                                        accent = Color(0xFF3C8527),
                                        icon = null,
                                        modifier = Modifier
                                            .weight(1.15f)
                                            .testTag("character_save_button"),
                                        onClick = {
                                            val saved = PlayerProfileManager.savePlayerName(context, editableName)
                                            onNameSaved(saved)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinecraftDialogButton(
    label: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val lighter = Color(
        red = (accent.red + 0.14f).coerceAtMost(1f),
        green = (accent.green + 0.14f).coerceAtMost(1f),
        blue = (accent.blue + 0.14f).coerceAtMost(1f),
        alpha = 1f
    )
    val darker = Color(
        red = (accent.red * 0.65f).coerceAtLeast(0f),
        green = (accent.green * 0.65f).coerceAtLeast(0f),
        blue = (accent.blue * 0.65f).coerceAtLeast(0f),
        alpha = 1f
    )
    Box(
        modifier = modifier
            .height(48.dp)
            .background(accent)
            .drawBehind {
                val b = 2.dp.toPx()
                drawRect(Color(0xFF1A1A1A))
                drawRect(accent, Offset(b, b), Size(size.width - b * 2, size.height - b * 2))
                drawRect(lighter, Offset(b, b), Size(size.width - b * 2, b))
                drawRect(lighter, Offset(b, b), Size(b, size.height - b * 2))
                drawRect(darker, Offset(b, size.height - b * 2), Size(size.width - b * 2, b))
                drawRect(darker, Offset(size.width - b * 2, b), Size(b, size.height - b * 2))
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
