package com.example.game

import com.example.game.engine.BlockContainerManager
import com.example.game.engine.BlockType
import com.example.game.engine.Chunk
import com.example.game.engine.CraftingRecipes
import com.example.game.engine.FurnaceState
import com.example.game.engine.ItemStack
import com.example.game.engine.Player
import com.example.game.engine.VoxelWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Update123MechanicsTest {

    @Test
    fun crouchToggleLowersEyeHeightAndReducesWalkSpeed() {
        val world = VoxelWorld(seed = 1L, worldType = "flat")
        val standing = Player(posX = 4.5f, posY = 20f, posZ = 4.5f)
        val crouching = Player(posX = 4.5f, posY = 20f, posZ = 4.5f)

        // Build solid flat floor beneath both players
        for (x in 0..10) {
            for (z in 0..10) {
                world.setBlock(x, 19, z, BlockType.STONE)
            }
        }

        assertFalse(crouching.isCrouching)
        assertTrue(crouching.toggleCrouch(world))
        assertTrue(crouching.isCrouching)

        standing.inputForward = 1f
        crouching.inputForward = 1f
        repeat(25) {
            standing.update(world, 0.04f)
            crouching.update(world, 0.04f)
        }

        assertTrue(
            "Expected crouch eyeY (${crouching.eyeY}) < standing eyeY (${standing.eyeY})",
            crouching.eyeY < standing.eyeY - 0.25f
        )
        assertTrue(
            "Expected crouch travel (${crouching.posZ}) < standing travel (${standing.posZ})",
            crouching.posZ < standing.posZ
        )
    }

    @Test
    fun crouchPreventsWalkingOffLedge() {
        val world = VoxelWorld(seed = 2L, worldType = "flat")
        // Single support block at (4, 19, 4)
        world.setBlock(4, 19, 4, BlockType.STONE)

        val player = Player(posX = 4.5f, posY = 20f, posZ = 4.5f)
        player.isOnGround = true
        player.toggleCrouch(world)
        player.inputForward = 1f

        repeat(40) {
            player.update(world, 0.03f)
        }

        assertTrue(
            "Crouching player should stay supported on ledge, posZ=${player.posZ}",
            player.posZ <= 5.35f
        )
    }

    @Test
    fun crouchBlocksUncrouchUnderLowCeiling() {
        val world = VoxelWorld(seed = 3L, worldType = "flat")
        world.setBlock(4, 19, 4, BlockType.STONE)
        // Ceiling leaving 1.5 blocks of headroom (y=21 starts at 21.0; player standing height is 1.8)
        world.setBlock(4, 21, 4, BlockType.STONE)

        val player = Player(posX = 4.5f, posY = 20f, posZ = 4.5f)
        assertTrue(player.toggleCrouch(world))
        assertTrue("Player must remain crouching under low ceiling", player.toggleCrouch(world))
        assertTrue(player.isCrouching)
    }

    @Test
    fun flyingCrouchDescendsAndClampsVerticalBounds() {
        val world = VoxelWorld(seed = 4L, worldType = "flat")
        val player = Player(posX = 4.5f, posY = 3.0f, posZ = 4.5f)
        player.isFlying = true
        player.isCrouching = true

        repeat(40) {
            player.update(world, 0.04f)
        }
        assertEquals(1.0f, player.posY, 0.001f)

        player.isCrouching = false
        player.posY = (Chunk.HEIGHT - 3).toFloat()
        player.inputJump = true
        repeat(40) {
            player.update(world, 0.04f)
        }
        assertEquals((Chunk.HEIGHT - 2).toFloat(), player.posY, 0.001f)
    }

    @Test
    fun bakingRecipeAndExtraFuelsAreConfigured() {
        val containers = BlockContainerManager()
        assertEquals(BlockType.BRICK, containers.smeltingResultFor(BlockType.DIRT))
        assertEquals(8.0f, containers.fuelDurationSec(BlockType.OAK_FENCE), 0.001f)
        assertEquals(8.0f, containers.fuelDurationSec(BlockType.OAK_FENCE_GATE), 0.001f)
        assertEquals(6.0f, containers.fuelDurationSec(BlockType.WOODEN_PICKAXE), 0.001f)
        assertEquals(6.0f, containers.fuelDurationSec(BlockType.WOODEN_SWORD), 0.001f)
    }

    @Test
    fun importFurnacesSanitizesInvalidTimers() {
        val containers = BlockContainerManager()
        containers.importFurnaces(
            mapOf(
                "1,20,3" to FurnaceState(
                    input = ItemStack(BlockType.DIRT, 4, 0),
                    fuel = ItemStack(BlockType.COAL, 2, 0),
                    output = ItemStack.EMPTY,
                    burnTimeSec = Float.NaN,
                    maxBurnTimeSec = -10f,
                    cookProgressSec = 999f
                )
            )
        )
        val restored = containers.getFurnaceState(1, 20, 3)
        assertEquals(0f, restored.burnTimeSec, 0.0001f)
        assertEquals(0f, restored.maxBurnTimeSec, 0.0001f)
        assertEquals(BlockContainerManager.COOK_TIME_SEC, restored.cookProgressSec, 0.0001f)
    }

    @Test
    fun craftingRecipeIdsAreUnique() {
        val ids = CraftingRecipes.ALL_RECIPES.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
