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
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.BlockType
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.WorldMetadata
import com.example.game.engine.WorldSaveManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class WorldsTab {
    WORLDS,
    SERVERS,
    MANAGE_SERVERS
}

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
    var selectedTab by remember { mutableStateOf(WorldsTab.WORLDS) }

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
            val isVeryNarrow = maxWidth < 390.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 820.dp)
            ) {
                // ---------------- 1. ORE UI HEADER BAR ----------------
                val headerAccent = when (selectedTab) {
                    WorldsTab.WORLDS -> McColors.EmeraldGlow
                    WorldsTab.SERVERS -> Color(0xFF56C2F5)
                    WorldsTab.MANAGE_SERVERS -> Color(0xFFE9B949)
                }
                val headerTitle = when (selectedTab) {
                    WorldsTab.WORLDS -> "Worlds"
                    WorldsTab.SERVERS -> "Servers"
                    WorldsTab.MANAGE_SERVERS -> if (isCompactWidth) "Manage" else "Manage Servers"
                }

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 8.dp,
                    accentTopBarColor = headerAccent,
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
                                text = headerTitle,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextLight,
                                maxLines = 1
                            )
                            if (selectedTab == WorldsTab.WORLDS) {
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
                        }

                        if (selectedTab == WorldsTab.WORLDS) {
                            MinecraftButton(
                                text = if (isCompactWidth) "New" else "Create New",
                                leadingIcon = Icons.Default.Add,
                                style = McButtonStyle.PRIMARY_GREEN,
                                fontSize = 13.sp,
                                onClick = onCreateNewWorld,
                                modifier = Modifier.testTag("create_new_world_button")
                            )
                        } else {
                            Spacer(modifier = Modifier.width(if (isCompactWidth) 48.dp else 96.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ---------------- 2. ORE UI 3-TAB BAR ----------------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(McColors.OuterBorder)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    OreTabButton(
                        label = "Worlds",
                        icon = Icons.Default.Public,
                        selected = selectedTab == WorldsTab.WORLDS,
                        accentColor = McColors.EmeraldGlow,
                        onClick = {
                            if (selectedTab != WorldsTab.WORLDS) {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                selectedTab = WorldsTab.WORLDS
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("worlds_tab_worlds")
                    )
                    OreTabButton(
                        label = "Servers",
                        icon = Icons.Default.Dns,
                        selected = selectedTab == WorldsTab.SERVERS,
                        accentColor = Color(0xFF56C2F5),
                        onClick = {
                            if (selectedTab != WorldsTab.SERVERS) {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                selectedTab = WorldsTab.SERVERS
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("worlds_tab_servers")
                    )
                    OreTabButton(
                        label = if (isVeryNarrow) "Manage" else "Manage Servers",
                        icon = Icons.Default.Settings,
                        selected = selectedTab == WorldsTab.MANAGE_SERVERS,
                        accentColor = Color(0xFFE9B949),
                        onClick = {
                            if (selectedTab != WorldsTab.MANAGE_SERVERS) {
                                GameSoundEngine.play(GameSound.UI_CLICK)
                                selectedTab = WorldsTab.MANAGE_SERVERS
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("worlds_tab_manage_servers")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ---------------- 3. ACTIVE TAB CONTENT PANEL ----------------
                MinecraftBeveledPanel(
                    darkTheme = true,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    when (selectedTab) {
                        WorldsTab.WORLDS -> {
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

                        WorldsTab.SERVERS -> {
                            ComingSoonTabPanel(
                                icon = Icons.Default.Dns,
                                blockIcon = BlockType.DIAMOND_BLOCK,
                                title = "Servers",
                                subtitle = "Multiplayer servers are coming soon. Join friends and shared realms in a future update.",
                                accentColor = Color(0xFF56C2F5),
                                badgeBg = Color(0xFF132A38),
                                modifier = Modifier.testTag("servers_coming_soon_panel")
                            )
                        }

                        WorldsTab.MANAGE_SERVERS -> {
                            ComingSoonTabPanel(
                                icon = Icons.Default.Settings,
                                blockIcon = BlockType.IRON_BLOCK,
                                title = "Manage Servers",
                                subtitle = "Server management tools are coming soon. Create, configure, and moderate your servers in a future update.",
                                accentColor = Color(0xFFE9B949),
                                badgeBg = Color(0xFF3A2D12),
                                modifier = Modifier.testTag("manage_servers_coming_soon_panel")
                            )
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
private fun OreTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (selected) McColors.OreSurfaceElevated else Color(0xFF1F2127)
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .background(bgColor)
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter)
                    .background(accentColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.BottomCenter)
                    .background(accentColor.copy(alpha = 0.7f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accentColor else McColors.TextMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (selected) McColors.TextLight else McColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ComingSoonTabPanel(
    icon: ImageVector,
    blockIcon: BlockType,
    title: String,
    subtitle: String,
    accentColor: Color,
    badgeBg: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            MinecraftInsetBox(
                backgroundColor = Color(0xFF191B20),
                bevelWidth = 2.dp,
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(72.dp)
            ) {
                IsometricBlockIcon(block = blockIcon, size = 48.dp)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .background(badgeBg)
                    .border(1.dp, accentColor.copy(alpha = 0.9f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "COMING SOON",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        color = accentColor,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            MinecraftShadowText(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = McColors.TextLight,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = McColors.TextMuted,
                textAlign = TextAlign.Center
            )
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
