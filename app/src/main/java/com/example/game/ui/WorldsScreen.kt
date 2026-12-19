package com.example.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.BlockType
import com.example.game.engine.WorldMetadata
import com.example.game.engine.WorldSaveManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modern Minecraft Bedrock "Ore UI" Worlds Screen:
 * - Deepslate mosaic backdrop
 * - Crisp dark header bar with world count badge, Back & Create New CTAs
 * - High-contrast dark beveled world cards with emerald Play and red-accent Delete actions
 */
@Composable
fun WorldsScreen(
    onPlayWorld: (WorldMetadata) -> Unit,
    onCreateNewWorld: () -> Unit,
    onBackToMainMenu: () -> Unit,
    onWorldDeleted: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var worlds by remember { mutableStateOf(WorldSaveManager.listWorlds(context)) }
    var worldToDelete by remember { mutableStateOf<WorldMetadata?>(null) }

    BackHandler {
        onBackToMainMenu()
    }

    MinecraftTiledBackdrop(
        modifier = Modifier
            .safeDrawingPadding()
            .testTag("worlds_screen")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val isCompactWidth = maxWidth < 460.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
            ) {
                // ---------------- 1. ORE UI HEADER BAR ----------------
                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 8.dp,
                    accentTopBarColor = McColors.EmeraldGlow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MinecraftButton(
                            text = if (isCompactWidth) "" else "Back",
                            leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
                            style = McButtonStyle.DARK_STONE,
                            fontSize = 13.sp,
                            onClick = onBackToMainMenu,
                            modifier = Modifier.testTag("worlds_back_button")
                        )

                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            MinecraftShadowText(
                                text = "Worlds",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextLight,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .background(Color(0xFF1A2B16))
                                    .border(1.dp, McColors.EmeraldGlow.copy(alpha = 0.8f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${worlds.size}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF9DF284),
                                    maxLines = 1
                                )
                            }
                        }

                        MinecraftButton(
                            text = if (isCompactWidth) "New" else "Create New",
                            leadingIcon = Icons.Default.Add,
                            style = McButtonStyle.PRIMARY_GREEN,
                            fontSize = 13.sp,
                            onClick = onCreateNewWorld,
                            modifier = Modifier.testTag("create_new_world_button")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // ---------------- 2. RECESSED WORLDS LIST PANEL ----------------
                MinecraftBeveledPanel(
                    darkTheme = true,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (worlds.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                IsometricBlockIcon(block = BlockType.GRASS, size = 54.dp)
                                Spacer(modifier = Modifier.height(12.dp))
                                MinecraftShadowText(
                                    text = "No Saved Worlds",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextLight,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = "Tap Create New to generate your first world.",
                                    fontSize = 12.5.sp,
                                    color = McColors.TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(worlds, key = { it.id }) { meta ->
                                MinecraftWorldCard(
                                    metadata = meta,
                                    isCompact = isCompactWidth,
                                    onPlay = { onPlayWorld(meta) },
                                    onDelete = { worldToDelete = meta }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------------- 3. ORE UI DELETE CONFIRMATION MODAL ----------------
        worldToDelete?.let { target ->
            Dialog(
                onDismissRequest = { worldToDelete = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 16.dp,
                    accentTopBarColor = McColors.DangerLight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 430.dp)
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        MinecraftShadowText(
                            text = "Delete World?",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = McColors.TextLight
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        MinecraftInsetBox(
                            backgroundColor = McColors.DarkInsetBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Permanently delete '${target.name}'? This action cannot be undone.",
                                fontSize = 13.sp,
                                color = McColors.TextMuted,
                                lineHeight = 18.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MinecraftButton(
                                text = "Cancel",
                                style = McButtonStyle.DARK_STONE,
                                onClick = { worldToDelete = null },
                                modifier = Modifier.weight(1f)
                            )
                            MinecraftButton(
                                text = "Delete",
                                style = McButtonStyle.DANGER,
                                onClick = {
                                    WorldSaveManager.deleteWorld(context, target.id)
                                    onWorldDeleted(target.id)
                                    worlds = WorldSaveManager.listWorlds(context)
                                    worldToDelete = null
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinecraftWorldCard(
    metadata: WorldMetadata,
    isCompact: Boolean,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val isFlat = metadata.type.equals("flat", ignoreCase = true)
    val displayDate = remember(metadata.lastPlayed) {
        val sdf = SimpleDateFormat("MMM d • HH:mm", Locale.getDefault())
        sdf.format(Date(metadata.lastPlayed))
    }
    val accent = if (isFlat) Color(0xFFD68C45) else McColors.EmeraldGlow

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(McColors.OuterBorder)
            .padding(1.5.dp)
            .background(McColors.OreSurfaceElevated)
            .clickable(onClick = onPlay)
            .testTag("world_item_${metadata.id}")
    ) {
        // Left vertical mode indicator stripe
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(74.dp)
                    .background(accent)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Recessed World Thumbnail Well
                MinecraftInsetBox(
                    backgroundColor = Color(0xFF191B20),
                    bevelWidth = 1.5.dp,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(52.dp)
                ) {
                    IsometricBlockIcon(
                        block = if (isFlat) BlockType.BEDROCK else BlockType.GRASS,
                        size = 38.dp
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // World Details
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MinecraftShadowText(
                            text = metadata.name,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = McColors.TextLight,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Box(
                            modifier = Modifier
                                .background(if (isFlat) Color(0xFF472B12) else Color(0xFF1B3A14))
                                .border(1.dp, accent.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isFlat) "FLAT" else "INFINITE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = if (isFlat) Color(0xFFFFD0A1) else Color(0xFFA8F591),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "$displayDate  •  Seed ${metadata.seed}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = McColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Play Button (>=48dp height)
                MinecraftButton(
                    text = if (isCompact) "" else "Play",
                    leadingIcon = Icons.Default.PlayArrow,
                    style = McButtonStyle.PRIMARY_GREEN,
                    fontSize = 13.sp,
                    onClick = onPlay
                )

                Spacer(modifier = Modifier.width(6.dp))

                // Delete Button (48dp touch target)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .background(McColors.OuterBorder)
                        .padding(1.5.dp)
                        .background(Color(0xFF2B1C1C))
                        .border(1.dp, Color(0xFF6B2D2B))
                        .clickable(onClick = onDelete)
                        .testTag("delete_world_${metadata.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete World",
                        tint = Color(0xFFFF7A76),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
