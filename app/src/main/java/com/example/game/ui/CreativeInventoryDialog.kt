package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
    INVENTORY("Inventory & Craft", BlockType.CHEST)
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
 * NovaCraft Inventory & Creative Catalog Screen:
 * - Protruding category tabs for Construction, Nature, Items, Search, and Modern 3D Inventory Chest
 * - Redesigned modern dark-slate Inventory tab with interactive 3D rotatable character studio,
 *   sleek 2x2 Quick Crafting, 3x9 Backpack, and 9-slot Hotbar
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

    fun flushCraftSlotsToInventory() {
        val leftover = latestCraft
        if (leftover.all { it.isEmpty }) return
        val nextHotbar = latestHotbar.toMutableList()
        val nextMain = latestMain.toMutableList()
        for (stack in leftover) {
            if (!stack.isEmpty) {
                InventoryHelper.addStack(nextHotbar, nextMain, stack)
            }
        }
        craftSlots = List(4) { ItemStack.EMPTY }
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
            val added = if (toStack.isEmpty) ItemStack(fromStack.type, 1) else toStack.copy(count = toStack.count + 1)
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
        if (!InventoryHelper.addStack(nextHotbar, nextMain, recipe.result.copy())) return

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
                val tabHeight = (maxHeight * 0.125f).coerceIn(36.dp, 50.dp)
                // Size slots to fill available width/height generously so the 9-column grid fills the GUI cleanly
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
                    // ==================================================
                    // 1. TOP MINECRAFT PROTRUDING CATEGORY TABS
                    // ==================================================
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
                                        slotRects.keys.filterIsInstance<InventorySlotRef.Main>().forEach { slotRects.remove(it) }
                                        slotRects.keys.filterIsInstance<InventorySlotRef.Craft2x2>().forEach { slotRects.remove(it) }
                                    }
                                    selectedGroup = group
                                    pendingSwapSource = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("group_tab_${group.name.lowercase()}")
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Rightmost classic Survival/Personal Inventory tab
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

                    val isModernChestTab = selectedGroup == CreativeGroup.INVENTORY

                    // ==================================================
                    // 2. INVENTORY WINDOW (MODERN DARK STUDIO FOR CHEST TAB, CLASSIC STONE FOR CATALOG)
                    // ==================================================
                    InventoryWindowShell(
                        modernMode = isModernChestTab,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Top Title / Search & Close Strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isModernChestTab) {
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
                                            text = selectedGroup.label,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFFF1F5F9),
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
                                                text = "3D STUDIO",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp,
                                                color = Color(0xFF38BDF8),
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    // Modern 1x / Stack Pill Toggle
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (placeSingleMode) Color(0xFF059669) else Color(0xFF1E293B)
                                            )
                                            .border(
                                                1.dp,
                                                if (placeSingleMode) Color(0xFF34D399) else Color(0xFF3B4A62),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { placeSingleMode = !placeSingleMode }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                            .testTag("inventory_single_mode_toggle"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (placeSingleMode) "Place: 1x" else "Place: Stack",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                    }
                                } else {
                                    Text(
                                        text = selectedGroup.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF3F3F3F),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )

                                    Spacer(modifier = Modifier.width(8.dp))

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
                                // ----------------------------------------------
                                // MODERN REDESIGNED CHEST INVENTORY TAB
                                // Left: Interactive 3D Character Studio Card
                                // Right: Modern 2x2 Quick Crafting + 3x9 Backpack
                                // ----------------------------------------------
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    val isWideModern = maxWidth >= 460.dp
                                    val compactInv = maxHeight < 210.dp

                                    if (isWideModern) {
                                        val charCardWidth = (maxWidth * 0.30f).coerceIn(124.dp, 196.dp)
                                        val rightAvailWidth = (maxWidth - charCardWidth - 26.dp).coerceAtLeast(210.dp)
                                        val invSlotByW = (rightAvailWidth / 9.4f).coerceAtLeast(22.dp)
                                        val invSlotByH = ((maxHeight - 44.dp) / 5.2f).coerceAtLeast(22.dp)
                                        val invSlotSize = min(invSlotByW, invSlotByH).coerceAtMost(46.dp)
                                        val craftSlotSize = (invSlotSize * 0.94f).coerceIn(24.dp, 42.dp)
                                        val modelH = (maxHeight - 62.dp).coerceIn(88.dp, 200.dp)
                                        val modelW = (charCardWidth - 16.dp).coerceIn(78.dp, 148.dp)

                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Left Hero Card: 3D Rotatable Character Studio
                                            ModernCharacterStudioCard(
                                                playerName = playerName,
                                                skinBitmap = skinBitmap,
                                                skinRevision = skinRevision,
                                                modelWidth = modelW,
                                                modelHeight = modelH,
                                                modifier = Modifier
                                                    .width(charCardWidth)
                                                    .fillMaxHeight()
                                            )

                                            // Right Column: 2x2 Quick Craft + 3x9 Backpack
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .verticalScroll(rememberScrollState()),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                                            ) {
                                                // Modern Quick Craft Card
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color(0xFF1A2232))
                                                        .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(12.dp))
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    PersonalCrafting2x2Panel(
                                                        craftSlots = craftSlots,
                                                        matchedRecipe = matched2x2Recipe,
                                                        slotSize = craftSlotSize,
                                                        compact = compactInv,
                                                        modernStyle = true,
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

                                                // Modern Backpack Container Card
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color(0xFF1A2232))
                                                        .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(12.dp))
                                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Backpack",
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFF94A3B8),
                                                            maxLines = 1
                                                        )
                                                        Text(
                                                            text = "27 Slots",
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = Color(0xFF64748B),
                                                            maxLines = 1
                                                        )
                                                    }
                                                    Backpack3x9Grid(
                                                        mainInventorySlots = mainInventorySlots,
                                                        slotSize = invSlotSize,
                                                        modernStyle = true,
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
                                        // Narrow Portrait Responsive Modern Layout
                                        val invSlotByWidth = ((maxWidth - 20.dp) / 9.4f).coerceAtLeast(22.dp)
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
                                                ModernCharacterStudioCard(
                                                    playerName = playerName,
                                                    skinBitmap = skinBitmap,
                                                    skinRevision = skinRevision,
                                                    modelWidth = modelW,
                                                    modelHeight = modelH,
                                                    modifier = Modifier.weight(0.95f)
                                                )

                                                Box(
                                                    modifier = Modifier
                                                        .weight(1.15f)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color(0xFF1A2232))
                                                        .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(12.dp))
                                                        .padding(8.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    PersonalCrafting2x2Panel(
                                                        craftSlots = craftSlots,
                                                        matchedRecipe = matched2x2Recipe,
                                                        slotSize = craftSlotSize,
                                                        compact = compactInv,
                                                        modernStyle = true,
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

                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color(0xFF1A2232))
                                                    .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(12.dp))
                                                    .padding(6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Backpack3x9Grid(
                                                    mainInventorySlots = mainInventorySlots,
                                                    slotSize = invSlotSize,
                                                    modernStyle = true,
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
                                }
                            } else {
                                // ----------------------------------------------
                                // AUTHENTIC 9-COLUMN SQUARE SLOT CATALOG GRID
                                // ----------------------------------------------
                                MinecraftInsetBox(
                                    backgroundColor = Color(0xFF707070),
                                    bevelWidth = 2.dp,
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

                            // Compact Minecraft Purple-Border Item Tooltip Bar
                            val shownBlock = dragSession?.block
                                ?: inspectedBlock
                                ?: hotbarSlots.getOrElse(activeSlot) { ItemStack.EMPTY }.takeIf { !it.isEmpty }?.type
                            MinecraftItemTooltipStrip(
                                block = shownBlock,
                                activeHotbarSlot = activeSlot,
                                modernStyle = isModernChestTab,
                                modifier = Modifier.width(hotbarRowWidth)
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // ==================================================
                            // 3. BOTTOM 9-SLOT HOTBAR + TRASH SLOT
                            // ==================================================
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(if (isModernChestTab) 2.dp else 0.dp)) {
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
                                            modernStyle = isModernChestTab,
                                            isSelected = isHotbarActive || isSwapSelected,
                                            highlightColor = when {
                                                isSwapSelected -> Color(0xFF38BDF8)
                                                isModernChestTab -> Color(0xFF34D399)
                                                else -> Color(0xFFFFFFFF)
                                            },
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

                                // Clear / Destroy Item Slot
                                MinecraftSlotFrame(
                                    backgroundColor = if (isHoveringTrash) {
                                        Color(0xFFDC2626)
                                    } else if (isModernChestTab) {
                                        Color(0xFF451A1E)
                                    } else {
                                        Color(0xFF9C5454)
                                    },
                                    isHighlighted = isHoveringTrash,
                                    highlightColor = Color(0xFFFF6B6B),
                                    modernStyle = isModernChestTab,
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

            // ==========================================
            // 4. FLOATING DRAG PREVIEW OVERLAY
            // ==========================================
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

@Composable
private fun InventoryWindowShell(
    modernMode: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (modernMode) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF141B29), Color(0xFF0E131E))
                    )
                )
                .border(
                    width = 1.5.dp,
                    color = Color(0xFF2B364B),
                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
                )
                .drawBehind {
                    // Subtle modern emerald top accent bar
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
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            content()
        }
    } else {
        MinecraftBeveledPanel(
            darkTheme = false,
            borderWidth = 2.dp,
            bevelWidth = 2.5.dp,
            contentPadding = 6.dp,
            modifier = modifier,
            content = content
        )
    }
}

@Composable
private fun ModernCharacterStudioCard(
    playerName: String,
    skinBitmap: Bitmap,
    skinRevision: Int,
    modelWidth: Dp,
    modelHeight: Dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1B2436), Color(0xFF101622))
                )
            )
            .border(1.dp, Color(0xFF2E3B52), RoundedCornerShape(12.dp))
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x3838BDF8), Color(0x1634D399), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.52f),
                        radius = size.minDimension * 0.65f
                    ),
                    center = Offset(size.width / 2f, size.height * 0.52f),
                    radius = size.minDimension * 0.65f
                )
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Player Nameplate Pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC0D121B))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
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
                text = playerName.ifBlank { "Player1" },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF1F5F9),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Interactive 3D Rotatable Character Preview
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

        // Subtle Rotate Hint Pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x990D121B))
                .border(1.dp, Color(0xFF283548), RoundedCornerShape(999.dp))
                .padding(horizontal = 7.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Drag to rotate 3D",
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF7DD3FC),
                maxLines = 1
            )
        }
    }
}

/**
 * Classic protruding Minecraft top creative tab:
 * Selected tab seamlessly merges into #C6C6C6 GUI panel (or #141B29 dark studio panel for Inventory tab);
 * unselected tabs sit recessed behind.
 */
@Composable
private fun MinecraftTopTab(
    group: CreativeGroup,
    selected: Boolean,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isModernSelected = selected && group == CreativeGroup.INVENTORY
    val bg = when {
        isModernSelected -> Color(0xFF141B29)
        selected -> McColors.StonePanelBg
        else -> Color(0xFF949494)
    }
    val topHighlight = when {
        isModernSelected -> Color(0xFF34D399)
        selected -> McColors.StonePanelLight
        else -> Color(0xFFB5B5B5)
    }
    val rightShadow = when {
        isModernSelected -> Color(0xFF2B364B)
        selected -> McColors.StonePanelDark
        else -> Color(0xFF555555)
    }
    val borderColor = if (isModernSelected) Color(0xFF2B364B) else McColors.OuterBorder
    val displayHeight = if (selected) height else (height - 4.dp)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .height(displayHeight)
            .drawBehind {
                val bw = 2.dp.toPx()
                val pad = 1.5.dp.toPx()
                // Outer tab outline (top, left, right; bottom open if selected)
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

                // Interior fill
                drawRect(
                    color = bg,
                    topLeft = Offset(pad, pad),
                    size = Size(size.width - pad * 2, size.height - pad)
                )
                // Inner highlight & shadow
                drawRect(color = topHighlight, topLeft = Offset(pad, pad), size = Size(size.width - pad * 2, bw))
                if (!isModernSelected) {
                    drawRect(color = topHighlight, topLeft = Offset(pad, pad), size = Size(bw, size.height - pad))
                }
                drawRect(color = rightShadow, topLeft = Offset(size.width - pad - bw, pad), size = Size(bw, size.height - pad))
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
 * Classic Minecraft 3D recessed #8B8B8B square slot frame, or modern rounded obsidian slot frame.
 */
@Composable
private fun MinecraftSlotFrame(
    modifier: Modifier = Modifier,
    backgroundColor: Color = McColors.SlotBg,
    isHighlighted: Boolean = false,
    highlightColor: Color = Color.White,
    modernStyle: Boolean = false,
    content: @Composable () -> Unit
) {
    if (modernStyle) {
        val fill = if (backgroundColor == McColors.SlotBg) Color(0xFF131823) else backgroundColor
        val strokeColor = if (isHighlighted) highlightColor else Color(0xFF2E3A50)
        val strokeWidth = if (isHighlighted) 1.5.dp else 1.dp
        val shape = RoundedCornerShape(8.dp)
        Box(
            modifier = modifier
                .clip(shape)
                .background(fill)
                .border(strokeWidth, strokeColor, shape)
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    } else {
        Box(
            modifier = modifier
                .drawBehind {
                    val bw = 1.8.dp.toPx()
                    drawRect(color = backgroundColor)
                    // Top & Left dark recessed shadow (#373737)
                    drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(size.width, bw))
                    drawRect(color = McColors.SlotShadow, topLeft = Offset.Zero, size = Size(bw, size.height))
                    // Bottom & Right white highlight (#FFFFFF)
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
            backgroundColor = if (isInspected) Color(0xFFA0A0A8) else McColors.SlotBg,
            isHighlighted = isInspected,
            highlightColor = Color(0xFFE0E0E0),
            modifier = Modifier.fillMaxSize()
        ) {
            IsometricBlockIcon(
                block = block,
                size = (slotSize * 0.74f).coerceIn(20.dp, 46.dp)
            )
        }
    }
}

/**
 * Item tooltip strip showing focused block/item details.
 */
@Composable
private fun MinecraftItemTooltipStrip(
    block: BlockType?,
    activeHotbarSlot: Int,
    modernStyle: Boolean = false,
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

    if (modernStyle) {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F141E))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (block != null && block != BlockType.AIR) Color(0xFF34D399) else Color(0xFF64748B))
            )
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (block != null && block != BlockType.AIR) Color(0xFFF1F5F9) else Color(0xFF94A3B8),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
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
}

/**
 * Craft 2x2 inventory grid panel.
 */
@Composable
private fun PersonalCrafting2x2Panel(
    craftSlots: List<ItemStack>,
    matchedRecipe: com.example.game.engine.CraftingRecipe?,
    slotSize: Dp,
    compact: Boolean,
    modernStyle: Boolean = false,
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
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (modernStyle) "Quick Craft" else "Crafting",
                fontSize = 11.sp,
                fontWeight = if (modernStyle) FontWeight.Bold else FontWeight.Black,
                fontFamily = if (modernStyle) FontFamily.Default else FontFamily.Monospace,
                color = if (modernStyle) Color(0xFFE2E8F0) else Color(0xFF3F3F3F)
            )
            if (craftSlots.any { !it.isEmpty }) {
                if (modernStyle) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF283548))
                            .border(1.dp, Color(0xFF475569), RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearCraft)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("inv_craft_clear_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Clear",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .background(McColors.OuterBorder)
                            .padding(1.dp)
                            .background(McColors.StoneBtnBase)
                            .clickable(onClick = onClearCraft)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                            .testTag("inv_craft_clear_button")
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (modernStyle) 8.dp else 6.dp)
        ) {
            val gridGap = if (modernStyle) 2.dp else 0.dp
            // 2x2 Grid (4 slots)
            Column(verticalArrangement = Arrangement.spacedBy(gridGap)) {
                for (r in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gridGap)) {
                        for (c in 0 until 2) {
                            val idx = r * 2 + c
                            val slotRef = InventorySlotRef.Craft2x2(idx)
                            val stack = craftSlots.getOrElse(idx) { ItemStack.EMPTY }

                            DraggableInventorySlot(
                                stack = stack,
                                slotRef = slotRef,
                                slotSize = slotSize,
                                modernStyle = modernStyle,
                                isSelected = pendingSwapSource == slotRef,
                                highlightColor = if (modernStyle) Color(0xFF38BDF8) else Color.White,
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

            // Crafting Arrow
            val arrowColor = if (modernStyle) {
                if (matchedRecipe != null) Color(0xFF34D399) else Color(0xFF64748B)
            } else {
                Color(0xFF555555)
            }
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

            // Craft Output Slot
            val resultStack = matchedRecipe?.result ?: ItemStack.EMPTY
            val resultSize = (slotSize + 2.dp).coerceAtMost(56.dp)
            MinecraftSlotFrame(
                backgroundColor = when {
                    !resultStack.isEmpty && modernStyle -> Color(0xFF103429)
                    !resultStack.isEmpty -> Color(0xFF6B8A68)
                    modernStyle -> Color(0xFF131823)
                    else -> McColors.SlotBg
                },
                isHighlighted = !resultStack.isEmpty,
                highlightColor = if (modernStyle) Color(0xFF34D399) else Color(0xFF55FF55),
                modernStyle = modernStyle,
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
                            Text(
                                text = "${resultStack.count}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color(0x99000000))
                                    .padding(horizontal = 2.dp)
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
    modernStyle: Boolean = false,
    pendingSwapSource: InventorySlotRef?,
    hoveredSlot: InventorySlotRef?,
    dragSourceSlot: InventorySlotRef?,
    onBoundsChanged: (InventorySlotRef, Rect) -> Unit,
    onSlotTap: (InventorySlotRef, ItemStack) -> Unit,
    onDragStart: (InventorySlotRef, BlockType, Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: (InventorySlotRef) -> Unit
) {
    val gap = if (modernStyle) 2.dp else 0.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        for (row in 0 until 3) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                        modernStyle = modernStyle,
                        isSelected = isSwapSelected,
                        highlightColor = if (modernStyle) Color(0xFF38BDF8) else Color.White,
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
    modernStyle: Boolean = false,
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
        val slotBg = if (modernStyle) {
            when {
                isHovered -> Color(0xFF25354E)
                isSelected -> Color(0xFF19293D)
                else -> Color(0xFF131823)
            }
        } else {
            if (isHovered) McColors.SlotHoverBg else McColors.SlotBg
        }
        MinecraftSlotFrame(
            backgroundColor = slotBg,
            isHighlighted = isHovered || isSelected,
            highlightColor = if (isHovered) McColors.GoldAccent else highlightColor,
            modernStyle = modernStyle,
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
                        Text(
                            text = "${stack.count}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .background(Color(0x99000000))
                                .padding(horizontal = 2.dp)
                        )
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
    }
}
