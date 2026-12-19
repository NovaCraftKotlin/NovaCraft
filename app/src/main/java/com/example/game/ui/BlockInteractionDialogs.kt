package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import kotlinx.coroutines.delay

private val McHeaderText = McColors.TextLight

/**
 * Modern Minecraft Ore UI recessed dark inventory slot with crisp highlight/shadow rims.
 */
@Composable
fun ItemSlotCell(
    stack: ItemStack,
    slotSize: Dp,
    isSelected: Boolean = false,
    highlightColor: Color = Color.White,
    backgroundTint: Color = McColors.SlotBg,
    slotNumberText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconSize = (slotSize * 0.74f).coerceIn(16.dp, 46.dp)
    val effectiveFill = if (isSelected && backgroundTint == McColors.SlotBg) {
        McColors.SlotHoverBg
    } else {
        backgroundTint
    }

    Box(
        modifier = modifier
            .size(slotSize)
            .drawBehind {
                val bw = 1.8.dp.toPx()
                drawRect(color = effectiveFill)
                // Classic recessed bevel (#373737 top-left, #FFFFFF bottom-right)
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(bw, size.height))
                drawRect(
                    color = McColors.SlotHighlight,
                    topLeft = Offset(0f, size.height - bw),
                    size = Size(size.width, bw)
                )
                drawRect(
                    color = McColors.SlotHighlight,
                    topLeft = Offset(size.width - bw, 0f),
                    size = Size(bw, size.height)
                )
                if (isSelected) {
                    val ring = 2.dp.toPx()
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(size.width, ring))
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(ring, size.height))
                    drawRect(
                        color = highlightColor,
                        topLeft = Offset(0f, size.height - ring),
                        size = Size(size.width, ring)
                    )
                    drawRect(
                        color = highlightColor,
                        topLeft = Offset(size.width - ring, 0f),
                        size = Size(ring, size.height)
                    )
                }
            }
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
                MinecraftShadowText(
                    text = "${stack.count}",
                    fontSize = if (slotSize < 34.dp) 9.sp else 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    shadowColor = Color(0xFF3F3F3F),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 1.dp, bottom = 0.5.dp)
                )
            }
            if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability) {
                val frac = stack.durabilityFraction
                val barColor = when {
                    frac > 0.55f -> Color(0xFF55FF55)
                    frac > 0.25f -> Color(0xFFFFFF55)
                    else -> Color(0xFFFF5555)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .height(2.5.dp)
                        .background(Color.Black)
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
                color = Color(0xFF585858),
                maxLines = 1
            )
        }
    }
}

/**
 * Classic blocky Minecraft arrow (flat gray track with crisp white/green fill).
 */
@Composable
private fun MinecraftBlockyArrow(
    progress: Float = 0f,
    fillColor: Color = Color(0xFFEEEEEE),
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        val shaftH = size.height * 0.38f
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

        drawArrowShape(Color(0xFF3E414A), size.width)
        if (clamped > 0f) {
            drawArrowShape(fillColor, size.width * clamped)
        }
    }
}

/**
 * Classic Minecraft furnace flame gauge (gray silhouette filling bottom-up with orange & yellow).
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
        drawPath(flamePath, color = Color(0xFF3E414A))
        if (litFrac > 0f) {
            val fillH = h * litFrac
            val topY = h - fillH
            drawRect(
                color = Color(0xFFFF7A14),
                topLeft = Offset(w * 0.20f, topY.coerceAtLeast(h * 0.18f)),
                size = Size(w * 0.60f, (h - topY.coerceAtLeast(h * 0.18f)).coerceAtLeast(0f))
            )
            drawRect(
                color = Color(0xFFFFE14C),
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
 * Classic Minecraft #C6C6C6 Chest GUI (27-slot Chest + 27-slot Inventory + 9-slot Hotbar).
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
                val widthCap = ((maxWidth - 36.dp) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 122.dp) / 7.2f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f
                val panelWidth = min(maxWidth, (gridWidth + 28.dp).coerceAtLeast(270.dp))

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 8.dp,
                    accentTopBarColor = McColors.GoldAccent,
                    modifier = Modifier
                        .width(panelWidth)
                        .heightIn(max = maxHeight)
                        .testTag("chest_dialog")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Classic Minecraft Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IsometricBlockIcon(block = BlockType.CHEST, size = 22.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Chest",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McHeaderText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${chestSlots.count { !it.isEmpty }}/27",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextMuted,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 30.dp,
                                modifier = Modifier.testTag("close_chest_button")
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // 27-slot Chest Grid (contiguous classic slots)
                            Column {
                                for (r in 0 until 3) {
                                    Row {
                                        for (c in 0 until 9) {
                                            val idx = r * 9 + c
                                            val sel = ChestSelection(ChestTargetType.CHEST, idx)
                                            ItemSlotCell(
                                                stack = chestSlots.getOrElse(idx) { ItemStack.EMPTY },
                                                slotSize = slotSize,
                                                isSelected = selected == sel,
                                                highlightColor = Color.White,
                                                onClick = { applyClick(sel) },
                                                modifier = Modifier.testTag("chest_slot_$idx")
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier
                                    .width(gridWidth)
                                    .padding(bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Inventory",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McHeaderText
                                )
                                if (selected != null) {
                                    Text(
                                        text = "Tap destination",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF9DF284)
                                    )
                                }
                            }

                            // 27-slot Main Inventory Grid
                            Column {
                                for (r in 0 until 3) {
                                    Row {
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

                            Spacer(modifier = Modifier.height(6.dp))

                            // 9-slot Hotbar
                            Row {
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
 * Classic Minecraft #C6C6C6 3x3 Crafting Table GUI with optional docked Recipe Book.
 * Safely flushes leftover grid items on close, dismiss, AND Android system Back press.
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

    val latestHotbar by rememberUpdatedState(hotbarSlots)
    val latestMain by rememberUpdatedState(mainInventorySlots)
    val latestGrid by rememberUpdatedState(craftGrid)
    val latestUpdateInventory by rememberUpdatedState(onUpdateInventory)

    val matchedRecipe = remember(craftGrid) { CraftingRecipes.findMatch(craftGrid) }

    fun returnGridToInventory() {
        val current = latestGrid
        if (current.all { it.isEmpty }) return
        val nextHotbar = latestHotbar.toMutableList()
        val nextMain = latestMain.toMutableList()
        val remaining = MutableList(9) { ItemStack.EMPTY }
        for (i in current.indices) {
            val st = current[i]
            if (!st.isEmpty) {
                if (InventoryHelper.canFitStack(nextHotbar, nextMain, st)) {
                    InventoryHelper.addStack(nextHotbar, nextMain, st)
                } else {
                    remaining[i] = st
                }
            }
        }
        craftGrid = remaining
        latestUpdateInventory(nextHotbar, nextMain)
    }

    // Flush items back to inventory even when dismissed via Android system BackHandler
    DisposableEffect(Unit) {
        onDispose {
            returnGridToInventory()
        }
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
            val dur = if (src.type.maxDurability > 0) src.durability else 0
            writeSlot(target, ItemStack(src.type, 1, dur))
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
        // Never consume ingredients if the player's inventory cannot hold the entire crafted result
        if (!InventoryHelper.canFitStack(nextHotbar, nextMain, recipe.result)) return

        val nextGrid = craftGrid.toMutableList()
        for (i in 0 until 9) {
            val st = nextGrid[i]
            if (!st.isEmpty) {
                val left = st.count - 1
                nextGrid[i] = if (left <= 0) ItemStack.EMPTY else st.copy(count = left)
            }
        }
        InventoryHelper.addStack(nextHotbar, nextMain, recipe.result.copy())
        craftGrid = nextGrid
        onUpdateInventory(nextHotbar, nextMain)
        selected = null
        GameSoundEngine.play(GameSound.CRAFT_SUCCESS)
    }

    fun handleQuickFillRecipe(recipe: CraftingRecipe) {
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        for (st in craftGrid) {
            if (!st.isEmpty && InventoryHelper.canFitStack(nextHotbar, nextMain, st)) {
                InventoryHelper.addStack(nextHotbar, nextMain, st)
            } else if (!st.isEmpty) {
                return
            }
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
                    (maxWidth * 0.27f).coerceIn(142.dp, 186.dp)
                } else {
                    0.dp
                }
                val mainAreaMaxWidth = (maxWidth - recipeBookWidth - if (recipeBookWidth > 0.dp) 24.dp else 12.dp)
                    .coerceAtLeast(240.dp)
                val widthCap = ((mainAreaMaxWidth - 22.dp) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 118.dp) / 7.2f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(46.dp)
                val gridWidth = slotSize * 9f
                val totalDialogWidth = min(
                    maxWidth,
                    (gridWidth + 28.dp + if (canDockRecipeBook && showRecipeBook) recipeBookWidth + 10.dp else 0.dp)
                        .coerceAtLeast(276.dp)
                )

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 8.dp,
                    accentTopBarColor = McColors.EmeraldGlow,
                    modifier = Modifier
                        .width(totalDialogWidth)
                        .heightIn(max = maxHeight)
                        .testTag("crafting_table_dialog")
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        // Left Recipe Book (classic recessed stone panel)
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

                        // Right/Main 3x3 Crafting + Inventory Area
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IsometricBlockIcon(block = BlockType.CRAFTING_TABLE, size = 22.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (!canDockRecipeBook && showRecipeBook) "Recipe Book" else "Crafting",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McHeaderText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                // Ore UI Recipe Book toggle button
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .background(McColors.OuterBorder)
                                        .padding(1.5.dp)
                                        .background(
                                            if (showRecipeBook) McColors.GreenBase else McColors.DarkBtnBase
                                        )
                                        .clickable { showRecipeBook = !showRecipeBook }
                                        .padding(horizontal = 9.dp, vertical = 5.dp)
                                        .testTag("toggle_recipe_book_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (showRecipeBook) {
                                            if (canDockRecipeBook) "Hide" else "Grid"
                                        } else {
                                            "Recipes"
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = McColors.TextLight,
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

                            if (!canDockRecipeBook && showRecipeBook) {
                                Spacer(modifier = Modifier.height(4.dp))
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
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Spacer(modifier = Modifier.height(4.dp))

                                    // Classic 3x3 Crafting Grid + Blocky Arrow + Result Slot
                                    Row(
                                        modifier = Modifier.width(gridWidth),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Column {
                                            for (r in 0 until 3) {
                                                Row {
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
                                            fillColor = Color(0xFF47B33D),
                                            modifier = Modifier.size(
                                                width = if (slotSize < 32.dp) 24.dp else 32.dp,
                                                height = if (slotSize < 32.dp) 18.dp else 22.dp
                                            )
                                        )

                                        Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 10.dp else 16.dp))

                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            val resultStack = matchedRecipe?.result ?: ItemStack.EMPTY
                                            ItemSlotCell(
                                                stack = resultStack,
                                                slotSize = slotSize + 6.dp,
                                                isSelected = matchedRecipe != null,
                                                highlightColor = McColors.EmeraldGlow,
                                                backgroundTint = if (!resultStack.isEmpty) Color(0xFF23421D) else McColors.SlotBg,
                                                onClick = { handleCraftResultClick() },
                                                modifier = Modifier.testTag("craft_result_slot")
                                            )
                                            if (craftGrid.any { !it.isEmpty }) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .background(McColors.OuterBorder)
                                                        .padding(1.dp)
                                                        .background(McColors.DarkBtnBase)
                                                        .clickable { returnGridToInventory() }
                                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "Clear",
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Black,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = McColors.TextLight
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = "Inventory",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = McHeaderText,
                                        modifier = Modifier
                                            .width(gridWidth)
                                            .padding(bottom = 2.dp)
                                    )

                                    Column {
                                        for (r in 0 until 3) {
                                            Row {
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

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row {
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
        backgroundColor = McColors.DarkInsetBg,
        bevelWidth = 1.5.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
        ) {
            MinecraftOreSectionTitle(
                text = "RECIPES",
                accentColor = McColors.EmeraldGlow
            )
            Spacer(modifier = Modifier.height(6.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 2.dp)
            ) {
                items(CraftingRecipes.ALL_RECIPES) { recipe ->
                    val canCraft = CraftingRecipes.canCraftFromInventory(recipe, hotbarSlots, mainInventorySlots)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .background(if (canCraft) Color(0xFF23421D) else Color(0xFF1F2126))
                            .drawBehind {
                                val bw = 1.5.dp.toPx()
                                val topClr = if (canCraft) McColors.EmeraldGlow.copy(alpha = 0.85f) else McColors.SlotHighlight.copy(alpha = 0.55f)
                                drawRect(color = topClr, size = Size(size.width, bw))
                                drawRect(color = topClr, size = Size(bw, size.height))
                                drawRect(
                                    color = McColors.SlotShadow,
                                    topLeft = Offset(0f, size.height - bw),
                                    size = Size(size.width, bw)
                                )
                                drawRect(
                                    color = McColors.SlotShadow,
                                    topLeft = Offset(size.width - bw, 0f),
                                    size = Size(bw, size.height)
                                )
                            }
                            .clickable(enabled = canCraft) { onSelectRecipe(recipe) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .alpha(if (canCraft) 1f else 0.65f)
                            .testTag("recipe_${recipe.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IsometricBlockIcon(block = recipe.result.type, size = 24.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = recipe.result.type.displayName,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (canCraft) Color(0xFFEAFFE5) else McColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (recipe.result.count > 1) {
                                Text(
                                    text = "x${recipe.result.count}",
                                    fontSize = 8.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (canCraft) Color(0xFF9DF284) else McColors.TextSubtle,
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
 * Classic Minecraft #C6C6C6 Furnace GUI with Input, Flame Gauge, Fuel,
 * Progress Arrow, Output, and safe inventory transfer logic (no output loss on full bag).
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

        // Allow collecting smelted output whenever tapped, even if another slot was previously selected
        if (target.type == FurnaceSourceType.OUTPUT) {
            val outStack = furnaceState.output
            if (!outStack.isEmpty && InventoryHelper.canFitStack(nextHotbar, nextMain, outStack)) {
                InventoryHelper.addStack(nextHotbar, nextMain, outStack)
                containers.updateFurnaceState(furnaceX, furnaceY, furnaceZ) {
                    it.copy(output = ItemStack.EMPTY)
                }
                onUpdateInventory(nextHotbar, nextMain)
            }
            selected = null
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

        val srcStack = readSlot(prev, furnaceState)
        if (target.type == FurnaceSourceType.FUEL && !srcStack.isEmpty &&
            containers.fuelDurationSec(srcStack.type) <= 0f
        ) {
            selected = null
            return
        }

        // Compute new slot values safely outside the container lock
        var updatedInput = furnaceState.input
        var updatedFuel = furnaceState.fuel
        var updatedOutput = furnaceState.output

        fun readCur(s: FurnaceSelection): ItemStack = when (s.type) {
            FurnaceSourceType.INPUT -> updatedInput
            FurnaceSourceType.FUEL -> updatedFuel
            FurnaceSourceType.OUTPUT -> updatedOutput
            FurnaceSourceType.MAIN -> nextMain[s.index]
            FurnaceSourceType.HOTBAR -> nextHotbar[s.index]
        }

        fun writeCur(s: FurnaceSelection, st: ItemStack) {
            when (s.type) {
                FurnaceSourceType.INPUT -> updatedInput = st.normalized()
                FurnaceSourceType.FUEL -> updatedFuel = st.normalized()
                FurnaceSourceType.OUTPUT -> updatedOutput = st.normalized()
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

        containers.updateFurnaceState(furnaceX, furnaceY, furnaceZ) { f ->
            f.copy(input = updatedInput, fuel = updatedFuel, output = updatedOutput)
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
                val widthCap = ((maxWidth - 36.dp) / 9f).coerceAtLeast(22.dp)
                val heightCap = ((maxHeight - 120.dp) / 6.9f).coerceAtLeast(24.dp)
                val slotSize = min(widthCap, heightCap).coerceAtMost(48.dp)
                val gridWidth = slotSize * 9f
                val panelWidth = min(maxWidth, (gridWidth + 28.dp).coerceAtLeast(270.dp))

                MinecraftBeveledPanel(
                    darkTheme = false,
                    borderWidth = 2.dp,
                    bevelWidth = 2.dp,
                    contentPadding = 8.dp,
                    accentTopBarColor = if (furnaceState.isBurning) Color(0xFFFF8C2A) else Color(0xFF6B707B),
                    modifier = Modifier
                        .width(panelWidth)
                        .heightIn(max = maxHeight)
                        .testTag("furnace_dialog")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IsometricBlockIcon(
                                block = if (furnaceState.isBurning) BlockType.FURNACE_LIT else BlockType.FURNACE,
                                size = 22.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Furnace",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McHeaderText,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (furnaceState.isBurning) "LIT" else "IDLE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = if (furnaceState.isBurning) Color(0xFFFF9B42) else McColors.TextSubtle
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 30.dp,
                                modifier = Modifier.testTag("close_furnace_button")
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))

                            // Classic Furnace Smelting Row
                            Row(
                                modifier = Modifier.width(gridWidth),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    ItemSlotCell(
                                        stack = furnaceState.input,
                                        slotSize = slotSize,
                                        isSelected = selected == FurnaceSelection(FurnaceSourceType.INPUT),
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
                                        onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.FUEL)) },
                                        modifier = Modifier.testTag("furnace_fuel_slot")
                                    )
                                }

                                Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 16.dp else 24.dp))

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    MinecraftBlockyArrow(
                                        progress = furnaceState.cookRatio,
                                        fillColor = Color.White,
                                        modifier = Modifier.size(
                                            width = if (slotSize < 32.dp) 28.dp else 38.dp,
                                            height = if (slotSize < 32.dp) 18.dp else 22.dp
                                        )
                                    )
                                    if (furnaceState.cookRatio > 0f) {
                                        Text(
                                            text = "${(furnaceState.cookRatio * 100).toInt()}%",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = McHeaderText
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(if (slotSize < 32.dp) 16.dp else 24.dp))

                                ItemSlotCell(
                                    stack = furnaceState.output,
                                    slotSize = slotSize + 6.dp,
                                    isSelected = !furnaceState.output.isEmpty,
                                    highlightColor = McColors.EmeraldGlow,
                                    backgroundTint = if (!furnaceState.output.isEmpty) Color(0xFF23421D) else McColors.SlotBg,
                                    onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.OUTPUT)) },
                                    modifier = Modifier.testTag("furnace_output_slot")
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "Inventory",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = McHeaderText,
                                modifier = Modifier
                                    .width(gridWidth)
                                    .padding(bottom = 2.dp)
                            )

                            Column {
                                for (r in 0 until 3) {
                                    Row {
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

                            Spacer(modifier = Modifier.height(6.dp))

                            Row {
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
