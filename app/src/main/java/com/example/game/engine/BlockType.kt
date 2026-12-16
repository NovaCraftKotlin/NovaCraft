package com.example.game.engine

/**
 * Defines all 34 voxel block types (14 core + 20 added in 1.1.6),
 * their texture atlas indices, transparency, hardness, and UI metadata.
 */
enum class BlockType(
    val id: Byte,
    val displayName: String,
    val isSolid: Boolean,
    val isTransparent: Boolean,
    val isFluid: Boolean,
    val lightLevel: Int,
    // Atlas coordinates: index (0..63) in 8x8 atlas grid
    val topTex: Int,
    val bottomTex: Int,
    val sideTex: Int,
    val frontTex: Int = sideTex,
    val uiColor: Long,
    val isPlaceable: Boolean = true,
    val isFlatItemIcon: Boolean = false
) {
    AIR(
        id = 0,
        displayName = "Air",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 0, bottomTex = 0, sideTex = 0,
        uiColor = 0x00000000,
        isPlaceable = false
    ),
    GRASS(
        id = 1,
        displayName = "Grass Block",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 0, bottomTex = 2, sideTex = 1,
        uiColor = 0xFF5B8C33
    ),
    DIRT(
        id = 2,
        displayName = "Dirt",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 2, bottomTex = 2, sideTex = 2,
        uiColor = 0xFF866043
    ),
    STONE(
        id = 3,
        displayName = "Stone",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 3, bottomTex = 3, sideTex = 3,
        uiColor = 0xFF7A7A7A
    ),
    COBBLESTONE(
        id = 4,
        displayName = "Cobblestone",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 4, bottomTex = 4, sideTex = 4,
        uiColor = 0xFF656565
    ),
    OAK_WOOD(
        id = 5,
        displayName = "Oak Log",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 6, bottomTex = 6, sideTex = 5,
        uiColor = 0xFF6C5331
    ),
    OAK_LEAVES(
        id = 6,
        displayName = "Oak Leaves",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 7, bottomTex = 7, sideTex = 7,
        uiColor = 0xFF355E1B
    ),
    WOOD_PLANKS(
        id = 7,
        displayName = "Oak Planks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 8, bottomTex = 8, sideTex = 8,
        uiColor = 0xFFA17C4D
    ),
    BRICK(
        id = 8,
        displayName = "Bricks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 9, bottomTex = 9, sideTex = 9,
        uiColor = 0xFF994E3E
    ),
    SAND(
        id = 9,
        displayName = "Sand",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 10, bottomTex = 10, sideTex = 10,
        uiColor = 0xFFD8CF9B
    ),
    GLASS(
        id = 10,
        displayName = "Glass",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 11, bottomTex = 11, sideTex = 11,
        uiColor = 0x88C4E8FF
    ),
    WATER(
        id = 11,
        displayName = "Water",
        isSolid = false,
        isTransparent = true,
        isFluid = true,
        lightLevel = 0,
        topTex = 12, bottomTex = 12, sideTex = 12,
        uiColor = 0xAA2B65EC
    ),
    GLOWSTONE(
        id = 12,
        displayName = "Glowstone",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 15,
        topTex = 13, bottomTex = 13, sideTex = 13,
        uiColor = 0xFFFFDA68
    ),
    BEDROCK(
        id = 13,
        displayName = "Bedrock",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 14, bottomTex = 14, sideTex = 14,
        uiColor = 0xFF333333
    ),
    BOOKSHELF(
        id = 14,
        displayName = "Bookshelf",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 8, bottomTex = 8, sideTex = 15,
        uiColor = 0xFF8A5A36
    ),

    // ---------------- 20 NEW BLOCKS IN 1.1.6 ----------------
    BIRCH_LOG(
        id = 15,
        displayName = "Birch Log",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 31, bottomTex = 31, sideTex = 30,
        uiColor = 0xFFDAD5CE
    ),
    BIRCH_PLANKS(
        id = 16,
        displayName = "Birch Planks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 33, bottomTex = 33, sideTex = 33,
        uiColor = 0xFFC8B77E
    ),
    BIRCH_LEAVES(
        id = 17,
        displayName = "Birch Leaves",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 32, bottomTex = 32, sideTex = 32,
        uiColor = 0xFF638A3E
    ),
    SPRUCE_LOG(
        id = 18,
        displayName = "Spruce Log",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 35, bottomTex = 35, sideTex = 34,
        uiColor = 0xFF422C17
    ),
    SPRUCE_PLANKS(
        id = 19,
        displayName = "Spruce Planks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 37, bottomTex = 37, sideTex = 37,
        uiColor = 0xFF75522F
    ),
    SPRUCE_LEAVES(
        id = 20,
        displayName = "Spruce Leaves",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 36, bottomTex = 36, sideTex = 36,
        uiColor = 0xFF2B4D2B
    ),
    DARK_OAK_LOG(
        id = 21,
        displayName = "Dark Oak Log",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 39, bottomTex = 39, sideTex = 38,
        uiColor = 0xFF332415
    ),
    DARK_OAK_PLANKS(
        id = 22,
        displayName = "Dark Oak Planks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 41, bottomTex = 41, sideTex = 41,
        uiColor = 0xFF472E19
    ),
    DARK_OAK_LEAVES(
        id = 23,
        displayName = "Dark Oak Leaves",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 40, bottomTex = 40, sideTex = 40,
        uiColor = 0xFF284D18
    ),
    CHEST(
        id = 24,
        displayName = "Chest",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 42, bottomTex = 42, sideTex = 43, frontTex = 44,
        uiColor = 0xFFA57232
    ),
    CRAFTING_TABLE(
        id = 25,
        displayName = "Crafting Table",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 45, bottomTex = 8, sideTex = 46, frontTex = 47,
        uiColor = 0xFF9C6938
    ),
    FURNACE(
        id = 26,
        displayName = "Furnace",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 48, bottomTex = 48, sideTex = 49, frontTex = 50,
        uiColor = 0xFF686868
    ),
    STONE_BRICKS(
        id = 27,
        displayName = "Stone Bricks",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 51, bottomTex = 51, sideTex = 51,
        uiColor = 0xFF7B7B7B
    ),
    COAL_ORE(
        id = 28,
        displayName = "Coal Ore",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 52, bottomTex = 52, sideTex = 52,
        uiColor = 0xFF424242
    ),
    IRON_ORE(
        id = 29,
        displayName = "Iron Ore",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 53, bottomTex = 53, sideTex = 53,
        uiColor = 0xFFA88E79
    ),
    GOLD_ORE(
        id = 30,
        displayName = "Gold Ore",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 54, bottomTex = 54, sideTex = 54,
        uiColor = 0xFFE6C545
    ),
    DIAMOND_ORE(
        id = 31,
        displayName = "Diamond Ore",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 55, bottomTex = 55, sideTex = 55,
        uiColor = 0xFF4CE1E1
    ),
    IRON_BLOCK(
        id = 32,
        displayName = "Iron Block",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 56, bottomTex = 56, sideTex = 56,
        uiColor = 0xFFD9D9D9
    ),
    GOLD_BLOCK(
        id = 33,
        displayName = "Gold Block",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 57, bottomTex = 57, sideTex = 57,
        uiColor = 0xFFF5D033
    ),
    DIAMOND_BLOCK(
        id = 34,
        displayName = "Diamond Block",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 58, bottomTex = 58, sideTex = 58,
        uiColor = 0xFF53E2E2
    ),
    STEAK(
        id = 35,
        displayName = "Steak",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 59, bottomTex = 59, sideTex = 59,
        uiColor = 0xFF8C4220,
        isPlaceable = false,
        isFlatItemIcon = true
    ),

    // ---------------- REDSTONE, MECHANISMS & MINECRAFT ITEMS ----------------
    REDSTONE(
        id = 36,
        displayName = "Redstone",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 62, bottomTex = 62, sideTex = 60,
        uiColor = 0xFFD91818,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    REPEATER(
        id = 37,
        displayName = "Repeater",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 64, bottomTex = 66, sideTex = 63,
        uiColor = 0xFFA2A2A2,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    REDSTONE_LAMP(
        id = 38,
        displayName = "Redstone Lamp",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 67, bottomTex = 67, sideTex = 67,
        uiColor = 0xFF6E4B28,
        isPlaceable = true
    ),
    PISTON(
        id = 39,
        displayName = "Piston",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 69, bottomTex = 72, sideTex = 71,
        uiColor = 0xFF9E804B,
        isPlaceable = true
    ),
    STICKY_PISTON(
        id = 40,
        displayName = "Sticky Piston",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 70, bottomTex = 72, sideTex = 71,
        uiColor = 0xFF79B84F,
        isPlaceable = true
    ),
    // Internal state variants (managed by RedstoneEngine / Containers)
    REDSTONE_LAMP_ON(
        id = 41,
        displayName = "Redstone Lamp",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 15,
        topTex = 68, bottomTex = 68, sideTex = 68,
        uiColor = 0xFFFFE585,
        isPlaceable = false
    ),
    PISTON_HEAD(
        id = 42,
        displayName = "Piston Head",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 69, bottomTex = 72, sideTex = 74,
        uiColor = 0xFF9E804B,
        isPlaceable = false
    ),
    STICKY_PISTON_HEAD(
        id = 43,
        displayName = "Sticky Piston Head",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 70, bottomTex = 72, sideTex = 74,
        uiColor = 0xFF79B84F,
        isPlaceable = false
    ),
    REDSTONE_TORCH(
        id = 44,
        displayName = "Redstone Torch",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 7,
        topTex = 75, bottomTex = 76, sideTex = 77,
        uiColor = 0xFFE52222,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    LEVER(
        id = 45,
        displayName = "Lever",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 4, bottomTex = 4, sideTex = 78,
        uiColor = 0xFF8B7355,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    STONE_BUTTON(
        id = 46,
        displayName = "Stone Button",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 3, bottomTex = 3, sideTex = 80,
        uiColor = 0xFF888888,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    PRESSURE_PLATE(
        id = 47,
        displayName = "Pressure Plate",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 8, bottomTex = 8, sideTex = 81,
        uiColor = 0xFFA17C4D,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    REDSTONE_BLOCK(
        id = 48,
        displayName = "Redstone Block",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 2,
        topTex = 82, bottomTex = 82, sideTex = 82,
        uiColor = 0xFFCB1B1B,
        isPlaceable = true
    ),
    TNT(
        id = 49,
        displayName = "TNT",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 0,
        topTex = 83, bottomTex = 85, sideTex = 84,
        uiColor = 0xFFCC3322,
        isPlaceable = true
    ),
    OAK_DOOR(
        id = 50,
        displayName = "Oak Door",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 87, bottomTex = 88, sideTex = 86,
        uiColor = 0xFF9C7242,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    OAK_TRAPDOOR(
        id = 51,
        displayName = "Oak Trapdoor",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 89, bottomTex = 89, sideTex = 89,
        uiColor = 0xFF9C7242,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    TORCH(
        id = 52,
        displayName = "Torch",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 14,
        topTex = 91, bottomTex = 91, sideTex = 90,
        uiColor = 0xFFFFC14D,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    OAK_DOOR_TOP(
        id = 53,
        displayName = "Oak Door",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 87, bottomTex = 87, sideTex = 87,
        uiColor = 0xFF9C7242,
        isPlaceable = false
    ),
    FURNACE_LIT(
        id = 54,
        displayName = "Furnace",
        isSolid = true,
        isTransparent = false,
        isFluid = false,
        lightLevel = 13,
        topTex = 48, bottomTex = 48, sideTex = 49, frontTex = 106,
        uiColor = 0xFFE67822,
        isPlaceable = false
    ),
    STICK(
        id = 55,
        displayName = "Stick",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 92, bottomTex = 92, sideTex = 92,
        uiColor = 0xFF8C6239,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    COAL(
        id = 56,
        displayName = "Coal",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 93, bottomTex = 93, sideTex = 93,
        uiColor = 0xFF2B2B2B,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    IRON_INGOT(
        id = 57,
        displayName = "Iron Ingot",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 94, bottomTex = 94, sideTex = 94,
        uiColor = 0xFFDADADA,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    GOLD_INGOT(
        id = 58,
        displayName = "Gold Ingot",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 95, bottomTex = 95, sideTex = 95,
        uiColor = 0xFFFAD64A,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    DIAMOND(
        id = 59,
        displayName = "Diamond",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 96, bottomTex = 96, sideTex = 96,
        uiColor = 0xFF5CEAE8,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    WOODEN_PICKAXE(
        id = 60,
        displayName = "Wooden Pickaxe",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 97, bottomTex = 97, sideTex = 97,
        uiColor = 0xFFA17C4D,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    STONE_PICKAXE(
        id = 61,
        displayName = "Stone Pickaxe",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 98, bottomTex = 98, sideTex = 98,
        uiColor = 0xFF8C8C8C,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    IRON_PICKAXE(
        id = 62,
        displayName = "Iron Pickaxe",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 99, bottomTex = 99, sideTex = 99,
        uiColor = 0xFFDADADA,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    DIAMOND_PICKAXE(
        id = 63,
        displayName = "Diamond Pickaxe",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 100, bottomTex = 100, sideTex = 100,
        uiColor = 0xFF5CEAE8,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    IRON_SWORD(
        id = 64,
        displayName = "Iron Sword",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 101, bottomTex = 101, sideTex = 101,
        uiColor = 0xFFDADADA,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    DIAMOND_SWORD(
        id = 65,
        displayName = "Diamond Sword",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 102, bottomTex = 102, sideTex = 102,
        uiColor = 0xFF5CEAE8,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    FLINT_AND_STEEL(
        id = 66,
        displayName = "Flint & Steel",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 103, bottomTex = 103, sideTex = 103,
        uiColor = 0xFFAAB2BA,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    SLIMEBALL(
        id = 67,
        displayName = "Slimeball",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 104, bottomTex = 104, sideTex = 104,
        uiColor = 0xFF7BE05A,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    GUNPOWDER(
        id = 68,
        displayName = "Gunpowder",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 105, bottomTex = 105, sideTex = 105,
        uiColor = 0xFF6B6B6B,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    OAK_FENCE(
        id = 69,
        displayName = "Oak Fence",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 8, bottomTex = 8, sideTex = 109,
        uiColor = 0xFFA17C4D,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    OAK_FENCE_GATE(
        id = 70,
        displayName = "Oak Fence Gate",
        isSolid = true,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 8, bottomTex = 8, sideTex = 110,
        uiColor = 0xFF9C7242,
        isPlaceable = true,
        isFlatItemIcon = true
    ),
    WOODEN_SWORD(
        id = 71,
        displayName = "Wooden Sword",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 112, bottomTex = 112, sideTex = 112,
        uiColor = 0xFFA17C4D,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    STONE_SWORD(
        id = 72,
        displayName = "Stone Sword",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 113, bottomTex = 113, sideTex = 113,
        uiColor = 0xFF8C8C8C,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    GOLDEN_PICKAXE(
        id = 73,
        displayName = "Golden Pickaxe",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 114, bottomTex = 114, sideTex = 114,
        uiColor = 0xFFFAD64A,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    GOLDEN_SWORD(
        id = 74,
        displayName = "Golden Sword",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 115, bottomTex = 115, sideTex = 115,
        uiColor = 0xFFFAD64A,
        isPlaceable = false,
        isFlatItemIcon = true
    ),
    APPLE(
        id = 75,
        displayName = "Apple",
        isSolid = false,
        isTransparent = true,
        isFluid = false,
        lightLevel = 0,
        topTex = 116, bottomTex = 116, sideTex = 116,
        uiColor = 0xFFE03A2E,
        isPlaceable = false,
        isFlatItemIcon = true
    );

    val maxStackSize: Int
        get() = when (this) {
            AIR -> 0
            WOODEN_PICKAXE, STONE_PICKAXE, GOLDEN_PICKAXE, IRON_PICKAXE, DIAMOND_PICKAXE,
            WOODEN_SWORD, STONE_SWORD, GOLDEN_SWORD, IRON_SWORD, DIAMOND_SWORD,
            FLINT_AND_STEEL -> 1
            else -> 64
        }

    val maxDurability: Int
        get() = when (this) {
            WOODEN_PICKAXE, WOODEN_SWORD -> 59
            STONE_PICKAXE, STONE_SWORD -> 131
            GOLDEN_PICKAXE, GOLDEN_SWORD -> 32
            IRON_PICKAXE, IRON_SWORD -> 250
            DIAMOND_PICKAXE, DIAMOND_SWORD -> 1561
            FLINT_AND_STEEL -> 64
            else -> 0
        }

    val isPickaxe: Boolean
        get() = when (this) {
            WOODEN_PICKAXE, STONE_PICKAXE, GOLDEN_PICKAXE, IRON_PICKAXE, DIAMOND_PICKAXE -> true
            else -> false
        }

    val isSword: Boolean
        get() = when (this) {
            WOODEN_SWORD, STONE_SWORD, GOLDEN_SWORD, IRON_SWORD, DIAMOND_SWORD -> true
            else -> false
        }

    val isFood: Boolean
        get() = this == STEAK || this == APPLE

    val foodHungerRestore: Int
        get() = when (this) {
            STEAK -> 8
            APPLE -> 4
            else -> 0
        }

    val foodHealthRestore: Float
        get() = when (this) {
            STEAK -> 4.0f
            APPLE -> 2.0f
            else -> 0f
        }

    val isToolOrUtility: Boolean
        get() = isPickaxe || isSword || this == FLINT_AND_STEEL || isFood

    val meleeDamage: Float
        get() = when (this) {
            DIAMOND_SWORD -> 10.0f
            IRON_SWORD -> 7.0f
            STONE_SWORD -> 5.5f
            GOLDEN_SWORD -> 5.0f
            WOODEN_SWORD -> 4.5f
            DIAMOND_PICKAXE -> 5.0f
            IRON_PICKAXE -> 4.0f
            STONE_PICKAXE -> 3.0f
            WOODEN_PICKAXE, GOLDEN_PICKAXE -> 2.5f
            else -> 2.0f
        }

    val pickaxeHarvestTier: Int
        get() = when (this) {
            WOODEN_PICKAXE, GOLDEN_PICKAXE -> 1
            STONE_PICKAXE -> 2
            IRON_PICKAXE -> 3
            DIAMOND_PICKAXE -> 4
            else -> 0
        }

    val requiredPickaxeTier: Int
        get() = when (this) {
            STONE, COBBLESTONE, STONE_BRICKS, BRICK,
            FURNACE, FURNACE_LIT, COAL_ORE, REDSTONE_BLOCK -> 1
            IRON_ORE, IRON_BLOCK -> 2
            GOLD_ORE, GOLD_BLOCK, DIAMOND_ORE, DIAMOND_BLOCK -> 3
            else -> 0
        }

    fun canHarvestWith(heldItem: BlockType): Boolean {
        val req = requiredPickaxeTier
        return req == 0 || heldItem.pickaxeHarvestTier >= req
    }

    fun miningSpeedMultiplierFor(target: BlockType): Float {
        val isStoneLike = when (target) {
            STONE, COBBLESTONE, STONE_BRICKS, BRICK,
            FURNACE, FURNACE_LIT, COAL_ORE, IRON_ORE,
            GOLD_ORE, DIAMOND_ORE, IRON_BLOCK, GOLD_BLOCK,
            DIAMOND_BLOCK, REDSTONE_BLOCK, PISTON,
            STICKY_PISTON, PISTON_HEAD, STICKY_PISTON_HEAD -> true
            else -> false
        }
        if (!isStoneLike) return 1.0f
        return when (this) {
            WOODEN_PICKAXE -> 2.2f
            STONE_PICKAXE -> 3.6f
            IRON_PICKAXE -> 5.5f
            DIAMOND_PICKAXE -> 8.2f
            GOLDEN_PICKAXE -> 10.0f
            else -> 1.0f
        }
    }

    val harvestDrop: BlockType
        get() = when (this) {
            AIR, BEDROCK, WATER, GLASS,
            OAK_LEAVES, BIRCH_LEAVES, SPRUCE_LEAVES, DARK_OAK_LEAVES -> AIR
            GRASS -> DIRT
            STONE -> COBBLESTONE
            COAL_ORE -> COAL
            DIAMOND_ORE -> DIAMOND
            REDSTONE_LAMP_ON -> REDSTONE_LAMP
            FURNACE_LIT -> FURNACE
            PISTON_HEAD -> PISTON
            STICKY_PISTON_HEAD -> STICKY_PISTON
            OAK_DOOR_TOP -> OAK_DOOR
            else -> this
        }

    /** Authentic MCPE block hardness destruction time in seconds */
    val breakTimeSec: Float
        get() = when (this) {
            AIR, STEAK, APPLE,
            STICK, COAL, IRON_INGOT, GOLD_INGOT, DIAMOND,
            WOODEN_PICKAXE, STONE_PICKAXE, GOLDEN_PICKAXE, IRON_PICKAXE, DIAMOND_PICKAXE,
            WOODEN_SWORD, STONE_SWORD, GOLDEN_SWORD, IRON_SWORD, DIAMOND_SWORD,
            FLINT_AND_STEEL,
            SLIMEBALL, GUNPOWDER -> 0.0f
            REDSTONE, REPEATER, REDSTONE_TORCH, TORCH,
            LEVER, STONE_BUTTON, PRESSURE_PLATE, TNT -> 0.25f
            OAK_LEAVES, BIRCH_LEAVES, SPRUCE_LEAVES, DARK_OAK_LEAVES -> 0.35f
            GLASS -> 0.40f
            GLOWSTONE, REDSTONE_LAMP, REDSTONE_LAMP_ON -> 0.50f
            SAND -> 0.65f
            GRASS, DIRT -> 0.75f
            PISTON, STICKY_PISTON, PISTON_HEAD, STICKY_PISTON_HEAD -> 1.1f
            BOOKSHELF, OAK_DOOR, OAK_DOOR_TOP, OAK_TRAPDOOR,
            OAK_FENCE, OAK_FENCE_GATE -> 1.4f
            WOOD_PLANKS, BIRCH_PLANKS, SPRUCE_PLANKS, DARK_OAK_PLANKS,
            OAK_WOOD, BIRCH_LOG, SPRUCE_LOG, DARK_OAK_LOG,
            CHEST, CRAFTING_TABLE -> 1.6f
            BRICK, STONE_BRICKS, REDSTONE_BLOCK -> 2.0f
            STONE, COBBLESTONE, FURNACE, FURNACE_LIT,
            COAL_ORE, IRON_ORE, GOLD_ORE, DIAMOND_ORE,
            IRON_BLOCK, GOLD_BLOCK, DIAMOND_BLOCK -> 2.2f
            BEDROCK, WATER -> 9999f
        }

    companion object {
        private val BY_ID = Array(128) { id -> values().firstOrNull { it.id == id.toByte() } ?: AIR }
        fun fromId(id: Byte): BlockType {
            val intId = id.toInt()
            return if (intId in 0..127) BY_ID[intId] else AIR
        }

        /** All blocks & items selectable in creative mode (excludes Air, Bedrock, and internal state variants) */
        val CREATIVE_INVENTORY = listOf(
            // Nature
            GRASS, DIRT, SAND, WATER,
            OAK_WOOD, OAK_LEAVES,
            BIRCH_LOG, BIRCH_LEAVES,
            SPRUCE_LOG, SPRUCE_LEAVES,
            DARK_OAK_LOG, DARK_OAK_LEAVES,
            // Building & Wood
            STONE, COBBLESTONE, STONE_BRICKS, BRICK,
            WOOD_PLANKS, BIRCH_PLANKS, SPRUCE_PLANKS, DARK_OAK_PLANKS,
            GLASS, BOOKSHELF,
            // Functional, Redstone & Mechanisms
            CHEST, CRAFTING_TABLE, FURNACE, GLOWSTONE, TORCH,
            OAK_DOOR, OAK_TRAPDOOR, OAK_FENCE, OAK_FENCE_GATE,
            REDSTONE, REDSTONE_TORCH, LEVER, STONE_BUTTON, PRESSURE_PLATE,
            REPEATER, REDSTONE_LAMP, PISTON, STICKY_PISTON, REDSTONE_BLOCK, TNT,
            // Ores, Mineral Blocks, Materials, Tools & Food
            COAL_ORE, IRON_ORE, GOLD_ORE, DIAMOND_ORE,
            IRON_BLOCK, GOLD_BLOCK, DIAMOND_BLOCK,
            STICK, COAL, IRON_INGOT, GOLD_INGOT, DIAMOND, SLIMEBALL, GUNPOWDER,
            WOODEN_PICKAXE, STONE_PICKAXE, GOLDEN_PICKAXE, IRON_PICKAXE, DIAMOND_PICKAXE,
            WOODEN_SWORD, STONE_SWORD, GOLDEN_SWORD, IRON_SWORD, DIAMOND_SWORD,
            FLINT_AND_STEEL,
            STEAK, APPLE
        )

        /** Default 9 quick-access slots in the mobile hotbar (starts empty) */
        val DEFAULT_HOTBAR = List(9) { AIR }
    }
}
