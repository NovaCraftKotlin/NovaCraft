package com.example.game

import com.example.game.engine.BlockFacing
import com.example.game.engine.BlockType
import com.example.game.engine.MobManager
import com.example.game.engine.ParticleSystem
import com.example.game.engine.Player
import com.example.game.engine.RedstoneEngine
import com.example.game.engine.VoxelWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Update124RedstoneTest {

    private fun newTestWorld(): VoxelWorld {
        val world = VoxelWorld(seed = 124L, worldType = "flat")
        // Clear a clean working area at y=20..23 with solid stone floor at y=19
        for (x in 0..40) {
            for (z in 0..6) {
                world.setBlock(x, 19, z, BlockType.STONE)
                for (y in 20..24) {
                    world.setBlock(x, y, z, BlockType.AIR)
                }
            }
        }
        return world
    }

    @Test
    fun redstoneDustReachesExactly15BlocksThenStops() {
        val world = newTestWorld()
        world.setBlock(0, 20, 2, BlockType.REDSTONE_BLOCK)
        for (x in 1..18) {
            world.setBlock(x, 20, 2, BlockType.REDSTONE)
        }
        world.redstoneEngine.rebuildFromWorld(world)

        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(1, 20, 2))
        assertEquals(14, world.redstoneEngine.getRedstonePowerLevel(2, 20, 2))
        assertEquals(1, world.redstoneEngine.getRedstonePowerLevel(15, 20, 2))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(16, 20, 2))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(17, 20, 2))
        assertFalse(world.redstoneEngine.isRedstoneLit(16, 20, 2))
    }

    @Test
    fun repeaterRestoresFullSignalForAnother15Blocks() {
        val world = newTestWorld()
        val player = Player(2f, 20f, 2f)
        val mobs = MobManager()
        val particles = ParticleSystem()

        world.setBlock(0, 20, 2, BlockType.REDSTONE_BLOCK)
        for (x in 1..15) {
            world.setBlock(x, 20, 2, BlockType.REDSTONE)
        }
        world.setBlock(16, 20, 2, BlockType.REPEATER)
        world.redstoneEngine.onPlayerPlacedBlock(
            16, 20, 2, BlockType.REPEATER,
            0, 1, 0, -90f, floatArrayOf(1f, 0f, 0f), world
        )
        assertEquals(BlockFacing.EAST, world.redstoneEngine.getRepeaterState(16, 20, 2)?.facing)
        for (x in 17..33) {
            world.setBlock(x, 20, 2, BlockType.REDSTONE)
        }

        // Advance repeater delay ticks (0.10s each + margin)
        repeat(10) {
            world.redstoneEngine.tick(0.04f, world, player, mobs, particles)
        }

        assertTrue(world.redstoneEngine.getRepeaterState(16, 20, 2)?.isPowered == true)
        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(17, 20, 2))
        assertEquals(1, world.redstoneEngine.getRedstonePowerLevel(31, 20, 2))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(32, 20, 2))
    }

    @Test
    fun redstonePassesThroughMetalBlocksAndStillStopsAt15() {
        val world = newTestWorld()
        world.setBlock(0, 20, 2, BlockType.REDSTONE_BLOCK)
        world.setBlock(1, 20, 2, BlockType.REDSTONE)      // 15
        world.setBlock(2, 20, 2, BlockType.IRON_BLOCK)    // 14
        world.setBlock(3, 20, 2, BlockType.GOLD_BLOCK)    // 13
        world.setBlock(4, 20, 2, BlockType.DIAMOND_BLOCK) // 12
        for (x in 5..17) {
            world.setBlock(x, 20, 2, BlockType.REDSTONE)
        }
        world.redstoneEngine.rebuildFromWorld(world)

        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(1, 20, 2))
        assertEquals(14, world.redstoneEngine.getConductorPowerLevel(2, 20, 2))
        assertEquals(13, world.redstoneEngine.getConductorPowerLevel(3, 20, 2))
        assertEquals(12, world.redstoneEngine.getConductorPowerLevel(4, 20, 2))
        assertEquals(11, world.redstoneEngine.getRedstonePowerLevel(5, 20, 2))
        assertEquals(1, world.redstoneEngine.getRedstonePowerLevel(15, 20, 2))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(16, 20, 2))
    }

    @Test
    fun stoneDoesNotConductDustToDustUnlikeIronBlock() {
        val world = newTestWorld()
        world.setBlock(0, 20, 2, BlockType.REDSTONE_BLOCK)
        world.setBlock(1, 20, 2, BlockType.REDSTONE)
        world.setBlock(2, 20, 2, BlockType.STONE)
        world.setBlock(3, 20, 2, BlockType.REDSTONE)
        world.redstoneEngine.rebuildFromWorld(world)

        assertFalse(RedstoneEngine.isMetalConductor(BlockType.STONE))
        assertEquals(15, world.redstoneEngine.getRedstonePowerLevel(1, 20, 2))
        assertEquals(0, world.redstoneEngine.getConductorPowerLevel(2, 20, 2))
        assertEquals(0, world.redstoneEngine.getRedstonePowerLevel(3, 20, 2))
    }

    @Test
    fun glassDoesNotCutStepDownWireWhileStoneDoes() {
        val glassWorld = newTestWorld()
        glassWorld.setBlock(0, 21, 2, BlockType.REDSTONE_BLOCK)
        glassWorld.setBlock(1, 21, 2, BlockType.REDSTONE)
        glassWorld.setBlock(2, 21, 2, BlockType.GLASS)
        glassWorld.setBlock(2, 20, 2, BlockType.REDSTONE)
        glassWorld.redstoneEngine.rebuildFromWorld(glassWorld)
        assertEquals(14, glassWorld.redstoneEngine.getRedstonePowerLevel(2, 20, 2))

        val stoneWorld = newTestWorld()
        stoneWorld.setBlock(0, 21, 2, BlockType.REDSTONE_BLOCK)
        stoneWorld.setBlock(1, 21, 2, BlockType.REDSTONE)
        stoneWorld.setBlock(2, 21, 2, BlockType.STONE)
        stoneWorld.setBlock(2, 20, 2, BlockType.REDSTONE)
        stoneWorld.redstoneEngine.rebuildFromWorld(stoneWorld)
        assertEquals(0, stoneWorld.redstoneEngine.getRedstonePowerLevel(2, 20, 2))
    }

    @Test
    fun dustOnMetalBlockPowersLampOnOppositeSide() {
        val world = newTestWorld()
        world.setBlock(0, 21, 2, BlockType.REDSTONE_BLOCK)
        world.setBlock(1, 21, 2, BlockType.REDSTONE)
        world.setBlock(1, 20, 2, BlockType.IRON_BLOCK)
        world.setBlock(1, 19, 2, BlockType.REDSTONE_LAMP)
        world.redstoneEngine.rebuildFromWorld(world)

        assertEquals(14, world.redstoneEngine.getConductorPowerLevel(1, 20, 2))
        assertEquals(BlockType.REDSTONE_LAMP_ON, world.getBlock(1, 19, 2))
    }
}
