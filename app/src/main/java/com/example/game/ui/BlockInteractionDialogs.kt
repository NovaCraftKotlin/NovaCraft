package com.example.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.graphics.Color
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
 * Shared compact Minecraft ItemSlot cell showing an IsometricBlockIcon and optional stack count.
 */
@Composable
fun ItemSlotCell(
    stack: ItemStack,
    slotSize: Dp,
    isSelected: Boolean = false,
    highlightColor: Color = Color(0xFF00E5FF),
    slotNumberText: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) highlightColor else McColors.SlotShadow
    val iconSize = (slotSize * 0.72f).coerceIn(18.dp, 42.dp)

    Box(
        modifier = modifier
            .size(slotSize)
            .background(borderColor)
            .padding(if (isSelected) 2.dp else 1.5.dp)
            .background(Color(0xFF7B7B7B))
            .clickable(onClick = onClick),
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
                        .background(Color(0x88000000))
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

private enum class ChestTargetType { CHEST, MAIN, HOTBAR }

private data class ChestSelection(
    val type: ChestTargetType,
    val index: Int
)

/**
 * Authentic Minecraft Chest GUI (27-slot Chest + 27-slot Player Backpack + 9-slot Hotbar).
 * Tapping a slot selects it, tapping another slot swaps or merges stacks cleanly.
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
                .safeDrawingPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            MinecraftBeveledPanel(
                darkTheme = false,
                borderWidth = 2.dp,
                bevelWidth = 2.5.dp,
                contentPadding = 8.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("chest_dialog")
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val gap = 3.dp
                    val rawSlot = min((maxWidth - gap * 8) / 9f, (maxHeight - 88.dp) / 7f)
                    val slotSize = rawSlot.coerceIn(26.dp, 56.dp)

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IsometricBlockIcon(block = BlockType.CHEST, size = 22.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Chest ($chestX, $chestY, $chestZ)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 32.dp,
                                modifier = Modifier.testTag("close_chest_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // 27-slot Chest section
                            MinecraftInsetBox(
                                backgroundColor = McColors.SlotBg,
                                bevelWidth = 1.5.dp,
                                modifier = Modifier.padding(2.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(gap),
                                    modifier = Modifier.padding(2.dp)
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

                            Text(
                                text = "Inventory (Tap slot to move/stack)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = McColors.TextDarkMuted,
                                maxLines = 1
                            )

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

                            Spacer(modifier = Modifier.height(2.dp))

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
 * Authentic Minecraft 3x3 Crafting Table GUI with interactive 3x3 Grid, Result slot,
 * Recipe Book quick-fill panel, and full Player Inventory + Hotbar.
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
    var showRecipeBook by remember { mutableStateOf(true) }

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
        // Moving from inventory INTO an empty crafting grid cell places 1 item for easy pattern building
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

        // Consume 1 item from each occupied crafting slot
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
        // First return any existing grid items back to inventory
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
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            MinecraftBeveledPanel(
                darkTheme = false,
                borderWidth = 2.dp,
                bevelWidth = 2.5.dp,
                contentPadding = 6.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("crafting_table_dialog")
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Optional Left Recipe Book Panel
                    if (showRecipeBook) {
                        Column(
                            modifier = Modifier
                                .width(168.dp)
                                .fillMaxHeight()
                                .background(Color(0xFFAFAFAF))
                                .padding(4.dp)
                        ) {
                            Text(
                                text = "Recipe Book",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextDark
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
                                            .background(if (canCraft) Color(0xFF8FB87E) else Color(0xFF8B8B8B))
                                            .clickable(enabled = canCraft) { handleQuickFillRecipe(recipe) }
                                            .padding(horizontal = 5.dp, vertical = 4.dp)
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
                                                    color = McColors.TextDarkMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(McColors.OuterBorder)
                        )
                    }

                    // Main Crafting + Inventory Pane
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IsometricBlockIcon(block = BlockType.CRAFTING_TABLE, size = 20.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Crafting",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextDark,
                                modifier = Modifier.weight(1f)
                            )
                            MinecraftButton(
                                text = if (showRecipeBook) "Hide Book" else "Recipes",
                                style = McButtonStyle.STONE,
                                fontSize = 11.sp,
                                onClick = { showRecipeBook = !showRecipeBook }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            MinecraftCloseButton(
                                onClick = { handleClose() },
                                visualSize = 30.dp,
                                modifier = Modifier.testTag("close_crafting_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            val gap = 3.dp
                            val rawSlot = min((maxWidth - gap * 8) / 9f, (maxHeight - 78.dp) / 7f)
                            val slotSize = rawSlot.coerceIn(26.dp, 52.dp)

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 3x3 Crafting Grid + Arrow + Output Slot
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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

                                    Text(
                                        text = "➜",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = McColors.TextDark
                                    )

                                    ItemSlotCell(
                                        stack = matchedRecipe?.result ?: ItemStack.EMPTY,
                                        slotSize = slotSize + 6.dp,
                                        isSelected = matchedRecipe != null,
                                        highlightColor = McColors.GreenBase,
                                        onClick = { handleCraftResultClick() },
                                        modifier = Modifier.testTag("craft_result_slot")
                                    )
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
 * animated flame & progress indicators, and Player Inventory + Hotbar.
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

        // Quick-take Output straight to inventory when tapped with no selection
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

        // Cannot manually insert items into Furnace Output slot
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
                .safeDrawingPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            MinecraftBeveledPanel(
                darkTheme = false,
                borderWidth = 2.dp,
                bevelWidth = 2.5.dp,
                contentPadding = 8.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("furnace_dialog")
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val gap = 3.dp
                    val rawSlot = min((maxWidth - gap * 8) / 9f, (maxHeight - 88.dp) / 7f)
                    val slotSize = rawSlot.coerceIn(26.dp, 54.dp)

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IsometricBlockIcon(
                                block = if (furnaceState.isBurning) BlockType.FURNACE_LIT else BlockType.FURNACE,
                                size = 22.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Furnace (Smelt Ores, Sand, Logs, Cobble)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = McColors.TextDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            MinecraftCloseButton(
                                onClick = onDismiss,
                                visualSize = 32.dp,
                                modifier = Modifier.testTag("close_furnace_button")
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // Top Smelting Station
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Ingredient", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = McColors.TextDarkMuted)
                                    ItemSlotCell(
                                        stack = furnaceState.input,
                                        slotSize = slotSize,
                                        isSelected = selected == FurnaceSelection(FurnaceSourceType.INPUT),
                                        onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.INPUT)) },
                                        modifier = Modifier.testTag("furnace_input_slot")
                                    )

                                    // Flame burn bar
                                    Box(
                                        modifier = Modifier
                                            .width(slotSize)
                                            .height(10.dp)
                                            .background(McColors.DarkInsetBg)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(furnaceState.burnRatio)
                                                .fillMaxHeight()
                                                .background(Color(0xFFFF6D1A))
                                        )
                                    }

                                    ItemSlotCell(
                                        stack = furnaceState.fuel,
                                        slotSize = slotSize,
                                        isSelected = selected == FurnaceSelection(FurnaceSourceType.FUEL),
                                        onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.FUEL)) },
                                        modifier = Modifier.testTag("furnace_fuel_slot")
                                    )
                                    Text("Fuel", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = McColors.TextDarkMuted)
                                }

                                // Cook progress bar arrow
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(14.dp)
                                            .background(McColors.DarkInsetBg)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(furnaceState.cookRatio)
                                                .fillMaxHeight()
                                                .background(Color(0xFF66D148))
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (furnaceState.isBurning) "Smelting..." else "Idle",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = McColors.TextDarkMuted
                                    )
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Result", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = McColors.TextDarkMuted)
                                    ItemSlotCell(
                                        stack = furnaceState.output,
                                        slotSize = slotSize + 6.dp,
                                        isSelected = selected == FurnaceSelection(FurnaceSourceType.OUTPUT),
                                        highlightColor = McColors.GreenBase,
                                        onClick = { handleSlotClick(FurnaceSelection(FurnaceSourceType.OUTPUT)) },
                                        modifier = Modifier.testTag("furnace_output_slot")
                                    )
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
