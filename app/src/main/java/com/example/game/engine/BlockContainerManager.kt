package com.example.game.engine

import java.util.concurrent.ConcurrentHashMap

data class FurnaceState(
    val input: ItemStack = ItemStack.EMPTY,
    val fuel: ItemStack = ItemStack.EMPTY,
    val output: ItemStack = ItemStack.EMPTY,
    val burnTimeSec: Float = 0f,
    val maxBurnTimeSec: Float = 0f,
    val cookProgressSec: Float = 0f
) {
    val isBurning: Boolean get() = burnTimeSec > 0f
    val burnRatio: Float
        get() = if (maxBurnTimeSec > 0f && burnTimeSec > 0f) {
            (burnTimeSec / maxBurnTimeSec).coerceIn(0f, 1f)
        } else 0f
    val cookRatio: Float
        get() = (cookProgressSec / BlockContainerManager.COOK_TIME_SEC).coerceIn(0f, 1f)
}

/**
 * Manages per-coordinate persistent storage for placed Chests (27 slots each)
 * and real-time smelting simulation for placed Furnaces (input, fuel, output, lit state).
 */
class BlockContainerManager {

    companion object {
        const val CHEST_SLOT_COUNT = 27
        const val COOK_TIME_SEC = 4.0f
    }

    private val chests = ConcurrentHashMap<Long, MutableList<ItemStack>>()
    private val furnaces = ConcurrentHashMap<Long, FurnaceState>()
    private val chestAnims = ConcurrentHashMap<Long, ChestAnimState>()
    private val lock = Any()

    data class ChestAnimState(
        val x: Int,
        val y: Int,
        val z: Int,
        val isOpen: Boolean,
        val angleDeg: Float = 0f
    )

    @Volatile
    var furnaceTickCounter: Long = 0L
        private set

    fun pack(x: Int, y: Int, z: Int): Long {
        return ((x.toLong() and 0xFFFFFFFL) shl 36) or
            ((z.toLong() and 0xFFFFFFFL) shl 8) or
            (y.toLong() and 0xFFL)
    }

    fun coordKey(x: Int, y: Int, z: Int): String = "$x,$y,$z"

    fun clear() {
        synchronized(lock) {
            chests.clear()
            furnaces.clear()
            chestAnims.clear()
            furnaceTickCounter++
        }
    }

    fun setChestOpen(x: Int, y: Int, z: Int, isOpen: Boolean, world: VoxelWorld? = null) {
        val key = pack(x, y, z)
        var markDirty = false
        synchronized(lock) {
            val prev = chestAnims[key]
            if (isOpen) {
                if (prev == null) {
                    chestAnims[key] = ChestAnimState(x, y, z, isOpen = true, angleDeg = 0.01f)
                    markDirty = true
                } else {
                    chestAnims[key] = prev.copy(isOpen = true, angleDeg = maxOf(prev.angleDeg, 0.01f))
                }
            } else if (prev != null) {
                chestAnims[key] = prev.copy(isOpen = false)
            }
        }
        if (markDirty && world != null) {
            markChestChunkDirty(world, x, z)
        }
    }

    fun shouldRenderChestDynamically(x: Int, y: Int, z: Int): Boolean {
        return chestAnims.containsKey(pack(x, y, z))
    }

    fun getChestLidAngle(x: Int, y: Int, z: Int): Float {
        return chestAnims[pack(x, y, z)]?.angleDeg ?: 0f
    }

    fun getAnimatingChests(): List<ChestAnimState> {
        if (chestAnims.isEmpty()) return emptyList()
        return chestAnims.values.toList()
    }

    fun hasActiveChestAnimations(): Boolean {
        for (st in chestAnims.values) {
            if (st.isOpen && st.angleDeg < 85.9f) return true
            if (!st.isOpen && st.angleDeg > 0.01f) return true
        }
        return false
    }

    fun tickAnimations(deltaSec: Float, world: VoxelWorld) {
        if (chestAnims.isEmpty()) return
        val dt = deltaSec.coerceIn(0.001f, 0.1f)
        val openSpeedDeg = 540f
        val closeSpeedDeg = 460f
        val dirtyCoords = ArrayList<Pair<Int, Int>>()

        synchronized(lock) {
            val iter = chestAnims.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                val st = entry.value
                if (world.getBlock(st.x, st.y, st.z) != BlockType.CHEST) {
                    iter.remove()
                    dirtyCoords.add(st.x to st.z)
                    continue
                }
                if (st.isOpen) {
                    val nextAngle = (st.angleDeg + openSpeedDeg * dt).coerceAtMost(86f)
                    if (nextAngle != st.angleDeg) {
                        entry.setValue(st.copy(angleDeg = nextAngle))
                    }
                } else {
                    val nextAngle = (st.angleDeg - closeSpeedDeg * dt).coerceAtLeast(0f)
                    if (nextAngle <= 0.01f) {
                        iter.remove()
                        dirtyCoords.add(st.x to st.z)
                    } else {
                        entry.setValue(st.copy(angleDeg = nextAngle))
                    }
                }
            }
        }

        for ((cx, cz) in dirtyCoords) {
            markChestChunkDirty(world, cx, cz)
        }
    }

    internal fun markChestChunkDirty(world: VoxelWorld, x: Int, z: Int) {
        val cx = kotlin.math.floor(x / 16.0).toInt()
        val cz = kotlin.math.floor(z / 16.0).toInt()
        world.getChunk(cx, cz)?.isDirty = true
        val lx = x - cx * 16
        val lz = z - cz * 16
        if (lx == 0) world.getChunk(cx - 1, cz)?.isDirty = true
        if (lx == 15) world.getChunk(cx + 1, cz)?.isDirty = true
        if (lz == 0) world.getChunk(cx, cz - 1)?.isDirty = true
        if (lz == 15) world.getChunk(cx, cz + 1)?.isDirty = true
    }

    // ========================================================================
    // CHEST STORAGE (27 slots per coordinate)
    // ========================================================================

    fun getChestSlots(x: Int, y: Int, z: Int): List<ItemStack> {
        val key = pack(x, y, z)
        synchronized(lock) {
            val list = chests.getOrPut(key) { MutableList(CHEST_SLOT_COUNT) { ItemStack.EMPTY } }
            return list.toList()
        }
    }

    fun setChestSlot(x: Int, y: Int, z: Int, slotIndex: Int, stack: ItemStack) {
        if (slotIndex !in 0 until CHEST_SLOT_COUNT) return
        val key = pack(x, y, z)
        synchronized(lock) {
            val list = chests.getOrPut(key) { MutableList(CHEST_SLOT_COUNT) { ItemStack.EMPTY } }
            list[slotIndex] = stack.normalized()
        }
    }

    fun setAllChestSlots(x: Int, y: Int, z: Int, slots: List<ItemStack>) {
        val key = pack(x, y, z)
        synchronized(lock) {
            val normalized = MutableList(CHEST_SLOT_COUNT) { idx ->
                slots.getOrElse(idx) { ItemStack.EMPTY }.normalized()
            }
            chests[key] = normalized
        }
    }

    fun takeChestContents(x: Int, y: Int, z: Int): List<ItemStack> {
        val key = pack(x, y, z)
        synchronized(lock) {
            val removed = chests.remove(key) ?: return emptyList()
            return removed.filter { !it.isEmpty }
        }
    }

    fun exportChests(): Map<String, List<ItemStack>> {
        synchronized(lock) {
            val out = HashMap<String, List<ItemStack>>()
            for ((key, slots) in chests) {
                if (slots.any { !it.isEmpty }) {
                    val x = (key shr 36).toInt()
                    val z = ((key shl 28) shr 36).toInt()
                    val y = (key and 0xFFL).toInt()
                    out[coordKey(x, y, z)] = slots.toList()
                }
            }
            return out
        }
    }

    fun importChests(data: Map<String, List<ItemStack>>) {
        synchronized(lock) {
            chests.clear()
            for ((coord, slots) in data) {
                val parts = coord.split(",")
                if (parts.size == 3) {
                    val x = parts[0].toIntOrNull() ?: continue
                    val y = parts[1].toIntOrNull() ?: continue
                    val z = parts[2].toIntOrNull() ?: continue
                    setAllChestSlots(x, y, z, slots)
                }
            }
        }
    }

    // ========================================================================
    // FURNACE SMELTING & FUEL SIMULATION
    // ========================================================================

    data class SmeltRecipe(val input: BlockType, val output: BlockType)

    val SMELT_RECIPES: List<SmeltRecipe> = listOf(
        SmeltRecipe(BlockType.IRON_ORE, BlockType.IRON_INGOT),
        SmeltRecipe(BlockType.GOLD_ORE, BlockType.GOLD_INGOT),
        SmeltRecipe(BlockType.DIAMOND_ORE, BlockType.DIAMOND),
        SmeltRecipe(BlockType.COAL_ORE, BlockType.COAL),
        SmeltRecipe(BlockType.SAND, BlockType.GLASS),
        SmeltRecipe(BlockType.COBBLESTONE, BlockType.STONE),
        SmeltRecipe(BlockType.DIRT, BlockType.BRICK),
        SmeltRecipe(BlockType.OAK_WOOD, BlockType.COAL),
        SmeltRecipe(BlockType.BIRCH_LOG, BlockType.COAL),
        SmeltRecipe(BlockType.SPRUCE_LOG, BlockType.COAL),
        SmeltRecipe(BlockType.DARK_OAK_LOG, BlockType.COAL)
    )

    fun smeltingResultFor(input: BlockType): BlockType? =
        SMELT_RECIPES.firstOrNull { it.input == input }?.output

    fun fuelDurationSec(fuel: BlockType): Float = when (fuel) {
        BlockType.COAL -> 32.0f
        BlockType.OAK_WOOD, BlockType.BIRCH_LOG, BlockType.SPRUCE_LOG, BlockType.DARK_OAK_LOG,
        BlockType.WOOD_PLANKS, BlockType.BIRCH_PLANKS, BlockType.SPRUCE_PLANKS, BlockType.DARK_OAK_PLANKS,
        BlockType.CRAFTING_TABLE, BlockType.CHEST, BlockType.BOOKSHELF,
        BlockType.OAK_DOOR, BlockType.OAK_TRAPDOOR -> 12.0f
        BlockType.OAK_FENCE, BlockType.OAK_FENCE_GATE -> 8.0f
        BlockType.WOODEN_PICKAXE, BlockType.WOODEN_SWORD -> 6.0f
        BlockType.STICK -> 4.0f
        else -> 0f
    }

    fun getFurnaceState(x: Int, y: Int, z: Int): FurnaceState {
        val key = pack(x, y, z)
        synchronized(lock) {
            return furnaces[key] ?: FurnaceState()
        }
    }

    fun updateFurnaceState(x: Int, y: Int, z: Int, transform: (FurnaceState) -> FurnaceState) {
        val key = pack(x, y, z)
        synchronized(lock) {
            val current = furnaces[key] ?: FurnaceState()
            furnaces[key] = transform(current).let {
                it.copy(
                    input = it.input.normalized(),
                    fuel = it.fuel.normalized(),
                    output = it.output.normalized()
                )
            }
            furnaceTickCounter++
        }
    }

    fun takeFurnaceContents(x: Int, y: Int, z: Int): List<ItemStack> {
        val key = pack(x, y, z)
        synchronized(lock) {
            val removed = furnaces.remove(key) ?: return emptyList()
            furnaceTickCounter++
            return listOf(removed.input, removed.fuel, removed.output).filter { !it.isEmpty }
        }
    }

    fun tickFurnaces(deltaSec: Float, world: VoxelWorld) {
        val dt = deltaSec.coerceIn(0.001f, 0.05f)
        val blockStateChanges = ArrayList<Triple<Int, Int, Pair<Int, BlockType>>>()
        var anyProgress = false

        synchronized(lock) {
            val keys = furnaces.keys.toList()
            for (key in keys) {
                val fx = (key shr 36).toInt()
                val fz = ((key shl 28) shr 36).toInt()
                val fy = (key and 0xFFL).toInt()

                val worldBlock = world.getBlock(fx, fy, fz)
                if (worldBlock != BlockType.FURNACE && worldBlock != BlockType.FURNACE_LIT) {
                    // Clean up orphaned furnace entry so it can't emit ghost crackle audio or leak memory
                    furnaces.remove(key)
                    anyProgress = true
                    continue
                }

                var state = furnaces[key] ?: continue
                val wasBurning = state.isBurning

                if (state.burnTimeSec > 0f) {
                    val nextBurn = (state.burnTimeSec - dt).coerceAtLeast(0f)
                    state = state.copy(burnTimeSec = nextBurn)
                    anyProgress = true
                }

                val smeltOut = if (!state.input.isEmpty) smeltingResultFor(state.input.type) else null
                val canFitOutput = smeltOut != null && (
                    state.output.isEmpty ||
                        (state.output.type == smeltOut && state.output.count < smeltOut.maxStackSize)
                    )

                // Consume 1 fuel if needed & ready to smelt
                if (state.burnTimeSec <= 0f && canFitOutput && !state.fuel.isEmpty) {
                    val dur = fuelDurationSec(state.fuel.type)
                    if (dur > 0f) {
                        val remFuel = state.fuel.count - 1
                        state = state.copy(
                            fuel = if (remFuel <= 0) ItemStack.EMPTY else state.fuel.copy(count = remFuel),
                            burnTimeSec = dur,
                            maxBurnTimeSec = dur
                        )
                        anyProgress = true
                    }
                }

                // Advance cook bar while lit (or finishing on exact frame fuel ran out) and valid recipe fits
                if ((state.burnTimeSec > 0f || wasBurning) && canFitOutput && smeltOut != null) {
                    val nextCook = state.cookProgressSec + dt
                    if (nextCook >= COOK_TIME_SEC) {
                        val remInput = state.input.count - 1
                        val nextOutput = if (state.output.isEmpty) {
                            ItemStack(smeltOut, 1)
                        } else {
                            state.output.copy(count = state.output.count + 1)
                        }
                        state = state.copy(
                            input = if (remInput <= 0) ItemStack.EMPTY else state.input.copy(count = remInput),
                            output = nextOutput,
                            cookProgressSec = 0f
                        )
                        GameSoundEngine.playAt(GameSound.SMELT_DONE, fx + 0.5f, fy + 0.5f, fz + 0.5f, maxDistance = 16f)
                    } else {
                        state = state.copy(cookProgressSec = nextCook)
                    }
                    anyProgress = true
                } else if (state.cookProgressSec > 0f) {
                    state = state.copy(cookProgressSec = 0f)
                    anyProgress = true
                }

                furnaces[key] = state

                val nowBurning = state.isBurning
                if (nowBurning && worldBlock == BlockType.FURNACE) {
                    blockStateChanges.add(Triple(fx, fy, fz to BlockType.FURNACE_LIT))
                } else if (!nowBurning && worldBlock == BlockType.FURNACE_LIT) {
                    blockStateChanges.add(Triple(fx, fy, fz to BlockType.FURNACE))
                } else if (wasBurning != nowBurning) {
                    anyProgress = true
                }
            }

            if (anyProgress) {
                furnaceTickCounter++
            }
        }

        for ((fx, fy, zAndBlock) in blockStateChanges) {
            world.setBlock(fx, fy, zAndBlock.first, zAndBlock.second)
        }
    }

    private var crackleTimer = 0f

    fun tickAmbientAudio(deltaSec: Float, playerX: Float, playerY: Float, playerZ: Float) {
        if (furnaces.isEmpty()) return
        crackleTimer -= deltaSec
        if (crackleTimer > 0f) return
        crackleTimer = 1.05f

        var bestDistSq = 100f
        var bestX = 0f
        var bestY = 0f
        var bestZ = 0f
        var found = false
        for ((key, state) in furnaces) {
            if (!state.isBurning) continue
            val fx = (key shr 36).toInt() + 0.5f
            val fz = ((key shl 28) shr 36).toInt() + 0.5f
            val fy = (key and 0xFFL).toInt() + 0.5f
            val dx = fx - playerX
            val dy = fy - playerY
            val dz = fz - playerZ
            val dSq = dx * dx + dy * dy + dz * dz
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestX = fx
                bestY = fy
                bestZ = fz
                found = true
            }
        }
        if (found) {
            GameSoundEngine.playAt(GameSound.FURNACE_CRACKLE, bestX, bestY, bestZ, maxDistance = 10f)
        }
    }

    fun exportFurnaces(): Map<String, FurnaceState> {
        synchronized(lock) {
            val out = HashMap<String, FurnaceState>()
            for ((key, state) in furnaces) {
                if (!state.input.isEmpty || !state.fuel.isEmpty || !state.output.isEmpty || state.isBurning) {
                    val x = (key shr 36).toInt()
                    val z = ((key shl 28) shr 36).toInt()
                    val y = (key and 0xFFL).toInt()
                    out[coordKey(x, y, z)] = state
                }
            }
            return out
        }
    }

    fun importFurnaces(data: Map<String, FurnaceState>) {
        synchronized(lock) {
            furnaces.clear()
            for ((coord, st) in data) {
                val parts = coord.split(",")
                if (parts.size == 3) {
                    val x = parts[0].toIntOrNull() ?: continue
                    val y = parts[1].toIntOrNull() ?: continue
                    val z = parts[2].toIntOrNull() ?: continue
                    val safeBurn = if (st.burnTimeSec.isFinite()) st.burnTimeSec.coerceAtLeast(0f) else 0f
                    val safeMaxBurn = if (st.maxBurnTimeSec.isFinite()) st.maxBurnTimeSec.coerceAtLeast(0f) else 0f
                    val safeCook = if (st.cookProgressSec.isFinite()) st.cookProgressSec.coerceIn(0f, COOK_TIME_SEC) else 0f
                    furnaces[pack(x, y, z)] = FurnaceState(
                        input = st.input.normalized(),
                        fuel = st.fuel.normalized(),
                        output = st.output.normalized(),
                        burnTimeSec = safeBurn,
                        maxBurnTimeSec = maxOf(safeMaxBurn, safeBurn),
                        cookProgressSec = safeCook
                    )
                }
            }
            furnaceTickCounter++
        }
    }
}
