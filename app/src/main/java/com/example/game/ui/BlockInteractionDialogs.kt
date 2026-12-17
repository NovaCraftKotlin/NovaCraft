package com.example.game.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import kotlinx.coroutines.delay

/**
 * Shared authentic 3D recessed #8B8B8B Minecraft slot showing an IsometricBlockIcon and optional stack count.
 */
@Composable
fun ItemSlotCell(
    stack: ItemStack,
    slotSize: Dp,
    isSelected: Boolean = false,
    highlightColor: Color = Color(0xFF00E5FF),
    backgroundTint: Color = McColors.SlotBg,
    slotNumberText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconSize = (slotSize * 0.74f).coerceIn(16.dp, 46.dp)

    Box(
        modifier = modifier
            .size(slotSize)
            .drawBehind {
                val bw = 1.8.dp.toPx()
                drawRect(color = backgroundTint)
                // Classic recessed top-left dark bevel (#373737)
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(bw, size.height))
                // Bottom-right white highlight bevel (#FFFFFF)
                drawRect(color = McColors.SlotHighlight, topLeft = Offset(0f, size.height - bw), size = Size(size.width, bw))
                drawRect(color = McColors.SlotHighlight, topLeft = Offset(size.width - bw, 0f), size = Size(bw, size.height))

                if (isSelected) {
                    val ring = 2.dp.toPx()
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(size.width, ring))
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(ring, size.height))
                    drawRect(color = highlightColor, topLeft = Offset(0f, size.height - ring), size = Size(size.width, ring))
                    drawRect(color = highlightColor, topLeft = Offset(size.width - ring, 0f), size = Size(ring, size.height))
                }
            }
            .clickable(onClick = onClick)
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
                        .background(Color(0x99000000))
                        .padding(horizontal = 2.dp)
                )
            }
            if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                val frac = stack.durabilityFraction
                val barColor = when {
                    frac > 0.55f -> Color(0xFF55E838)
                    frac > 0.25f -> Color(0xFFF5D033)
                    else -> Color(0xFFE52222)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .height(2.5.dp)
                        .background(Color(0xCC111111))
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
                color = Color.White.copy(alpha = 0.42f),
                maxLines = 1
            )
        }
    }
}

/**
 * Blocky Minecraft progress arrow used in Crafting Table (static) and Furnace (progressive fill).
 */
@Composable
private fun MinecraftBlockyArrow(
    progress: Float = 0f,
    fillColor: Color = Color(0xFF55E838),
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val shaftH = size.height * 0.42f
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

        drawArrowShape(Color(0xFF525252), size.width)
        if (clamped > 0f) {
            drawArrowShape(fillColor, size.width * clamped)
        }
    }
}

/**
 * Classic blocky Minecraft Furnace Flame gauge.
 */
@Composable
private fun MinecraftFlameIndicator(
    burnRatio: Float,
    size: Dp = 20.dp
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
        drawPath(flamePath, color = Color(0xFF444444))
        if (litFrac > 0f) {
            val fillH = h * litFrac
            val topY = h - fillH
            drawRect(
                color = Color(0xFFFF7A1A),
                topLeft = Offset(w * 0.22f, topY.coerceAtLeast(h * 0.18f)),
                size = Size(w * 0.56f, (h - topY.coerceAtLeast(h * 0.18f)).coerceAtLeast(0f))
            )
            drawRect(
                color = Color(0xFFFFD84D),
                topLeft = Offset(w * 0.36f, (topY + h * 0.18f).coerceAtMost(h * 0.90f)),
                size = Size(w * 0.28f, (h - (topY + h * 0.18f).coerceAtMost(h * 0.90f)).coerceAtLeast(0f))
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
 * Authentic Minecraft Chest GUI (27-slot Chest + 27-slot Player Backpack + 9-slot Hotbar).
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x990A0A0C))
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val gap = if (maxWidth < 380.dp) 1.5.dp else 2.5.dp
                val widthCap = ((maxWidth - 44.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 110.dp) / 7.0f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val panelWidth = min(maxWidth, (gridWidth + 36.dp).coerceAtLeast(276.dp))

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.5.dp,
                    contentPadding = 8.dp,
                    modifier = Modifier
                        .width(panelWidth)
                        .heightIn(max = maxHeight)
                        .testTag("chest_dialog")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Header Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MinecraftInsetBox(
                                backgroundColor = Color(0xFF6B5335),
                                bevelWidth = 1.5.dp,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(32.dp)
                            ) {
                                IsometricBlockIcon(block = BlockType.CHEST, size = 22.dp)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Chest",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Pos $chestX, $chestY, $chestZ",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDarkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 30.dp,
                                modifier = Modifier.testTag("close_chest_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // 27-slot Chest Storage Well
                            MinecraftInsetBox(
                                backgroundColor = Color(0xFF707070),
                                bevelWidth = 2.dp,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 1.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(gap),
                                    modifier = Modifier.padding(3.dp)
                                ) {
                                    for (r in 0 until 3) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                            for (c in 0 until 9) {
                                                val idx = r * 9 + c
                                                val sel = ChestSelection(ChestTargetType.CHEST, idx)
                                                ItemSlotCell(
                                                    stack = chestSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                    slotSize = slotSize,
                                                    isSelected = selected == sel,
                                                    onClick = { applyClick(sel) },
                                                    modifier = Modifier.testTag("chest_slot_$idx")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .width(gridWidth)
                                    .padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Inventory",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDark
                                )
                                Text(
                                    text = if (selected != null) "Tap destination slot" else "Tap to move",
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDarkMuted,
                                    maxLines = 1
                                )
                            }

                            // 27-slot Player Main Inventory
                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
                            }

                            Box(
                                modifier = Modifier
                                    .width(gridWidth)
                                    .height(1.5.dp)
                                    .background(Color(0xFF8C8C8C))
                            )

                            // 9-slot Hotbar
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

private enum class CraftSourceType { GRID, MAIN, HOTBAR }

private data class CraftSelection(
    val type: CraftSourceType,
    val index: Int
)

/**
 * Authentic Minecraft 3x3 Crafting Table GUI:
 * - Responsive docked Recipe Book on wide screens (>= 560dp), clean toggleable overlay on compact phones
 * - Snug, zero-overflow 3x3 Crafting Grid + Blocky Arrow + Output Result + Player Inventory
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
                .background(Color(0x990A0A0C))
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
                    (maxWidth * 0.28f).coerceIn(144.dp, 188.dp)
                } else {
                    0.dp
                }
                val mainAreaMaxWidth = (maxWidth - recipeBookWidth - if (recipeBookWidth > 0.dp) 30.dp else 20.dp)
                    .coerceAtLeast(240.dp)
                val gap = if (mainAreaMaxWidth < 340.dp) 1.5.dp else 2.5.dp
                val widthCap = ((mainAreaMaxWidth - 20.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 96.dp) / 7.2f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(46.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val totalDialogWidth = min(
                    maxWidth,
                    (gridWidth + 32.dp + if (canDockRecipeBook && showRecipeBook) recipeBookWidth + 10.dp else 0.dp)
                        .coerceAtLeast(280.dp)
                )

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.5.dp,
                    contentPadding = 6.dp,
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

                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(McColors.StonePanelDark)
                            )
                        }

                        // Right/Main Crafting + Inventory Pane (or full Recipe Book on narrow portrait phones)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            // Top Title & Actions Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MinecraftInsetBox(
                                    backgroundColor = Color(0xFF7B5733),
                                    bevelWidth = 1.5.dp,
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    IsometricBlockIcon(block = BlockType.CRAFTING_TABLE, size = 20.dp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (!canDockRecipeBook && showRecipeBook) "Recipe Book" else "Crafting",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                // Compact Recipe Book toggle pill
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 40.dp)
                                        .background(McColors.OuterBorder)
                                        .padding(1.5.dp)
                                        .background(if (showRecipeBook) McColors.GreenBase else Color(0xFFD2D3D6))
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
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (showRecipeBook) Color.White else McColors.TextDark,
                                        maxLines = 1
                                    )
                                }

                                Spacer(modifier = Modifier.width(2.dp))

                                MinecraftCloseButton(
                                    onClick = { handleClose() },
                                    visualSize = 30.dp,
                                    modifier = Modifier.testTag("close_crafting_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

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
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    // 3x3 Crafting Station Well
                                    MinecraftInsetBox(
                                        backgroundColor = Color(0xFFAFAFAF),
                                        bevelWidth = 1.5.dp,
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.width(gridWidth)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp, horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            // 3x3 Grid framed inside dark inset well
                                            MinecraftInsetBox(
                                                backgroundColor = Color(0xFF707070),
                                                bevelWidth = 1.5.dp
                                            ) {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(gap),
                                                    modifier = Modifier.padding(2.dp)
                                                ) {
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
                                            }

                                            Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 8.dp else 14.dp))

                                            MinecraftBlockyArrow(
                                                progress = if (matchedRecipe != null) 1f else 0f,
                                                fillColor = Color(0xFF4CA832),
                                                modifier = Modifier.size(
                                                    width = if (slotSize < 32.dp) 24.dp else 32.dp,
                                                    height = if (slotSize < 32.dp) 18.dp else 22.dp
                                                )
                                            )

                                            Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 8.dp else 14.dp))

                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                val resultStack = matchedRecipe?.result ?: ItemStack.EMPTY
                                                ItemSlotCell(
                                                    stack = resultStack,
                                                    slotSize = slotSize + 6.dp,
                                                    isSelected = matchedRecipe != null,
                                                    highlightColor = Color(0xFF55FF55),
                                                    backgroundTint = if (!resultStack.isEmpty) Color(0xFF6B8A68) else McColors.SlotBg,
                                                    onClick = { handleCraftResultClick() },
                                                    modifier = Modifier.testTag("craft_result_slot")
                                                )
                                                if (craftGrid.any { !it.isEmpty }) {
                                                    Box(
                                                        modifier = Modifier
                                                            .background(McColors.OuterBorder)
                                                            .padding(1.dp)
                                                            .background(McColors.StoneBtnBase)
                                                            .clickable { returnGridToInventory() }
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = "Clear",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = McColors.TextDark
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Player Main Inventory (27 slots)
                                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(gridWidth)
                                            .height(1.5.dp)
                                            .background(Color(0xFF8C8C8C))
                                    )

                                    // Hotbar (9 slots)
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

@Composable
private fun RecipeBookPanel(
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    onSelectRecipe: (CraftingRecipe) -> Unit,
    modifier: Modifier = Modifier
) {
    MinecraftInsetBox(
        backgroundColor = Color(0xFF707070),
        bevelWidth = 1.5.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            Text(
                text = "Recipes",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                color = Color.White,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(CraftingRecipes.ALL_RECIPES) { recipe ->
                    val canCraft = CraftingRecipes.canCraftFromInventory(recipe, hotbarSlots, mainInventorySlots)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 36.dp)
                            .border(
                                width = 1.dp,
                                color = if (canCraft) Color(0xFF3E6E30) else Color(0xFF4A4A4A)
                            )
                            .background(if (canCraft) Color(0xFF7EB56B) else Color(0xFF8B8B8B))
                            .clickable(enabled = canCraft) { onSelectRecipe(recipe) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .alpha(if (canCraft) 1f else 0.65f)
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
                                color = McColors.TextDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (recipe.result.count > 1) {
                                Text(
                                    text = "x${recipe.result.count}",
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextDarkMuted,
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
 * Authentic Minecraft Furnace GUI with Input, Fuel, Output slots,
 * animated blocky flame & smelting progress arrow, snug panel width, and zero overflow.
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
                .background(Color(0x990A0A0C))
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val gap = if (maxWidth < 380.dp) 1.5.dp else 2.5.dp
                val widthCap = ((maxWidth - 44.dp - gap * 8) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 106.dp) / 6.8f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f + gap * 8f
                val panelWidth = min(maxWidth, (gridWidth + 36.dp).coerceAtLeast(276.dp))

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.5.dp,
                    contentPadding = 8.dp,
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
                            MinecraftInsetBox(
                                backgroundColor = if (furnaceState.isBurning) Color(0xFF4B2814) else Color(0xFF4A4A4D),
                                bevelWidth = 1.5.dp,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(32.dp)
                            ) {
                                IsometricBlockIcon(
                                    block = if (furnaceState.isBurning) BlockType.FURNACE_LIT else BlockType.FURNACE,
                                    size = 22.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Furnace",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .background(if (furnaceState.isBurning) Color(0xFF8C3B14) else Color(0xFF6B6B6F))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (furnaceState.isBurning) "SMELTING" else "IDLE",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (furnaceState.isBurning) McColors.SplashYellow else Color.White,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 30.dp,
                                modifier = Modifier.testTag("close_furnace_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Top Smelting Station Card
                            MinecraftInsetBox(
                                backgroundColor = Color(0xFFAFAFAF),
                                bevelWidth = 1.5.dp,
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.width(gridWidth)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp, horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    // Ingredient + Flame + Fuel Stack
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Ore",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = McColors.TextDark
                                        )
                                        ItemSlotCell(
                                            stack = furnaceState.input,
                                            slotSize = slotSize,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.INPUT),
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.INPUT)) },
                                            modifier = Modifier.testTag("furnace_input_slot")
                                        )

                                        MinecraftFlameIndicator(
                                            burnRatio = furnaceState.burnRatio,
                                            size = if (slotSize < 32.dp) 16.dp else 20.dp
                                        )

                                        ItemSlotCell(
                                            stack = furnaceState.fuel,
                                            slotSize = slotSize,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.FUEL),
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.FUEL)) },
                                            modifier = Modifier.testTag("furnace_fuel_slot")
                                        )
                                        Text(
                                            text = "Fuel",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = McColors.TextDark
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 12.dp else 20.dp))

                                    // Blocky Smelt Arrow
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        MinecraftBlockyArrow(
                                            progress = furnaceState.cookRatio,
                                            fillColor = Color(0xFFFF9E2C),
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
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = McColors.TextDarkMuted
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 12.dp else 20.dp))

                                    // Smelted Result Slot
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = "Output",
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = McColors.TextDark
                                        )
                                        ItemSlotCell(
                                            stack = furnaceState.output,
                                            slotSize = slotSize + 6.dp,
                                            isSelected = selected == FurnaceSelection(FurnaceSourceType.OUTPUT) || !furnaceState.output.isEmpty,
                                            highlightColor = if (selected == FurnaceSelection(FurnaceSourceType.OUTPUT)) {
                                                Color(0xFF00E5FF)
                                            } else {
                                                Color(0xFF55FF55)
                                            },
                                            backgroundTint = if (!furnaceState.output.isEmpty) Color(0xFF6B8A68) else McColors.SlotBg,
                                            onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.OUTPUT)) },
                                            modifier = Modifier.testTag("furnace_output_slot")
                                        )
                                    }
                                }
                            }

                            // Player Main Inventory (27 slots)
                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
                            }

                            Box(
                                modifier = Modifier
                                    .width(gridWidth)
                                    .height(1.5.dp)
                                    .background(Color(0xFF8C8C8C))
                            )

                            // Hotbar (9 slots)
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
