package com.example

import com.example.game.engine.NovaCraftStorage
import com.example.game.engine.WorldMetadata
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class NovaCraftStorageTest {

    @Test
    fun base64_skin_txt_encoding_and_decoding_roundtrips_cleanly() {
        val samplePngBytes = ByteArray(137) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
        // Inject authentic PNG magic bytes at header
        samplePngBytes[0] = 0x89.toByte()
        samplePngBytes[1] = 'P'.code.toByte()
        samplePngBytes[2] = 'N'.code.toByte()
        samplePngBytes[3] = 'G'.code.toByte()

        val encodedTxt = NovaCraftStorage.encodePngBytesToSkinText(samplePngBytes)
        assertTrue(encodedTxt.startsWith("NOVACRAFT_SKIN_TXT_V1"))
        assertTrue(encodedTxt.contains("encoding=png-base64"))

        val decodedBytes = NovaCraftStorage.decodeSkinTextToPngBytes(encodedTxt)
        assertNotNull(decodedBytes)
        assertArrayEquals(samplePngBytes, decodedBytes)

        // Also test unaligned 1-byte and 2-byte lengths
        for (len in 1..6) {
            val bytes = ByteArray(len) { (it * 53 + 7).toByte() }
            val txt = NovaCraftStorage.encodePngBytesToSkinText(bytes)
            assertArrayEquals(bytes, NovaCraftStorage.decodeSkinTextToPngBytes(txt))
        }

        assertNull(NovaCraftStorage.decodeSkinTextToPngBytes("   "))
    }

    @Test
    fun ensureNovacraftFolderIfGamesExists_creates_subtree_only_when_games_present() {
        val tempRoot = Files.createTempDirectory("novacraft_storage_test").toFile()
        try {
            // 1. Without `games` folder: strict auto-check must NOT create anything
            assertNull(NovaCraftStorage.findExistingGamesFolder(tempRoot))
            assertNull(NovaCraftStorage.ensureNovacraftFolderIfGamesExists(tempRoot, createGamesIfMissing = false))
            assertFalse(File(tempRoot, "games").exists())

            // 2. When `games` folder exists: creates `games/novacraft` + `.nomedia` + `worlds/` + `skins/`
            val gamesDir = File(tempRoot, "games")
            assertTrue(gamesDir.mkdirs())

            val novaDir = NovaCraftStorage.ensureNovacraftFolderIfGamesExists(tempRoot, createGamesIfMissing = false)
            assertNotNull(novaDir)
            assertEquals(File(gamesDir, "novacraft").absolutePath, novaDir!!.absolutePath)
            assertTrue(File(novaDir, ".nomedia").exists())
            assertTrue(File(novaDir, NovaCraftStorage.WORLDS_SUBDIR).isDirectory)
            assertTrue(File(novaDir, NovaCraftStorage.SKINS_SUBDIR).isDirectory)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun uniqueWorldFolderName_preserves_clean_world_names_and_disambiguates_duplicates() {
        val w1 = WorldMetadata("world_100_1234", "Survival Base", "infinite", 111L, 10L, 10L)
        val w2 = WorldMetadata("world_200_5678", "Redstone: Lab/1", "flat", 222L, 20L, 20L)
        val w3 = WorldMetadata("world_300_9999", "Survival Base", "infinite", 333L, 30L, 30L)

        val all = listOf(w1, w2, w3)
        assertEquals("Survival Base_1234", NovaCraftStorage.uniqueWorldFolderName(w1, all))
        assertEquals("Survival Base_9999", NovaCraftStorage.uniqueWorldFolderName(w3, all))
        assertEquals("Redstone_ Lab_1", NovaCraftStorage.uniqueWorldFolderName(w2, all))
    }
}
