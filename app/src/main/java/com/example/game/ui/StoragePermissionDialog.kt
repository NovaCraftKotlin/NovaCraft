package com.example.game.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.NovaCraftStorage

/**
 * Returns a lambda that launches Android's file permission flow:
 * - Android 11+ (API 30+): All Files Access settings screen so `games/novacraft` is readable/writable.
 * - Android 10 & below: Legacy external storage runtime permission prompt.
 */
@Composable
fun rememberStoragePermissionRequester(
    onResultEvaluated: (granted: Boolean) -> Unit
): () -> Unit {
    val context = LocalContext.current

    val legacyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        onResultEvaluated(NovaCraftStorage.hasStoragePermission(context))
    }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onResultEvaluated(NovaCraftStorage.hasStoragePermission(context))
    }

    return remember(context) {
        {
            if (NovaCraftStorage.hasStoragePermission(context)) {
                onResultEvaluated(true)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    allFilesLauncher.launch(NovaCraftStorage.createAllFilesAccessIntent(context))
                } catch (_: Throwable) {
                    try {
                        allFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    } catch (_: Throwable) {
                        onResultEvaluated(NovaCraftStorage.hasStoragePermission(context))
                    }
                }
            } else {
                legacyLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        }
    }
}

/**
 * Modern Minecraft Bedrock "Ore UI" file permission dialog explaining `games/novacraft`
 * world sync and `.txt`-encoded skin storage (keeping the phone gallery clean of textures).
 */
@Composable
fun StoragePermissionDialog(
    onRequestPermission: () -> Unit,
    onSkip: () -> Unit
) {
    BackHandler(onBack = onSkip)

    Dialog(
        onDismissRequest = onSkip,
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
                .testTag("storage_permission_dialog"),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp)
                    .padding(12.dp)
            ) {
                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 16.dp,
                    accentTopBarColor = McColors.EmeraldGlow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(Color(0xFF1B3A14))
                                    .border(1.5.dp, McColors.EmeraldGlow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = "File permission",
                                    tint = Color(0xFF9DF284),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                MinecraftShadowText(
                                    text = "File Access for NovaCraft",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextLight,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Save Worlds & Skins in games/novacraft",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = McColors.DiamondAccent
                                )
                            }
                        }

                        MinecraftInsetBox(
                            backgroundColor = McColors.DarkInsetBg,
                            bevelWidth = 1.5.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StorageBulletRow("Looks for your phone's games folder and creates novacraft/ inside it.")
                                StorageBulletRow("Stores worlds by world name in games/novacraft/worlds/ so saves survive updates.")
                                StorageBulletRow("Encodes skins as .txt data inside games/novacraft/skins/ so your gallery stays clean.")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MinecraftButton(
                                text = "Not Now",
                                style = McButtonStyle.DARK_STONE,
                                fontSize = 13.sp,
                                onClick = onSkip,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .testTag("skip_storage_permission_button")
                            )

                            MinecraftButton(
                                text = "Allow File Access",
                                leadingIcon = Icons.Default.LockOpen,
                                style = McButtonStyle.PRIMARY_GREEN,
                                fontSize = 13.sp,
                                onClick = onRequestPermission,
                                modifier = Modifier
                                    .weight(1.25f)
                                    .testTag("grant_storage_permission_button")
                            )
                        }

                        Text(
                            text = "Path: games/novacraft/ (.nomedia + .txt skins)",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = McColors.TextSubtle
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageBulletRow(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .background(McColors.EmeraldGlow)
        )
        Text(
            text = text,
            fontSize = 12.sp,
            color = McColors.TextMuted,
            lineHeight = 16.5.sp
        )
    }
}
