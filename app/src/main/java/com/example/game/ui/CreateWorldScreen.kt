package com.example.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.engine.BlockType
import com.example.game.engine.WorldSaveData
import com.example.game.engine.WorldSaveManager

/**
 * Modern Minecraft Bedrock "Ore UI" Create New World Screen:
 * - Dark beveled Ore UI header & pinned bottom footer
 * - Sectioned form cards with crisp emerald accents and high-contrast light labels
 * - Recessed dark text fields & Infinite/Flat selector cards
 */
@Composable
fun CreateWorldScreen(
    onWorldCreated: (WorldSaveData) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var worldName by remember { mutableStateOf("New World") }
    var worldType by remember { mutableStateOf("infinite") }
    var seedText by remember { mutableStateOf("${(100000..999999).random()}") }

    BackHandler {
        onCancel()
    }

    MinecraftTiledBackdrop(
        modifier = Modifier
            .safeDrawingPadding()
            .imePadding()
            .testTag("create_world_screen")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val isNarrow = maxWidth < 430.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                // ---------------- 1. PINNED ORE UI HEADER ----------------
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
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MinecraftButton(
                            text = if (isNarrow) "" else "Back",
                            leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
                            style = McButtonStyle.DARK_STONE,
                            fontSize = 13.sp,
                            onClick = onCancel
                        )

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            MinecraftShadowText(
                                text = "Create New World",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextLight,
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = Modifier.width(if (isNarrow) 48.dp else 86.dp))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // ---------------- 2. SCROLLABLE ORE UI FORM PANEL ----------------
                MinecraftBeveledPanel(
                    darkTheme = true,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // WORLD NAME
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(McColors.OreSurface)
                                .border(1.dp, McColors.OreDivider)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MinecraftOreSectionTitle(text = "WORLD NAME", accentColor = McColors.EmeraldGlow)
                            MinecraftTextField(
                                value = worldName,
                                onValueChange = { worldName = it },
                                placeholder = "Enter world name...",
                                testTag = "world_name_input",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // WORLD TYPE SELECTOR
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(McColors.OreSurface)
                                .border(1.dp, McColors.OreDivider)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MinecraftOreSectionTitle(text = "WORLD TYPE", accentColor = McColors.DiamondAccent)
                            if (isNarrow) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WorldTypeOptionCard(
                                        title = "Infinite",
                                        description = "Multi-biome hills, forests, beaches & caves",
                                        iconBlock = BlockType.GRASS,
                                        isSelected = worldType == "infinite",
                                        onSelect = { worldType = "infinite" },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    WorldTypeOptionCard(
                                        title = "Flat",
                                        description = "Classic flat terrain: bedrock, dirt & grass",
                                        iconBlock = BlockType.BEDROCK,
                                        isSelected = worldType == "flat",
                                        onSelect = { worldType = "flat" },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WorldTypeOptionCard(
                                        title = "Infinite",
                                        description = "Multi-biome hills, forests, beaches & caves",
                                        iconBlock = BlockType.GRASS,
                                        isSelected = worldType == "infinite",
                                        onSelect = { worldType = "infinite" },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                    WorldTypeOptionCard(
                                        title = "Flat",
                                        description = "Classic flat terrain: bedrock, dirt & grass",
                                        iconBlock = BlockType.BEDROCK,
                                        isSelected = worldType == "flat",
                                        onSelect = { worldType = "flat" },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }

                        // WORLD SEED
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(McColors.OreSurface)
                                .border(1.dp, McColors.OreDivider)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MinecraftOreSectionTitle(text = "WORLD SEED", accentColor = McColors.GoldAccent)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MinecraftTextField(
                                    value = seedText,
                                    onValueChange = { seedText = it },
                                    placeholder = "Numeric or text seed...",
                                    testTag = "world_seed_input",
                                    modifier = Modifier.weight(1f)
                                )

                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .background(McColors.OuterBorder)
                                        .padding(1.5.dp)
                                        .background(McColors.DarkBtnBase)
                                        .border(1.dp, McColors.OreHighlight)
                                        .clickable { seedText = "${(100000..999999).random()}" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Randomize Seed",
                                        tint = McColors.TextLight,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // ---------------- 3. PINNED ACTION FOOTER ----------------
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MinecraftButton(
                        text = "Cancel",
                        style = McButtonStyle.DARK_STONE,
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cancel_create_world_button")
                    )

                    MinecraftButton(
                        text = "Create World",
                        style = McButtonStyle.PRIMARY_GREEN,
                        onClick = {
                            val parsedSeed = seedText.trim().toLongOrNull()
                                ?: seedText.hashCode().toLong()
                            val newWorldData = WorldSaveManager.createNewWorld(
                                context = context,
                                name = worldName,
                                type = worldType,
                                seed = parsedSeed
                            )
                            onWorldCreated(newWorldData)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("confirm_create_world_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun MinecraftTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String,
    modifier: Modifier = Modifier
) {
    MinecraftInsetBox(
        backgroundColor = McColors.DarkInsetBg,
        bevelWidth = 1.5.dp,
        contentAlignment = Alignment.CenterStart,
        modifier = modifier.height(48.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = McColors.TextSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = McColors.TextLight,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.SansSerif
                ),
                cursorBrush = SolidColor(McColors.EmeraldGlow),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
    }
}

@Composable
private fun WorldTypeOptionCard(
    title: String,
    description: String,
    iconBlock: BlockType,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val frameColor = if (isSelected) McColors.EmeraldGlow else McColors.OuterBorder
    val innerBg = if (isSelected) Color(0xFF1F381A) else McColors.OreBgDeep

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 72.dp)
            .background(frameColor)
            .padding(if (isSelected) 2.dp else 1.5.dp)
            .background(innerBg)
            .clickable(onClick = onSelect),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MinecraftInsetBox(
                backgroundColor = Color(0xFF14161A),
                bevelWidth = 1.5.dp,
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp)
            ) {
                IsometricBlockIcon(block = iconBlock, size = 32.dp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isSelected) Color(0xFF9DF284) else McColors.TextLight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 11.5.sp,
                    color = McColors.TextMuted,
                    lineHeight = 14.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(McColors.GreenBase)
                    .padding(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
