package com.example.game.engine

sealed class IngredientMatcher {
    data class Exact(val block: BlockType) : IngredientMatcher() {
        override fun matches(candidate: BlockType): Boolean = candidate == block
        override val displayBlock: BlockType get() = block
    }

    object AnyPlanks : IngredientMatcher() {
        private val planks = setOf(
            BlockType.WOOD_PLANKS,
            BlockType.BIRCH_PLANKS,
            BlockType.SPRUCE_PLANKS,
            BlockType.DARK_OAK_PLANKS
        )
        override fun matches(candidate: BlockType): Boolean = candidate in planks
        override val displayBlock: BlockType get() = BlockType.WOOD_PLANKS
    }

    abstract fun matches(candidate: BlockType): Boolean
    abstract val displayBlock: BlockType
}

data class CraftingRecipe(
    val id: String,
    val result: ItemStack,
    val width: Int,
    val height: Int,
    val pattern: List<IngredientMatcher?>, // size = width * height
    val isShapeless: Boolean = false,
    val category: String = "Items"
) {
    fun getDisplayGrid3x3(): List<BlockType> {
        val out = MutableList(9) { BlockType.AIR }
        if (isShapeless) {
            var idx = 0
            for (ing in pattern) {
                if (ing != null && idx < 9) {
                    out[idx++] = ing.displayBlock
                }
            }
            return out
        }
        for (r in 0 until height) {
            for (c in 0 until width) {
                val ing = pattern[r * width + c]
                if (ing != null) {
                    out[r * 3 + c] = ing.displayBlock
                }
            }
        }
        return out
    }
}

/**
 * Authentic Minecraft 3x3 Crafting Recipe Registry covering wooden/stone/iron/diamond tools,
 * Redstone components, TNT, pistons, doors, torches, mineral blocks, and building materials.
 */
object CraftingRecipes {

    private fun exact(b: BlockType) = IngredientMatcher.Exact(b)
    private val planks = IngredientMatcher.AnyPlanks

    val ALL_RECIPES: List<CraftingRecipe> = listOf(
        // Wood Planks (Shapeless 1 Log -> 4 Planks)
        CraftingRecipe(
            id = "oak_planks",
            result = ItemStack(BlockType.WOOD_PLANKS, 4),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.OAK_WOOD)),
            isShapeless = true, category = "Build"
        ),
        CraftingRecipe(
            id = "birch_planks",
            result = ItemStack(BlockType.BIRCH_PLANKS, 4),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.BIRCH_LOG)),
            isShapeless = true, category = "Build"
        ),
        CraftingRecipe(
            id = "spruce_planks",
            result = ItemStack(BlockType.SPRUCE_PLANKS, 4),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.SPRUCE_LOG)),
            isShapeless = true, category = "Build"
        ),
        CraftingRecipe(
            id = "dark_oak_planks",
            result = ItemStack(BlockType.DARK_OAK_PLANKS, 4),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.DARK_OAK_LOG)),
            isShapeless = true, category = "Build"
        ),

        // Basics & Containers
        CraftingRecipe(
            id = "sticks",
            result = ItemStack(BlockType.STICK, 4),
            width = 1, height = 2,
            pattern = listOf(planks, planks),
            category = "Items"
        ),
        CraftingRecipe(
            id = "crafting_table",
            result = ItemStack(BlockType.CRAFTING_TABLE, 1),
            width = 2, height = 2,
            pattern = listOf(planks, planks, planks, planks),
            category = "Utility"
        ),
        CraftingRecipe(
            id = "chest",
            result = ItemStack(BlockType.CHEST, 1),
            width = 3, height = 3,
            pattern = listOf(
                planks, planks, planks,
                planks, null, planks,
                planks, planks, planks
            ),
            category = "Utility"
        ),
        CraftingRecipe(
            id = "furnace",
            result = ItemStack(BlockType.FURNACE, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE),
                exact(BlockType.COBBLESTONE), null, exact(BlockType.COBBLESTONE),
                exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE)
            ),
            category = "Utility"
        ),
        CraftingRecipe(
            id = "torch",
            result = ItemStack(BlockType.TORCH, 4),
            width = 1, height = 2,
            pattern = listOf(exact(BlockType.COAL), exact(BlockType.STICK)),
            category = "Utility"
        ),

        // Redstone & Mechanisms
        CraftingRecipe(
            id = "redstone_torch",
            result = ItemStack(BlockType.REDSTONE_TORCH, 1),
            width = 1, height = 2,
            pattern = listOf(exact(BlockType.REDSTONE), exact(BlockType.STICK)),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "lever",
            result = ItemStack(BlockType.LEVER, 1),
            width = 1, height = 2,
            pattern = listOf(exact(BlockType.STICK), exact(BlockType.COBBLESTONE)),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "stone_button",
            result = ItemStack(BlockType.STONE_BUTTON, 1),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.STONE)),
            isShapeless = true, category = "Redstone"
        ),
        CraftingRecipe(
            id = "pressure_plate",
            result = ItemStack(BlockType.PRESSURE_PLATE, 1),
            width = 2, height = 1,
            pattern = listOf(planks, planks),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "repeater",
            result = ItemStack(BlockType.REPEATER, 1),
            width = 3, height = 2,
            pattern = listOf(
                exact(BlockType.REDSTONE_TORCH), exact(BlockType.REDSTONE), exact(BlockType.REDSTONE_TORCH),
                exact(BlockType.STONE), exact(BlockType.STONE), exact(BlockType.STONE)
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "redstone_lamp",
            result = ItemStack(BlockType.REDSTONE_LAMP, 1),
            width = 3, height = 3,
            pattern = listOf(
                null, exact(BlockType.REDSTONE), null,
                exact(BlockType.REDSTONE), exact(BlockType.GLOWSTONE), exact(BlockType.REDSTONE),
                null, exact(BlockType.REDSTONE), null
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "piston",
            result = ItemStack(BlockType.PISTON, 1),
            width = 3, height = 3,
            pattern = listOf(
                planks, planks, planks,
                exact(BlockType.COBBLESTONE), exact(BlockType.IRON_INGOT), exact(BlockType.COBBLESTONE),
                exact(BlockType.COBBLESTONE), exact(BlockType.REDSTONE), exact(BlockType.COBBLESTONE)
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "sticky_piston",
            result = ItemStack(BlockType.STICKY_PISTON, 1),
            width = 1, height = 2,
            pattern = listOf(exact(BlockType.SLIMEBALL), exact(BlockType.PISTON)),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "redstone_block",
            result = ItemStack(BlockType.REDSTONE_BLOCK, 1),
            width = 3, height = 3,
            pattern = List(9) { exact(BlockType.REDSTONE) },
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "redstone_from_block",
            result = ItemStack(BlockType.REDSTONE, 9),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.REDSTONE_BLOCK)),
            isShapeless = true, category = "Redstone"
        ),
        CraftingRecipe(
            id = "tnt",
            result = ItemStack(BlockType.TNT, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.GUNPOWDER), exact(BlockType.SAND), exact(BlockType.GUNPOWDER),
                exact(BlockType.SAND), exact(BlockType.GUNPOWDER), exact(BlockType.SAND),
                exact(BlockType.GUNPOWDER), exact(BlockType.SAND), exact(BlockType.GUNPOWDER)
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "oak_door",
            result = ItemStack(BlockType.OAK_DOOR, 3),
            width = 2, height = 3,
            pattern = listOf(
                planks, planks,
                planks, planks,
                planks, planks
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "oak_trapdoor",
            result = ItemStack(BlockType.OAK_TRAPDOOR, 2),
            width = 3, height = 2,
            pattern = listOf(
                planks, planks, planks,
                planks, planks, planks
            ),
            category = "Redstone"
        ),
        CraftingRecipe(
            id = "oak_fence",
            result = ItemStack(BlockType.OAK_FENCE, 3),
            width = 3, height = 2,
            pattern = listOf(
                planks, exact(BlockType.STICK), planks,
                planks, exact(BlockType.STICK), planks
            ),
            category = "Build"
        ),
        CraftingRecipe(
            id = "oak_fence_gate",
            result = ItemStack(BlockType.OAK_FENCE_GATE, 1),
            width = 3, height = 2,
            pattern = listOf(
                exact(BlockType.STICK), planks, exact(BlockType.STICK),
                exact(BlockType.STICK), planks, exact(BlockType.STICK)
            ),
            category = "Redstone"
        ),

        // Tools & Weapons
        CraftingRecipe(
            id = "wooden_pickaxe",
            result = ItemStack(BlockType.WOODEN_PICKAXE, 1),
            width = 3, height = 3,
            pattern = listOf(
                planks, planks, planks,
                null, exact(BlockType.STICK), null,
                null, exact(BlockType.STICK), null
            ),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "stone_pickaxe",
            result = ItemStack(BlockType.STONE_PICKAXE, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE),
                null, exact(BlockType.STICK), null,
                null, exact(BlockType.STICK), null
            ),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "iron_pickaxe",
            result = ItemStack(BlockType.IRON_PICKAXE, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.IRON_INGOT), exact(BlockType.IRON_INGOT), exact(BlockType.IRON_INGOT),
                null, exact(BlockType.STICK), null,
                null, exact(BlockType.STICK), null
            ),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "diamond_pickaxe",
            result = ItemStack(BlockType.DIAMOND_PICKAXE, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.DIAMOND), exact(BlockType.DIAMOND), exact(BlockType.DIAMOND),
                null, exact(BlockType.STICK), null,
                null, exact(BlockType.STICK), null
            ),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "golden_pickaxe",
            result = ItemStack(BlockType.GOLDEN_PICKAXE, 1),
            width = 3, height = 3,
            pattern = listOf(
                exact(BlockType.GOLD_INGOT), exact(BlockType.GOLD_INGOT), exact(BlockType.GOLD_INGOT),
                null, exact(BlockType.STICK), null,
                null, exact(BlockType.STICK), null
            ),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "wooden_sword",
            result = ItemStack(BlockType.WOODEN_SWORD, 1),
            width = 1, height = 3,
            pattern = listOf(planks, planks, exact(BlockType.STICK)),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "stone_sword",
            result = ItemStack(BlockType.STONE_SWORD, 1),
            width = 1, height = 3,
            pattern = listOf(exact(BlockType.COBBLESTONE), exact(BlockType.COBBLESTONE), exact(BlockType.STICK)),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "golden_sword",
            result = ItemStack(BlockType.GOLDEN_SWORD, 1),
            width = 1, height = 3,
            pattern = listOf(exact(BlockType.GOLD_INGOT), exact(BlockType.GOLD_INGOT), exact(BlockType.STICK)),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "iron_sword",
            result = ItemStack(BlockType.IRON_SWORD, 1),
            width = 1, height = 3,
            pattern = listOf(exact(BlockType.IRON_INGOT), exact(BlockType.IRON_INGOT), exact(BlockType.STICK)),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "diamond_sword",
            result = ItemStack(BlockType.DIAMOND_SWORD, 1),
            width = 1, height = 3,
            pattern = listOf(exact(BlockType.DIAMOND), exact(BlockType.DIAMOND), exact(BlockType.STICK)),
            category = "Tools"
        ),
        CraftingRecipe(
            id = "flint_and_steel",
            result = ItemStack(BlockType.FLINT_AND_STEEL, 1),
            width = 2, height = 1,
            pattern = listOf(exact(BlockType.IRON_INGOT), exact(BlockType.COBBLESTONE)),
            isShapeless = true, category = "Tools"
        ),

        // Building & Mineral Compression
        CraftingRecipe(
            id = "stone_bricks",
            result = ItemStack(BlockType.STONE_BRICKS, 4),
            width = 2, height = 2,
            pattern = listOf(
                exact(BlockType.STONE), exact(BlockType.STONE),
                exact(BlockType.STONE), exact(BlockType.STONE)
            ),
            category = "Build"
        ),
        CraftingRecipe(
            id = "bookshelf",
            result = ItemStack(BlockType.BOOKSHELF, 1),
            width = 3, height = 3,
            pattern = listOf(
                planks, planks, planks,
                exact(BlockType.STICK), exact(BlockType.STICK), exact(BlockType.STICK),
                planks, planks, planks
            ),
            category = "Build"
        ),
        CraftingRecipe(
            id = "iron_block",
            result = ItemStack(BlockType.IRON_BLOCK, 1),
            width = 3, height = 3,
            pattern = List(9) { exact(BlockType.IRON_INGOT) },
            category = "Build"
        ),
        CraftingRecipe(
            id = "iron_ingots_from_block",
            result = ItemStack(BlockType.IRON_INGOT, 9),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.IRON_BLOCK)),
            isShapeless = true, category = "Items"
        ),
        CraftingRecipe(
            id = "gold_block",
            result = ItemStack(BlockType.GOLD_BLOCK, 1),
            width = 3, height = 3,
            pattern = List(9) { exact(BlockType.GOLD_INGOT) },
            category = "Build"
        ),
        CraftingRecipe(
            id = "gold_ingots_from_block",
            result = ItemStack(BlockType.GOLD_INGOT, 9),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.GOLD_BLOCK)),
            isShapeless = true, category = "Items"
        ),
        CraftingRecipe(
            id = "diamond_block",
            result = ItemStack(BlockType.DIAMOND_BLOCK, 1),
            width = 3, height = 3,
            pattern = List(9) { exact(BlockType.DIAMOND) },
            category = "Build"
        ),
        CraftingRecipe(
            id = "diamonds_from_block",
            result = ItemStack(BlockType.DIAMOND, 9),
            width = 1, height = 1,
            pattern = listOf(exact(BlockType.DIAMOND_BLOCK)),
            isShapeless = true, category = "Items"
        )
    )

    /**
     * Finds the matching CraftingRecipe for the given square grid (row-major).
     * Supports gridDim = 2 (4-slot personal inventory crafting) and gridDim = 3 (9-slot Crafting Table).
     * Recipes larger than gridDim x gridDim are rejected so 3x3 recipes remain exclusive to Crafting Table.
     */
    fun findMatch(grid: List<ItemStack>, gridDim: Int = 3): CraftingRecipe? {
        val dim = gridDim.coerceIn(2, 3)
        val cellCount = dim * dim
        if (grid.size < cellCount) return null

        // Collect bounding box of non-empty cells
        var minR = dim
        var maxR = -1
        var minC = dim
        var maxC = -1
        val nonEmptyItems = ArrayList<BlockType>()

        for (r in 0 until dim) {
            for (c in 0 until dim) {
                val stack = grid[r * dim + c]
                if (!stack.isEmpty) {
                    if (r < minR) minR = r
                    if (r > maxR) maxR = r
                    if (c < minC) minC = c
                    if (c > maxC) maxC = c
                    nonEmptyItems.add(stack.type)
                }
            }
        }
        if (nonEmptyItems.isEmpty()) return null

        val boxW = maxC - minC + 1
        val boxH = maxR - minR + 1

        for (recipe in ALL_RECIPES) {
            if (recipe.width > dim || recipe.height > dim) continue
            if (recipe.isShapeless) {
                val required = recipe.pattern.filterNotNull()
                if (required.size > cellCount || required.size != nonEmptyItems.size) continue
                val remaining = nonEmptyItems.toMutableList()
                var matchedAll = true
                for (matcher in required) {
                    val idx = remaining.indexOfFirst { matcher.matches(it) }
                    if (idx >= 0) {
                        remaining.removeAt(idx)
                    } else {
                        matchedAll = false
                        break
                    }
                }
                if (matchedAll) return recipe
            } else {
                if (recipe.width != boxW || recipe.height != boxH) continue
                var matched = true
                for (r in 0 until boxH) {
                    for (c in 0 until boxW) {
                        val expected = recipe.pattern[r * recipe.width + c]
                        val actual = grid[(minR + r) * dim + (minC + c)]
                        if (expected == null) {
                            if (!actual.isEmpty) {
                                matched = false
                                break
                            }
                        } else {
                            if (actual.isEmpty || !expected.matches(actual.type)) {
                                matched = false
                                break
                            }
                        }
                    }
                    if (!matched) break
                }
                if (matched) return recipe
            }
        }
        return null
    }

    /**
     * Checks if the player's hotbar + backpack have enough materials for this recipe.
     */
    fun canCraftFromInventory(
        recipe: CraftingRecipe,
        hotbar: List<ItemStack>,
        main: List<ItemStack>
    ): Boolean {
        val pool = ArrayList<BlockType>()
        for (s in hotbar) if (!s.isEmpty) repeat(s.count) { pool.add(s.type) }
        for (s in main) if (!s.isEmpty) repeat(s.count) { pool.add(s.type) }

        for (req in recipe.pattern) {
            if (req == null) continue
            val idx = pool.indexOfFirst { req.matches(it) }
            if (idx < 0) return false
            pool.removeAt(idx)
        }
        return true
    }
}
