package com.example.game

import com.example.game.engine.BlockType
import com.example.game.engine.ChatCommandEngine
import com.example.game.engine.GameCommand
import com.example.game.engine.ItemStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCommandEngineTest {

    @Test
    fun plainTextReturnsNull() {
        assertNull(ChatCommandEngine.parse("hello world", 0f, 70f, 0f))
        assertNull(ChatCommandEngine.parse("  nice house!  ", 1f, 65f, -3f))
    }

    @Test
    fun timeSetPresetsAndNumericTicks() {
        val day = ChatCommandEngine.parse("/time set day", 0f, 70f, 0f) as GameCommand.TimeSet
        assertEquals(1000, day.ticks)
        assertEquals(1000f / 24000f, day.timeOfDay, 0.0001f)

        val noon = ChatCommandEngine.parse("/time noon", 0f, 70f, 0f) as GameCommand.TimeSet
        assertEquals(6000, noon.ticks)
        assertEquals(0.25f, noon.timeOfDay, 0.0001f)

        val night = ChatCommandEngine.parse("/time set night", 0f, 70f, 0f) as GameCommand.TimeSet
        assertEquals(13000, night.ticks)

        val custom = ChatCommandEngine.parse("/time set 26000", 0f, 70f, 0f) as GameCommand.TimeSet
        assertEquals(2000, custom.ticks)

        assertTrue(ChatCommandEngine.parse("/time add 3000", 0f, 70f, 0f) is GameCommand.TimeAdd)
        assertTrue(ChatCommandEngine.parse("/time query", 0f, 70f, 0f) is GameCommand.TimeQuery)
    }

    @Test
    fun giveSupportsAliasesSelectorsPrefixesAndMultiWordNames() {
        val diamond = ChatCommandEngine.parse("/give diamond 64", 0f, 70f, 0f) as GameCommand.Give
        assertEquals(BlockType.DIAMOND, diamond.block)
        assertEquals(64, diamond.count)

        val prefixed = ChatCommandEngine.parse("/give @s minecraft:oak_planks 32", 0f, 70f, 0f) as GameCommand.Give
        assertEquals(BlockType.WOOD_PLANKS, prefixed.block)
        assertEquals(32, prefixed.count)

        val multiWord = ChatCommandEngine.parse("/give grass block 12", 0f, 70f, 0f) as GameCommand.Give
        assertEquals(BlockType.GRASS, multiWord.block)
        assertEquals(12, multiWord.count)

        val clamped = ChatCommandEngine.parse("/give torch 999", 0f, 70f, 0f) as GameCommand.Give
        assertEquals(ChatCommandEngine.MAX_GIVE_COUNT, clamped.count)
    }

    @Test
    fun giveItemsSplitsStacksAndReportsOverflow() {
        val hotbar = List(9) { ItemStack.EMPTY }
        val main = List(27) { ItemStack.EMPTY }
        val result = ChatCommandEngine.giveItems(hotbar, main, BlockType.DIAMOND, 130)
        assertEquals(130, result.addedCount)
        assertEquals(0, result.remainingCount)
        assertEquals(64, result.hotbar[0].count)
        assertEquals(64, result.hotbar[1].count)
        assertEquals(2, result.hotbar[2].count)
    }

    @Test
    fun giveItemsHandlesFullInventory() {
        val fullHotbar = List(9) { ItemStack(BlockType.STONE, 64, 0) }
        val fullMain = List(27) { ItemStack(BlockType.STONE, 64, 0) }
        val result = ChatCommandEngine.giveItems(fullHotbar, fullMain, BlockType.DIAMOND, 10)
        assertEquals(0, result.addedCount)
        assertEquals(10, result.remainingCount)
    }

    @Test
    fun teleportHandlesAbsoluteAndRelativeCoordinates() {
        val abs = ChatCommandEngine.parse("/tp 12 80 -5.5", 1f, 64f, 2f) as GameCommand.Teleport
        assertEquals(12f, abs.x, 0.001f)
        assertEquals(80f, abs.y, 0.001f)
        assertEquals(-5.5f, abs.z, 0.001f)

        val rel = ChatCommandEngine.parse("/tp @s ~+10 ~ ~-3", 5f, 70f, 8f) as GameCommand.Teleport
        assertEquals(15f, rel.x, 0.001f)
        assertEquals(70f, rel.y, 0.001f)
        assertEquals(5f, rel.z, 0.001f)

        assertTrue(ChatCommandEngine.parse("/tp 10 20", 0f, 70f, 0f) is GameCommand.Invalid)
        assertTrue(ChatCommandEngine.parse("/tp abc 70 0", 0f, 70f, 0f) is GameCommand.Invalid)
    }

    @Test
    fun helpClearAndUnknownCommands() {
        assertTrue(ChatCommandEngine.parse("/help", 0f, 70f, 0f) is GameCommand.Help)
        assertTrue(ChatCommandEngine.parse("/clear", 0f, 70f, 0f) is GameCommand.ClearChat)
        assertTrue(ChatCommandEngine.parse("/flyfast", 0f, 70f, 0f) is GameCommand.Unknown)
    }

    @Test
    fun suggestReturnsContextualChips() {
        assertEquals(ChatCommandEngine.QUICK_CHIPS, ChatCommandEngine.suggest(""))
        assertTrue(ChatCommandEngine.suggest("/ti").any { it.startsWith("/time") })
        assertTrue(ChatCommandEngine.suggest("/time set n").contains("/time set night"))
        assertTrue(ChatCommandEngine.suggest("/give dia").any { it.contains("diamond") })
        assertTrue(ChatCommandEngine.suggest("/tp ").any { it.startsWith("/tp") })
    }
}
