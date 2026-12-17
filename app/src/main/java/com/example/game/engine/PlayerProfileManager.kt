package com.example.game.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

data class PlayerProfile(
    val playerName: String,
    val hasCustomSkin: Boolean
)

/**
 * Persists player display name (default "Player1") and custom Minecraft skin PNG
 * in app-private storage (requires zero storage permissions via Android Photo Picker).
 */
object PlayerProfileManager {

    private const val PREFS_NAME = "novacraft_profile"
    private const val KEY_PLAYER_NAME = "player_name"
    private const val SKIN_FILE_NAME = "custom_player_skin.png"
    const val DEFAULT_PLAYER_NAME = "Player1"
    const val MAX_NAME_LENGTH = 16

    fun sanitizeName(raw: String): String {
        val cleaned = raw.replace("\n", "").replace("\r", "").trim().take(MAX_NAME_LENGTH)
        return cleaned.ifEmpty { DEFAULT_PLAYER_NAME }
    }

    fun loadProfile(context: Context): PlayerProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = sanitizeName(prefs.getString(KEY_PLAYER_NAME, DEFAULT_PLAYER_NAME) ?: DEFAULT_PLAYER_NAME)

        val skinFile = File(context.filesDir, SKIN_FILE_NAME)
        var hasCustom = false
        if (skinFile.exists()) {
            val bmp = BitmapFactory.decodeFile(skinFile.absolutePath)
            if (bmp != null && SteveSkin.setCustomSkin(bmp)) {
                hasCustom = true
            } else {
                skinFile.delete()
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

            val outFile = File(context.filesDir, SKIN_FILE_NAME)
            FileOutputStream(outFile).use { fos ->
                normalized.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            SteveSkin.setCustomSkin(normalized)
            Result.success(SteveSkin.getSkinBitmap())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun resetSkin(context: Context) {
        val skinFile = File(context.filesDir, SKIN_FILE_NAME)
        if (skinFile.exists()) {
            skinFile.delete()
        }
        SteveSkin.resetToDefault()
    }
}
