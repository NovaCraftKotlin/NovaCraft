package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.game.engine.BlockType
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.GameSound
import com.example.game.engine.GameSoundEngine
import com.example.game.engine.InventoryHelper
import com.example.game.engine.ItemStack
import kotlin.math.roundToInt

enum class CreativeGroup(val label: String, val iconBlock: BlockType) {
    CONSTRUCTION("Building Blocks", BlockType.BRICK),
    NATURE("Natural Blocks", BlockType.GRASS),
    ITEMS("Tools & Redstone", BlockType.DIAMOND_SWORD),
    SEARCH("Search Items", BlockType.GLASS),
    INVENTORY("Inventory", BlockType.CHEST)
}

sealed class InventorySlotRef {
    data class Main(val index: Int) : InventorySlotRef()
    data class Hotbar(val index: Int) : InventorySlotRef()
    data class Craft2x2(val index: Int) : InventorySlotRef()
}

private data class DragSession(
    val block: BlockType,
    val sourceSlot: InventorySlotRef?,
    val rootPosition: Offset
)

/**
 * Modern Minecraft Bedrock "Ore UI" (1.21+) Creative & Survival Inventory GUI.
 * All 5 tabs (including Inventory & 2x2 Crafting) share one crisp dark architectural Ore UI palette.
 */
@Composable
fun CreativeInventoryDialog(
    hotbarSlots: List<ItemStack>,
    mainInventorySlots: List<ItemStack>,
    selectedHotbarIndex: Int,
    skinBitmap: Bitmap,
    skinRevision: Int,
    playerName: String = "Player1",
    onSelectHotbarIndex: (Int) -> Unit,
    onAssignBlockToSlot: (Int, BlockType) -> Unit,
    onUpdateInventory: (List<ItemStack>, List<ItemStack>) -> Unit,
    onAssignCatalogToSlotRef: (InventorySlotRef, BlockType) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf(CreativeGroup.CONSTRUCTION) }
    var activeSlot by remember { mutableIntStateOf(selectedHotbarIndex) }
    var pendingSwapSource by remember { mutableStateOf<InventorySlotRef?>(null) }
    var craftSlots by remember { mutableStateOf(List(4) { ItemStack.EMPTY }) }
    var placeSingleMode by remember { mutableStateOf(false) }
    var inspectedBlock by remember {
        mutableStateOf(
            hotbarSlots.getOrElse(selectedHotbarIndex) { ItemStack.EMPTY }
                .takeIf { !it.isEmpty }?.type
        )
    }

    val latestHotbar by rememberUpdatedState(hotbarSlots)
    val latestMain by rememberUpdatedState(mainInventorySlots)
    val latestCraft by rememberUpdatedState(craftSlots)
    val latestUpdateInventory by rememberUpdatedState(onUpdateInventory)

    val craftFlushed = remember { booleanArrayOf(false) }

    fun flushCraftSlotsToInventory() {
        if (craftFlushed[0]) return
        val leftover = latestCraft
        if (leftover.all { it.isEmpty }) {
            craftFlushed[0] = true
            return
        }
        val nextHotbar = latestHotbar.toMutableList()
        val nextMain = latestMain.toMutableList()
        val remaining = MutableList(4) { ItemStack.EMPTY }
        for (i in leftover.indices) {
            val stack = leftover[i]
            if (!stack.isEmpty) {
                if (InventoryHelper.canFitStack(nextHotbar, nextMain, stack)) {
                    InventoryHelper.addStack(nextHotbar, nextMain, stack)
                } else {
                    remaining[i] = stack
                }
            }
        }
        craftFlushed[0] = true
        craftSlots = remaining
        latestUpdateInventory(nextHotbar, nextMain)
    }

    DisposableEffect(Unit) {
        onDispose {
            flushCraftSlotsToInventory()
        }
    }

    val matched2x2Recipe = remember(craftSlots) {
        CraftingRecipes.findMatch(craftSlots, gridDim = 2)
    }

    fun getSlot(
        ref: InventorySlotRef,
        hotbar: List<ItemStack>,
        main: List<ItemStack>,
        craft: List<ItemStack>
    ): ItemStack = when (ref) {
        is InventorySlotRef.Hotbar -> hotbar.getOrElse(ref.index) { ItemStack.EMPTY }
        is InventorySlotRef.Main -> main.getOrElse(ref.index) { ItemStack.EMPTY }
        is InventorySlotRef.Craft2x2 -> craft.getOrElse(ref.index) { ItemStack.EMPTY }
    }

    fun clearSlot(ref: InventorySlotRef) {
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        val nextCraft = craftSlots.toMutableList()
        when (ref) {
            is InventorySlotRef.Hotbar -> if (ref.index in nextHotbar.indices) nextHotbar[ref.index] = ItemStack.EMPTY
            is InventorySlotRef.Main -> if (ref.index in nextMain.indices) nextMain[ref.index] = ItemStack.EMPTY
            is InventorySlotRef.Craft2x2 -> if (ref.index in nextCraft.indices) nextCraft[ref.index] = ItemStack.EMPTY
        }
        craftSlots = nextCraft
        onUpdateInventory(nextHotbar, nextMain)
    }

    fun transferSlots(fromRef: InventorySlotRef, toRef: InventorySlotRef, singleUnit: Boolean = false) {
        if (fromRef == toRef) return
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        val nextCraft = craftSlots.toMutableList()

        fun writeSlot(ref: InventorySlotRef, stack: ItemStack) {
            val norm = stack.normalized()
            when (ref) {
                is InventorySlotRef.Hotbar -> if (ref.index in nextHotbar.indices) nextHotbar[ref.index] = norm
                is InventorySlotRef.Main -> if (ref.index in nextMain.indices) nextMain[ref.index] = norm
                is InventorySlotRef.Craft2x2 -> if (ref.index in nextCraft.indices) nextCraft[ref.index] = norm
            }
        }

        val fromStack = getSlot(fromRef, nextHotbar, nextMain, nextCraft)
        val toStack = getSlot(toRef, nextHotbar, nextMain, nextCraft)
        if (fromStack.isEmpty) return

        val wantSingle = singleUnit && toRef is InventorySlotRef.Craft2x2 &&
            (toStack.isEmpty || (toStack.type == fromStack.type && toStack.count < toStack.type.maxStackSize))

        if (wantSingle) {
            val dur = if (fromStack.type.maxDurability > 0) fromStack.durability else 0
            val added = if (toStack.isEmpty) ItemStack(fromStack.type, 1, dur) else toStack.copy(count = toStack.count + 1)
            writeSlot(toRef, added)
            val rem = fromStack.count - 1
            writeSlot(fromRef, if (rem <= 0) ItemStack.EMPTY else fromStack.copy(count = rem))
        } else if (!toStack.isEmpty && fromStack.type == toStack.type && toStack.count < toStack.type.maxStackSize) {
            val space = toStack.type.maxStackSize - toStack.count
            val move = minOf(space, fromStack.count)
            writeSlot(toRef, toStack.copy(count = toStack.count + move))
            val rem = fromStack.count - move
            writeSlot(fromRef, if (rem <= 0) ItemStack.EMPTY else fromStack.copy(count = rem))
        } else {
            writeSlot(fromRef, toStack)
            writeSlot(toRef, fromStack)
        }

        craftSlots = nextCraft
        onUpdateInventory(nextHotbar, nextMain)
    }

    fun craftFrom2x2Result() {
        val recipe = matched2x2Recipe ?: return
        val nextHotbar = hotbarSlots.toMutableList()
        val nextMain = mainInventorySlots.toMutableList()
        // Prevent partial fit from discarding ingredients
        if (!InventoryHelper.canFitStack(nextHotbar, nextMain, recipe.result)) return
        InventoryHelper.addStack(nextHotbar, nextMain, recipe.result.copy())

        val nextCraft = craftSlots.map { stack ->
            if (stack.isEmpty) ItemStack.EMPTY
            else if (stack.count <= 1) ItemStack.EMPTY
            else stack.copy(count = stack.count - 1)
        }
        craftSlots = nextCraft
        onUpdateInventory(nextHotbar, nextMain)
        GameSoundEngine.play(GameSound.CRAFT_SUCCESS)
    }

    // Drag-and-drop coordinates tracking
    var previewOverlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val slotRects = remember { mutableStateMapOf<InventorySlotRef, Rect>() }
    var trashRect by remember { mutableStateOf<Rect?>(null) }
    var dragSession by remember { mutableStateOf<DragSession?>(null) }

    val allBlocks = BlockType.CREATIVE_INVENTORY

    val filteredBlocks = remember(searchQuery, selectedGroup) {
        allBlocks.filter { block ->
            val matchesGroup = when (selectedGroup) {
                CreativeGroup.INVENTORY -> false
                CreativeGroup.SEARCH -> true
                CreativeGroup.CONSTRUCTION -> block in listOf(
                    BlockType.STONE, BlockType.COBBLESTONE, BlockType.STONE_BRICKS, BlockType.BRICK,
                    BlockType.WOOD_PLANKS, BlockType.BIRCH_PLANKS, BlockType.SPRUCE_PLANKS, BlockType.DARK_OAK_PLANKS,
                    BlockType.GLASS, BlockType.BOOKSHELF, BlockType.IRON_BLOCK, BlockType.GOLD_BLOCK, BlockType.DIAMOND_BLOCK,
                    BlockType.OAK_DOOR, BlockType.OAK_TRAPDOOR, BlockType.OAK_FENCE, BlockType.OAK_FENCE_GATE
                )
                CreativeGroup.NATURE -> block in listOf(
                    BlockType.GRASS, BlockType.DIRT, BlockType.SAND, BlockType.WATER,
                    BlockType.OAK_WOOD, BlockType.OAK_LEAVES,
                    BlockType.BIRCH_LOG, BlockType.BIRCH_LEAVES,
                    BlockType.SPRUCE_LOG, BlockType.SPRUCE_LEAVES,
                    BlockType.DARK_OAK_LOG, BlockType.DARK_OAK_LEAVES,
                    BlockType.COAL_ORE, BlockType.IRON_ORE, BlockType.GOLD_ORE, BlockType.DIAMOND_ORE,
                    BlockType.COW_SPAWN_EGG
                )
                CreativeGroup.ITEMS -> block in listOf(
                    BlockType.CHEST, BlockType.CRAFTING_TABLE, BlockType.FURNACE, BlockType.GLOWSTONE, BlockType.TORCH,
                    BlockType.OAK_DOOR, BlockType.OAK_TRAPDOOR, BlockType.OAK_FENCE, BlockType.OAK_FENCE_GATE,
                    BlockType.REDSTONE, BlockType.REDSTONE_TORCH, BlockType.LEVER, BlockType.STONE_BUTTON, BlockType.PRESSURE_PLATE,
                    BlockType.REPEATER, BlockType.REDSTONE_LAMP, BlockType.PISTON, BlockType.STICKY_PISTON,
                    BlockType.REDSTONE_BLOCK, BlockType.TNT,
                    BlockType.STICK, BlockType.COAL, BlockType.IRON_INGOT, BlockType.GOLD_INGOT, BlockType.DIAMOND,
                    BlockType.SLIMEBALL, BlockType.GUNPOWDER,
                    BlockType.WOODEN_PICKAXE, BlockType.STONE_PICKAXE, BlockType.GOLDEN_PICKAXE, BlockType.IRON_PICKAXE, BlockType.DIAMOND_PICKAXE,
                    BlockType.WOODEN_SWORD, BlockType.STONE_SWORD, BlockType.GOLDEN_SWORD, BlockType.IRON_SWORD, BlockType.DIAMOND_SWORD,
                    BlockType.FLINT_AND_STEEL,
                    BlockType.APPLE,
                    BlockType.COW_SPAWN_EGG
                )
            }
            val matchesSearch = searchQuery.isBlank() || block.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchesGroup && matchesSearch
        }
    }

    fun findHoveredSlot(rootPos: Offset): InventorySlotRef? {
        for ((ref, rect) in slotRects) {
            if (rect.contains(rootPos)) return ref
        }
        return null
    }

    val hoveredSlot = dragSession?.let { findHoveredSlot(it.rootPosition) }
    val isHoveringTrash = dragSession?.let { trashRect?.contains(it.rootPosition) == true } ?: false

    Dialog(
        onDismissRequest = {
            flushCraftSlotsToInventory()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x990A0A0C))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                val tabHeight = (maxHeight * 0.13f).coerceIn(48.dp, 54.dp)
                val catalogAndHotbarAvail = (maxHeight - tabHeight - 96.dp).coerceAtLeast(110.dp)
                val slotByWidth = ((maxWidth - 44.dp) / 10.3f).coerceAtLeast(24.dp)
                val slotByHeight = (catalogAndHotbarAvail / 3.45f).coerceAtLeast(28.dp)
                val slotSize = min(slotByWidth, slotByHeight).coerceAtMost(58.dp)
                val gridWidth = slotSize * 9f
                val hotbarRowWidth = gridWidth + slotSize + 6.dp
                val dialogWidth = min(maxWidth, (hotbarRowWidth + 32.dp).coerceAtLeast(310.dp))

                Column(
                    modifier = Modifier
                        .width(dialogWidth)
                        .fillMaxHeight()
                        .testTag("creative_inventory_dialog"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 1. Classic protruding Minecraft top tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        val orderedTabs = listOf(
                            CreativeGroup.CONSTRUCTION,
                            CreativeGroup.NATURE,
                            CreativeGroup.ITEMS,
                            CreativeGroup.SEARCH
                        )
                        for (group in orderedTabs) {
                            MinecraftTopTab(
                                group = group,
                                selected = selectedGroup == group,
                                height = tabHeight,
                                onClick = {
                                    if (selectedGroup == CreativeGroup.INVENTORY) {
                                        flushCraftSlotsToInventory()
                                    }
                                    slotRects.keys.filterIsInstance<InventorySlotRef.Main>().forEach { slotRects.remove(it) }
                                    slotRects.keys.filterIsInstance<InventorySlotRef.Craft2x2>().forEach { slotRects.remove(it) }
                                    selectedGroup = group
                                    pendingSwapSource = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("group_tab_${group.name.lowercase()}")
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        MinecraftTopTab(
                            group = CreativeGroup.INVENTORY,
                            selected = selectedGroup == CreativeGroup.INVENTORY,
                            height = tabHeight,
                            onClick = {
                                selectedGroup = CreativeGroup.INVENTORY
                                pendingSwapSource = null
                            },
                            modifier = Modifier
                                .weight(1.05f)
                                .testTag("group_tab_${CreativeGroup.INVENTORY.name.lowercase()}")
                        )
                    }

                    // 2. Unified Modern Ore UI dark beveled panel for ALL tabs
                    MinecraftBeveledPanel(
                        darkTheme = false,
                        borderWidth = 2.dp,
                        bevelWidth = 2.dp,
                        contentPadding = 8.dp,
                        accentTopBarColor = McColors.EmeraldGlow,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Ore UI Header / Search & Close Strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MinecraftShadowText(
                                    text = selectedGroup.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    color = McColors.TextLight,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                if (selectedGroup == CreativeGroup.INVENTORY) {
                                    Spacer(modifier = Modifier.weight(1f))
                                    // Ore UI toggle button for 1x / Stack placement
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .background(McColors.OuterBorder)
                                            .padding(1.5.dp)
                                            .background(
                                                if (placeSingleMode) McColors.GreenBase else McColors.DarkBtnBase
                                            )
                                            .clickable { placeSingleMode = !placeSingleMode }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                            .testTag("inventory_single_mode_toggle"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (placeSingleMode) "Place: 1x" else "Place: Stack",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFamily = FontFamily.Monospace,
                                            color = McColors.TextLight,
                                            maxLines = 1
                                        )
                                    }
                                } else {
                                    MinecraftInsetBox(
                                        backgroundColor = McColors.DarkInsetBg,
                                        bevelWidth = 1.5.dp,
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = "Search",
                                                tint = McColors.TextMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Box(modifier = Modifier.weight(1f)) {
                                                if (searchQuery.isEmpty()) {
                                                    Text(
                                                        text = "Search...",
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = Color(0xFF838792),
                                                        maxLines = 1
                                                    )
                                                }
                                                BasicTextField(
                                                    value = searchQuery,
                                                    onValueChange = { searchQuery = it },
                                                    singleLine = true,
                                                    textStyle = TextStyle(
                                                        color = Color.White,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        fontFamily = FontFamily.Monospace
                                                    ),
                                                    cursorBrush = SolidColor(McColors.SplashYellow),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("inventory_search_input")
                                                )
                                            }
                                            if (searchQuery.isNotEmpty()) {
                                                Icon(
                                                    imageVector = Icons.Default.Clear,
                                                    contentDescription = "Clear search",
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .size(16.dp)
                                                        .clickable { searchQuery = "" }
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(6.dp))

                                MinecraftCloseButton(
                                    onClick = {
                                        flushCraftSlotsToInventory()
                                        onDismiss()
                                    },
                                    visualSize = 30.dp,
                                    modifier = Modifier.testTag("close_inventory_button")
                                )
                            }

                            Spacer(modifier = Modifier.height(5.dp))

                            // Main Workspace Area
                            if (selectedGroup == CreativeGroup.INVENTORY) {
                                // Authentic classic Survival Inventory layout:
                                // Top: Black Character Box (left) + 2x2 Crafting -> Result (right)
                                // Bottom: 3x9 Backpack Grid
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    val isWide = maxWidth >= 460.dp
                                    val compactInv = maxHeight < 210.dp

                                    if (isWide) {
                                        val charBoxWidth = (maxWidth * 0.28f).coerceIn(112.dp, 180.dp)
                                        val rightAvailWidth = (maxWidth - charBoxWidth - 18.dp).coerceAtLeast(210.dp)
                                        val invSlotByW = (rightAvailWidth / 9.2f).coerceAtLeast(22.dp)
                                        val invSlotByH = ((maxHeight - 28.dp) / 5.1f).coerceAtLeast(22.dp)
                                        val invSlotSize = min(invSlotByW, invSlotByH).coerceAtMost(46.dp)
                                        val craftSlotSize = (invSlotSize * 0.94f).coerceIn(24.dp, 42.dp)
                                        val modelH = (maxHeight - 48.dp).coerceIn(88.dp, 196.dp)
                                        val modelW = (charBoxWidth - 14.dp).coerceIn(72.dp, 140.dp)

                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            ClassicInventoryCharacterBox(
                                                playerName = playerName,
                                                skinBitmap = skinBitmap,
                                                skinRevision = skinRevision,
                                                modelWidth = modelW,
                                                modelHeight = modelH,
                                                modifier = Modifier
                                                    .width(charBoxWidth)
                                                    .fillMaxHeight()
                                            )

                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .verticalScroll(rememberScrollState()),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                                            ) {
                                                PersonalCrafting2x2Panel(
                                                    craftSlots = craftSlots,
                                                    matchedRecipe = matched2x2Recipe,
                                                    slotSize = craftSlotSize,
                                                    compact = compactInv,
                                                    pendingSwapSource = pendingSwapSource,
                                                    hoveredSlot = hoveredSlot,
                                                    dragSourceSlot = dragSession?.sourceSlot,
                                                    onBoundsChanged = { ref, rect -> slotRects[ref] = rect },
                                                    onCraftSlotTap = { ref, stack ->
                                                        if (!stack.isEmpty) inspectedBlock = stack.type
                                                        val prev = pendingSwapSource
                                                        if (prev == null) {
                                                            if (!stack.isEmpty) pendingSwapSource = ref
                                                        } else {
                                                            if (prev != ref) transferSlots(prev, ref, placeSingleMode)
                                                            pendingSwapSource = null
                                                        }
                                                    },
                                                    onDragStart = { ref, block, startRoot ->
                                                        pendingSwapSource = null
                                                        inspectedBlock = block
                                                        dragSession = DragSession(block, ref, startRoot)
                                                    },
                                                    onDragMove = { newRootPos ->
                                                        dragSession = dragSession?.copy(rootPosition = newRootPos)
                                                    },
                                                    onDragEnd = { ref ->
                                                        val activeDrag = dragSession
                                                        if (activeDrag != null) {
                                                            if (trashRect?.contains(activeDrag.rootPosition) == true) {
                                                                clearSlot(ref)
                                                            } else {
                                                                val target = findHoveredSlot(activeDrag.rootPosition)
                                                                if (target != null && target != ref) {
                                                                    transferSlots(ref, target, placeSingleMode)
                                                                }
                                                            }
                                                        }
                                                        dragSession = null
                                                    },
                                                    onCraftOutputTap = { craftFrom2x2Result() },
                                                    onClearCraft = { flushCraftSlotsToInventory() }
                                                )

                                                Column(
                                                    horizontalAlignment = Alignment.Start,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = "Backpack",
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Black,
                                                        fontFamily = FontFamily.Monospace,
                                                        color = McColors.TextMuted
                                                    )
                                                    Backpack3x9Grid(
                                                        mainInventorySlots = mainInventorySlots,
                                                        slotSize = invSlotSize,
                                                        pendingSwapSource = pendingSwapSource,
                                                        hoveredSlot = hoveredSlot,
                                                        dragSourceSlot = dragSession?.sourceSlot,
                                                        onBoundsChanged = { ref, rect -> slotRects[ref] = rect },
                                                        onSlotTap = { ref, stack ->
                                                            if (!stack.isEmpty) inspectedBlock = stack.type
                                                            val prev = pendingSwapSource
                                                            if (prev == null) {
                                                                if (!stack.isEmpty) pendingSwapSource = ref
                                                            } else {
                                                                if (prev != ref) transferSlots(prev, ref, placeSingleMode)
                                                                pendingSwapSource = null
                                                            }
                                                        },
                                                        onDragStart = { ref, block, startRoot ->
                                                            pendingSwapSource = null
                                                            inspectedBlock = block
                                                            dragSession = DragSession(block, ref, startRoot)
                                                        },
                                                        onDragMove = { newRootPos ->
                                                            dragSession = dragSession?.copy(rootPosition = newRootPos)
                                                        },
                                                        onDragEnd = { ref ->
                                                            val activeDrag = dragSession
                                                            if (activeDrag != null) {
                                                                if (trashRect?.contains(activeDrag.rootPosition) == true) {
                                                                    clearSlot(ref)
                                                                } else {
                                                                    val target = findHoveredSlot(activeDrag.rootPosition)
                                                                    if (target != null && target != ref) {
                                                                        transferSlots(ref, target, placeSingleMode)
                                                                    }
                                                                }
                                                            }
                                                            dragSession = null
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        // Narrow Portrait Classic Minecraft Layout
                                        val invSlotByWidth = ((maxWidth - 12.dp) / 9.2f).coerceAtLeast(22.dp)
                                        val invSlotByHeight = ((maxHeight - 24.dp) / 4.8f).coerceAtLeast(24.dp)
                                        val invSlotSize = min(invSlotByWidth, invSlotByHeight).coerceAtMost(48.dp)
                                        val craftSlotSize = (invSlotSize * 0.94f).coerceIn(26.dp, 44.dp)
                                        val modelH = (craftSlotSize * 2.4f).coerceIn(82.dp, 150.dp)
                                        val modelW = (modelH * 0.65f).coerceIn(62.dp, 110.dp)

                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState()),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ClassicInventoryCharacterBox(
                                                    playerName = playerName,
                                                    skinBitmap = skinBitmap,
                                                    skinRevision = skinRevision,
                                                    modelWidth = modelW,
                                                    modelHeight = modelH,
                                                    modifier = Modifier
                                                        .weight(0.95f)
                                                        .height(modelH + 34.dp)
                                                )

                                                Box(
                                                    modifier = Modifier.weight(1.15f),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    PersonalCrafting2x2Panel(
                                                        craftSlots = craftSlots,
                                                        matchedRecipe = matched2x2Recipe,
                                                        slotSize = craftSlotSize,
                                                        compact = compactInv,
                                                        pendingSwapSource = pendingSwapSource,
                                                        hoveredSlot = hoveredSlot,
                                                        dragSourceSlot = dragSession?.sourceSlot,
                                                        onBoundsChanged = { ref, rect -> slotRects[ref] = rect },
                                                        onCraftSlotTap = { ref, stack ->
                                                            if (!stack.isEmpty) inspectedBlock = stack.type
                                                            val prev = pendingSwapSource
                                                            if (prev == null) {
                                                                if (!stack.isEmpty) pendingSwapSource = ref
                                                            } else {
                                                                if (prev != ref) transferSlots(prev, ref, placeSingleMode)
                                                                pendingSwapSource = null
                                                            }
                                                        },
                                                        onDragStart = { ref, block, startRoot ->
                                                            pendingSwapSource = null
                                                            inspectedBlock = block
                                                            dragSession = DragSession(block, ref, startRoot)
                                                        },
                                                        onDragMove = { newRootPos ->
                                                            dragSession = dragSession?.copy(rootPosition = newRootPos)
                                                        },
                                                        onDragEnd = { ref ->
                                                            val activeDrag = dragSession
                                                            if (activeDrag != null) {
                                                                if (trashRect?.contains(activeDrag.rootPosition) == true) {
                                                                    clearSlot(ref)
                                                                } else {
                                                                    val target = findHoveredSlot(activeDrag.rootPosition)
                                                                    if (target != null && target != ref) {
                                                                        transferSlots(ref, target, placeSingleMode)
                                                                    }
                                                                }
                                                            }
                                                            dragSession = null
                                                        },
                                                        onCraftOutputTap = { craftFrom2x2Result() },
                                                        onClearCraft = { flushCraftSlotsToInventory() }
                                                    )
                                                }
                                            }

                                            Backpack3x9Grid(
                                                mainInventorySlots = mainInventorySlots,
                                                slotSize = invSlotSize,
                                                pendingSwapSource = pendingSwapSource,
                                                hoveredSlot = hoveredSlot,
                                                dragSourceSlot = dragSession?.sourceSlot,
                                                onBoundsChanged = { ref, rect -> slotRects[ref] = rect },
                                                onSlotTap = { ref, stack ->
                                                    if (!stack.isEmpty) inspectedBlock = stack.type
                                                    val prev = pendingSwapSource
                                                    if (prev == null) {
                                                        if (!stack.isEmpty) pendingSwapSource = ref
                                                    } else {
                                                        if (prev != ref) transferSlots(prev, ref, placeSingleMode)
                                                        pendingSwapSource = null
                                                    }
                                                },
                                                onDragStart = { ref, block, startRoot ->
                                                    pendingSwapSource = null
                                                    inspectedBlock = block
                                                    dragSession = DragSession(block, ref, startRoot)
                                                },
                                                onDragMove = { newRootPos ->
                                                    dragSession = dragSession?.copy(rootPosition = newRootPos)
                                                },
                                                onDragEnd = { ref ->
                                                    val activeDrag = dragSession
                                                    if (activeDrag != null) {
                                                        if (trashRect?.contains(activeDrag.rootPosition) == true) {
                                                            clearSlot(ref)
                                                        } else {
                                                            val target = findHoveredSlot(activeDrag.rootPosition)
                                                            if (target != null && target != ref) {
                                                                transferSlots(ref, target, placeSingleMode)
                                                            }
                                                        }
                                                    }
                                                    dragSession = null
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                // Ore UI 9-column Creative Catalog Grid
                                MinecraftInsetBox(
                                    backgroundColor = McColors.DarkInsetBg,
                                    bevelWidth = 1.5.dp,
                                    contentAlignment = Alignment.TopCenter,
                                    modifier = Modifier
                                        .weight(1f)
                                        .width(gridWidth + 8.dp)
                                ) {
                                    if (filteredBlocks.isEmpty()) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "No matching items",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    } else {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(9),
                                            contentPadding = PaddingValues(2.dp),
                                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                                            verticalArrangement = Arrangement.spacedBy(0.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            items(filteredBlocks) { block ->
                                                CreativeCatalogSlot(
                                                    block = block,
                                                    slotSize = slotSize,
                                                    isInspected = inspectedBlock == block,
                                                    onClick = {
                                                        inspectedBlock = block
                                                        onAssignBlockToSlot(activeSlot, block)
                                                    },
                                                    onDragStart = { startRoot ->
                                                        inspectedBlock = block
                                                        dragSession = DragSession(block, null, startRoot)
                                                    },
                                                    onDragMove = { newRootPos ->
                                                        dragSession = dragSession?.copy(rootPosition = newRootPos)
                                                    },
                                                    onDragEnd = {
                                                        val activeDrag = dragSession
                                                        if (activeDrag != null) {
                                                            val target = findHoveredSlot(activeDrag.rootPosition)
                                                            if (target != null) {
                                                                onAssignCatalogToSlotRef(target, block)
                                                            }
                                                        }
                                                        dragSession = null
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            // Classic Minecraft Purple-Border Item Tooltip Bar
                            val shownBlock = dragSession?.block
                                ?: inspectedBlock
                                ?: hotbarSlots.getOrElse(activeSlot) { ItemStack.EMPTY }.takeIf { !it.isEmpty }?.type
                            MinecraftItemTooltipStrip(
                                block = shownBlock,
                                activeHotbarSlot = activeSlot,
                                modifier = Modifier.width(hotbarRowWidth)
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // 3. Bottom 9-slot Hotbar + Trash Slot
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Row {
                                    for (index in 0 until 9) {
                                        val slotRef = InventorySlotRef.Hotbar(index)
                                        val stack = hotbarSlots.getOrElse(index) { ItemStack.EMPTY }
                                        val block = stack.type
                                        val isHotbarActive = activeSlot == index
                                        val isSwapSelected = pendingSwapSource == slotRef
                                        val isHovered = hoveredSlot == slotRef
                                        val isDraggingThis = dragSession?.sourceSlot == slotRef

                                        DraggableInventorySlot(
                                            stack = stack,
                                            slotRef = slotRef,
                                            slotSize = slotSize,
                                            isSelected = isHotbarActive || isSwapSelected,
                                            highlightColor = if (isSwapSelected) Color(0xFF55FF55) else Color.White,
                                            isHovered = isHovered,
                                            isDimmed = isDraggingThis,
                                            slotNumberText = null,
                                            onBoundsChanged = { rect -> slotRects[slotRef] = rect },
                                            onTap = {
                                                if (!stack.isEmpty) inspectedBlock = stack.type
                                                if (selectedGroup == CreativeGroup.INVENTORY) {
                                                    val prev = pendingSwapSource
                                                    if (prev == null) {
                                                        activeSlot = index
                                                        onSelectHotbarIndex(index)
                                                        if (!stack.isEmpty) pendingSwapSource = slotRef
                                                    } else {
                                                        if (prev != slotRef) transferSlots(prev, slotRef, placeSingleMode)
                                                        pendingSwapSource = null
                                                        activeSlot = index
                                                        onSelectHotbarIndex(index)
                                                    }
                                                } else {
                                                    activeSlot = index
                                                    onSelectHotbarIndex(index)
                                                }
                                            },
                                            onDragStart = { startRoot ->
                                                if (!stack.isEmpty) {
                                                    pendingSwapSource = null
                                                    inspectedBlock = block
                                                    dragSession = DragSession(block, slotRef, startRoot)
                                                }
                                            },
                                            onDragMove = { newRootPos ->
                                                dragSession = dragSession?.copy(rootPosition = newRootPos)
                                            },
                                            onDragEnd = {
                                                val activeDrag = dragSession
                                                if (activeDrag != null) {
                                                    if (trashRect?.contains(activeDrag.rootPosition) == true) {
                                                        clearSlot(slotRef)
                                                    } else {
                                                        val target = findHoveredSlot(activeDrag.rootPosition)
                                                        if (target != null && target != slotRef) {
                                                            transferSlots(slotRef, target, placeSingleMode)
                                                        }
                                                    }
                                                }
                                                dragSession = null
                                            },
                                            modifier = Modifier
                                                .size(slotSize)
                                                .testTag("inventory_hotbar_slot_$index")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(6.dp))

                                // Clear / Destroy Item Slot (Ore UI dark crimson well)
                                MinecraftSlotFrame(
                                    backgroundColor = if (isHoveringTrash) McColors.DangerBase else Color(0xFF3E1D1D),
                                    isHighlighted = isHoveringTrash,
                                    highlightColor = McColors.DangerLight,
                                    modifier = Modifier
                                        .size(slotSize)
                                        .onGloballyPositioned { trashRect = it.boundsInRoot() }
                                        .clickable {
                                            clearSlot(InventorySlotRef.Hotbar(activeSlot))
                                            inspectedBlock = null
                                        }
                                        .testTag("inventory_clear_slot")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Clear selected slot",
                                        tint = Color.White,
                                        modifier = Modifier.size((slotSize * 0.56f).coerceIn(16.dp, 24.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Floating Drag Preview Overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { previewOverlayCoords = it },
                contentAlignment = Alignment.TopStart
            ) {
                val currentDrag = dragSession
                val overlayCoords = previewOverlayCoords
                if (currentDrag != null && overlayCoords != null && overlayCoords.isAttached) {
                    val overlayOrigin = overlayCoords.localToRoot(Offset.Zero)
                    val localOffset = currentDrag.rootPosition - overlayOrigin
                    val dragPreviewDp = 48.dp
                    val previewBoxPx = with(LocalDensity.current) { dragPreviewDp.toPx() }
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (localOffset.x - previewBoxPx / 2f).roundToInt(),
                                    (localOffset.y - previewBoxPx / 2f).roundToInt()
                                )
                            }
                            .size(dragPreviewDp),
                        contentAlignment = Alignment.Center
                    ) {
                        IsometricBlockIcon(block = currentDrag.block, size = 42.dp)
                    }
                }
            }
        }
    }
}

/**
 * Authentic classic Minecraft black recessed character viewport inside the Survival Inventory tab.
 */
@Composable
private fun ClassicInventoryCharacterBox(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    modelWidth: Dp,
    modelHeight: Dp,
    modifier: Modifier = Modifier
) {
    MinecraftInsetBox(
        backgroundColor = Color(0xFF0E1014),
        bevelWidth = 1.5.dp,
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = playerName.ifBlank { "Player1" },
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = McColors.SplashYellow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                MinecraftCharacter3DView(
                    skinBitmap = skinBitmap,
                    skinRevision = skinRevision,
                    width = modelWidth,
                    height = modelHeight,
                    animateIdle = true
                )
            }

            Text(
                text = "Drag to spin",
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFF999999),
                maxLines = 1
            )
        }
    }
}

/**
 * Classic protruding Minecraft top creative/inventory tab seamlessly merging into #C6C6C6 panel.
 */
@Composable
private fun MinecraftTopTab(
    group: CreativeGroup,
    selected: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) McColors.OreSurface else McColors.OreBgDeep
    val topHighlight = if (selected) McColors.EmeraldGlow else Color(0xFF3C3F47)
    val rightShadow = Color(0xFF101114)
    val borderColor = McColors.OuterBorder
    val displayHeight = if (selected) height else (height - 4.dp)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .height(displayHeight)
            .drawBehind {
                val bw = (if (selected) 3.dp else 1.5.dp).toPx()
                val pad = 1.5.dp.toPx()
                drawRect(color = borderColor, topLeft = Offset.Zero, size = Size(size.width, pad))
                drawRect(color = borderColor, topLeft = Offset.Zero, size = Size(pad, size.height))
                drawRect(color = borderColor, topLeft = Offset(size.width - pad, 0f), size = Size(pad, size.height))
                if (!selected) {
                    drawRect(
                        color = borderColor,
                        topLeft = Offset(0f, size.height - pad),
                        size = Size(size.width, pad)
                    )
                }

                drawRect(
                    color = bg,
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - pad * 2, size.height - pad)
                )
                drawRect(color = topHighlight, topLeft = Offset(pad, pad), size = Size(size.width - pad * 2, bw))
                drawRect(
                    color = if (selected) Color(0xFF4C505A) else Color(0xFF2D3036),
                    topLeft = Offset(pad, pad + bw),
                    size = Size(1.5.dp.toPx(), size.height - pad - bw)
                )
                drawRect(color = rightShadow, topLeft = Offset(size.width - pad - 1.5.dp.toPx(), pad), size = Size(1.5.dp.toPx(), size.height - pad))
            }
            .clickable {
                GameSoundEngine.play(GameSound.UI_CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        IsometricBlockIcon(
            block = group.iconBlock,
            size = if (selected) (height * 0.56f).coerceIn(22.dp, 30.dp) else (height * 0.46f).coerceIn(18.dp, 26.dp)
        )
    }
}

/**
 * Classic Minecraft 3D recessed #8B8B8B square slot frame.
 */
@Composable
private fun MinecraftSlotFrame(
    modifier: Modifier = Modifier,
    backgroundColor: Color = McColors.SlotBg,
    isHighlighted: Boolean = false,
    highlightColor: Color = Color.White,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .drawBehind {
                val bw = 1.8.dp.toPx()
                drawRect(color = backgroundColor)
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(size.width, bw))
                drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(bw, size.height))
                drawRect(color = McColors.SlotHighlight, topLeft = Offset(0f, size.height - bw), size = Size(size.width, bw))
                drawRect(color = McColors.SlotHighlight, topLeft = Offset(size.width - bw, 0f), size = Size(bw, size.height))

                if (isHighlighted) {
                    val ring = 2.dp.toPx()
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(size.width, ring))
                    drawRect(color = highlightColor, topLeft = Offset.Zero, size = Size(ring, size.height))
                    drawRect(color = highlightColor, topLeft = Offset(0f, size.height - ring), size = Size(size.width, ring))
                    drawRect(color = highlightColor, topLeft = Offset(size.width - ring, 0f), size = Size(ring, size.height))
                }
            }
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun CreativeCatalogSlot(
    block: BlockType,
    slotSize: Dp,
    isInspected: Boolean,
    onClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(slotSize)
            .onGloballyPositioned { itemCoords = it }
            .pointerInput(block) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        val coords = itemCoords
                        if (coords != null && coords.isAttached) {
                            onDragStart(coords.localToRoot(localOffset))
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val coords = itemCoords
                        if (coords != null && coords.isAttached) {
                            onDragMove(coords.localToRoot(change.position))
                        }
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            }
            .clickable(onClick = onClick)
            .testTag("catalog_item_${block.name.lowercase()}")
    ) {
        MinecraftSlotFrame(
            backgroundColor = if (isInspected) Color(0xFF283924) else McColors.SlotBg,
            isHighlighted = isInspected,
            highlightColor = McColors.EmeraldGlow,
            modifier = Modifier.fillMaxSize()
        ) {
            IsometricBlockIcon(
                block = block,
                size = (slotSize * 0.74f).coerceIn(20.dp, 46.dp)
            )
        }
    }
}

@Composable
private fun MinecraftItemTooltipStrip(
    block: BlockType?,
    activeHotbarSlot: Int,
    modifier: Modifier = Modifier
) {
    val label = if (block != null && block != BlockType.AIR) {
        buildString {
            append(block.displayName)
            when {
                block.isPickaxe -> append(" • Tool")
                block.isSword -> append(" • +${block.meleeDamage.toInt()} Attack")
                block.isFood -> append(" • Food")
            }
        }
    } else {
        "Hotbar Slot ${activeHotbarSlot + 1} • Tap any item to equip"
    }

    Box(
        modifier = modifier
            .background(Color(0xF0100010))
            .drawBehind {
                val b = 1.5.dp.toPx()
                val purple = Color(0xFF5000FF)
                drawRect(color = purple, topLeft = Offset(b, b), size = Size(size.width - b * 2, b))
                drawRect(color = purple, topLeft = Offset(b, size.height - b * 2), size = Size(size.width - b * 2, b))
                drawRect(color = purple, topLeft = Offset(b, b), size = Size(b, size.height - b * 2))
                drawRect(color = purple, topLeft = Offset(size.width - b * 2, b), size = Size(b, size.height - b * 2))
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        MinecraftShadowText(
            text = label,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            color = if (block != null && block != BlockType.AIR) Color.White else Color(0xFFA8A8C0),
            maxLines = 1
        )
    }
}

@Composable
private fun PersonalCrafting2x2Panel(
    craftSlots: List<ItemStack>,
    matchedRecipe: com.example.game.engine.CraftingRecipe?,
    slotSize: Dp,
    compact: Boolean,
    pendingSwapSource: InventorySlotRef?,
    hoveredSlot: InventorySlotRef?,
    dragSourceSlot: InventorySlotRef?,
    onBoundsChanged: (InventorySlotRef, Rect) -> Unit,
    onCraftSlotTap: (InventorySlotRef, ItemStack) -> Unit,
    onDragStart: (InventorySlotRef, BlockType, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (InventorySlotRef) -> Unit,
    onCraftOutputTap: () -> Unit,
    onClearCraft: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Crafting",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                color = McColors.TextLight
            )
            if (craftSlots.any { !it.isEmpty }) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .background(McColors.OuterBorder)
                        .padding(1.dp)
                        .background(McColors.DarkBtnBase)
                        .clickable(onClick = onClearCraft)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                        .testTag("inv_craft_clear_button"),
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column {
                for (r in 0 until 2) {
                    Row {
                        for (c in 0 until 2) {
                            val idx = r * 2 + c
                            val slotRef = InventorySlotRef.Craft2x2(idx)
                            val stack = craftSlots.getOrElse(idx) { ItemStack.EMPTY }

                            DraggableInventorySlot(
                                stack = stack,
                                slotRef = slotRef,
                                slotSize = slotSize,
                                isSelected = pendingSwapSource == slotRef,
                                highlightColor = Color.White,
                                isHovered = hoveredSlot == slotRef,
                                isDimmed = dragSourceSlot == slotRef,
                                slotNumberText = null,
                                onBoundsChanged = { rect -> onBoundsChanged(slotRef, rect) },
                                onTap = { onCraftSlotTap(slotRef, stack) },
                                onDragStart = { startRoot ->
                                    if (!stack.isEmpty) onDragStart(slotRef, stack.type, startRoot)
                                },
                                onDragMove = onDragMove,
                                onDragEnd = { onDragEnd(slotRef) },
                                modifier = Modifier
                                    .size(slotSize)
                                    .testTag("inv_craft_slot_$idx")
                            )
                        }
                    }
                }
            }

            // Classic blocky gray/green crafting arrow
            val arrowColor = if (matchedRecipe != null) McColors.EmeraldGlow else Color(0xFF4B4F5A)
            Canvas(modifier = Modifier.size(width = 22.dp, height = 16.dp)) {
                val shaftH = size.height * 0.38f
                val shaftY = (size.height - shaftH) / 2f
                drawRect(
                    color = arrowColor,
                    topLeft = Offset(0f, shaftY),
                    size = Size(size.width * 0.56f, shaftH)
                )
                val head = Path().apply {
                    moveTo(size.width * 0.52f, 0f)
                    lineTo(size.width, size.height / 2f)
                    lineTo(size.width * 0.52f, size.height)
                    close()
                }
                drawPath(head, color = arrowColor)
            }

            val resultStack = matchedRecipe?.result ?: ItemStack.EMPTY
            val resultSize = (slotSize + 2.dp).coerceAtMost(56.dp)
            MinecraftSlotFrame(
                backgroundColor = if (!resultStack.isEmpty) Color(0xFF23421D) else McColors.SlotBg,
                isHighlighted = !resultStack.isEmpty,
                highlightColor = McColors.EmeraldGlow,
                modifier = Modifier
                    .size(resultSize)
                    .clickable(enabled = !resultStack.isEmpty, onClick = onCraftOutputTap)
                    .testTag("inv_craft_output_slot")
            ) {
                if (!resultStack.isEmpty) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        IsometricBlockIcon(
                            block = resultStack.type,
                            size = (resultSize * 0.74f).coerceIn(20.dp, 46.dp)
                        )
                        if (resultStack.count > 1) {
                            MinecraftShadowText(
                                text = "${resultStack.count}",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = Color.White,
                                shadowColor = Color(0xFF3F3F3F),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 1.dp, bottom = 0.5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Backpack3x9Grid(
    mainInventorySlots: List<ItemStack>,
    slotSize: Dp,
    pendingSwapSource: InventorySlotRef?,
    hoveredSlot: InventorySlotRef?,
    dragSourceSlot: InventorySlotRef?,
    onBoundsChanged: (InventorySlotRef, Rect) -> Unit,
    onSlotTap: (InventorySlotRef, ItemStack) -> Unit,
    onDragStart: (InventorySlotRef, BlockType, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (InventorySlotRef) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        for (row in 0 until 3) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (col in 0 until 9) {
                    val idx = row * 9 + col
                    val slotRef = InventorySlotRef.Main(idx)
                    val stack = mainInventorySlots.getOrElse(idx) { ItemStack.EMPTY }
                    val isSwapSelected = pendingSwapSource == slotRef
                    val isHovered = hoveredSlot == slotRef
                    val isDraggingThis = dragSourceSlot == slotRef

                    DraggableInventorySlot(
                        stack = stack,
                        slotRef = slotRef,
                        slotSize = slotSize,
                        isSelected = isSwapSelected,
                        highlightColor = Color.White,
                        isHovered = isHovered,
                        isDimmed = isDraggingThis,
                        slotNumberText = null,
                        onBoundsChanged = { rect -> onBoundsChanged(slotRef, rect) },
                        onTap = { onSlotTap(slotRef, stack) },
                        onDragStart = { startRoot ->
                            if (!stack.isEmpty) {
                                onDragStart(slotRef, stack.type, startRoot)
                            }
                        },
                        onDragMove = onDragMove,
                        onDragEnd = { onDragEnd(slotRef) },
                        modifier = Modifier
                            .size(slotSize)
                            .testTag("main_inventory_slot_$idx")
                    )
                }
            }
        }
    }
}

@Composable
private fun DraggableInventorySlot(
    stack: ItemStack,
    slotRef: InventorySlotRef,
    slotSize: Dp,
    isSelected: Boolean,
    highlightColor: Color = Color.White,
    isHovered: Boolean,
    isDimmed: Boolean,
    slotNumberText: String?,
    onBoundsChanged: (Rect) -> Unit,
    onTap: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var slotCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val iconSize = (slotSize * 0.74f).coerceIn(20.dp, 46.dp)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                slotCoords = coords
                onBoundsChanged(coords.boundsInRoot())
            }
            .pointerInput(slotRef, stack) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        val coords = slotCoords
                        if (coords != null && coords.isAttached) {
                            onDragStart(coords.localToRoot(localOffset))
                        }
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val coords = slotCoords
                        if (coords != null && coords.isAttached) {
                            onDragMove(coords.localToRoot(change.position))
                        }
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            }
            .clickable(onClick = onTap)
    ) {
        MinecraftSlotFrame(
            backgroundColor = if (isHovered) McColors.SlotHoverBg else McColors.SlotBg,
            isHighlighted = isHovered || isSelected,
            highlightColor = if (isHovered) McColors.GoldAccent else highlightColor,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!stack.isEmpty) {
                    IsometricBlockIcon(
                        block = stack.type,
                        size = iconSize,
                        modifier = Modifier.alpha(if (isDimmed) 0.3f else 1.0f)
                    )
                    if (stack.count > 1 && !isDimmed) {
                        MinecraftShadowText(
                            text = "${stack.count}",
                            fontSize = if (slotSize < 34.dp) 9.sp else 10.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White,
                            shadowColor = Color(0xFF3F3F3F),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 1.dp, bottom = 0.5.dp)
                        )
                    }
                    if (stack.type.maxDurability > 0 && stack.durability < stack.type.maxDurability && !isDimmed) {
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
    }
}
