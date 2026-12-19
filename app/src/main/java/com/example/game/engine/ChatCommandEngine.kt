package com.example.game.engine

import kotlin.math.floor
import kotlin.math.roundToInt

enum class ChatMessageKind {
    PLAYER,
    SYSTEM,
    ERROR
}

data class ChatMessage(
    val id: Long,
    val text: String,
    val kind: ChatMessageKind,
    val sender: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed class GameCommand {
    data class TimeSet(val timeOfDay: Float, val ticks: Int, val label: String) : GameCommand()
    data class TimeAdd(val deltaFraction: Float, val deltaTicks: Int) : GameCommand()
    data object TimeQuery : GameCommand()
    data class Give(val block: BlockType, val count: Int) : GameCommand()
    data class Teleport(val x: Float, val y: Float, val z: Float) : GameCommand()
    data object Help : GameCommand()
    data object ClearChat : GameCommand()
    data class Unknown(val rawCommand: String) : GameCommand()
    data class Invalid(val usage: String) : GameCommand()
}

data class GiveResult(
    val hotbar: List<ItemStack>,
    val main: List<ItemStack>,
    val addedCount: Int,
    val remainingCount: Int
)

/**
 * Pure-Kotlin parser, autocomplete engine, and time/inventory helpers for
 * NovaCraft's in-game Chat & Commands system (`/time`, `/give`, `/tp`, `/help`, `/clear`).
 */
object ChatCommandEngine {

    const val TICKS_PER_DAY = 24000
    const val MIN_GIVE_COUNT = 1
    const val MAX_GIVE_COUNT = 256

    val QUICK_CHIPS = listOf(
        "/time set day",
        "/time set night",
        "/give diamond 64",
        "/tp 0 ~ 0",
        "/help"
    )

    private val TIME_PRESETS = listOf(
        "sunrise" to 0,
        "day" to 1000,
        "noon" to 6000,
        "midday" to 6000,
        "sunset" to 12000,
        "dusk" to 12000,
        "night" to 13000,
        "midnight" to 18000
    )

    private val ALL_GIVEABLE_BLOCKS: List<BlockType> by lazy {
        BlockType.values().filter {
            it != BlockType.AIR &&
                it != BlockType.OAK_DOOR_TOP &&
                it != BlockType.PISTON_HEAD &&
                it != BlockType.STICKY_PISTON_HEAD &&
                it != BlockType.FURNACE_LIT
        }
    }

    /**
     * Parses [input] into a [GameCommand] if it starts with `/`, or returns `null`
     * when the message should be posted as regular player chat.
     */
    fun parse(
        input: String,
        currentX: Float,
        currentY: Float,
        currentZ: Float
    ): GameCommand? {
        val trimmed = input.trim()
        if (!trimmed.startsWith("/")) return null

        val body = trimmed.removePrefix("/").trim()
        if (body.isEmpty()) return GameCommand.Help

        val tokens = body.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val commandName = tokens[0].lowercase()
        val args = tokens.drop(1)

        return when (commandName) {
            "time" -> parseTime(args)
            "give" -> parseGive(args)
            "tp", "teleport" -> parseTeleport(args, currentX, currentY, currentZ)
            "help", "?" -> GameCommand.Help
            "clear", "cls" -> GameCommand.ClearChat
            else -> GameCommand.Unknown("/$commandName")
        }
    }

    private fun parseTime(args: List<String>): GameCommand {
        val usage = "Usage: /time set <day|noon|sunset|night|midnight|sunrise|0-24000> | /time add <ticks> | /time query"
        if (args.isEmpty()) return GameCommand.Invalid(usage)

        return when (val sub = args[0].lowercase()) {
            "query" -> GameCommand.TimeQuery
            "set" -> {
                if (args.size < 2) return GameCommand.Invalid(usage)
                parseTimeValue(args[1]) ?: GameCommand.Invalid(usage)
            }
            "add" -> {
                if (args.size < 2) return GameCommand.Invalid("Usage: /time add <ticks>")
                val delta = args[1].toIntOrNull()
                    ?: return GameCommand.Invalid("Usage: /time add <ticks>")
                GameCommand.TimeAdd(
                    deltaFraction = delta.toFloat() / TICKS_PER_DAY.toFloat(),
                    deltaTicks = delta
                )
            }
            else -> {
                // Allow shorthand like `/time day` or `/time night`
                parseTimeValue(sub) ?: GameCommand.Invalid(usage)
            }
        }
    }

    private fun parseTimeValue(raw: String): GameCommand.TimeSet? {
        val lower = raw.lowercase()
        TIME_PRESETS.firstOrNull { it.first == lower }?.let { (label, ticks) ->
            return GameCommand.TimeSet(
                timeOfDay = ticksToFraction(ticks),
                ticks = ticks,
                label = label.replaceFirstChar { it.uppercase() }
            )
        }

        val parsedTicks = raw.toIntOrNull()
        if (parsedTicks != null) {
            val normalizedTicks = normalizeTicks(parsedTicks)
            return GameCommand.TimeSet(
                timeOfDay = ticksToFraction(normalizedTicks),
                ticks = normalizedTicks,
                label = "Tick $normalizedTicks"
            )
        }
        return null
    }

    private fun parseGive(args: List<String>): GameCommand {
        val usage = "Usage: /give <item> [count]  (e.g. /give diamond 64)"
        if (args.isEmpty()) return GameCommand.Invalid(usage)

        val cleanedArgs = if (isSelfTargetSelector(args[0])) args.drop(1) else args
        if (cleanedArgs.isEmpty()) return GameCommand.Invalid(usage)

        val trailingCount = if (cleanedArgs.size >= 2) cleanedArgs.last().toIntOrNull() else null
        val itemTokens = if (trailingCount != null) cleanedArgs.dropLast(1) else cleanedArgs
        if (itemTokens.isEmpty()) return GameCommand.Invalid(usage)

        val itemQuery = itemTokens.joinToString(" ")
        val block = resolveBlock(itemQuery)
            ?: return GameCommand.Invalid("Unknown item: \"$itemQuery\". Try diamond, stone, oak_planks, or torch.")

        val count = (trailingCount ?: 1).coerceIn(MIN_GIVE_COUNT, MAX_GIVE_COUNT)
        return GameCommand.Give(block = block, count = count)
    }

    private fun parseTeleport(
        args: List<String>,
        currentX: Float,
        currentY: Float,
        currentZ: Float
    ): GameCommand {
        val usage = "Usage: /tp <x> <y> <z>  (supports relative ~, e.g. /tp ~ ~+10 ~)"
        if (args.isEmpty()) return GameCommand.Invalid(usage)

        val cleanedArgs = if (isSelfTargetSelector(args[0])) args.drop(1) else args
        if (cleanedArgs.size != 3) return GameCommand.Invalid(usage)

        val x = parseCoordinate(cleanedArgs[0], currentX) ?: return GameCommand.Invalid(usage)
        val y = parseCoordinate(cleanedArgs[1], currentY) ?: return GameCommand.Invalid(usage)
        val z = parseCoordinate(cleanedArgs[2], currentZ) ?: return GameCommand.Invalid(usage)

        return GameCommand.Teleport(x = x, y = y, z = z)
    }

    private fun isSelfTargetSelector(token: String): Boolean {
        return token.equals("@s", ignoreCase = true) ||
            token.equals("@p", ignoreCase = true) ||
            token.equals("@a", ignoreCase = true)
    }

    private fun parseCoordinate(token: String, current: Float): Float? {
        val t = token.trim()
        val value = if (t.startsWith("~")) {
            val offsetRaw = t.removePrefix("~")
            if (offsetRaw.isEmpty()) {
                current
            } else {
                val offset = offsetRaw.toFloatOrNull() ?: return null
                current + offset
            }
        } else {
            t.toFloatOrNull() ?: return null
        }
        return if (value.isFinite()) value else null
    }

    /**
     * Resolves an item name like `diamond`, `minecraft:oak_planks`, `Grass Block`, or `diamond_pick`.
     */
    fun resolveBlock(rawQuery: String): BlockType? {
        val normalized = rawQuery
            .trim()
            .lowercase()
            .removePrefix("minecraft:")
            .removePrefix("novacraft:")
            .replace(Regex("[\\s-]+"), "_")
        if (normalized.isEmpty()) return null

        val compact = normalized.replace("_", "")

        // 1. Exact enum name
        ALL_GIVEABLE_BLOCKS.firstOrNull { it.name.lowercase() == normalized }?.let { return it }

        // 2. Exact displayName (normalized)
        ALL_GIVEABLE_BLOCKS.firstOrNull {
            it.displayName.lowercase().replace(Regex("[\\s-]+"), "_") == normalized
        }?.let { return it }

        // 3. Compact alphanumeric match
        ALL_GIVEABLE_BLOCKS.firstOrNull {
            it.name.lowercase().replace("_", "") == compact ||
                it.displayName.lowercase().replace(Regex("[\\s_-]+"), "") == compact
        }?.let { return it }

        // 4. Common shorthand aliases
        val aliasTarget = when (normalized) {
            "planks", "oak_planks", "wood" -> BlockType.WOOD_PLANKS
            "log", "oak_log" -> BlockType.OAK_WOOD
            "cobble" -> BlockType.COBBLESTONE
            "door" -> BlockType.OAK_DOOR
            "trapdoor" -> BlockType.OAK_TRAPDOOR
            "fence" -> BlockType.OAK_FENCE
            "gate", "fence_gate" -> BlockType.OAK_FENCE_GATE
            "bench", "workbench" -> BlockType.CRAFTING_TABLE
            "egg", "spawn_egg" -> BlockType.COW_SPAWN_EGG
            else -> null
        }
        if (aliasTarget != null) return aliasTarget

        // 5. Prefix match on enum name or display name (prefer creative inventory order)
        BlockType.CREATIVE_INVENTORY.firstOrNull {
            it.name.lowercase().startsWith(normalized) ||
                it.displayName.lowercase().replace(Regex("[\\s-]+"), "_").startsWith(normalized)
        }?.let { return it }

        return ALL_GIVEABLE_BLOCKS.firstOrNull {
            it.name.lowercase().startsWith(normalized)
        }
    }

    /**
     * Gives [count] of [block] into player hotbar + main inventory without overflowing stacks.
     */
    fun giveItems(
        hotbar: List<ItemStack>,
        main: List<ItemStack>,
        block: BlockType,
        count: Int
    ): GiveResult {
        val nextHotbar = hotbar.toMutableList()
        val nextMain = main.toMutableList()
        val total = count.coerceIn(MIN_GIVE_COUNT, MAX_GIVE_COUNT)
        val maxStack = block.maxStackSize.coerceAtLeast(1)
        val durability = if (block.maxDurability > 0) block.maxDurability else 0
        var remaining = total

        // Pass 1: Merge into existing partial stacks
        for (i in nextHotbar.indices) {
            val s = nextHotbar[i]
            if (!s.isEmpty && s.type == block && s.count < maxStack) {
                val add = minOf(remaining, maxStack - s.count)
                nextHotbar[i] = s.copy(count = s.count + add)
                remaining -= add
                if (remaining <= 0) break
            }
        }
        if (remaining > 0) {
            for (i in nextMain.indices) {
                val s = nextMain[i]
                if (!s.isEmpty && s.type == block && s.count < maxStack) {
                    val add = minOf(remaining, maxStack - s.count)
                    nextMain[i] = s.copy(count = s.count + add)
                    remaining -= add
                    if (remaining <= 0) break
                }
            }
        }
        // Pass 2: Place into empty hotbar slots
        if (remaining > 0) {
            for (i in nextHotbar.indices) {
                if (nextHotbar[i].isEmpty) {
                    val add = minOf(remaining, maxStack)
                    nextHotbar[i] = ItemStack(block, add, durability)
                    remaining -= add
                    if (remaining <= 0) break
                }
            }
        }
        // Pass 3: Place into empty main inventory slots
        if (remaining > 0) {
            for (i in nextMain.indices) {
                if (nextMain[i].isEmpty) {
                    val add = minOf(remaining, maxStack)
                    nextMain[i] = ItemStack(block, add, durability)
                    remaining -= add
                    if (remaining <= 0) break
                }
            }
        }

        return GiveResult(
            hotbar = nextHotbar,
            main = nextMain,
            addedCount = total - remaining,
            remainingCount = remaining
        )
    }

    /**
     * Generates contextual suggestion chips for the chat input bar.
     */
    fun suggest(input: String): List<String> {
        val trimmedStart = input.trimStart()
        if (!trimmedStart.startsWith("/")) {
            return QUICK_CHIPS
        }

        val hasTrailingSpace = trimmedStart.endsWith(" ")
        val body = trimmedStart.removePrefix("/")
        val tokens = if (body.isBlank()) emptyList() else body.trim().split(Regex("\\s+"))
        val cmd = tokens.firstOrNull()?.lowercase() ?: ""

        if (tokens.isEmpty() || (tokens.size == 1 && !hasTrailingSpace)) {
            val all = listOf("/time ", "/give ", "/tp ", "/help", "/clear")
            return all.filter { it.startsWith("/$cmd", ignoreCase = true) }
                .ifEmpty { all }
        }

        return when (cmd) {
            "time" -> {
                if (tokens.size == 1 || (tokens.size == 2 && !hasTrailingSpace)) {
                    val prefix = if (tokens.size >= 2) tokens[1].lowercase() else ""
                    val options = listOf("set day", "set noon", "set sunset", "set night", "set midnight", "set sunrise", "add 6000", "query")
                    options.filter { it.startsWith(prefix) || it.removePrefix("set ").startsWith(prefix) }
                        .map { "/time $it" }
                        .ifEmpty { listOf("/time set day", "/time set night", "/time query") }
                } else if (tokens[1].equals("set", ignoreCase = true)) {
                    val prefix = if (hasTrailingSpace) "" else tokens.last().lowercase()
                    listOf("day", "noon", "sunset", "night", "midnight", "sunrise")
                        .filter { it.startsWith(prefix) }
                        .map { "/time set $it" }
                        .ifEmpty { listOf("/time set day", "/time set night") }
                } else {
                    listOf("/time add 1000", "/time add 6000", "/time query")
                }
            }
            "give" -> {
                val query = when {
                    hasTrailingSpace && tokens.size == 1 -> ""
                    hasTrailingSpace && tokens.size == 2 && isSelfTargetSelector(tokens[1]) -> ""
                    tokens.size == 2 && isSelfTargetSelector(tokens[1]) -> ""
                    hasTrailingSpace -> return listOf(
                        "${trimmedStart.trimEnd()} 1",
                        "${trimmedStart.trimEnd()} 16",
                        "${trimmedStart.trimEnd()} 64"
                    )
                    else -> tokens.drop(1).filterNot { isSelfTargetSelector(it) }.joinToString("_").lowercase()
                }
                val selectorPrefix = if (tokens.size >= 2 && isSelfTargetSelector(tokens[1])) "${tokens[1]} " else ""
                val matches = if (query.isEmpty()) {
                    listOf(
                        BlockType.DIAMOND,
                        BlockType.DIAMOND_PICKAXE,
                        BlockType.TORCH,
                        BlockType.OAK_WOOD,
                        BlockType.TNT,
                        BlockType.APPLE,
                        BlockType.STONE
                    )
                } else {
                    BlockType.CREATIVE_INVENTORY.filter {
                        it.name.lowercase().contains(query) ||
                            it.displayName.lowercase().replace(" ", "_").contains(query)
                    }.take(7)
                }
                matches.map { "/give $selectorPrefix${it.name.lowercase()}" }
                    .ifEmpty { listOf("/give diamond 64", "/give torch 64", "/give stone 64") }
            }
            "tp", "teleport" -> {
                listOf(
                    "/tp 0 ~ 0",
                    "/tp ~ ~+15 ~",
                    "/tp ~+20 ~ ~",
                    "/tp 0 80 0"
                )
            }
            else -> QUICK_CHIPS
        }
    }

    fun normalizeTicks(ticks: Int): Int {
        return ((ticks % TICKS_PER_DAY) + TICKS_PER_DAY) % TICKS_PER_DAY
    }

    fun ticksToFraction(ticks: Int): Float {
        return normalizeTicks(ticks).toFloat() / TICKS_PER_DAY.toFloat()
    }

    fun fractionToTicks(timeOfDay: Float): Int {
        val norm = ((timeOfDay % 1.0f) + 1.0f) % 1.0f
        return normalizeTicks((norm * TICKS_PER_DAY).roundToInt())
    }

    fun describePhase(ticks: Int): String {
        val t = normalizeTicks(ticks)
        return when {
            t < 1500 -> "Sunrise"
            t < 5500 -> "Morning"
            t < 8500 -> "Noon"
            t < 11500 -> "Afternoon"
            t < 13200 -> "Sunset"
            t < 17000 -> "Night"
            t < 19500 -> "Midnight"
            else -> "Late Night"
        }
    }

    fun formatCoord(value: Float): String {
        return floor(value * 10f).toInt().let { tenths ->
            if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10f}"
        }
    }

    fun helpLines(): List<String> = listOf(
        "/time set <day|noon|sunset|night|midnight|sunrise|0-24000>",
        "/time add <ticks>  |  /time query",
        "/give <item> [count]  (e.g. /give diamond 64)",
        "/tp <x> <y> <z>  (relative ~ supported, e.g. /tp ~ ~+10 ~)",
        "/clear  - clear chat log"
    )
}
