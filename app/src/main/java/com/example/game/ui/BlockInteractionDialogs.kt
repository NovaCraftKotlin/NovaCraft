package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.BlockContainerManager
import com.example.game.engine.BlockType
import com.example.game.engine.CraftingRecipe
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.FurnaceState
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import kotlinx.coroutines.delay

/**
 * Shared dark obsidian 1.15 studio container shell with top gradient accent stripe.
 */
@Composable
private fun ModernStationShell(
    accentStart: Color,
    accentEnd: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF141B29), Color(0xFF0E131E))
                )
            )
            .border(1.5.dp, Color(0xFF2B364B), shape)
            .drawBehind {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentStart,
                            accentEnd,
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, 3.dp.toPx())
                )
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        content = content
    )
}

@Composable
private fun ModernSectionCard(
    modifier: Modifier = Modifier,
    paddingHorizontal: Dp = 8.dp,
    paddingVertical: Dp = 7.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1A2232))
            .border(1.dp, Color(0xFF2E3B52), shape)
            .padding(horizontal = paddingHorizontal, vertical = paddingVertical),
        content = content
    )
}

@Composable
private fun ModernStationCloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(shape)
                .background(Color(0xFF1E293B))
                .border(1.dp, Color(0xFF3B4A62), shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close",
                tint = Color(0xFFE2E8F0),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Redesigned modern dark-obsidian rounded inventory slot showing an IsometricBlockIcon,
 * crisp stack counter badge, and durability bar.
 */
@Composable
fun ItemSlotCell(
    stack: ItemStack,
    slotSize: Dp,
    isSelected: Boolean = false,
    highlightColor: Color = Color(0xFF38BDF8),
    backgroundTint: Color = Color(0xFF131823),
    slotNumberText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconSize = (slotSize * 0.74f).coerceIn(16.dp, 46.dp)
    val shape = RoundedCornerShape(8.dp)
    val effectiveFill = if (backgroundTint == McColors.SlotBg) {
        Color(0xFF131823)
    } else {
        backgroundTint
    }
    val strokeColor = if (isSelected) highlightColor else Color(0xFF2E3A50)
    val strokeWidth = if (isSelected) 1.6.dp else 1.dp

    Box(
        modifier = modifier
            .size(slotSize)
            .clip(shape)
            .background(if (isSelected && effectiveFill == Color(0xFF131823)) Color(0xFF1B2B40) else effectiveFill)
            .border(strokeWidth, strokeColor, shape)
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            }
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (!stack.isEmpty) {
            IsometricBlockIcon(block = stack.type, size = iconSize)
            if (stack.count > 1) {
                Text(
                    text = "${stack.count}",
                    fontSize = if (slotSize < 34.dp) 9.sp else 10.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC090D14))
                        .padding(horizontal = 3.dp)
                )
            }
            if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                val frac = stack.durabilityFraction
                val barColor = when {
                    frac > 0.55f -> Color(0xFF34D399)
                    frac > 0.25f -> Color(0xFFFBBF24)
                    else -> Color(0xFFEF4444)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xCC0A0E16))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .background(barColor)
                    )
                }
            }
        } else if (slotNumberText != null) {
            Text(
                text = slotNumberText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFF64748B),
                maxLines = 1
            )
        }
    }
}

/**
 * Modern glowing progress arrow used in Crafting Table (match state) and Furnace (smelt ratio).
 */
@Composable
private fun MinecraftBlockyArrow(
    progress: Float = 0f,
    fillColor: Color = Color(0xFF34D399),
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val shaftH = size.height * 0.40f
        val shaftY = (size.height - shaftH) / 2f
        val headStartX = size.width * 0.56f

        fun drawArrowShape(color: Color, maxWidthPx: Float) {
            val w = maxWidthPx.coerceAtLeast(0f)
            if (w <= 0f) return
            val shaftEnd = minOf(w, headStartX)
            drawRect(
                color = color,
                topLeft = Offset(0f, shaftY),
                size = Size(shaftEnd, shaftH)
            )
            if (w > headStartX) {
                val tipProgress = ((w - headStartX) / (size.width - headStartX)).coerceIn(0f, 1f)
                val curX = headStartX + (size.width - headStartX) * tipProgress
                val halfSpan = (size.height / 2f) * (1f - tipProgress)
                val head = Path().apply {
                    moveTo(headStartX, 0f)
                    lineTo(curX, size.height / 2f - halfSpan)
                    lineTo(curX, size.height / 2f + halfSpan)
                    lineTo(headStartX, size.height)
                    close()
                }
                drawPath(head, color = color)
            }
        }

        drawArrowShape(Color(0xFF2E3A50), size.width)
        if (clamped > 0f) {
            drawArrowShape(fillColor, size.width * clamped)
        }
    }
}

/**
 * Modern glowing furnace ember flame gauge.
 */
@Composable
private fun MinecraftFlameIndicator(
    burnRatio: Float,
    size: Dp = 22.dp
) {
    val litFrac = burnRatio.coerceIn(0f, 1f)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val flamePath = Path().apply {
            moveTo(w * 0.50f, h * 0.04f)
            lineTo(w * 0.80f, h * 0.42f)
            lineTo(w * 0.88f, h * 0.78f)
            lineTo(w * 0.68f, h * 0.96f)
            lineTo(w * 0.32f, h * 0.96f)
            lineTo(w * 0.12f, h * 0.78f)
            lineTo(w * 0.22f, h * 0.44f)
            close()
        }
        drawPath(flamePath, color = Color(0xFF2A3447))
        if (litFrac > 0f) {
            val fillH = h * litFrac
            val topY = h - fillH
            drawRect(
                color = Color(0xFFFF6D1A),
                topLeft = Offset(w * 0.20f, topY.coerceAtLeast(h * 0.18f)),
                size = Size(w * 0.60f, (h - topY.coerceAtLeast(h * 0.18f)).coerceAtLeast(0f))
            )
            drawRect(
                color = Color(0xFFFFDC5A),
                topLeft = Offset(w * 0.35f, (topY + h * 0.18f).coerceAtMost(h * 0.90f)),
                size = Size(w * 0.30f, (h - (topY + h * 0.18f).coerceAtMost(h * 0.90f)).coerceAtLeast(0f))
            )
        }
    }
}

private enum class ChestTargetType { CHEST, MAIN, HOTBAR }

private data class ChestSelection(
    val type: ChestTargetType,
    val index: Int
)

/**
 * Redesigned Modern Dark-Studio Chest GUI (27-slot Chest + 27-slot Player Backpack + 9-slot Hotbar).
 * Snug container sizing with guaranteed zero horizontal or vertical overflow.
 */
@Composable
fun ChestDialog(
    chestX: Int,
    chestY: Int,
    chestZ: Int,
    containers: BlockContainerManager,
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    onUpdateInventory: (List<ItemStack>, List<ItemStack>) -> Unit,
    onDismiss: () -> Unit
) {
    var chestSlots by remember(chestX, chestY, chestZ) {
        mutableStateOf(containers.getChestSlots(chestX, chestY, chestZ))
    }
    var selected by remember { mutableStateOf<ChestSelection?>(null) }

    fun getStack(sel: ChestSelection): ItemStack = when (sel.type) {
        ChestTargetType.CHEST -> chestSlots.getOrElse(sel.index) { ItemStack.EMPTY }
        ChestTargetType.MAIN -> mainInventorySlots.getOrElse(sel.index) { ItemStack.EMPTY }
        ChestTargetType.HOTBAR -> hotbarSlots.getOrElse(sel.index) { ItemStack.EMPTY }
    }

    fun applyClick(target: ChestSelection) {
        val prev = selected
        val targetStack = getStack(target)
        if (prev == null) {
            if (!targetStack.isEmpty) selected = target
            return
        }
        if (prev == target) {
            selected = null
            return
        }

        val nextChest = chestSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        val nextHotbar = hotbarSlots.toMutableList()

        fun readFrom(s: ChestSelection): ItemStack = when (s.type) {
            ChestTargetType.CHEST -> nextChest[s.index]
            ChestTargetType.MAIN -> nextMain[s.index]
            ChestTargetType.HOTBAR -> nextHotbar[s.index]
        }

        fun writeTo(s: ChestSelection, st: ItemStack) {
            when (s.type) {
                ChestTargetType.CHEST -> nextChest[s.index] = st.normalized()
                ChestTargetType.MAIN -> nextMain[s.index] = st.normalized()
                ChestTargetType.HOTBAR -> nextHotbar[s.index] = st.normalized()
            }
        }

        val src = readFrom(prev)
        val dst = readFrom(target)
        if (!src.isEmpty && !dst.isEmpty && src.type == dst.type && dst.count < dst.type.maxStackSize) {
            val space = dst.type.maxStackSize - dst.count
            val move = minOf(space, src.count)
            writeTo(target, dst.copy(count = dst.count + move))
            val rem = src.count - move
            writeTo(prev, if (rem <= 0) ItemStack.EMPTY else src.copy(count = rem))
        } else {
            writeTo(prev, dst)
            writeTo(target, src)
        }

        chestSlots = nextChest
        containers.setAllChestSlots(chestX, chestY, chestZ, nextChest)
        onUpdateInventory(nextHotbar, nextMain)
        selected = null
    }

    val usedChestSlots = chestSlots.count { !it.isEmpty }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA6070A10))
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val gap = if (maxWidth < 380.dp) 2.dp else 3.dp
                val widthCap = ((maxWidth - 48.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 134.dp) / 7.2f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val panelWidth = min(maxWidth, (gridWidth + 42.dp).coerceAtLeast(284.dp))

                ModernStationShell(
                    accentStart = Color(0xFFF59E0B),
                    accentEnd = Color(0xFF38BDF8),
                    modifier = Modifier
                        .width(panelWidth)
                        .heightIn(max = maxHeight)
                        .testTag("chest_dialog")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Modern Header Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF1F2A3C))
                                    .border(1.dp, Color(0xFF3B4A62), RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                IsometricBlockIcon(block = BlockType.CHEST, size = 24.dp)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Chest",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFFF1F5F9),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF282218))
                                            .border(1.dp, Color(0xFF926020), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "$usedChestSlots/27",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFBBF24),
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    text = "Coords $chestX, $chestY, $chestZ",
                                    fontSize = 9.5.sp,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            ModernStationCloseButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_chest_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(5.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 27-slot Chest Storage Card
                            ModernSectionCard(paddingHorizontal = 7.dp, paddingVertical = 6.dp) {
                                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                    for (r in 0 until 3) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                            for (c in 0 until 9) {
                                                val idx = r * 9 + c
                                                val sel = ChestSelection(ChestTargetType.CHEST, idx)
                                                ItemSlotCell(
                                                    stack = chestSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                    slotSize = slotSize,
                                                    isSelected = selected == sel,
                                                    highlightColor = Color(0xFFFBBF24),
                                                    onClick = { applyClick(sel) },
                                                    modifier = Modifier.testTag("chest_slot_$idx")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Backpack + Hotbar Section Card
                            ModernSectionCard(paddingHorizontal = 7.dp, paddingVertical = 6.dp) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(gap)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .width(gridWidth)
                                            .padding(bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Backpack",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF94A3B8)
                                        )
                                        Text(
                                            text = if (selected != null) "Tap destination slot" else "Tap item to move",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (selected != null) Color(0xFF38BDF8) else Color(0xFF64748B),
                                            maxLines = 1
                                        )
                                    }

                                    for (r in 0 until 3) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                            for (c in 0 until 9) {
                                                val idx = r * 9 + c
                                                val sel = ChestSelection(ChestTargetType.MAIN, idx)
                                                ItemSlotCell(
                                                    stack = mainInventorySlots.getOrElse(idx) { ItemStack.EMPTY },
                                                    slotSize = slotSize,
                                                    isSelected = selected == sel,
                                                    onClick = { applyClick(sel) }
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(gridWidth)
                                            .height(1.dp)
                                            .background(Color(0xFF2E3B52))
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                        for (idx in 0 until 9) {
                                            val sel = ChestSelection(ChestTargetType.HOTBAR, idx)
                                            ItemSlotCell(
                                                stack = hotbarSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                slotSize = slotSize,
                                                isSelected = selected == sel,
                                                slotNumberText = "${idx + 1}",
                                                onClick = { applyClick(sel) }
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
    }
}

private enum class CraftSourceType { GRID, MAIN, HOTBAR }

private data class CraftSelection(
    val type: CraftSourceType,
    val index: Int
)

/**
 * Redesigned Modern Dark-Studio 3x3 Crafting Table GUI:
 * - Responsive docked Recipe Book on wide screens (>= 560dp), clean toggleable view on compact phones
 * - Snug, zero-overflow 3x3 Crafting Grid + Glowing Arrow + Output Result + Backpack & Hotbar
 */
@Composable
fun CraftingTableDialog(
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    onUpdateInventory: (List<ItemStack>, List<ItemStack>) -> Unit,
    onDismiss: () -> Unit
) {
    var craftGrid by remember { mutableStateOf(List(9) { ItemStack.EMPTY }) }
    var selected by remember { mutableStateOf<CraftSelection?>(null) }

    val matchedRecipe = remember(craftGrid) { CraftingRecipes.findMatch(craftGrid) }

    fun returnGridToInventory() {
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        for (st in craftGrid) {
            if (!st.isEmpty) {
                InventoryHelper.addStack(nextHotbar, nextMain, st)
            }
        }
        craftGrid = List(9) { ItemStack.EMPTY }
        onUpdateInventory(nextHotbar, nextMain)
    }

    fun handleClose() {
        returnGridToInventory()
        onDismiss()
    }

    fun handleSlotClick(target: CraftSelection) {
        val prev = selected
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        val nextGrid = craftGrid.toMutableList()

        fun readSlot(s: CraftSelection): ItemStack = when (s.type) {
            CraftSourceType.GRID -> nextGrid[s.index]
            CraftSourceType.MAIN -> nextMain[s.index]
            CraftSourceType.HOTBAR -> nextHotbar[s.index]
        }

        fun writeSlot(s: CraftSelection, st: ItemStack) {
            when (s.type) {
                CraftSourceType.GRID -> nextGrid[s.index] = st.normalized()
                CraftSourceType.MAIN -> nextMain[s.index] = st.normalized()
                CraftSourceType.HOTBAR -> nextHotbar[s.index] = st.normalized()
            }
        }

        val tappedStack = readSlot(target)
        if (prev == null) {
            if (!tappedStack.isEmpty) selected = target
            return
        }
        if (prev == target) {
            selected = null
            return
        }

        val src = readSlot(prev)
        if (prev.type != CraftSourceType.GRID && target.type == CraftSourceType.GRID && tappedStack.isEmpty && src.count > 1) {
            writeSlot(target, src.copy(count = 1))
            writeSlot(prev, src.copy(count = src.count - 1))
        } else if (!src.isEmpty && !tappedStack.isEmpty && src.type == tappedStack.type && tappedStack.count < tappedStack.type.maxStackSize) {
            val space = tappedStack.type.maxStackSize - tappedStack.count
            val move = minOf(space, src.count)
            writeSlot(target, tappedStack.copy(count = tappedStack.count + move))
            val rem = src.count - move
            writeSlot(prev, if (rem <= 0) ItemStack.EMPTY else src.copy(count = rem))
        } else {
            writeSlot(prev, tappedStack)
            writeSlot(target, src)
        }

        craftGrid = nextGrid
        onUpdateInventory(nextHotbar, nextMain)
        selected = null
    }

    fun handleCraftResultClick() {
        val recipe = matchedRecipe ?: return
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        val nextGrid = craftGrid.toMutableList()

        for (i in 0 until 9) {
            val st = nextGrid[i]
            if (!st.isEmpty) {
                val left = st.count - 1
                nextGrid[i] = if (left <= 0) ItemStack.EMPTY else st.copy(count = left)
            }
        }
        InventoryHelper.addStack(nextHotbar, nextMain, recipe.result)
        craftGrid = nextGrid
        onUpdateInventory(nextHotbar, nextMain)
        selected = null
        GameSoundEngine.play(GameSound.CRAFT_SUCCESS)
    }

    fun handleQuickFillRecipe(recipe: CraftingRecipe) {
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        for (st in craftGrid) {
            if (!st.isEmpty) InventoryHelper.addStack(nextHotbar, nextMain, st)
        }
        val nextGrid = MutableList(9) { ItemStack.EMPTY }
        if (CraftingRecipes.canCraftFromInventory(recipe, nextHotbar, nextMain)) {
            if (recipe.isShapeless) {
                var idx = 0
                for (req in recipe.pattern) {
                    if (req == null) continue
                    val taken = takeOneMatching(nextHotbar, nextMain) { req.matches(it) }
                    if (taken != null && idx < 9) nextGrid[idx++] = ItemStack(taken, 1)
                }
            } else {
                for (r in 0 until recipe.height) {
                    for (c in 0 until recipe.width) {
                        val req = recipe.pattern[r * recipe.width + c] ?: continue
                        val taken = takeOneMatching(nextHotbar, nextMain) { req.matches(it) }
                        if (taken != null) {
                            nextGrid[r * 3 + c] = ItemStack(taken, 1)
                        }
                    }
                }
            }
        }
        craftGrid = nextGrid
        onUpdateInventory(nextHotbar, nextMain)
        selected = null
    }

    Dialog(
        onDismissRequest = { handleClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA6070A10))
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val canDockRecipeBook = maxWidth >= 560.dp
                var showRecipeBook by remember(canDockRecipeBook) { mutableStateOf(canDockRecipeBook) }
                val recipeBookWidth = if (canDockRecipeBook && showRecipeBook) {
                    (maxWidth * 0.28f).coerceIn(148.dp, 196.dp)
                } else {
                    0.dp
                }
                val mainAreaMaxWidth = (maxWidth - recipeBookWidth - if (recipeBookWidth > 0.dp) 36.dp else 24.dp)
                    .coerceAtLeast(240.dp)
                val gap = if (mainAreaMaxWidth < 340.dp) 2.dp else 2.8.dp
                val widthCap = ((mainAreaMaxWidth - 26.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 120.dp) / 7.2f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(46.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val totalDialogWidth = min(
                    maxWidth,
                    (gridWidth + 42.dp + if (canDockRecipeBook && showRecipeBook) recipeBookWidth + 12.dp else 0.dp)
                        .coerceAtLeast(288.dp)
                )

                ModernStationShell(
                    accentStart = Color(0xFF34D399),
                    accentEnd = Color(0xFF38BDF8),
                    modifier = Modifier
                        .width(totalDialogWidth)
                        .heightIn(max = maxHeight)
                        .testTag("crafting_table_dialog")
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        // Docked Left Recipe Book Panel on Landscape / Tablets
                        if (canDockRecipeBook && showRecipeBook) {
                            RecipeBookPanel(
                                hotbarSlots = hotbarSlots,
                                mainInventorySlots = mainInventorySlots,
                                onSelectRecipe = { recipe -> handleQuickFillRecipe(recipe) },
                                modifier = Modifier
                                    .width(recipeBookWidth)
                                    .fillMaxHeight()
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }

                        // Right/Main Crafting + Inventory Pane
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            // Header Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(Color(0xFF1F2A3C))
                                        .border(1.dp, Color(0xFF3B4A62), RoundedCornerShape(9.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    IsometricBlockIcon(block = BlockType.CRAFTING_TABLE, size = 22.dp)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (!canDockRecipeBook && showRecipeBook) "Recipe Book" else "Crafting Table",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFFF1F5F9),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "3x3 Workbench",
                                        fontSize = 9.5.sp,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1
                                    )
                                }

                                // Modern Pill Toggle for Recipe Book
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (showRecipeBook) Color(0xFF059669) else Color(0xFF1E293B))
                                        .border(
                                            1.dp,
                                            if (showRecipeBook) Color(0xFF34D399) else Color(0xFF3B4A62),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { showRecipeBook = !showRecipeBook }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("toggle_recipe_book_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (showRecipeBook) {
                                            if (canDockRecipeBook) "Hide Book" else "Grid"
                                        } else {
                                            "Recipes"
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.width(2.dp))

                                ModernStationCloseButton(
                                    onClick = { handleClose() },
                                    modifier = Modifier.testTag("close_crafting_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(5.dp))

                            if (!canDockRecipeBook && showRecipeBook) {
                                RecipeBookPanel(
                                    hotbarSlots = hotbarSlots,
                                    mainInventorySlots = mainInventorySlots,
                                    onSelectRecipe = { recipe ->
                                        handleQuickFillRecipe(recipe)
                                        showRecipeBook = false
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // 3x3 Workbench Matrix Card
                                    ModernSectionCard(
                                        paddingHorizontal = 10.dp,
                                        paddingVertical = 7.dp,
                                        modifier = Modifier.width(gridWidth + 14.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                                for (r in 0 until 3) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                                        for (c in 0 until 3) {
                                                            val idx = r * 3 + c
                                                            val sel = CraftSelection(CraftSourceType.GRID, idx)
                                                            ItemSlotCell(
                                                                stack = craftGrid[idx],
                                                                slotSize = slotSize,
                                                                isSelected = selected == sel,
                                                                onClick = { handleSlotClick(sel) },
                                                                modifier = Modifier.testTag("craft_grid_slot_$idx")
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 10.dp else 16.dp))

                                            MinecraftBlockyArrow(
                                                progress = if (matchedRecipe != null) 1f else 0f,
                                                fillColor = Color(0xFF34D399),
                                                modifier = Modifier.size(
                                                    width = if (slotSize < 32.dp) 24.dp else 32.dp,
                                                    height = if (slotSize < 32.dp) 18.dp else 22.dp
                                                )
                                            )

                                            Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 10.dp else 16.dp))

                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                val resultStack = matchedRecipe?.result ?: ItemStack.EMPTY
                                                ItemSlotCell(
                                                    stack = resultStack,
                                                    slotSize = slotSize + 6.dp,
                                                    isSelected = matchedRecipe != null,
                                                    highlightColor = Color(0xFF34D399),
                                                    backgroundTint = if (!resultStack.isEmpty) Color(0xFF103429) else Color(0xFF131823),
                                                    onClick = { handleCraftResultClick() },
                                                    modifier = Modifier.testTag("craft_result_slot")
                                                )
                                                if (craftGrid.any { !it.isEmpty }) {
                                                    Box(
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0xFF283548))
                                                            .border(1.dp, Color(0xFF475569), RoundedCornerShape(6.dp))
                                                            .clickable { returnGridToInventory() }
                                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "Clear",
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFFE2E8F0)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Player Backpack + Hotbar Card
                                    ModernSectionCard(paddingHorizontal = 7.dp, paddingVertical = 6.dp) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(gap)
                                        ) {
                                            for (r in 0 until 3) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                                    for (c in 0 until 9) {
                                                        val idx = r * 9 + c
                                                        val sel = CraftSelection(CraftSourceType.MAIN, idx)
                                                        ItemSlotCell(
                                                            stack = mainInventorySlots.getOrElse(idx) { ItemStack.EMPTY },
                                                            slotSize = slotSize,
                                                            isSelected = selected == sel,
                                                            onClick = { handleSlotClick(sel) }
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(2.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(gridWidth)
                                                    .height(1.dp)
                                                    .background(Color(0xFF2E3B52))
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))

                                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                                for (idx in 0 until 9) {
                                                    val sel = CraftSelection(CraftSourceType.HOTBAR, idx)
                                                    ItemSlotCell(
                                                        stack = hotbarSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                        slotSize = slotSize,
                                                        isSelected = selected == sel,
                                                        slotNumberText = "${idx + 1}",
                                                        onClick = { handleSlotClick(sel) }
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
            }
        }
    }
}

@Composable
private fun RecipeBookPanel(
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    onSelectRecipe: (CraftingRecipe) -> Unit,
    modifier: Modifier = Modifier
) {
    ModernSectionCard(
        paddingHorizontal = 6.dp,
        paddingVertical = 6.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34D399))
                )
                Text(
                    text = "Recipes",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE2E8F0),
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(CraftingRecipes.ALL_RECIPES) { recipe ->
                    val canCraft = CraftingRecipes.canCraftFromInventory(recipe, hotbarSlots, mainInventorySlots)
                    val cardShape = RoundedCornerShape(8.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(cardShape)
                            .background(if (canCraft) Color(0xFF123228) else Color(0xFF131823))
                            .border(
                                width = 1.dp,
                                color = if (canCraft) Color(0xFF34D399) else Color(0xFF283347),
                                shape = cardShape
                            )
                            .clickable(enabled = canCraft) { onSelectRecipe(recipe) }
                            .padding(horizontal = 7.dp, vertical = 5.dp)
                            .alpha(if (canCraft) 1f else 0.55f)
                            .testTag("recipe_${recipe.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IsometricBlockIcon(block = recipe.result.type, size = 22.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = recipe.result.type.displayName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF1F5F9),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (recipe.result.count > 1) {
                                Text(
                                    text = "x${recipe.result.count}",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun takeOneMatching(
    hotbar: MutableList<ItemStack>,
    main: MutableList<ItemStack>,
    predicate: (BlockType) -> Boolean
): BlockType? {
    for (i in hotbar.indices) {
        val s = hotbar[i]
        if (!s.isEmpty && predicate(s.type)) {
            val rem = s.count - 1
            hotbar[i] = if (rem <= 0) ItemStack.EMPTY else s.copy(count = rem)
            return s.type
        }
    }
    for (i in main.indices) {
        val s = main[i]
        if (!s.isEmpty && predicate(s.type)) {
            val rem = s.count - 1
            main[i] = if (rem <= 0) ItemStack.EMPTY else s.copy(count = rem)
            return s.type
        }
    }
    return null
}

private enum class FurnaceSourceType { INPUT, FUEL, OUTPUT, MAIN, HOTBAR }

private data class FurnaceSelection(
    val type: FurnaceSourceType,
    val index: Int = 0
)

/**
 * Redesigned Modern Dark-Studio Furnace GUI with Ore Input, Ember Flame, Fuel,
 * Glowing Smelting Progress Arrow, Output Result, and Player Inventory.
 */
@Composable
fun FurnaceDialog(
    furnaceX: Int,
    furnaceY: Int,
    furnaceZ: Int,
    containers: BlockContainerManager,
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    onUpdateInventory: (List<ItemStack>, List<ItemStack>) -> Unit,
    onDismiss: () -> Unit
) {
    var pollTick by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<FurnaceSelection?>(null) }

    LaunchedEffect(furnaceX, furnaceY, furnaceZ) {
        while (true) {
            delay(100L)
            pollTick++
        }
    }

    @Suppress("UNUSED_EXPRESSION")
    pollTick
    val furnaceState: FurnaceState = containers.getFurnaceState(furnaceX, furnaceY, furnaceZ)

    fun handleSlotClick(target: FurnaceSelection) {
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()

        if (selected == null && target.type == FurnaceSourceType.OUTPUT) {
            if (!furnaceState.output.isEmpty) {
                InventoryHelper.addStack(nextHotbar, nextMain, furnaceState.output)
                containers.updateFurnaceState(furnaceX, furnaceY, furnaceZ) {
                    it.copy(output = ItemStack.EMPTY)
                }
                onUpdateInventory(nextHotbar, nextMain)
            }
            return
        }

        fun readSlot(s: FurnaceSelection, f: FurnaceState): ItemStack = when (s.type) {
            FurnaceSourceType.INPUT -> f.input
            FurnaceSourceType.FUEL -> f.fuel
            FurnaceSourceType.OUTPUT -> f.output
            FurnaceSourceType.MAIN -> nextMain[s.index]
            FurnaceSourceType.HOTBAR -> nextHotbar[s.index]
        }

        val prev = selected
        val tappedStack = readSlot(target, furnaceState)
        if (prev == null) {
            if (!tappedStack.isEmpty) selected = target
            return
        }
        if (prev == target) {
            selected = null
            return
        }

        if (target.type == FurnaceSourceType.OUTPUT) {
            selected = null
            return
        }

        val srcStack = readSlot(prev, furnaceState)
        if (target.type == FurnaceSourceType.FUEL && !srcStack.isEmpty &&
            containers.fuelDurationSec(srcStack.type) <= 0f
        ) {
            selected = null
            return
        }

        containers.updateFurnaceState(furnaceX, furnaceY, furnaceZ) { f ->
            var nextInput = f.input
            var nextFuel = f.fuel
            var nextOutput = f.output

            fun readCur(s: FurnaceSelection): ItemStack = when (s.type) {
                FurnaceSourceType.INPUT -> nextInput
                FurnaceSourceType.FUEL -> nextFuel
                FurnaceSourceType.OUTPUT -> nextOutput
                FurnaceSourceType.MAIN -> nextMain[s.index]
                FurnaceSourceType.HOTBAR -> nextHotbar[s.index]
            }

            fun writeCur(s: FurnaceSelection, st: ItemStack) {
                when (s.type) {
                    FurnaceSourceType.INPUT -> nextInput = st.normalized()
                    FurnaceSourceType.FUEL -> nextFuel = st.normalized()
                    FurnaceSourceType.OUTPUT -> nextOutput = st.normalized()
                    FurnaceSourceType.MAIN -> nextMain[s.index] = st.normalized()
                    FurnaceSourceType.HOTBAR -> nextHotbar[s.index] = st.normalized()
                }
            }

            val a = readCur(prev)
            val b = readCur(target)
            if (!a.isEmpty && !b.isEmpty && a.type == b.type && b.count < b.type.maxStackSize) {
                val space = b.type.maxStackSize - b.count
                val move = minOf(space, a.count)
                writeCur(target, b.copy(count = b.count + move))
                val rem = a.count - move
                writeCur(prev, if (rem <= 0) ItemStack.EMPTY else a.copy(count = rem))
            } else {
                writeCur(prev, b)
                writeCur(target, a)
            }

            f.copy(input = nextInput, fuel = nextFuel, output = nextOutput)
        }

        onUpdateInventory(nextHotbar, nextMain)
        selected = null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA6070A10))
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val gap = if (maxWidth < 380.dp) 2.dp else 3.dp
                val widthCap = ((maxWidth - 48.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 130.dp) / 6.9f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val panelWidth = min(maxWidth, (gridWidth + 42.dp).coerceAtLeast(284.dp))

                ModernStationShell(
                    accentStart = if (furnaceState.isBurning) Color(0xFFFF7A1A) else Color(0xFF64748B),
                    accentEnd = if (furnaceState.isBurning) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                    modifier = Modifier
                        .width(panelWidth)
                        .heightIn(max = maxHeight)
                        .testTag("furnace_dialog")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Header Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (furnaceState.isBurning) Color(0xFF3A1E10) else Color(0xFF1F2A3C))
                                    .border(
                                        1.dp,
                                        if (furnaceState.isBurning) Color(0xFFFF7A1A) else Color(0xFF3B4A62),
                                        RoundedCornerShape(9.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                IsometricBlockIcon(
                                    block = if (furnaceState.isBurning) BlockType.FURNACE_LIT else BlockType.FURNACE,
                                    size = 22.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Furnace",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFF1F5F9),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (furnaceState.isBurning) "Active Heat • Smelting" else "Place Ore & Fuel",
                                    fontSize = 9.5.sp,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (furnaceState.isBurning) Color(0xFF4B210B) else Color(0xFF1E293B))
                                    .border(
                                        1.dp,
                                        if (furnaceState.isBurning) Color(0xFFFF7A1A) else Color(0xFF3B4A62),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (furnaceState.isBurning) "SMELTING" else "IDLE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.5.sp,
                                    color = if (furnaceState.isBurning) Color(0xFFFCD34D) else Color(0xFF94A3B8),
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            ModernStationCloseButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_furnace_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(5.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Top Smelting Station Card
                            ModernSectionCard(
                                paddingHorizontal = 10.dp,
                                paddingVertical = 7.dp,
                                modifier = Modifier.width(gridWidth + 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    // Ore Input + Ember Flame + Fuel
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Ore",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF94A3B8)
                                        )
                                        ItemSlotCell(
                                            stack = furnaceState.input,
                                            slotSize = slotSize,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.INPUT),
                                            highlightColor = Color(0xFFFF9E2C),
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.INPUT)) },
                                            modifier = Modifier.testTag("furnace_input_slot")
                                        )

                                        MinecraftFlameIndicator(
                                            burnRatio = furnaceState.burnRatio,
                                            size = if (slotSize < 32.dp) 18.dp else 22.dp
                                        )

                                        ItemSlotCell(
                                            stack = furnaceState.fuel,
                                            slotSize = slotSize,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.FUEL),
                                            highlightColor = Color(0xFFFF9E2C),
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.FUEL)) },
                                            modifier = Modifier.testTag("furnace_fuel_slot")
                                        )
                                        Text(
                                            text = "Fuel",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 14.dp else 22.dp))

                                    // Progress Gauge Column
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        MinecraftBlockyArrow(
                                            progress = furnaceState.cookRatio,
                                            fillColor = Color(0xFFFF8C24),
                                            modifier = Modifier.size(
                                                width = if (slotSize < 32.dp) 28.dp else 38.dp,
                                                height = if (slotSize < 32.dp) 18.dp else 22.dp
                                            )
                                        )
                                        Text(
                                            text = if (furnaceState.cookRatio > 0f) {
                                                "${(furnaceState.cookRatio * 100).toInt()}%"
                                            } else {
                                                "Ready"
                                            },
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (furnaceState.cookRatio > 0f) Color(0xFFFCD34D) else Color(0xFF64748B)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 14.dp else 22.dp))

                                    // Smelted Result Slot
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Output",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF94A3B8)
                                        )
                                        ItemSlotCell(
                                            stack = furnaceState.output,
                                            slotSize = slotSize + 6.dp,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.OUTPUT) || !furnaceState.output.isEmpty,
                                            highlightColor = if (selected == FurnaceSelection(FurnaceSourceType.OUTPUT)) {
                                                Color(0xFF38BDF8)
                                            } else {
                                                Color(0xFF34D399)
                                            },
                                            backgroundTint = if (!furnaceState.output.isEmpty) Color(0xFF103429) else Color(0xFF131823),
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.OUTPUT)) },
                                            modifier = Modifier.testTag("furnace_output_slot")
                                        )
                                    }
                                }
                            }

                            // Player Backpack + Hotbar Card
                            ModernSectionCard(paddingHorizontal = 7.dp, paddingVertical = 6.dp) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(gap)
                                ) {
                                    for (r in 0 until 3) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                            for (c in 0 until 9) {
                                                val idx = r * 9 + c
                                                val sel = FurnaceSelection(FurnaceSourceType.MAIN, idx)
                                                ItemSlotCell(
                                                    stack = mainInventorySlots.getOrElse(idx) { ItemStack.EMPTY },
                                                    slotSize = slotSize,
                                                    isSelected = selected == sel,
                                                    onClick = { handleSlotClick(sel) }
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(gridWidth)
                                            .height(1.dp)
                                            .background(Color(0xFF2E3B52))
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                        for (idx in 0 until 9) {
                                            val sel = FurnaceSelection(FurnaceSourceType.HOTBAR, idx)
                                            ItemSlotCell(
                                                stack = hotbarSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                slotSize = slotSize,
                                                isSelected = selected == sel,
                                                slotNumberText = "${idx + 1}",
                                                onClick = { handleSlotClick(sel) }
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
    }
}
