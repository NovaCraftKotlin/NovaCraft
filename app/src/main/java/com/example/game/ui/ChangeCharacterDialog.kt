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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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

/**
 * Modern 3D Character & Skin Studio dialog:
 * - Interactive rotatable 3D Minecraft character preview (drag to rotate 360°)
 * - Player name customization ("Player1" default)
 * - PNG skin upload via Android Photo Picker, automatically encoded as `.txt`
 *   so textures do not fill up the phone photo gallery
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
                statusMessage = "Skin encoded to .txt & applied!"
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
                .background(Color(0xB805080F))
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
                    .widthIn(max = 720.dp)
            ) {
                val compactH = maxHeight < 350.dp
                val isWide = maxWidth >= 480.dp
                val previewHeight = (maxHeight * if (isWide) 0.56f else 0.34f).coerceIn(112.dp, 204.dp)
                val previewWidth = (previewHeight * 0.66f).coerceIn(78.dp, 146.dp)
                val shellShape = RoundedCornerShape(16.dp)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shellShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF141B29), Color(0xFF0E131E))
                            )
                        )
                        .border(1.5.dp, Color(0xFF2B364B), shellShape)
                        .drawBehind {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0x0034D399),
                                        Color(0xFF34D399),
                                        Color(0xFF38BDF8),
                                        Color(0x0038BDF8)
                                    )
                                ),
                                topLeft = Offset.Zero,
                                size = Size(size.width, 2.5.dp.toPx())
                            )
                        }
                        .padding(14.dp)
                ) {
                    // Header Bar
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
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF34D399))
                            )
                            Text(
                                text = "Skin & Character Studio",
                                color = Color(0xFFF8FAFC),
                                fontSize = if (compactH) 15.sp else 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1F2A3C))
                                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "3D .TXT",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                    color = Color(0xFF38BDF8),
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("character_close_button")
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E293B))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close character customization",
                                tint = Color(0xFFE2E8F0),
                                modifier = Modifier.size(20.dp)
                            )
                        }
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
                            // Left: Interactive 3D Character Spotlight Stage
                            Character3DStageCard(
                                playerName = editableName.trim().ifEmpty { PlayerProfileManager.DEFAULT_PLAYER_NAME },
                                skinBitmap = skinBitmap,
                                skinRevision = skinRevision,
                                previewWidth = previewWidth,
                                previewHeight = previewHeight,
                                modifier = Modifier
                                    .weight(0.43f)
                                    .fillMaxHeight()
                            )

                            // Right: Controls & Skin Upload Card
                            CharacterEditorControlsPanel(
                                editableName = editableName,
                                onNameChange = { editableName = it },
                                hasCustomSkin = hasCustomSkin,
                                statusMessage = statusMessage,
                                isErrorStatus = isErrorStatus,
                                onPickSkin = {
                                    skinPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onResetSkin = {
                                    PlayerProfileManager.resetSkin(context)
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
                                    .weight(0.57f)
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
                            Character3DStageCard(
                                playerName = editableName.trim().ifEmpty { PlayerProfileManager.DEFAULT_PLAYER_NAME },
                                skinBitmap = skinBitmap,
                                skinRevision = skinRevision,
                                previewWidth = previewWidth,
                                previewHeight = previewHeight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(previewHeight + 68.dp)
                            )

                            CharacterEditorControlsPanel(
                                editableName = editableName,
                                onNameChange = { editableName = it },
                                hasCustomSkin = hasCustomSkin,
                                statusMessage = statusMessage,
                                isErrorStatus = isErrorStatus,
                                onPickSkin = {
                                    skinPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onResetSkin = {
                                    PlayerProfileManager.resetSkin(context)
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

@Composable
private fun Character3DStageCard(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    previewWidth: Dp,
    previewHeight: Dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1B2436), Color(0xFF101622))
                )
            )
            .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(14.dp))
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x4238BDF8), Color(0x1834D399), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.52f),
                        radius = size.minDimension * 0.68f
                    ),
                    center = Offset(size.width / 2f, size.height * 0.52f),
                    radius = size.minDimension * 0.68f
                )
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC0D121B))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF34D399))
            )
            Text(
                text = playerName,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF1F5F9),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            MinecraftCharacter3DView(
                skinBitmap = skinBitmap,
                skinRevision = skinRevision,
                width = previewWidth,
                height = previewHeight,
                animateIdle = true
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x990D121B))
                .border(1.dp, Color(0xFF283548), RoundedCornerShape(999.dp))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Drag to rotate 3D",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF7DD3FC),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CharacterEditorControlsPanel(
    editableName: String,
    onNameChange: (String) -> Unit,
    hasCustomSkin: Boolean,
    statusMessage: String?,
    isErrorStatus: Boolean,
    onPickSkin: () -> Unit,
    onResetSkin: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF1A2232))
            .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "PLAYER NAME",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp,
                    fontWeight = FontWeight.Bold
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0F141E))
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp),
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
                        cursorBrush = SolidColor(Color(0xFF34D399)),
                        textStyle = TextStyle(
                            color = Color(0xFFF8FAFC),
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
                            color = Color(0xFF64748B),
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SKIN TEXTURE (.PNG -> .TXT)",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.5.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Gallery-safe",
                        color = Color(0xFF34D399),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModernStudioButton(
                        label = "Upload Skin",
                        icon = Icons.Default.Image,
                        gradientColors = listOf(Color(0xFF059669), Color(0xFF10B981)),
                        borderColor = Color(0xFF34D399),
                        modifier = Modifier
                            .weight(1.25f)
                            .testTag("upload_skin_button"),
                        onClick = onPickSkin
                    )
                    ModernStudioButton(
                        label = "Steve",
                        icon = Icons.Default.Refresh,
                        gradientColors = if (hasCustomSkin) {
                            listOf(Color(0xFF334155), Color(0xFF475569))
                        } else {
                            listOf(Color(0xFF1E293B), Color(0xFF283548))
                        },
                        borderColor = Color(0xFF475569),
                        modifier = Modifier
                            .weight(0.85f)
                            .testTag("reset_skin_button"),
                        onClick = onResetSkin
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isErrorStatus) Color(0xFF451A1E) else Color(0xFF0F1926))
                        .border(
                            1.dp,
                            if (isErrorStatus) Color(0xFFEF4444) else Color(0xFF26354B),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = statusMessage
                            ?: if (hasCustomSkin) {
                                "Custom skin active (stored encoded as .txt)"
                            } else {
                                "Classic Steve skin active (64x64 / 128x128 PNG supported)"
                            },
                        color = if (isErrorStatus) Color(0xFFFCA5A5) else Color(0xFF7DD3FC),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModernStudioButton(
                label = "Cancel",
                icon = null,
                gradientColors = listOf(Color(0xFF1E293B), Color(0xFF283548)),
                borderColor = Color(0xFF3B4A62),
                modifier = Modifier
                    .weight(0.85f)
                    .testTag("character_cancel_button"),
                onClick = onCancel
            )
            ModernStudioButton(
                label = "Save",
                icon = Icons.Default.Check,
                gradientColors = listOf(Color(0xFF059669), Color(0xFF10B981)),
                borderColor = Color(0xFF34D399),
                modifier = Modifier
                    .weight(1.15f)
                    .testTag("character_save_button"),
                onClick = onSave
            )
        }
    }
}

@Composable
private fun ModernStudioButton(
    label: String,
    icon: ImageVector?,
    gradientColors: List<Color>,
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(gradientColors))
            .border(1.dp, borderColor, shape)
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
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
