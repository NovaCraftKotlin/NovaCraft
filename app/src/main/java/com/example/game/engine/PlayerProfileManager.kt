package com.example.game.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File

data class PlayerProfile(
    val playerName: String,
    val hasCustomSkin: Boolean
)

/**
 * Persists player display name (default "Player1") and custom Minecraft skin
 * encoded cleanly into a Base64 `.txt` file (`custom_player_skin.txt` & synced into
 * `games/novacraft/skins/`) so textures never clutter the device photo gallery.
 */
object PlayerProfileManager {

    private const val PREFS_NAME = "novacraft_profile"
    private const val KEY_PLAYER_NAME = "player_name"
    private const val LEGACY_SKIN_PNG_FILE = "custom_player_skin.png"
    const val DEFAULT_PLAYER_NAME = "Player1"
    const val MAX_NAME_LENGTH = 16

    fun sanitizeName(raw: String): String {
        val cleaned = raw.replace("\n", "").replace("\r", "").trim().take(MAX_NAME_LENGTH)
        return cleaned.ifEmpty { DEFAULT_PLAYER_NAME }
    }

    fun loadProfile(context: Context): PlayerProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = sanitizeName(prefs.getString(KEY_PLAYER_NAME, DEFAULT_PLAYER_NAME) ?: DEFAULT_PLAYER_NAME)

        val skinTxtFile = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
        val legacyPngFile = File(context.filesDir, LEGACY_SKIN_PNG_FILE)

        // One-time transparent migration from legacy `.png` into encoded `.txt`
        if (!skinTxtFile.exists() && legacyPngFile.exists()) {
            try {
                val rawPng = legacyPngFile.readBytes()
                val bmp = BitmapFactory.decodeByteArray(rawPng, 0, rawPng.size)
                if (bmp != null) {
                    val normalized = SteveSkin.normalizeSkinBitmap(bmp)
                    if (bmp !== normalized) bmp.recycle()
                    if (normalized != null) {
                        saveBitmapAsTxt(skinTxtFile, normalized)
                        normalized.recycle()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                legacyPngFile.delete()
            }
        } else if (legacyPngFile.exists()) {
            legacyPngFile.delete()
        }

        var hasCustom = false
        if (skinTxtFile.exists()) {
            val bmp = decodeSkinFile(skinTxtFile)
            if (bmp != null && SteveSkin.setCustomSkin(bmp)) {
                hasCustom = true
            } else {
                skinTxtFile.delete()
                SteveSkin.resetToDefault()
            }
        } else {
            SteveSkin.preload()
        }
        return PlayerProfile(playerName = savedName, hasCustomSkin = hasCustom)
    }

    fun savePlayerName(context: Context, name: String): String {
        val clean = sanitizeName(name)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PLAYER_NAME, clean)
            .apply()
        NovaCraftStorage.syncProfileAndSkinToExternal(context)
        return clean
    }

    fun importSkinFromUri(context: Context, uri: Uri): Result<Bitmap> {
        return try {
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return Result.failure(IllegalArgumentException("Could not read selected image."))

            val normalized = SteveSkin.normalizeSkinBitmap(decoded)
            if (decoded !== normalized) {
                decoded.recycle()
            }
            if (normalized == null) {
                return Result.failure(
                    IllegalArgumentException("Use a standard Minecraft skin image (64x64, 64x32, or 128x128 PNG).")
                )
            }

            val outTxt = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
            saveBitmapAsTxt(outTxt, normalized)
            File(context.filesDir, LEGACY_SKIN_PNG_FILE).let { if (it.exists()) it.delete() }

            SteveSkin.setCustomSkin(normalized)
            NovaCraftStorage.syncProfileAndSkinToExternal(context)
            Result.success(SteveSkin.getSkinBitmap())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun resetSkin(context: Context) {
        val skinTxt = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
        if (skinTxt.exists()) skinTxt.delete()
        val legacyPng = File(context.filesDir, LEGACY_SKIN_PNG_FILE)
        if (legacyPng.exists()) legacyPng.delete()
        SteveSkin.resetToDefault()
        NovaCraftStorage.syncProfileAndSkinToExternal(context)
    }

    private fun saveBitmapAsTxt(targetTxt: File, bitmap: Bitmap) {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val encodedTxt = NovaCraftStorage.encodePngBytesToSkinText(baos.toByteArray())
        targetTxt.writeText(encodedTxt)
    }

    private fun decodeSkinFile(txtFile: File): Bitmap? {
        return try {
            val bytes = NovaCraftStorage.decodeSkinTextToPngBytes(txtFile.readText()) ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }
}
