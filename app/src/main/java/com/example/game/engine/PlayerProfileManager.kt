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
 * with triple-layer redundancy + self-healing restore so skins survive app updates,
 * cache clears, and reinstalls (with Android Auto Backup & `games/novacraft/skins/`):
 * 1. Internal `filesDir/custom_player_skin.txt` (atomic write)
 * 2. App-private external `getExternalFilesDir("skins")/active_skin.txt` (atomic write)
 * 3. `SharedPreferences("novacraft_profile")` key `custom_skin_b64` (Auto Backup included)
 * 4. Shared `games/novacraft/skins/active_skin.txt` when All-Files/Storage permission is granted
 */
object PlayerProfileManager {

    const val PREFS_NAME = "novacraft_profile"
    const val KEY_PLAYER_NAME = "player_name"
    const val KEY_CUSTOM_SKIN_B64 = "custom_skin_b64"
    private const val LEGACY_SKIN_PNG_FILE = "custom_player_skin.png"
    const val DEFAULT_PLAYER_NAME = "Player1"
    const val MAX_NAME_LENGTH = 16

    fun sanitizeName(raw: String): String {
        val cleaned = raw.replace("\n", "").replace("\r", "").trim().take(MAX_NAME_LENGTH)
        return cleaned.ifEmpty { DEFAULT_PLAYER_NAME }
    }

    /**
     * Picks the first non-blank decodable skin text source in priority order.
     * Extracted as a pure helper so JVM unit tests can verify self-healing selection.
     */
    internal fun selectRecoverableSkinText(candidates: List<String?>): String? {
        for (candidate in candidates) {
            if (!candidate.isNullOrBlank() && NovaCraftStorage.decodeSkinTextToPngBytes(candidate) != null) {
                return candidate
            }
        }
        return null
    }

    fun loadProfile(context: Context): PlayerProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = sanitizeName(prefs.getString(KEY_PLAYER_NAME, DEFAULT_PLAYER_NAME) ?: DEFAULT_PLAYER_NAME)

        val skinTxtFile = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
        val legacyPngFile = File(context.filesDir, LEGACY_SKIN_PNG_FILE)
        val appExtSkinFile = NovaCraftStorage.appExternalSkinsDir(context)
            ?.let { File(it, NovaCraftStorage.ACTIVE_SKIN_TXT) }

        // One-time transparent migration from legacy `.png` into encoded `.txt` across all layers
        if (!skinTxtFile.exists() && legacyPngFile.exists()) {
            try {
                val rawPng = legacyPngFile.readBytes()
                val bmp = BitmapFactory.decodeByteArray(rawPng, 0, rawPng.size)
                if (bmp != null) {
                    val normalized = SteveSkin.normalizeSkinBitmap(bmp)
                    if (bmp !== normalized) bmp.recycle()
                    if (normalized != null) {
                        val encoded = encodeBitmapToSkinText(normalized)
                        NovaCraftStorage.atomicWriteText(skinTxtFile, encoded)
                        mirrorSkinTextToBackups(context, encoded)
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

        // Gather candidates across all 4 persistence layers (self-healing if primary is missing/corrupt)
        val internalTxt = readTextSafely(skinTxtFile)
        val appExtTxt = appExtSkinFile?.let { readTextSafely(it) }
        val prefsTxt = prefs.getString(KEY_CUSTOM_SKIN_B64, null)
        val sharedGamesTxt = NovaCraftStorage.readExternalActiveSkinText(context)

        val orderedCandidates = listOf(internalTxt, appExtTxt, prefsTxt, sharedGamesTxt)
        var hasCustom = false
        for (candidate in orderedCandidates) {
            if (candidate.isNullOrBlank()) continue
            val bmp = decodeSkinTextToBitmap(candidate) ?: continue
            if (SteveSkin.setCustomSkin(bmp)) {
                hasCustom = true
                // Self-heal any missing or damaged backup layers automatically
                if (candidate != internalTxt) {
                    NovaCraftStorage.atomicWriteText(skinTxtFile, candidate)
                }
                if (candidate != appExtTxt || candidate != prefsTxt) {
                    mirrorSkinTextToBackups(context, candidate)
                }
                break
            }
        }

        if (!hasCustom) {
            // Do NOT delete backups on a transient decode failure; simply fall back visually to default Steve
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

            val encodedTxt = encodeBitmapToSkinText(normalized)
            val outTxt = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
            val wrotePrimary = NovaCraftStorage.atomicWriteText(outTxt, encodedTxt)
            mirrorSkinTextToBackups(context, encodedTxt)
            if (!wrotePrimary) {
                // SharedPrefs/app-external backup still holds the skin, continue gracefully
            }
            File(context.filesDir, LEGACY_SKIN_PNG_FILE).let { if (it.exists()) it.delete() }

            if (!SteveSkin.setCustomSkin(normalized)) {
                normalized.recycle()
                return Result.failure(IllegalStateException("Failed to apply normalized skin texture."))
            }
            // Release working copy only if SteveSkin made its own immutable copy
            val active = SteveSkin.getSkinBitmap()
            if (normalized !== active && !normalized.isRecycled) {
                normalized.recycle()
            }

            // Ensure games/novacraft/skins backup is updated immediately when permission is granted
            NovaCraftStorage.syncProfileAndSkinToExternal(
                context = context,
                clearExternalSkin = false,
                createGamesIfMissing = true
            )
            Result.success(active)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun resetSkin(context: Context) {
        val skinTxt = File(context.filesDir, NovaCraftStorage.INTERNAL_SKIN_TXT)
        if (skinTxt.exists()) skinTxt.delete()
        val legacyPng = File(context.filesDir, LEGACY_SKIN_PNG_FILE)
        if (legacyPng.exists()) legacyPng.delete()
        NovaCraftStorage.appExternalSkinsDir(context)?.let { dir ->
            val extSkin = File(dir, NovaCraftStorage.ACTIVE_SKIN_TXT)
            if (extSkin.exists()) extSkin.delete()
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CUSTOM_SKIN_B64)
            .apply()
        SteveSkin.resetToDefault()
        NovaCraftStorage.syncProfileAndSkinToExternal(
            context = context,
            clearExternalSkin = true
        )
    }

    internal fun mirrorSkinTextToBackups(context: Context, encodedTxt: String) {
        try {
            NovaCraftStorage.appExternalSkinsDir(context)?.let { dir ->
                NovaCraftStorage.atomicWriteText(File(dir, NovaCraftStorage.ACTIVE_SKIN_TXT), encodedTxt)
            }
        } catch (_: Throwable) {
        }
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM_SKIN_B64, encodedTxt)
                .commit()
        } catch (_: Throwable) {
        }
    }

    private fun encodeBitmapToSkinText(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return NovaCraftStorage.encodePngBytesToSkinText(baos.toByteArray())
    }

    private fun readTextSafely(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return try {
            file.readText().takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeSkinTextToBitmap(text: String): Bitmap? {
        return try {
            val bytes = NovaCraftStorage.decodeSkinTextToPngBytes(text) ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }
}
