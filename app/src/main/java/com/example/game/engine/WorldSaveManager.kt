package com.example.game.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class WorldMetadata(
    val id: String,
    val name: String,
    val type: String, // "infinite" or "flat"
    val seed: Long,
    val lastPlayed: Long,
    val createdAt: Long
)

data class WorldSaveData(
    val metadata: WorldMetadata,
    val playerX: Float,
    val playerY: Float,
    val playerZ: Float,
    val playerYaw: Float,
    val playerPitch: Float,
    val playerHealth: Float = 20f,
    val playerHunger: Int = 20,
    val hotbar: List<ItemStack>,
    val mainInventory: List<ItemStack> = List(27) { ItemStack.EMPTY },
    val blockDeltas: Map<String, Byte>, // "x,y,z" -> blockTypeId
    val chests: Map<String, List<ItemStack>> = emptyMap(),
    val furnaces: Map<String, FurnaceState> = emptyMap()
)

/**
 * Fast, lightweight local JSON World Save and Auto-Save Manager for NovaCraft.
 * Persists world configurations, player positions, hotbar setups, and block modifications.
 */
object WorldSaveManager {

    private const val WORLDS_DIR = "worlds"
    private const val INDEX_FILE = "worlds_index.json"
    private val indexLock = Any()

    private fun getWorldsFolder(context: Context): File {
        val dir = File(context.filesDir, WORLDS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Lists all existing saved worlds sorted by last played (most recent first).
     */
    fun listWorlds(context: Context): List<WorldMetadata> {
        val folder = getWorldsFolder(context)
        val indexFile = File(folder, INDEX_FILE)
        if (!indexFile.exists()) {
            return emptyList()
        }

        // One-time cleanup of the untouched pre-seeded default world ("My World", seed 424242)
        val migrationMarker = File(folder, ".default_world_removed")
        if (!migrationMarker.exists()) {
            val raw = listWorldsRaw(context)
            for (meta in raw) {
                if (meta.name == "My World" && meta.seed == 424242L) {
                    val data = loadWorldData(context, meta.id)
                    val isUntouched = data == null || (
                        data.blockDeltas.isEmpty() &&
                            data.hotbar.all { it.isEmpty } &&
                            data.mainInventory.all { it.isEmpty } &&
                            data.chests.isEmpty() &&
                            data.furnaces.isEmpty()
                        )
                    if (isUntouched) {
                        deleteWorld(context, meta.id)
                    }
                }
            }
            try {
                migrationMarker.writeText("1")
            } catch (_: Exception) {
            }
        }

        val list = mutableListOf<WorldMetadata>()
        try {
            val jsonStr = indexFile.readText()
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    WorldMetadata(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        type = obj.optString("type", "infinite"),
                        seed = obj.getLong("seed"),
                        lastPlayed = obj.getLong("lastPlayed"),
                        createdAt = obj.optLong("createdAt", obj.getLong("lastPlayed"))
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list.sortedByDescending { it.lastPlayed }
    }

    private fun updateIndex(context: Context, worlds: List<WorldMetadata>) {
        val folder = getWorldsFolder(context)
        val indexFile = File(folder, INDEX_FILE)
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
        NovaCraftStorage.atomicWriteText(indexFile, array.toString())
    }

    /**
     * Creates a new world with specified parameters and writes initial save file.
     */
    fun createNewWorld(
        context: Context,
        name: String,
        type: String,
        seed: Long
    ): WorldSaveData {
        val now = System.currentTimeMillis()
        val id = "world_${now}_${(1000..9999).random()}"
        val cleanName = if (name.isBlank()) "New World" else name.trim()

        val meta = WorldMetadata(
            id = id,
            name = cleanName,
            type = if (type.equals("flat", ignoreCase = true)) "flat" else "infinite",
            seed = seed,
            lastPlayed = now,
            createdAt = now
        )

        // Initial spawn coordinates:
        // For flat: surface is Y=3, player stands at Y=4
        // For infinite: around Y=36
        val spawnY = if (meta.type == "flat") 4.5f else 36.0f

        val initialData = WorldSaveData(
            metadata = meta,
            playerX = 0f,
            playerY = spawnY,
            playerZ = 0f,
            playerYaw = 0f,
            playerPitch = 0f,
            hotbar = List(9) { ItemStack.EMPTY },
            mainInventory = List(27) { ItemStack.EMPTY },
            blockDeltas = emptyMap()
        )

        saveWorldData(context, initialData)

        synchronized(indexLock) {
            val existing = listWorldsRaw(context).toMutableList()
            existing.removeAll { it.id == id }
            existing.add(0, meta)
            updateIndex(context, existing)
        }

        return initialData
    }

    private fun listWorldsRaw(context: Context): List<WorldMetadata> {
        val folder = getWorldsFolder(context)
        val indexFile = File(folder, INDEX_FILE)
        if (!indexFile.exists()) return emptyList()

        val list = mutableListOf<WorldMetadata>()
        try {
            val jsonStr = indexFile.readText()
            val array = JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    WorldMetadata(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        type = obj.optString("type", "infinite"),
                        seed = obj.getLong("seed"),
                        lastPlayed = obj.getLong("lastPlayed"),
                        createdAt = obj.optLong("createdAt", obj.getLong("lastPlayed"))
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    /**
     * Loads full world data by ID.
     */
    fun loadWorldData(context: Context, worldId: String): WorldSaveData? {
        val folder = getWorldsFolder(context)
        val saveFile = File(folder, "$worldId.json")
        if (!saveFile.exists()) return null

        return try {
            val root = JSONObject(saveFile.readText())
            val metaObj = root.getJSONObject("metadata")
            val meta = WorldMetadata(
                id = metaObj.getString("id"),
                name = metaObj.getString("name"),
                type = metaObj.optString("type", "infinite"),
                seed = metaObj.getLong("seed"),
                lastPlayed = metaObj.getLong("lastPlayed"),
                createdAt = metaObj.optLong("createdAt", metaObj.getLong("lastPlayed"))
            )

            val pObj = root.optJSONObject("player")
            val px = pObj?.optDouble("x", 0.0)?.toFloat() ?: 0f
            val py = pObj?.optDouble("y", 36.0)?.toFloat() ?: 36f
            val pz = pObj?.optDouble("z", 0.0)?.toFloat() ?: 0f
            val pyaw = pObj?.optDouble("yaw", 0.0)?.toFloat() ?: 0f
            val ppitch = pObj?.optDouble("pitch", 0.0)?.toFloat() ?: 0f
            val pHealth = pObj?.optDouble("health", 20.0)?.toFloat()?.coerceIn(1f, 20f) ?: 20f
            val pHunger = pObj?.optInt("hunger", 20)?.coerceIn(0, 20) ?: 20

            val hotbarList = mutableListOf<ItemStack>()
            val hotbarArr = root.optJSONArray("hotbar")
            if (hotbarArr != null) {
                for (i in 0 until hotbarArr.length()) {
                    hotbarList.add(decodeItemStack(hotbarArr.optString(i, "")))
                }
            }
            while (hotbarList.size < 9) hotbarList.add(ItemStack.EMPTY)

            val mainInvList = mutableListOf<ItemStack>()
            val mainInvArr = root.optJSONArray("mainInventory")
            if (mainInvArr != null) {
                for (i in 0 until mainInvArr.length()) {
                    mainInvList.add(decodeItemStack(mainInvArr.optString(i, "")))
                }
            }
            while (mainInvList.size < 27) mainInvList.add(ItemStack.EMPTY)

            val deltas = mutableMapOf<String, Byte>()
            val deltasObj = root.optJSONObject("deltas")
            if (deltasObj != null) {
                val keys = deltasObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    try {
                        deltas[key] = deltasObj.getInt(key).toByte()
                    } catch (_: Exception) {
                        // Skip single corrupt delta key without losing the entire world
                    }
                }
            }

            val chestsMap = mutableMapOf<String, List<ItemStack>>()
            val chestsObj = root.optJSONObject("chests")
            if (chestsObj != null) {
                val keys = chestsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    try {
                        val arr = chestsObj.optJSONArray(key) ?: continue
                        val slots = MutableList(BlockContainerManager.CHEST_SLOT_COUNT) { idx ->
                            if (idx < arr.length()) decodeItemStack(arr.optString(idx, "")) else ItemStack.EMPTY
                        }
                        chestsMap[key] = slots
                    } catch (_: Exception) {
                    }
                }
            }

            val furnacesMap = mutableMapOf<String, FurnaceState>()
            val furnacesObj = root.optJSONObject("furnaces")
            if (furnacesObj != null) {
                val keys = furnacesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    try {
                        val fObj = furnacesObj.optJSONObject(key) ?: continue
                        val rawBurn = fObj.optDouble("burn", 0.0).toFloat()
                        val rawMaxBurn = fObj.optDouble("maxBurn", 0.0).toFloat()
                        val rawCook = fObj.optDouble("cook", 0.0).toFloat()
                        val safeBurn = if (rawBurn.isFinite()) rawBurn.coerceAtLeast(0f) else 0f
                        val safeMaxBurn = if (rawMaxBurn.isFinite()) maxOf(rawMaxBurn.coerceAtLeast(0f), safeBurn) else safeBurn
                        val safeCook = if (rawCook.isFinite()) rawCook.coerceIn(0f, BlockContainerManager.COOK_TIME_SEC) else 0f
                        furnacesMap[key] = FurnaceState(
                            input = decodeItemStack(fObj.optString("input", "")),
                            fuel = decodeItemStack(fObj.optString("fuel", "")),
                            output = decodeItemStack(fObj.optString("output", "")),
                            burnTimeSec = safeBurn,
                            maxBurnTimeSec = safeMaxBurn,
                            cookProgressSec = safeCook
                        )
                    } catch (_: Exception) {
                    }
                }
            }

            WorldSaveData(
                metadata = meta,
                playerX = px,
                playerY = py,
                playerZ = pz,
                playerYaw = pyaw,
                playerPitch = ppitch,
                playerHealth = pHealth,
                playerHunger = pHunger,
                hotbar = hotbarList.take(9),
                mainInventory = mainInvList.take(27),
                blockDeltas = deltas,
                chests = chestsMap,
                furnaces = furnacesMap
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun encodeItemStack(stack: ItemStack): String {
        val norm = stack.normalized()
        if (norm.isEmpty) return "AIR:0"
        return if (norm.type.maxDurability > 0 && norm.durability < norm.type.maxDurability) {
            "${norm.type.name}:${norm.count}:${norm.durability}"
        } else {
            "${norm.type.name}:${norm.count}"
        }
    }

    private fun decodeItemStack(raw: String): ItemStack {
        if (raw.isBlank()) return ItemStack.EMPTY
        val parts = raw.split(":")
        val type = try { BlockType.valueOf(parts[0]) } catch (_: Exception) { BlockType.AIR }
        if (type == BlockType.AIR) return ItemStack.EMPTY
        val count = if (parts.size >= 2) parts[1].toIntOrNull() ?: type.maxStackSize else type.maxStackSize
        val dur = if (type.maxDurability > 0) {
            parts.getOrNull(2)?.toIntOrNull()?.coerceIn(1, type.maxDurability) ?: type.maxDurability
        } else {
            0
        }
        return ItemStack(type, count.coerceIn(1, type.maxStackSize), dur)
    }

    /**
     * Saves full world data including player status, inventory stacks, containers, and block deltas.
     */
    fun saveWorldData(context: Context, data: WorldSaveData) {
        val folder = getWorldsFolder(context)
        val saveFile = File(folder, "${data.metadata.id}.json")

        try {
            val root = JSONObject()

            val updatedMeta = data.metadata.copy(lastPlayed = System.currentTimeMillis())
            val metaObj = JSONObject().apply {
                put("id", updatedMeta.id)
                put("name", updatedMeta.name)
                put("type", updatedMeta.type)
                put("seed", updatedMeta.seed)
                put("lastPlayed", updatedMeta.lastPlayed)
                put("createdAt", updatedMeta.createdAt)
            }
            root.put("metadata", metaObj)

            val pObj = JSONObject().apply {
                put("x", data.playerX.toDouble())
                put("y", data.playerY.toDouble())
                put("z", data.playerZ.toDouble())
                put("yaw", data.playerYaw.toDouble())
                put("pitch", data.playerPitch.toDouble())
                put("health", data.playerHealth.toDouble())
                put("hunger", data.playerHunger)
            }
            root.put("player", pObj)

            val hotbarArr = JSONArray()
            for (s in data.hotbar) {
                hotbarArr.put(encodeItemStack(s))
            }
            root.put("hotbar", hotbarArr)

            val mainInvArr = JSONArray()
            for (s in data.mainInventory) {
                mainInvArr.put(encodeItemStack(s))
            }
            root.put("mainInventory", mainInvArr)

            val deltasObj = JSONObject()
            for ((key, byteVal) in data.blockDeltas) {
                deltasObj.put(key, byteVal.toInt())
            }
            root.put("deltas", deltasObj)

            val chestsObj = JSONObject()
            for ((coord, slots) in data.chests) {
                val arr = JSONArray()
                for (s in slots) arr.put(encodeItemStack(s))
                chestsObj.put(coord, arr)
            }
            root.put("chests", chestsObj)

            val furnacesObj = JSONObject()
            for ((coord, st) in data.furnaces) {
                val fObj = JSONObject().apply {
                    put("input", encodeItemStack(st.input))
                    put("fuel", encodeItemStack(st.fuel))
                    put("output", encodeItemStack(st.output))
                    put("burn", st.burnTimeSec.toDouble())
                    put("maxBurn", st.maxBurnTimeSec.toDouble())
                    put("cook", st.cookProgressSec.toDouble())
                }
                furnacesObj.put(coord, fObj)
            }
            root.put("furnaces", furnacesObj)

            NovaCraftStorage.atomicWriteText(saveFile, root.toString())

            // Update index safely across threads
            synchronized(indexLock) {
                val existing = listWorldsRaw(context).toMutableList()
                existing.removeAll { it.id == updatedMeta.id }
                existing.add(0, updatedMeta)
                updateIndex(context, existing)
            }

            // Mirror save into games/novacraft/worlds/<WorldName> when permitted
            NovaCraftStorage.syncSingleWorldToExternal(context, data.copy(metadata = updatedMeta))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Deletes a world save file and removes from index.
     */
    fun deleteWorld(context: Context, worldId: String) {
        val folder = getWorldsFolder(context)
        val saveFile = File(folder, "$worldId.json")
        if (saveFile.exists()) saveFile.delete()

        synchronized(indexLock) {
            val existing = listWorldsRaw(context).toMutableList()
            existing.removeAll { it.id == worldId }
            updateIndex(context, existing)
        }

        NovaCraftStorage.deleteExternalWorld(context, worldId)
    }
}
