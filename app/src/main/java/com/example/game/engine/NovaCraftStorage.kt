package com.example.game.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class StorageSyncStatus(
    val hasPermission: Boolean,
    val gamesFolderExists: Boolean,
    val novacraftFolderReady: Boolean,
    val novacraftPath: String?,
    val syncedWorldCount: Int,
    val skinTxtSynced: Boolean
)

/**
 * External `games/novacraft` storage manager for NovaCraft 1.2.0+.
 * - Uses atomic temp-file writes to prevent truncated/corrupt world and skin files.
 * - Never deletes external skin backups during sync or re-entrant profile updates;
 *   external skin removal only happens on explicit user reset (`clearExternalSkin = true`).
 * - Places a `.nomedia` file inside `novacraft/` so the phone Gallery never scans internal assets.
 * - Syncs worlds into `games/novacraft/worlds/<WorldName>/` and skins strictly as Base64 `.txt`.
 */
object NovaCraftStorage {

    private const val PREFS_STORAGE = "novacraft_storage_prefs"
    private const val KEY_PERMISSION_PROMPTED = "first_open_storage_prompted"

    const val GAMES_DIR_LOWER = "games"
    const val GAMES_DIR_TITLE = "Games"
    const val NOVACRAFT_DIR = "novacraft"
    const val WORLDS_SUBDIR = "worlds"
    const val SKINS_SUBDIR = "skins"
    const val ACTIVE_SKIN_TXT = "active_skin.txt"
    const val PROFILE_TXT = "profile.txt"
    const val INTERNAL_SKIN_TXT = "custom_player_skin.txt"
    private const val SKIN_TXT_HEADER = "NOVACRAFT_SKIN_TXT_V1"

    /**
     * Writes UTF-8 text atomically via a sibling `.tmp` file followed by rename/fallback copy
     * so crashes or low-memory kills never leave half-written saves or skin files behind.
     */
    fun atomicWriteText(target: File, content: String): Boolean {
        return try {
            target.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content)
            if (target.exists() && !tmp.renameTo(target)) {
                // On some filesystems renameTo fails if destination exists
                target.writeText(content)
                tmp.delete()
            } else if (!target.exists() && !tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * App-specific external skins directory (`Android/data/<pkg>/files/skins`),
     * which requires no runtime permission and survives cache clears.
     */
    fun appExternalSkinsDir(context: Context): File? {
        return try {
            context.getExternalFilesDir(SKINS_SUBDIR)?.apply {
                if (!exists()) mkdirs()
                val nomedia = File(this, ".nomedia")
                if (!nomedia.exists()) nomedia.createNewFile()
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Environment.isExternalStorageManager()
            } catch (_: Throwable) {
                false
            }
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readOk && writeOk
        }
    }

    fun wasPermissionPrompted(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_STORAGE, Context.MODE_PRIVATE)
            .getBoolean(KEY_PERMISSION_PROMPTED, false)
    }

    fun markPermissionPrompted(context: Context, prompted: Boolean = true) {
        context.getSharedPreferences(PREFS_STORAGE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PERMISSION_PROMPTED, prompted)
            .apply()
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    @Suppress("DEPRECATION")
    fun externalStorageRoot(): File? {
        return try {
            Environment.getExternalStorageDirectory()
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Looks for an existing `games` (or `Games`) directory in the given external storage root.
     */
    fun findExistingGamesFolder(externalRoot: File? = externalStorageRoot()): File? {
        if (externalRoot == null) return null
        val lower = File(externalRoot, GAMES_DIR_LOWER)
        if (lower.exists() && lower.isDirectory) return lower
        val title = File(externalRoot, GAMES_DIR_TITLE)
        if (title.exists() && title.isDirectory) return title
        return null
    }

    /**
     * Ensures `novacraft/` exists inside `games/` (optionally creating `games/` if missing).
     */
    fun ensureNovacraftFolderIfGamesExists(
        externalRoot: File? = externalStorageRoot(),
        createGamesIfMissing: Boolean = false
    ): File? {
        val gamesDir = findExistingGamesFolder(externalRoot) ?: if (createGamesIfMissing && externalRoot != null) {
            File(externalRoot, GAMES_DIR_LOWER).apply {
                if (!exists()) mkdirs()
            }.takeIf { it.exists() && it.isDirectory }
        } else {
            null
        } ?: return null

        return ensureNovacraftSubtree(gamesDir)
    }

    private fun ensureNovacraftSubtree(gamesDir: File): File? {
        return try {
            val novaDir = File(gamesDir, NOVACRAFT_DIR)
            if (!novaDir.exists() && !novaDir.mkdirs()) return null
            if (!novaDir.isDirectory) return null

            val nomedia = File(novaDir, ".nomedia")
            if (!nomedia.exists()) {
                nomedia.createNewFile()
            }
            val worldsDir = File(novaDir, WORLDS_SUBDIR)
            if (!worldsDir.exists()) worldsDir.mkdirs()

            val skinsDir = File(novaDir, SKINS_SUBDIR)
            if (!skinsDir.exists()) skinsDir.mkdirs()

            novaDir
        } catch (_: Throwable) {
            null
        }
    }

    fun getStatus(
        context: Context,
        externalRoot: File? = externalStorageRoot()
    ): StorageSyncStatus {
        val granted = hasStoragePermission(context)
        val gamesDir = if (granted) findExistingGamesFolder(externalRoot) else null
        val novaDir = gamesDir?.let { File(it, NOVACRAFT_DIR) }?.takeIf { it.exists() && it.isDirectory }
        val worldCount = novaDir?.let { dir ->
            File(dir, WORLDS_SUBDIR).listFiles()?.count { it.isDirectory } ?: 0
        } ?: 0
        val skinSynced = novaDir?.let { dir ->
            File(File(dir, SKINS_SUBDIR), ACTIVE_SKIN_TXT).exists() ||
                File(File(dir, SKINS_SUBDIR), PROFILE_TXT).exists()
        } ?: false

        return StorageSyncStatus(
            hasPermission = granted,
            gamesFolderExists = gamesDir != null,
            novacraftFolderReady = novaDir != null,
            novacraftPath = novaDir?.absolutePath,
            syncedWorldCount = worldCount,
            skinTxtSynced = skinSynced
        )
    }

    /**
     * Performs full bidirectional sync between internal app storage and `games/novacraft`
     * when storage permission is granted.
     */
    fun syncAllIfPermitted(
        context: Context,
        externalRoot: File? = externalStorageRoot(),
        createGamesIfMissing: Boolean = false
    ): StorageSyncStatus {
        if (!hasStoragePermission(context)) {
            return getStatus(context, externalRoot)
        }
        val novaDir = ensureNovacraftFolderIfGamesExists(externalRoot, createGamesIfMissing)
            ?: return getStatus(context, externalRoot)

        syncWorldsWithFolder(context, File(novaDir, WORLDS_SUBDIR))
        syncSkinsWithFolder(context, File(novaDir, SKINS_SUBDIR))
        return getStatus(context, externalRoot)
    }

    /**
     * Attempts to read `active_skin.txt` from `games/novacraft/skins/` when permitted.
     */
    fun readExternalActiveSkinText(
        context: Context,
        externalRoot: File? = externalStorageRoot()
    ): String? {
        if (!hasStoragePermission(context)) return null
        val gamesDir = findExistingGamesFolder(externalRoot) ?: return null
        val activeFile = File(File(File(gamesDir, NOVACRAFT_DIR), SKINS_SUBDIR), ACTIVE_SKIN_TXT)
        if (!activeFile.exists() || !activeFile.isFile) return null
        return try {
            activeFile.readText().takeIf { decodeSkinTextToPngBytes(it) != null }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Mirrors a newly saved/created world into `games/novacraft/worlds/<WorldName>/world.json`
     * whenever external `games/novacraft` is available.
     */
    fun syncSingleWorldToExternal(
        context: Context,
        worldData: WorldSaveData,
        externalRoot: File? = externalStorageRoot()
    ) {
        if (!hasStoragePermission(context)) return
        val novaDir = ensureNovacraftFolderIfGamesExists(externalRoot) ?: return
        val extWorldsDir = File(novaDir, WORLDS_SUBDIR)
        if (!extWorldsDir.exists()) extWorldsDir.mkdirs()

        val allWorlds = WorldSaveManager.listWorlds(context)
        val folderName = uniqueWorldFolderName(worldData.metadata, allWorlds)
        removeOtherFoldersForWorldId(extWorldsDir, worldData.metadata.id, keepFolderName = folderName)

        val worldFolder = File(extWorldsDir, folderName)
        if (!worldFolder.exists()) worldFolder.mkdirs()
        val internalFile = File(File(context.filesDir, "worlds"), "${worldData.metadata.id}.json")
        if (internalFile.exists()) {
            try {
                atomicWriteText(File(worldFolder, "world.json"), internalFile.readText())
                atomicWriteText(
                    File(worldFolder, "world_info.txt"),
                    buildWorldInfoText(worldData.metadata)
                )
            } catch (_: Throwable) {
            }
        }
        writeWorldsSummaryTxt(extWorldsDir, allWorlds)
    }

    fun deleteExternalWorld(
        context: Context,
        worldId: String,
        externalRoot: File? = externalStorageRoot()
    ) {
        if (!hasStoragePermission(context)) return
        val novaDir = ensureNovacraftFolderIfGamesExists(externalRoot) ?: return
        val extWorldsDir = File(novaDir, WORLDS_SUBDIR)
        if (!extWorldsDir.exists()) return
        removeOtherFoldersForWorldId(extWorldsDir, worldId, keepFolderName = null)
        writeWorldsSummaryTxt(extWorldsDir, WorldSaveManager.listWorlds(context))
    }

    /**
     * Pushes player profile and active custom skin to `games/novacraft/skins/` when permitted.
     * Creates `games/novacraft/` if missing when explicitly exporting a custom skin.
     * Only deletes `active_skin.txt` when `clearExternalSkin = true`.
     */
    fun syncProfileAndSkinToExternal(
        context: Context,
        externalRoot: File? = externalStorageRoot(),
        clearExternalSkin: Boolean = false,
        createGamesIfMissing: Boolean = false
    ) {
        if (!hasStoragePermission(context)) return
        val novaDir = ensureNovacraftFolderIfGamesExists(
            externalRoot = externalRoot,
            createGamesIfMissing = createGamesIfMissing
        ) ?: return
        syncSkinsWithFolder(
            context = context,
            extSkinsDir = File(novaDir, SKINS_SUBDIR),
            exportOnly = true,
            clearExternalSkin = clearExternalSkin
        )
    }

    internal fun syncWorldsWithFolder(context: Context, extWorldsDir: File) {
        if (!extWorldsDir.exists()) extWorldsDir.mkdirs()
        val internalWorldsDir = File(context.filesDir, "worlds")
        if (!internalWorldsDir.exists()) internalWorldsDir.mkdirs()

        // 1. Scan external worlds/<folder>/world.json and import missing or newer saves into internal storage
        val internalById = WorldSaveManager.listWorlds(context).associateBy { it.id }.toMutableMap()
        val extEntries = extWorldsDir.listFiles()?.toList().orEmpty()
        var importedAny = false
        for (entry in extEntries) {
            val jsonFile = when {
                entry.isDirectory -> File(entry, "world.json").takeIf { it.exists() }
                entry.isFile && entry.extension.equals("json", ignoreCase = true) -> entry
                else -> null
            } ?: continue

            try {
                val raw = jsonFile.readText()
                val root = JSONObject(raw)
                val metaObj = root.optJSONObject("metadata") ?: continue
                val id = metaObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = metaObj.optString("name", "World").ifBlank { "World" }
                val type = metaObj.optString("type", "infinite")
                val seed = metaObj.optLong("seed", 0L)
                val lastPlayed = metaObj.optLong("lastPlayed", 0L)
                val createdAt = metaObj.optLong("createdAt", lastPlayed)

                val existingInternal = internalById[id]
                val internalSaveFile = File(internalWorldsDir, "$id.json")
                if (existingInternal == null || !internalSaveFile.exists() || lastPlayed > existingInternal.lastPlayed) {
                    atomicWriteText(internalSaveFile, raw)
                    internalById[id] = WorldMetadata(
                        id = id,
                        name = name,
                        type = type,
                        seed = seed,
                        lastPlayed = lastPlayed,
                        createdAt = createdAt
                    )
                    importedAny = true
                }
            } catch (_: Throwable) {
            }
        }

        if (importedAny) {
            writeInternalIndex(internalWorldsDir, internalById.values.sortedByDescending { it.lastPlayed })
        }

        // 2. Mirror all internal worlds cleanly into `games/novacraft/worlds/<WorldName>/`
        val allWorlds = WorldSaveManager.listWorlds(context)
        for (meta in allWorlds) {
            val folderName = uniqueWorldFolderName(meta, allWorlds)
            val worldFolder = File(extWorldsDir, folderName)
            if (!worldFolder.exists()) worldFolder.mkdirs()
            val internalSaveFile = File(internalWorldsDir, "${meta.id}.json")
            if (internalSaveFile.exists()) {
                try {
                    atomicWriteText(File(worldFolder, "world.json"), internalSaveFile.readText())
                    atomicWriteText(File(worldFolder, "world_info.txt"), buildWorldInfoText(meta))
                } catch (_: Throwable) {
                }
            }
        }
        writeWorldsSummaryTxt(extWorldsDir, allWorlds)
    }

    internal fun syncSkinsWithFolder(
        context: Context,
        extSkinsDir: File,
        exportOnly: Boolean = false,
        clearExternalSkin: Boolean = false
    ) {
        if (!extSkinsDir.exists()) extSkinsDir.mkdirs()
        // Delete any stray PNG images so the phone gallery stays clean
        extSkinsDir.listFiles()?.forEach { f ->
            if (f.isFile && f.extension.equals("png", ignoreCase = true)) {
                f.delete()
            }
        }

        val internalSkinTxt = File(context.filesDir, INTERNAL_SKIN_TXT)
        val extActiveSkinTxt = File(extSkinsDir, ACTIVE_SKIN_TXT)
        val extProfileTxt = File(extSkinsDir, PROFILE_TXT)

        val prefs = context.getSharedPreferences(PlayerProfileManager.PREFS_NAME, Context.MODE_PRIVATE)
        var currentName = PlayerProfileManager.sanitizeName(
            prefs.getString(PlayerProfileManager.KEY_PLAYER_NAME, PlayerProfileManager.DEFAULT_PLAYER_NAME)
                ?: PlayerProfileManager.DEFAULT_PLAYER_NAME
        )

        if (!exportOnly) {
            // Restore player name directly into prefs WITHOUT re-entering syncSkinsWithFolder
            // (fixes 1.1.x bug where savePlayerName triggered exportOnly and deleted active_skin.txt!)
            if (currentName == PlayerProfileManager.DEFAULT_PLAYER_NAME && extProfileTxt.exists()) {
                val extName = try {
                    parseProfileTxtName(extProfileTxt.readText())
                } catch (_: Throwable) {
                    null
                }
                if (extName != null && extName != PlayerProfileManager.DEFAULT_PLAYER_NAME) {
                    currentName = extName
                    prefs.edit().putString(PlayerProfileManager.KEY_PLAYER_NAME, currentName).apply()
                }
            }

            // Restore custom skin `.txt` from external folder if internal has no valid custom skin yet
            val internalValid = internalSkinTxt.exists() && try {
                decodeSkinTextToPngBytes(internalSkinTxt.readText()) != null
            } catch (_: Throwable) {
                false
            }
            if (!internalValid && extActiveSkinTxt.exists()) {
                val txtContent = try {
                    extActiveSkinTxt.readText()
                } catch (_: Throwable) {
                    null
                }
                if (txtContent != null && decodeSkinTextToPngBytes(txtContent) != null) {
                    atomicWriteText(internalSkinTxt, txtContent)
                    PlayerProfileManager.mirrorSkinTextToBackups(context, txtContent)
                }
            }
        }

        // Resolve valid skin text from primary file or SharedPrefs backup before deciding to export
        val safePlayerFilePrefix = sanitizeFileName(currentName)
        val activeEncoded = if (clearExternalSkin) {
            null
        } else {
            val fromInternal = internalSkinTxt.takeIf { it.exists() }?.let { file ->
                try {
                    file.readText().takeIf { decodeSkinTextToPngBytes(it) != null }
                } catch (_: Throwable) {
                    null
                }
            }
            fromInternal ?: prefs.getString(PlayerProfileManager.KEY_CUSTOM_SKIN_B64, null)
                ?.takeIf { decodeSkinTextToPngBytes(it) != null }
        }

        val hasCustomSkin = activeEncoded != null
        atomicWriteText(
            extProfileTxt,
            buildString {
                appendLine("NOVACRAFT_PROFILE_V1")
                appendLine("playerName=$currentName")
                appendLine("skinMode=${if (hasCustomSkin) "custom_txt" else "default_steve"}")
                appendLine("updatedAt=${System.currentTimeMillis()}")
            }
        )

        if (activeEncoded != null) {
            atomicWriteText(extActiveSkinTxt, activeEncoded)
            atomicWriteText(File(extSkinsDir, "${safePlayerFilePrefix}_skin.txt"), activeEncoded)
        } else if (clearExternalSkin) {
            if (extActiveSkinTxt.exists()) {
                extActiveSkinTxt.delete()
            }
            val namedFile = File(extSkinsDir, "${safePlayerFilePrefix}_skin.txt")
            if (namedFile.exists()) {
                namedFile.delete()
            }
        }
        // NOTE: If !clearExternalSkin and activeEncoded == null, NEVER delete an existing
        // external active_skin.txt so reinstalls or transient read errors cannot wipe user skins.
    }

    /**
     * Encodes PNG image bytes into a self-describing `.txt` format using standard Base64.
     * Prevents Android's MediaScanner from adding skin textures to the phone Gallery.
     */
    fun encodePngBytesToSkinText(pngBytes: ByteArray): String {
        val b64 = encodeBase64(pngBytes)
        return buildString(b64.length + 64) {
            appendLine(SKIN_TXT_HEADER)
            appendLine("encoding=png-base64")
            append(b64)
        }
    }

    /**
     * Decodes a `.txt` skin file back into raw PNG bytes.
     * Also tolerates raw Base64 `.txt` strings without the header.
     */
    fun decodeSkinTextToPngBytes(text: String): ByteArray? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val payload = if (trimmed.startsWith(SKIN_TXT_HEADER)) {
            val lines = trimmed.lines()
            val bodyLines = lines.dropWhile { line ->
                val t = line.trim()
                t.isEmpty() || t == SKIN_TXT_HEADER || t.startsWith("encoding=", ignoreCase = true)
            }
            bodyLines.joinToString("") { it.trim() }
        } else {
            trimmed.replace("\n", "").replace("\r", "").trim()
        }
        if (payload.isEmpty()) return null
        return decodeBase64(payload)
    }

    internal fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ')
        return cleaned.ifEmpty { "World" }.take(48)
    }

    internal fun uniqueWorldFolderName(meta: WorldMetadata, allWorlds: List<WorldMetadata>): String {
        val base = sanitizeFileName(meta.name)
        val collisions = allWorlds.count { sanitizeFileName(it.name).equals(base, ignoreCase = true) }
        return if (collisions <= 1) {
            base
        } else {
            val shortSuffix = meta.id.takeLast(4).ifEmpty { "0000" }
            "${base}_$shortSuffix"
        }
    }

    private fun removeOtherFoldersForWorldId(
        extWorldsDir: File,
        worldId: String,
        keepFolderName: String?
    ) {
        val children = extWorldsDir.listFiles() ?: return
        for (child in children) {
            if (!child.isDirectory) continue
            if (keepFolderName != null && child.name == keepFolderName) continue
            val worldFile = File(child, "world.json")
            if (!worldFile.exists()) continue
            try {
                val obj = JSONObject(worldFile.readText())
                val id = obj.optJSONObject("metadata")?.optString("id")
                if (id == worldId) {
                    child.deleteRecursively()
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun writeWorldsSummaryTxt(extWorldsDir: File, worlds: List<WorldMetadata>) {
        val summary = buildString {
            appendLine("NOVACRAFT WORLDS (${worlds.size})")
            appendLine("========================")
            for (w in worlds.sortedByDescending { it.lastPlayed }) {
                appendLine("- ${w.name} | type=${w.type} | seed=${w.seed} | id=${w.id}")
            }
        }
        atomicWriteText(File(extWorldsDir, "worlds_list.txt"), summary)
    }

    private fun buildWorldInfoText(meta: WorldMetadata): String {
        return buildString {
            appendLine("name=${meta.name}")
            appendLine("id=${meta.id}")
            appendLine("type=${meta.type}")
            appendLine("seed=${meta.seed}")
            appendLine("createdAt=${meta.createdAt}")
            appendLine("lastPlayed=${meta.lastPlayed}")
        }
    }

    private fun parseProfileTxtName(content: String): String? {
        for (line in content.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("playerName=")) {
                return PlayerProfileManager.sanitizeName(trimmed.substringAfter("playerName="))
            }
        }
        return null
    }

    private fun writeInternalIndex(internalWorldsDir: File, worlds: List<WorldMetadata>) {
        val array = JSONArray()
        for (w in worlds) {
            val obj = JSONObject().apply {
                put("id", w.id)
                put("name", w.name)
                put("type", w.type)
                put("seed", w.seed)
                put("lastPlayed", w.lastPlayed)
                put("createdAt", w.createdAt)
            }
            array.put(obj)
        }
        atomicWriteText(File(internalWorldsDir, "worlds_index.json"), array.toString())
    }

    // Pure Kotlin RFC-4648 Base64 codec (works cleanly on Android API 24+ and JVM tests)
    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val B64_DECODE = IntArray(256) { -1 }.apply {
        for (i in B64_ALPHABET.indices) {
            this[B64_ALPHABET[i].code] = i
        }
    }

    internal fun encodeBase64(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val hasB2 = i + 2 < input.size
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(B64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(B64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) B64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    internal fun decodeBase64(input: String): ByteArray? {
        val clean = input.filter { !it.isWhitespace() }
        if (clean.isEmpty() || clean.length % 4 != 0) return null
        var padding = 0
        if (clean.endsWith("==")) padding = 2 else if (clean.endsWith("=")) padding = 1
        val outLen = (clean.length / 4) * 3 - padding
        if (outLen <= 0) return ByteArray(0)
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = clean[i].code
            val c1 = clean[i + 1].code
            val c2 = clean[i + 2]
            val c3 = clean[i + 3]
            if (c0 >= 256 || c1 >= 256) return null
            val v0 = B64_DECODE[c0]
            val v1 = B64_DECODE[c1]
            val v2 = if (c2 == '=') 0 else if (c2.code < 256) B64_DECODE[c2.code] else -1
            val v3 = if (c3 == '=') 0 else if (c3.code < 256) B64_DECODE[c3.code] else -1
            if (v0 < 0 || v1 < 0 || v2 < 0 || v3 < 0) return null

            val triple = (v0 shl 18) or (v1 shl 12) or (v2 shl 6) or v3
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (c2 != '=' && outIdx < outLen) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (c3 != '=' && outIdx < outLen) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }
}
