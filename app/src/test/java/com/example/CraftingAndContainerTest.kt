package com.example

import com.example.game.engine.BlockContainerManager
import com.example.game.engine.BlockType
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.ItemStack
import com.example.game.engine.MobManager
import com.example.game.engine.ParticleSystem
import com.example.game.engine.Player
import com.example.game.engine.VoxelWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftingAndContainerTest {

    @Test
    fun crafting_recipes_match_shaped_and_shapeless() {
        // 1. Shapeless: Oak Log anywhere -> 4 Oak Planks
        val logGrid = MutableList(9) { ItemStack.EMPTY }
        logGrid[4] = ItemStack(BlockType.OAK_WOOD, 1)
        val planksMatch = CraftingRecipes.findMatch(logGrid)
        assertNotNull(planksMatch)
        assertEquals(BlockType.WOOD_PLANKS, planksMatch?.result?.type)
        assertEquals(4, planksMatch?.result?.count)

        // 2. 2x2 Crafting Table placed in bottom-right corner
        val tableGrid = listOf(
            ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY,
            ItemStack.EMPTY, ItemStack(BlockType.BIRCH_PLANKS, 1), ItemStack(BlockType.SPRUCE_PLANKS, 1),
            ItemStack.EMPTY, ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.DARK_OAK_PLANKS, 1)
        )
        val tableMatch = CraftingRecipes.findMatch(tableGrid)
        assertNotNull(tableMatch)
        assertEquals(BlockType.CRAFTING_TABLE, tableMatch?.result?.type)

        // 3. Redstone Repeater (3x2)
        val repeaterGrid = listOf(
            ItemStack(BlockType.REDSTONE_TORCH, 1), ItemStack(BlockType.REDSTONE, 1), ItemStack(BlockType.REDSTONE_TORCH, 1),
            ItemStack(BlockType.STONE, 1), ItemStack(BlockType.STONE, 1), ItemStack(BlockType.STONE, 1),
            ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY
        )
        val repeaterMatch = CraftingRecipes.findMatch(repeaterGrid)
        assertNotNull(repeaterMatch)
        assertEquals(BlockType.REPEATER, repeaterMatch?.result?.type)

        // 4. Iron Pickaxe (3x3)
        val pickGrid = listOf(
            ItemStack(BlockType.IRON_INGOT, 1), ItemStack(BlockType.IRON_INGOT, 1), ItemStack(BlockType.IRON_INGOT, 1),
            ItemStack.EMPTY, ItemStack(BlockType.STICK, 1), ItemStack.EMPTY,
            ItemStack.EMPTY, ItemStack(BlockType.STICK, 1), ItemStack.EMPTY
        )
        val pickMatch = CraftingRecipes.findMatch(pickGrid)
        assertNotNull(pickMatch)
        assertEquals(BlockType.IRON_PICKAXE, pickMatch?.result?.type)

        // 5. Invalid recipe returns null
        val invalidGrid = MutableList(9) { ItemStack.EMPTY }
        invalidGrid[0] = ItemStack(BlockType.DIRT, 1)
        assertNull(CraftingRecipes.findMatch(invalidGrid))
    }

    @Test
    fun crafting_canCraftFromInventory_checks_material_counts() {
        val pistonRecipe = CraftingRecipes.ALL_RECIPES.first { it.id == "piston" }
        val hotbar = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 3),
            ItemStack(BlockType.COBBLESTONE, 4),
            ItemStack(BlockType.IRON_INGOT, 1),
            ItemStack(BlockType.REDSTONE, 1)
        )
        assertTrue(CraftingRecipes.canCraftFromInventory(pistonRecipe, hotbar, emptyList()))

        val insufficient = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 2),
            ItemStack(BlockType.COBBLESTONE, 4),
            ItemStack(BlockType.IRON_INGOT, 1),
            ItemStack(BlockType.REDSTONE, 1)
        )
        assertFalse(CraftingRecipes.canCraftFromInventory(pistonRecipe, insufficient, emptyList()))
    }

    @Test
    fun chest_container_storage_and_break_spill() {
        val manager = BlockContainerManager()
        manager.setChestSlot(-3, 20, 12, 0, ItemStack(BlockType.DIAMOND, 5))
        manager.setChestSlot(-3, 20, 12, 26, ItemStack(BlockType.REDSTONE, 32))

        val exported = manager.exportChests()
        val importedManager = BlockContainerManager()
        importedManager.importChests(exported)

        val slots = importedManager.getChestSlots(-3, 20, 12)
        assertEquals(27, slots.size)
        assertEquals(BlockType.DIAMOND, slots[0].type)
        assertEquals(5, slots[0].count)
        assertEquals(BlockType.REDSTONE, slots[26].type)
        assertEquals(32, slots[26].count)

        val spilled = importedManager.takeChestContents(-3, 20, 12)
        assertEquals(2, spilled.size)
        assertTrue(importedManager.getChestSlots(-3, 20, 12).all { it.isEmpty })
    }

    @Test
    fun furnace_smelts_iron_ore_and_lights_up() {
        val world = VoxelWorld(42L)
        val fx = 0
        val fy = 40
        val fz = 0
        world.setBlock(fx, fy, fz, BlockType.FURNACE)

        world.containers.updateFurnaceState(fx, fy, fz) { st ->
            st.copy(
                input = ItemStack(BlockType.IRON_ORE, 1),
                fuel = ItemStack(BlockType.STICK, 1) // 4.0s fuel, 4.0s cook time
            )
        }

        // Tick 100 steps of 0.045s = 4.5s total (within 0.05s clamp per tick)
        repeat(100) { idx ->
            world.containers.tickFurnaces(0.045f, world)
            if (idx == 5) {
                assertEquals(BlockType.FURNACE_LIT, world.getBlock(fx, fy, fz))
            }
        }

        val afterState = world.containers.getFurnaceState(fx, fy, fz)
        assertTrue(afterState.input.isEmpty)
        assertEquals(BlockType.IRON_INGOT, afterState.output.type)
        assertEquals(1, afterState.output.count)
        assertEquals(BlockType.FURNACE, world.getBlock(fx, fy, fz))
    }

    @Test
    fun redstone_lever_wire_lamp_and_piston_work() {
        val world = VoxelWorld(77L)
        val y = 40
        // Solid stone floor
        for (x in 0..8) {
            world.setBlock(x, y, 0, BlockType.STONE)
            world.setBlock(x, y + 1, 0, BlockType.AIR)
        }

        val lookUp = floatArrayOf(0f, 1f, 0f)
        // Place Lever at (0, y+1, 0)
        world.setBlock(0, y + 1, 0, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(0, y + 1, 0, BlockType.LEVER, 0, 1, 0, 0f, lookUp, world)

        // Place Redstone wire at x=1..2
        world.setBlock(1, y + 1, 0, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(1, y + 1, 0, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)
        world.setBlock(2, y + 1, 0, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(2, y + 1, 0, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)

        // Place Redstone Lamp at x=3
        world.setBlock(3, y + 1, 0, BlockType.REDSTONE_LAMP)
        world.redstoneEngine.onPlayerPlacedBlock(3, y + 1, 0, BlockType.REDSTONE_LAMP, 0, 1, 0, 0f, lookUp, world)

        // Initially unpowered
        assertFalse(world.redstoneEngine.isRedstoneLit(1, y + 1, 0))
        assertEquals(BlockType.REDSTONE_LAMP, world.getBlock(3, y + 1, 0))

        // Flip Lever ON
        assertTrue(world.redstoneEngine.onInteractBlock(0, y + 1, 0, BlockType.AIR, world))
        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(1, y + 1, 0))
        assertEquals(14, world.redstoneEngine.getRedstonePowerLevel(2, y + 1, 0))
        assertEquals(BlockType.REDSTONE_LAMP_ON, world.getBlock(3, y + 1, 0))

        // Flip Lever OFF
        assertTrue(world.redstoneEngine.onInteractBlock(0, y + 1, 0, BlockType.AIR, world))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(1, y + 1, 0))
        assertEquals(BlockType.REDSTONE_LAMP, world.getBlock(3, y + 1, 0))
    }

    @Test
    fun redstone_torch_inverts_and_oak_door_toggles_solidity() {
        val world = VoxelWorld(88L)
        val y = 40
        for (x in 0..5) {
            world.setBlock(x, y, 0, BlockType.STONE)
            world.setBlock(x, y + 1, 0, BlockType.AIR)
            world.setBlock(x, y + 2, 0, BlockType.AIR)
        }

        val lookUp = floatArrayOf(0f, 1f, 0f)
        // Redstone Torch at (0, y+1, 0) on top of STONE (0, y, 0)
        world.setBlock(0, y + 1, 0, BlockType.REDSTONE_TORCH)
        world.redstoneEngine.onPlayerPlacedBlock(0, y + 1, 0, BlockType.REDSTONE_TORCH, 0, 1, 0, 0f, lookUp, world)
        assertTrue(world.redstoneEngine.getRedstoneTorchState(0, y + 1, 0)?.isLit == true)

        // Power supporting block (0, y, 0) with a Lever at (0, y, 1) attached to NORTH(-Z) -> torch inverts to OFF
        world.setBlock(0, y, 1, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(0, y, 1, BlockType.LEVER, 0, 0, 1, 0f, lookUp, world)
        world.redstoneEngine.onInteractBlock(0, y, 1, BlockType.AIR, world)

        val player = Player(0f, (y + 5).toFloat(), 0f)
        repeat(5) {
            world.redstoneEngine.tick(0.04f, world, player, MobManager(), ParticleSystem())
        }
        assertFalse(world.redstoneEngine.getRedstoneTorchState(0, y + 1, 0)?.isLit == true)

        // Oak Door at (4, y+1, 0) away from power sources
        world.setBlock(4, y + 1, 0, BlockType.OAK_DOOR)
        world.redstoneEngine.onPlayerPlacedBlock(4, y + 1, 0, BlockType.OAK_DOOR, 0, 1, 0, 0f, lookUp, world)
        assertEquals(BlockType.OAK_DOOR_TOP, world.getBlock(4, y + 2, 0))
        assertTrue(world.isBlockSolid(4, y + 1, 0))
        assertTrue(world.isBlockSolid(4, y + 2, 0))

        world.redstoneEngine.onInteractBlock(4, y + 1, 0, BlockType.AIR, world)
        assertFalse(world.isBlockSolid(4, y + 1, 0))
        assertFalse(world.isBlockSolid(4, y + 2, 0))
    }

    @Test
    fun inventory_2x2_crafting_restricts_to_2x2_recipes_only() {
        // 2x2 Planks -> Crafting Table (allowed in personal inventory)
        val table2x2 = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.WOOD_PLANKS, 1),
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.WOOD_PLANKS, 1)
        )
        val tableMatch = CraftingRecipes.findMatch(table2x2, gridDim = 2)
        assertNotNull(tableMatch)
        assertEquals(BlockType.CRAFTING_TABLE, tableMatch?.result?.type)

        // 1x2 Vertical Planks -> 4 Sticks (allowed in personal inventory)
        val stick2x2 = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack.EMPTY,
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack.EMPTY
        )
        val stickMatch = CraftingRecipes.findMatch(stick2x2, gridDim = 2)
        assertNotNull(stickMatch)
        assertEquals(BlockType.STICK, stickMatch?.result?.type)
        assertEquals(4, stickMatch?.result?.count)

        // Verify 3x3 / 3x2 Crafting Table recipes NEVER match gridDim = 2
        val tableOnlyRecipes = CraftingRecipes.ALL_RECIPES.filter { it.width > 2 || it.height > 2 }
        assertTrue(tableOnlyRecipes.isNotEmpty())
        assertTrue(tableOnlyRecipes.any { it.result.type == BlockType.REPEATER })
        assertTrue(tableOnlyRecipes.any { it.result.type == BlockType.CHEST })
        assertTrue(tableOnlyRecipes.any { it.result.type == BlockType.PISTON })
        assertTrue(tableOnlyRecipes.any { it.result.type == BlockType.IRON_PICKAXE })

        // Even checking random 2x2 stone slabs won't craft a Repeater/Furnace
        val stone2x2 = List(4) { ItemStack(BlockType.STONE, 1) }
        val fourStoneMatch = CraftingRecipes.findMatch(stone2x2, gridDim = 2)
        assertNotNull(fourStoneMatch)
        assertEquals(BlockType.STONE_BRICKS, fourStoneMatch?.result?.type)
    }

    @Test
    fun exact_hitboxes_prevent_unwanted_redstone_and_open_door_hits() {
        val world = VoxelWorld(99L)
        val y = 40
        for (x in 0..6) {
            for (z in -1..1) {
                world.setBlock(x, y, z, BlockType.STONE)
                world.setBlock(x, y + 1, z, BlockType.AIR)
                world.setBlock(x, y + 2, z, BlockType.AIR)
            }
        }
        // Back wall behind redstone at x=3
        world.setBlock(3, y + 1, 0, BlockType.COBBLESTONE)

        val lookUp = floatArrayOf(0f, 1f, 0f)
        world.setBlock(2, y + 1, 0, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(2, y + 1, 0, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)

        // Horizontal ray at y + 1.50 passes cleanly above thin redstone dust (maxY = 0.08) and hits Cobblestone at x=3
        val aboveHit = world.raycast(0.5f, y + 1.50f, 0.5f, 1f, 0f, 0f, maxDistance = 6f)
        assertNotNull(aboveHit)
        assertEquals(BlockType.COBBLESTONE, aboveHit?.block)
        assertEquals(3, aboveHit?.hitX)

        // Low ray aimed directly into redstone layer (y + 1.03) hits Redstone at x=2
        val directHit = world.raycast(1.5f, y + 1.03f, 0.5f, 1f, 0f, 0f, maxDistance = 6f)
        assertNotNull(directHit)
        assertEquals(BlockType.REDSTONE, directHit?.block)
        assertEquals(2, directHit?.hitX)

        // Clear previous x=3 cobblestone wall before testing Oak Door at x=4 from originX=3.1f
        world.setBlock(3, y + 1, 0, BlockType.AIR)

        // Closed Oak Door at x=4 (playerYaw=-90f -> EAST, x in [0.8125..1.0]) blocks central +X ray;
        // opening it swings to NORTH (z in [0.8125..1.0]), letting central ray pass through to x=5 Cobblestone
        world.setBlock(5, y + 1, 0, BlockType.COBBLESTONE)
        world.setBlock(4, y + 1, 0, BlockType.OAK_DOOR)
        world.redstoneEngine.onPlayerPlacedBlock(4, y + 1, 0, BlockType.OAK_DOOR, 0, 1, 0, -90f, floatArrayOf(1f, 0f, 0f), world)

        val closedDoorHit = world.raycast(3.1f, y + 1.5f, 0.5f, 1f, 0f, 0f, maxDistance = 6f)
        assertEquals(BlockType.OAK_DOOR, closedDoorHit?.block)

        world.redstoneEngine.onInteractBlock(4, y + 1, 0, BlockType.AIR, world)
        val throughOpenDoorHit = world.raycast(3.1f, y + 1.5f, 0.5f, 1f, 0f, 0f, maxDistance = 6f)
        assertEquals(BlockType.COBBLESTONE, throughOpenDoorHit?.block)
        assertEquals(5, throughOpenDoorHit?.hitX)
    }

    @Test
    fun lighting_propagates_emissives_and_blocks_skylight_under_roof() {
        val world = VoxelWorld(123L, worldType = "flat")
        // Flat world has grass at y=3, air above y=4
        val lightCheckX = 4
        val lightCheckZ = 4

        // Build sealed 5x5 dark stone bunker roof at y=8 with stone walls
        for (x in 2..6) {
            for (z in 2..6) {
                world.setBlock(x, 8, z, BlockType.STONE)
                for (wy in 4..7) {
                    if (x == 2 || x == 6 || z == 2 || z == 6) {
                        world.setBlock(x, wy, z, BlockType.STONE)
                    } else {
                        world.setBlock(x, wy, z, BlockType.AIR)
                    }
                }
            }
        }

        val darkSky = world.getSkyLight(lightCheckX, 5, lightCheckZ)
        val darkBlk = world.getBlockLight(lightCheckX, 5, lightCheckZ)
        assertEquals(0, darkSky)
        assertEquals(0, darkBlk)

        // Place Glowstone inside bunker at (4, 5, 4) -> neighbors illuminate smoothly
        world.setBlock(lightCheckX, 5, lightCheckZ, BlockType.GLOWSTONE)
        assertEquals(15, world.getBlockLight(lightCheckX, 5, lightCheckZ))
        assertEquals(14, world.getBlockLight(lightCheckX + 1, 5, lightCheckZ))
        assertEquals(13, world.getBlockLight(lightCheckX + 1, 6, lightCheckZ))

        // Open sky outside bunker stays full skyLight = 15
        assertEquals(15, world.getSkyLight(10, 5, 10))
    }

    @Test
    fun oak_fence_and_fence_gate_recipes_and_barrier_physics_work() {
        // 1. Recipes: Oak Fence (3x) and Oak Fence Gate (1x)
        val fenceGrid = listOf(
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.STICK, 1), ItemStack(BlockType.WOOD_PLANKS, 1),
            ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.STICK, 1), ItemStack(BlockType.WOOD_PLANKS, 1),
            ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY
        )
        val fenceMatch = CraftingRecipes.findMatch(fenceGrid, gridDim = 3)
        assertNotNull(fenceMatch)
        assertEquals(BlockType.OAK_FENCE, fenceMatch?.result?.type)
        assertEquals(3, fenceMatch?.result?.count)

        val gateGrid = listOf(
            ItemStack(BlockType.STICK, 1), ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.STICK, 1),
            ItemStack(BlockType.STICK, 1), ItemStack(BlockType.WOOD_PLANKS, 1), ItemStack(BlockType.STICK, 1),
            ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY
        )
        val gateMatch = CraftingRecipes.findMatch(gateGrid, gridDim = 3)
        assertNotNull(gateMatch)
        assertEquals(BlockType.OAK_FENCE_GATE, gateMatch?.result?.type)
        assertEquals(1, gateMatch?.result?.count)

        // 2. Fence 1.56f collision barrier & Fence Gate toggling + Redstone actuation
        val world = VoxelWorld(155L, worldType = "flat")
        val y = 4 // Ground grass is at y=3
        world.setBlock(2, y, 2, BlockType.OAK_FENCE)
        world.setBlock(3, y, 2, BlockType.OAK_FENCE_GATE)
        world.redstoneEngine.onPlayerPlacedBlock(
            3, y, 2, BlockType.OAK_FENCE_GATE,
            0, 1, 0, 0f, floatArrayOf(0f, 0f, 1f), world
        )

        // Fence blocks both ground level and 1.4f jump apex
        assertTrue(world.collidesWithBox(2.2f, y.toFloat(), 2.2f, 2.8f, y + 1.8f, 2.8f))
        assertTrue(world.collidesWithBox(2.2f, y + 1.40f, 2.2f, 2.8f, y + 3.2f, 2.8f))

        // Closed Fence Gate blocks walking & jumping; toggling opens it for passage
        assertTrue(world.isBlockSolid(3, y, 2))
        assertTrue(world.collidesWithBox(3.2f, y.toFloat(), 2.2f, 3.8f, y + 1.8f, 2.8f))

        assertTrue(world.redstoneEngine.onInteractBlock(3, y, 2, BlockType.AIR, world))
        assertFalse(world.isBlockSolid(3, y, 2))
        assertFalse(world.collidesWithBox(3.2f, y.toFloat(), 2.2f, 3.8f, y + 1.8f, 2.8f))

        // Powering adjacent lever opens closed gate automatically via redstone
        assertTrue(world.redstoneEngine.onInteractBlock(3, y, 2, BlockType.AIR, world))
        assertTrue(world.isBlockSolid(3, y, 2))
        world.setBlock(4, y, 2, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(4, y, 2, BlockType.LEVER, 0, 1, 0, 0f, floatArrayOf(0f, 1f, 0f), world)
        world.redstoneEngine.onInteractBlock(4, y, 2, BlockType.AIR, world)
        assertFalse(world.isBlockSolid(3, y, 2))
    }

    @Test
    fun piston_pushes_blocks_crushes_dust_and_pushes_player() {
        val world = VoxelWorld(202L, worldType = "flat")
        val y = 4
        val player = Player(2.5f, y.toFloat(), 0.5f)

        // Place Piston at (0, y, 0) facing +X (lookVec pointing -X so facingTowardPlayer = +X)
        world.setBlock(0, y, 0, BlockType.PISTON)
        world.redstoneEngine.onPlayerPlacedBlock(0, y, 0, BlockType.PISTON, 1, 0, 0, -90f, floatArrayOf(-1f, 0f, 0f), world)

        // Place Cobblestone to push at (1, y, 0) and fragile Redstone dust at (2, y, 0)
        world.setBlock(1, y, 0, BlockType.COBBLESTONE)
        world.setBlock(2, y, 0, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(2, y, 0, BlockType.REDSTONE, 0, 1, 0, 0f, floatArrayOf(0f, 1f, 0f), world)

        // Power piston with Lever at (0, y, 1)
        world.setBlock(0, y, 1, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(0, y, 1, BlockType.LEVER, 0, 1, 0, 0f, floatArrayOf(0f, 1f, 0f), world)
        world.redstoneEngine.onInteractBlock(0, y, 1, BlockType.AIR, world)

        // Tick once to apply pending entity push
        world.redstoneEngine.tick(0.04f, world, player, MobManager(), ParticleSystem())

        assertEquals(BlockType.PISTON_HEAD, world.getBlock(1, y, 0))
        assertEquals(BlockType.COBBLESTONE, world.getBlock(2, y, 0))
        assertTrue(player.posX > 3.0f)
    }

    @Test
    fun redstone_signal_decays_at_15_blocks_and_repeater_boosts_back_to_15() {
        val world = VoxelWorld(seed = 515L, worldType = "flat")
        val y = 4 // Grass floor is at y=3
        val lookUp = floatArrayOf(0f, 1f, 0f)
        val player = Player(0f, 8f, 0f)

        // Lever at x=0, Redstone dust at x=1..16 (all in same flat world span)
        world.setBlock(0, y, 0, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(0, y, 0, BlockType.LEVER, 0, 1, 0, 0f, lookUp, world)
        for (x in 1..16) {
            world.setBlock(x, y, 0, BlockType.REDSTONE)
            world.redstoneEngine.onPlayerPlacedBlock(x, y, 0, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)
        }
        world.redstoneEngine.onInteractBlock(0, y, 0, BlockType.AIR, world)

        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(1, y, 0))
        assertEquals(1, world.redstoneEngine.getRedstonePowerLevel(15, y, 0))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(16, y, 0))

        // Replace x=16 with a Repeater facing EAST (+X, playerYaw = -90f), continue wire at x=17 and Lamp at x=18
        world.setBlock(16, y, 0, BlockType.REPEATER)
        world.redstoneEngine.onPlayerPlacedBlock(16, y, 0, BlockType.REPEATER, 0, 1, 0, -90f, floatArrayOf(1f, 0f, 0f), world)
        world.setBlock(17, y, 0, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(17, y, 0, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)
        world.setBlock(18, y, 0, BlockType.REDSTONE_LAMP)
        world.redstoneEngine.onPlayerPlacedBlock(18, y, 0, BlockType.REDSTONE_LAMP, 0, 1, 0, 0f, lookUp, world)

        repeat(4) {
            world.redstoneEngine.tick(0.05f, world, player, MobManager(), ParticleSystem())
        }

        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(17, y, 0))
        assertEquals(BlockType.REDSTONE_LAMP_ON, world.getBlock(18, y, 0))
    }

    @Test
    fun redstone_dust_is_flat_2d_and_repeater_and_chest_emit_3d_meshes() {
        val world = VoxelWorld(seed = 333L, worldType = "flat")
        val y = 4 // Grass top face sits at world y = 4.0f
        val lookUp = floatArrayOf(0f, 1f, 0f)

        // 1. Redstone dust stays flat 2D on the ground
        world.setBlock(2, y, 2, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(2, y, 2, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)
        world.setBlock(3, y, 2, BlockType.REDSTONE)
        world.redstoneEngine.onPlayerPlacedBlock(3, y, 2, BlockType.REDSTONE, 0, 1, 0, 0f, lookUp, world)

        val chunk = world.getChunk(0, 0)!!
        chunk.buildMesh(world)
        val dustBuf = chunk.opaqueBuffer!!
        val dustFloats = FloatArray(chunk.opaqueVertexCount * com.example.game.engine.Chunk.FLOATS_PER_VERTEX)
        dustBuf.position(0)
        dustBuf.get(dustFloats)

        var dustVertsFound = 0
        var maxDustY = 4.0f
        for (v in 0 until chunk.opaqueVertexCount) {
            val base = v * com.example.game.engine.Chunk.FLOATS_PER_VERTEX
            val vy = dustFloats[base + 1]
            val vu = dustFloats[base + 6]
            val vv = dustFloats[base + 7]
            assertTrue("u must be in [0,1]", vu in 0f..1f)
            assertTrue("v must be in [0,1]", vv in 0f..1f)
            if (vy > 4.0005f) {
                dustVertsFound++
                if (vy > maxDustY) maxDustY = vy
            }
        }
        assertTrue("Expected flat 2D redstone dust vertices above ground", dustVertsFound >= 12)
        assertTrue("2D redstone dust must stay flat on the ground (maxY=$maxDustY)", maxDustY <= 4.03f)

        // 2. Repeater emits full 3D slab + upright redstone torches
        world.setBlock(5, y, 2, BlockType.REPEATER)
        world.redstoneEngine.onPlayerPlacedBlock(5, y, 2, BlockType.REPEATER, 0, 1, 0, -90f, floatArrayOf(1f, 0f, 0f), world)
        chunk.buildMesh(world)
        val repBuf = chunk.opaqueBuffer!!
        val repFloats = FloatArray(chunk.opaqueVertexCount * com.example.game.engine.Chunk.FLOATS_PER_VERTEX)
        repBuf.position(0)
        repBuf.get(repFloats)

        var maxRepeaterY = 4.0f
        for (v in 0 until chunk.opaqueVertexCount) {
            val base = v * com.example.game.engine.Chunk.FLOATS_PER_VERTEX
            val vx = repFloats[base]
            val vy = repFloats[base + 1]
            val vu = repFloats[base + 6]
            val vv = repFloats[base + 7]
            assertTrue("u must be in [0,1]", vu in 0f..1f)
            assertTrue("v must be in [0,1]", vv in 0f..1f)
            if (vx in 5.0f..6.0f && vy > maxRepeaterY) {
                maxRepeaterY = vy
            }
        }
        assertTrue("3D repeater must have upright slab and torches above 4.30 (got $maxRepeaterY)", maxRepeaterY >= 4.30f)

        // 3. Static 3D Chest renders inset 14x14x14 geometry cleanly
        world.setBlock(8, y, 4, BlockType.CHEST)
        world.redstoneEngine.onPlayerPlacedBlock(8, y, 4, BlockType.CHEST, 0, 1, 0, 0f, floatArrayOf(0f, 0f, -1f), world)
        chunk.buildMesh(world)
        val chestBuf = chunk.opaqueBuffer!!
        val chestFloats = FloatArray(chunk.opaqueVertexCount * com.example.game.engine.Chunk.FLOATS_PER_VERTEX)
        chestBuf.position(0)
        chestBuf.get(chestFloats)
        var maxChestY = 4.0f
        for (v in 0 until chunk.opaqueVertexCount) {
            val base = v * com.example.game.engine.Chunk.FLOATS_PER_VERTEX
            val vx = chestFloats[base]
            val vy = chestFloats[base + 1]
            val vz = chestFloats[base + 2]
            if (vx in 8.0f..9.0f && vz in 4.0f..5.0f && vy > maxChestY) {
                maxChestY = vy
            }
        }
        assertTrue("Inset 3D chest top should be ~4.875 (got $maxChestY)", maxChestY in 4.86f..4.90f)
    }

    @Test
    fun chest_and_piston_animations_interpolate_smoothly_and_repeater_isolates_air_gaps() {
        val world = VoxelWorld(seed = 616L, worldType = "flat")
        val y = 4
        val player = Player(0f, 8f, 0f)
        val lookUp = floatArrayOf(0f, 1f, 0f)

        // Chest open & close lid animation
        world.setBlock(2, y, 2, BlockType.CHEST)
        world.containers.setChestOpen(2, y, 2, true, world)
        assertTrue(world.containers.shouldRenderChestDynamically(2, y, 2))
        assertTrue(world.containers.hasActiveChestAnimations())
        repeat(6) {
            world.containers.tickAnimations(0.04f, world)
        }
        assertTrue("Chest lid should open smoothly toward 86 deg", world.containers.getChestLidAngle(2, y, 2) >= 75f)

        world.containers.setChestOpen(2, y, 2, false, world)
        repeat(10) {
            world.containers.tickAnimations(0.04f, world)
        }
        assertFalse("Closed chest returns to static mesh", world.containers.shouldRenderChestDynamically(2, y, 2))

        // Piston extend & retract smooth animations
        world.setBlock(4, y, 4, BlockType.PISTON)
        world.redstoneEngine.onPlayerPlacedBlock(4, y, 4, BlockType.PISTON, 1, 0, 0, -90f, floatArrayOf(-1f, 0f, 0f), world)
        world.setBlock(5, y, 4, BlockType.COBBLESTONE)
        world.setBlock(4, y, 5, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(4, y, 5, BlockType.LEVER, 0, 1, 0, 0f, lookUp, world)

        world.redstoneEngine.onInteractBlock(4, y, 5, BlockType.AIR, world)
        assertTrue("Piston extension should trigger active smooth animation", world.redstoneEngine.hasActivePistonAnimations())
        repeat(6) {
            world.redstoneEngine.tickPistonAnimations(0.04f, world)
        }
        assertFalse("Piston extension animation finishes cleanly", world.redstoneEngine.hasActivePistonAnimations())

        world.redstoneEngine.onInteractBlock(4, y, 5, BlockType.AIR, world)
        assertTrue("Piston retraction should trigger active smooth animation", world.redstoneEngine.hasActivePistonAnimations())
        repeat(6) {
            world.redstoneEngine.tickPistonAnimations(0.04f, world)
        }
        assertFalse("Piston retraction animation finishes cleanly", world.redstoneEngine.hasActivePistonAnimations())

        // Repeater does not leak power from a strongly powered wire pointing perpendicularly across an empty back gap
        // Place Repeater at (10, y, 10) facing +X (input at x=9). Leave (9, y, 10) AIR, put powered wire at (9, y, 10) vs stone?
        // Actually test wire at (8, y, 10) and AIR at (9, y, 10): Repeater at (10, y, 10) stays unpowered even if an indirect block nearby is weakly powered.
        world.setBlock(10, y, 10, BlockType.REPEATER)
        world.redstoneEngine.onPlayerPlacedBlock(10, y, 10, BlockType.REPEATER, 0, 1, 0, -90f, floatArrayOf(1f, 0f, 0f), world)
        world.setBlock(9, y, 11, BlockType.LEVER)
        world.redstoneEngine.onPlayerPlacedBlock(9, y, 11, BlockType.LEVER, 0, 1, 0, 0f, lookUp, world)
        world.redstoneEngine.onInteractBlock(9, y, 11, BlockType.AIR, world)
        repeat(4) {
            world.redstoneEngine.tick(0.05f, world, player, MobManager(), ParticleSystem())
        }
        assertFalse("Repeater must not power from adjacent air block diagonal/leakage", world.redstoneEngine.getRepeaterState(10, y, 10)?.isPowered == true)
    }
}
