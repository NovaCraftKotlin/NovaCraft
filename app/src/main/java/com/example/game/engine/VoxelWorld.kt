package com.example.game.engine

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

data class AabbBox(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float
) {
    companion object {
        val FULL_BLOCK = AabbBox(0f, 0f, 0f, 1f, 1f, 1f)
    }
}

data class RaycastHit(
    val hitX: Int,
    val hitY: Int,
    val hitZ: Int,
    val normalX: Int,
    val normalY: Int,
    val normalZ: Int,
    val block: BlockType,
    val hitBox: AabbBox = AabbBox.FULL_BLOCK
)

enum class BiomeType {
    PLAINS,
    BIRCH_FOREST,
    DARK_FOREST,
    SPRUCE_TAIGA,
    DESERT,
    MOUNTAINS
}

/**
 * Manages multi-biome procedural generation (forests, deserts, mountains, caves, ores),
 * chunk storage, block manipulation, world delta tracking, and 3D DDA voxel raycasting.
 */
class VoxelWorld(
    var seed: Long = 424242L,
    var worldType: String = "infinite", // "infinite" or "flat"
    deferGeneration: Boolean = false
) {

    private val chunks = ConcurrentHashMap<Long, Chunk>()
    private var perlin = PerlinNoise(seed)
    private val generationLock = Any()

    // Tracks placed or broken blocks for auto-save delta persistence
    val blockDeltas = ConcurrentHashMap<String, Byte>()
    val redstoneEngine = RedstoneEngine()
    val containers = BlockContainerManager()

    @Volatile
    var skyLightingDirty = true
    @Volatile
    var blockLightingDirty = true
    var lightingDirty: Boolean
        get() = skyLightingDirty || blockLightingDirty
        set(value) {
            skyLightingDirty = value
            blockLightingDirty = value
        }
    @Volatile
    var worldEpoch: Int = 0
    private val lightingLock = Any()

    // Reusable lighting BFS scratch arrays (allocated lazily inside lightingLock)
    private var lightBlockIds: ByteArray? = null
    private var lightSkyOut: ByteArray? = null
    private var lightBlkOut: ByteArray? = null
    private var lightQueue: IntArray? = null
    @Volatile
    private var hasValidLightCache = false

    // Incremental single-block lighting edit queues (avoids full 409k-cell recompute on every block place/break)
    private val pendingEditLock = Any()
    private val maxPendingEdits = 48
    private var pendingSkyCount = 0
    private val pendingSkyX = IntArray(maxPendingEdits)
    private val pendingSkyY = IntArray(maxPendingEdits)
    private val pendingSkyZ = IntArray(maxPendingEdits)
    private var pendingBlockCount = 0
    private val pendingBlockX = IntArray(maxPendingEdits)
    private val pendingBlockY = IntArray(maxPendingEdits)
    private val pendingBlockZ = IntArray(maxPendingEdits)

    // Pre-allocated scratch buffers for incremental remove/refill BFS
    private var incRemNodes: IntArray? = null
    private var incRemVals: IntArray? = null
    private var incAddQueue: IntArray? = null
    private var incChangedNodes: IntArray? = null
    private var incChangedStamp: IntArray? = null
    private var incColStamp: IntArray? = null
    private var incTouchedCols: IntArray? = null
    private var incStampGen = 0

    val SEA_LEVEL = 20
    val WORLD_RADIUS = 2 // -2..2 in chunk coords = 5x5 = 25 chunks (80x80 blocks)

    companion object {
        private val OPACITY_BY_ID = IntArray(256).apply {
            for (i in indices) this[i] = 1
            for (b in BlockType.values()) {
                val idIdx = b.id.toInt() and 0xFF
                this[idIdx] = when {
                    b == BlockType.AIR -> 1
                    !b.isTransparent -> 15
                    b == BlockType.WATER ||
                        b == BlockType.OAK_LEAVES ||
                        b == BlockType.BIRCH_LEAVES ||
                        b == BlockType.SPRUCE_LEAVES ||
                        b == BlockType.DARK_OAK_LEAVES -> 2
                    else -> 1
                }
            }
        }
    }

    init {
        if (!deferGeneration) {
            generateWorld()
        }
    }

    private fun chunkKey(cx: Int, cz: Int): Long {
        return (cx.toLong() and 0xFFFFFFFFL) or ((cz.toLong() and 0xFFFFFFFFL) shl 32)
    }

    fun getChunk(cx: Int, cz: Int): Chunk? = chunks[chunkKey(cx, cz)]

    fun getAllChunks(): Collection<Chunk> = chunks.values

    fun getBlock(x: Int, y: Int, z: Int): BlockType {
        if (y < 0 || y >= Chunk.HEIGHT) return BlockType.AIR
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = getChunk(cx, cz) ?: return BlockType.AIR
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        return chunk.getBlock(lx, y, lz)
    }

    fun getSkyLight(x: Int, y: Int, z: Int): Int {
        if (y >= Chunk.HEIGHT) return 15
        if (y < 0) return 0
        ensureLightingReady()
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = getChunk(cx, cz) ?: return 15
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        return chunk.getSkyLight(lx, y, lz)
    }

    fun getBlockLight(x: Int, y: Int, z: Int): Int {
        if (y !in 0 until Chunk.HEIGHT) return 0
        ensureLightingReady()
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = getChunk(cx, cz) ?: return 0
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        return chunk.getBlockLight(lx, y, lz)
    }

    fun getBlockEmission(x: Int, y: Int, z: Int, block: BlockType = getBlock(x, y, z)): Int {
        return when (block) {
            BlockType.GLOWSTONE, BlockType.REDSTONE_LAMP_ON -> 15
            BlockType.TORCH -> 14
            BlockType.FURNACE_LIT -> 13
            BlockType.REDSTONE_TORCH -> {
                val lit = redstoneEngine.getRedstoneTorchState(x, y, z)?.isLit ?: true
                if (lit) 7 else 0
            }
            BlockType.REPEATER -> {
                val powered = redstoneEngine.getRepeaterState(x, y, z)?.isPowered == true
                if (powered) 7 else 0
            }
            BlockType.REDSTONE -> {
                if (redstoneEngine.isRedstoneLit(x, y, z)) 6 else 0
            }
            BlockType.REDSTONE_BLOCK -> 4
            else -> 0
        }
    }

    fun markBlockLightingDirty() {
        blockLightingDirty = true
    }

    fun markBlockLightDirtyAt(x: Int, y: Int, z: Int) {
        if (y !in 0 until Chunk.HEIGHT) return
        if (!hasValidLightCache || blockLightingDirty) {
            blockLightingDirty = true
            return
        }
        synchronized(pendingEditLock) {
            if (pendingBlockCount >= maxPendingEdits) {
                blockLightingDirty = true
                return
            }
            for (i in 0 until pendingBlockCount) {
                if (pendingBlockX[i] == x && pendingBlockY[i] == y && pendingBlockZ[i] == z) return
            }
            val i = pendingBlockCount++
            pendingBlockX[i] = x
            pendingBlockY[i] = y
            pendingBlockZ[i] = z
        }
    }

    private fun enqueueSkyLightEdit(x: Int, y: Int, z: Int) {
        if (y !in 0 until Chunk.HEIGHT) return
        if (!hasValidLightCache || skyLightingDirty) {
            skyLightingDirty = true
            return
        }
        synchronized(pendingEditLock) {
            if (pendingSkyCount >= maxPendingEdits) {
                skyLightingDirty = true
                return
            }
            for (i in 0 until pendingSkyCount) {
                if (pendingSkyX[i] == x && pendingSkyY[i] == y && pendingSkyZ[i] == z) return
            }
            val i = pendingSkyCount++
            pendingSkyX[i] = x
            pendingSkyY[i] = y
            pendingSkyZ[i] = z
        }
    }

    fun markLightingDirtyAt(@Suppress("UNUSED_PARAMETER") x: Int, @Suppress("UNUSED_PARAMETER") z: Int) {
        lightingDirty = true
    }

    fun ensureLightingReady() {
        if (!hasValidLightCache || skyLightingDirty || blockLightingDirty) {
            if (!hasValidLightCache) {
                skyLightingDirty = true
                blockLightingDirty = true
            }
            recomputeLighting()
            return
        }
        if (pendingSkyCount == 0 && pendingBlockCount == 0) return
        flushPendingLightEdits()
    }

    private fun opacityOfBlock(b: BlockType): Int {
        if (b == BlockType.AIR) return 1
        if (!b.isTransparent) return 15
        return when (b) {
            BlockType.WATER,
            BlockType.OAK_LEAVES,
            BlockType.BIRCH_LEAVES,
            BlockType.SPRUCE_LEAVES,
            BlockType.DARK_OAK_LEAVES -> 2
            else -> 1
        }
    }

    private fun mayEmitLight(b: BlockType): Boolean {
        return when (b) {
            BlockType.GLOWSTONE,
            BlockType.REDSTONE_LAMP_ON,
            BlockType.TORCH,
            BlockType.FURNACE_LIT,
            BlockType.REDSTONE_TORCH,
            BlockType.REPEATER,
            BlockType.REDSTONE_BLOCK -> true
            else -> false
        }
    }

    /**
     * Computes dual-channel Minecraft-style voxel lighting across all loaded chunks:
     * - SkyLight (0..15): streams vertically downward from open sky, attenuates through leaves/water/glass,
     *   and floods horizontally into overhangs & cave mouths (skipped when only emissive BlockLight changed).
     * - BlockLight (0..15): floods outward via fast primitive IntArray BFS from emissive blocks.
     */
    fun recomputeLighting() {
        synchronized(lightingLock) {
            val runSky = skyLightingDirty
            val runBlock = blockLightingDirty
            if (!runSky && !runBlock) return
            skyLightingDirty = false
            blockLightingDirty = false
            synchronized(pendingEditLock) {
                pendingSkyCount = 0
                pendingBlockCount = 0
            }

            val spanChunks = WORLD_RADIUS * 2 + 1
            val sizeXZ = spanChunks * Chunk.SIZE_X // 80
            val minW = -WORLD_RADIUS * Chunk.SIZE_X  // -32
            val maxW = minW + sizeXZ - 1             // 47
            val sizeY = Chunk.HEIGHT
            val totalCells = sizeXZ * sizeY * sizeXZ

            val blockIds = lightBlockIds?.takeIf { it.size == totalCells }
                ?: ByteArray(totalCells).also { lightBlockIds = it }
            val skyOut = lightSkyOut?.takeIf { it.size == totalCells }?.also { if (runSky) it.fill(0) }
                ?: ByteArray(totalCells).also { lightSkyOut = it }
            val blkOut = lightBlkOut?.takeIf { it.size == totalCells }?.also { if (runBlock) it.fill(0) }
                ?: ByteArray(totalCells).also { lightBlkOut = it }

            fun idx(wx: Int, wy: Int, wz: Int): Int {
                val gx = wx - minW
                val gz = wz - minW
                return (wy * sizeXZ + gz) * sizeXZ + gx
            }

            // 1. Copy block IDs into flat grid via row arraycopy
            for (cz in -WORLD_RADIUS..WORLD_RADIUS) {
                for (cx in -WORLD_RADIUS..WORLD_RADIUS) {
                    val chunk = getChunk(cx, cz) ?: continue
                    val baseX = cx * Chunk.SIZE_X
                    val baseZ = cz * Chunk.SIZE_Z
                    for (y in 0 until sizeY) {
                        for (lz in 0 until Chunk.SIZE_Z) {
                            val rowBase = idx(baseX, y, baseZ + lz)
                            val chunkRowBase = (y * Chunk.SIZE_Z + lz) * Chunk.SIZE_X
                            System.arraycopy(chunk.blocks, chunkRowBase, blockIds, rowBase, Chunk.SIZE_X)
                        }
                    }
                }
            }

            val opTable = OPACITY_BY_ID
            val queue = lightQueue?.takeIf { it.size == totalCells }
                ?: IntArray(totalCells).also { lightQueue = it }
            val sliceStride = sizeXZ * sizeXZ
            var head: Int
            var tail: Int

            // 2. Column downward sunlight + 3. SkyLight BFS (inlined primitive loops, zero boxing)
            if (runSky) {
                head = 0
                tail = 0
                for (gz in 0 until sizeXZ) {
                    for (gx in 0 until sizeXZ) {
                        var light = 15
                        for (y in sizeY - 1 downTo 0) {
                            val cellIdx = y * sliceStride + gz * sizeXZ + gx
                            val op = opTable[blockIds[cellIdx].toInt() and 0xFF]
                            if (op >= 15) {
                                light = 0
                                skyOut[cellIdx] = 0
                            } else {
                                if (op > 1) {
                                    light = (light - (op - 1)).coerceAtLeast(0)
                                }
                                skyOut[cellIdx] = light.toByte()
                                if (light > 1) {
                                    queue[tail++] = cellIdx
                                }
                            }
                        }
                    }
                }

                while (head < tail) {
                    val cur = queue[head++]
                    val curLight = skyOut[cur].toInt() and 0xFF
                    if (curLight <= 1) continue

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    if (gx + 1 < sizeXZ) {
                        val nIdx = cur + 1
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gx > 0) {
                        val nIdx = cur - 1
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gz + 1 < sizeXZ) {
                        val nIdx = cur + sizeXZ
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gz > 0) {
                        val nIdx = cur - sizeXZ
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (y + 1 < sizeY) {
                        val nIdx = cur + sliceStride
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (y > 0) {
                        val nIdx = cur - sliceStride
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                                skyOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                }
            }

            // 4. Seed emissive sources & 5. BlockLight BFS
            if (runBlock) {
                head = 0
                tail = 0
                val idGlowstone = BlockType.GLOWSTONE.id
                val idLampOn = BlockType.REDSTONE_LAMP_ON.id
                val idTorch = BlockType.TORCH.id
                val idFurnaceLit = BlockType.FURNACE_LIT.id
                val idRsTorch = BlockType.REDSTONE_TORCH.id
                val idRepeater = BlockType.REPEATER.id
                val idRedstone = BlockType.REDSTONE.id
                val idRsBlock = BlockType.REDSTONE_BLOCK.id

                for (y in 0 until sizeY) {
                    val yBase = y * sliceStride
                    for (gz in 0 until sizeXZ) {
                        val wz = minW + gz
                        val rowBase = yBase + gz * sizeXZ
                        for (gx in 0 until sizeXZ) {
                            val id = blockIds[rowBase + gx]
                            if (id != idGlowstone && id != idLampOn && id != idTorch &&
                                id != idFurnaceLit && id != idRsTorch && id != idRepeater &&
                                id != idRedstone && id != idRsBlock
                            ) {
                                continue
                            }
                            val wx = minW + gx
                            val b = BlockType.fromId(id)
                            val emit = getBlockEmission(wx, y, wz, b)
                            if (emit > 0) {
                                val cellIdx = rowBase + gx
                                blkOut[cellIdx] = emit.toByte()
                                queue[tail++] = cellIdx
                            }
                        }
                    }
                }

                while (head < tail) {
                    val cur = queue[head++]
                    val curLight = blkOut[cur].toInt() and 0xFF
                    if (curLight <= 1) continue

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    if (gx + 1 < sizeXZ) {
                        val nIdx = cur + 1
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gx > 0) {
                        val nIdx = cur - 1
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gz + 1 < sizeXZ) {
                        val nIdx = cur + sizeXZ
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (gz > 0) {
                        val nIdx = cur - sizeXZ
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (y + 1 < sizeY) {
                        val nIdx = cur + sliceStride
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                    if (y > 0) {
                        val nIdx = cur - sliceStride
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op < 15) {
                            val target = curLight - op
                            if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                                blkOut[nIdx] = target.toByte()
                                if (target > 1 && tail < queue.size) queue[tail++] = nIdx
                            }
                        }
                    }
                }
            }

            // 6. Write back updated light channels & flag chunks whose light changed as dirty
            for (cz in -WORLD_RADIUS..WORLD_RADIUS) {
                for (cx in -WORLD_RADIUS..WORLD_RADIUS) {
                    val chunk = getChunk(cx, cz) ?: continue
                    val baseX = cx * Chunk.SIZE_X
                    val baseZ = cz * Chunk.SIZE_Z
                    var chunkLightChanged = false

                    for (y in 0 until sizeY) {
                        for (lz in 0 until Chunk.SIZE_Z) {
                            val rowBase = idx(baseX, y, baseZ + lz)
                            for (lx in 0 until Chunk.SIZE_X) {
                                val cellIdx = rowBase + lx
                                val cIdx = chunk.getIndex(lx, y, lz)
                                if (runSky) {
                                    val newSky = skyOut[cellIdx]
                                    if (chunk.skyLight[cIdx] != newSky) {
                                        chunk.skyLight[cIdx] = newSky
                                        chunkLightChanged = true
                                    }
                                }
                                if (runBlock) {
                                    val newBlk = blkOut[cellIdx]
                                    if (chunk.blockLight[cIdx] != newBlk) {
                                        chunk.blockLight[cIdx] = newBlk
                                        chunkLightChanged = true
                                    }
                                }
                            }
                        }
                    }
                    if (chunkLightChanged) {
                        chunk.isDirty = true
                    }
                }
            }
            hasValidLightCache = true
            @Suppress("UNUSED_VARIABLE")
            val _boundsCheck = maxW
        }
    }

    private fun flushPendingLightEdits() {
        val skyCount: Int
        val skyXs: IntArray
        val skyYs: IntArray
        val skyZs: IntArray
        val blkCount: Int
        val blkXs: IntArray
        val blkYs: IntArray
        val blkZs: IntArray
        synchronized(pendingEditLock) {
            skyCount = pendingSkyCount
            blkCount = pendingBlockCount
            if (skyCount == 0 && blkCount == 0) return
            skyXs = pendingSkyX.copyOf(skyCount)
            skyYs = pendingSkyY.copyOf(skyCount)
            skyZs = pendingSkyZ.copyOf(skyCount)
            blkXs = pendingBlockX.copyOf(blkCount)
            blkYs = pendingBlockY.copyOf(blkCount)
            blkZs = pendingBlockZ.copyOf(blkCount)
            pendingSkyCount = 0
            pendingBlockCount = 0
        }

        synchronized(lightingLock) {
            if (!hasValidLightCache || skyLightingDirty || blockLightingDirty) {
                recomputeLighting()
                return
            }
            val spanChunks = WORLD_RADIUS * 2 + 1
            val sizeXZ = spanChunks * Chunk.SIZE_X // 80
            val minW = -WORLD_RADIUS * Chunk.SIZE_X  // -32
            val maxW = minW + sizeXZ - 1             // 47
            val sizeY = Chunk.HEIGHT
            val sliceStride = sizeXZ * sizeXZ
            val totalCells = sizeXZ * sizeY * sizeXZ

            val blockIds = lightBlockIds ?: run { recomputeLighting(); return }
            val skyOut = lightSkyOut ?: run { recomputeLighting(); return }
            val blkOut = lightBlkOut ?: run { recomputeLighting(); return }
            if (blockIds.size != totalCells || skyOut.size != totalCells || blkOut.size != totalCells) {
                recomputeLighting()
                return
            }

            val qCap = 32768
            val remNodes = incRemNodes ?: IntArray(qCap).also { incRemNodes = it }
            val remVals = incRemVals ?: IntArray(qCap).also { incRemVals = it }
            val addQueue = incAddQueue ?: IntArray(qCap).also { incAddQueue = it }
            val changedNodes = incChangedNodes ?: IntArray(qCap).also { incChangedNodes = it }
            val changedStamp = incChangedStamp ?: IntArray(totalCells).also { incChangedStamp = it }
            val colStamp = incColStamp ?: IntArray(sliceStride).also { incColStamp = it }
            val touchedCols = incTouchedCols ?: IntArray(2048).also { incTouchedCols = it }
            val opTable = OPACITY_BY_ID

            fun nextStamp(): Int {
                incStampGen++
                if (incStampGen == Int.MAX_VALUE - 1) {
                    changedStamp.fill(0)
                    colStamp.fill(0)
                    incStampGen = 1
                }
                return incStampGen
            }

            fun idx(wx: Int, wy: Int, wz: Int): Int {
                return (wy * sizeXZ + (wz - minW)) * sizeXZ + (wx - minW)
            }

            fun syncBlockId(wx: Int, wy: Int, wz: Int) {
                if (wx < minW || wx > maxW || wz < minW || wz > maxW || wy !in 0 until sizeY) return
                val id = getBlock(wx, wy, wz).id
                blockIds[idx(wx, wy, wz)] = id
            }

            for (i in 0 until skyCount) syncBlockId(skyXs[i], skyYs[i], skyZs[i])
            for (i in 0 until blkCount) syncBlockId(blkXs[i], blkYs[i], blkZs[i])

            fun fallbackFull(sky: Boolean, blk: Boolean) {
                if (sky) skyLightingDirty = true
                if (blk) blockLightingDirty = true
                recomputeLighting()
            }

            fun writeChangedLight(isSky: Boolean, changedCount: Int) {
                val src = if (isSky) skyOut else blkOut
                for (i in 0 until changedCount) {
                    val c = changedNodes[i]
                    val y = c / sliceStride
                    val rem = c - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ
                    val wx = minW + gx
                    val wz = minW + gz
                    val cx = wx shr 4
                    val cz = wz shr 4
                    val lx = wx and 15
                    val lz = wz and 15
                    val chunk = getChunk(cx, cz) ?: continue
                    val ci = chunk.getIndex(lx, y, lz)
                    val newV = src[c]
                    val arr = if (isSky) chunk.skyLight else chunk.blockLight
                    if (arr[ci] != newV) {
                        arr[ci] = newV
                        chunk.isDirty = true
                        if (lx == 0) getChunk(cx - 1, cz)?.isDirty = true
                        if (lx == 15) getChunk(cx + 1, cz)?.isDirty = true
                        if (lz == 0) getChunk(cx, cz - 1)?.isDirty = true
                        if (lz == 15) getChunk(cx, cz + 1)?.isDirty = true
                    }
                }
            }

            // 1. Incremental SkyLight update
            if (skyCount > 0) {
                val stamp = nextStamp()
                var remHead = 0
                var remTail = 0
                var addHead = 0
                var addTail = 0
                var changedCount = 0
                var touchedColCount = 0
                var overflow = false

                fun markChanged(cell: Int) {
                    if (changedStamp[cell] != stamp) {
                        if (changedCount >= qCap) { overflow = true; return }
                        changedStamp[cell] = stamp
                        changedNodes[changedCount++] = cell
                    }
                }

                fun touchCol(colIdx: Int) {
                    if (colStamp[colIdx] != stamp) {
                        if (touchedColCount >= touchedCols.size) { overflow = true; return }
                        colStamp[colIdx] = stamp
                        touchedCols[touchedColCount++] = colIdx
                    }
                }

                fun pushRem(cell: Int, oldV: Int) {
                    if (remTail >= qCap) { overflow = true; return }
                    remNodes[remTail] = cell
                    remVals[remTail] = oldV
                    remTail++
                }

                fun pushAdd(cell: Int) {
                    if (addTail >= qCap) { overflow = true; return }
                    addQueue[addTail++] = cell
                }

                for (i in 0 until skyCount) {
                    val ex = skyXs[i]
                    val ey = skyYs[i]
                    val ez = skyZs[i]
                    if (ex < minW || ex > maxW || ez < minW || ez > maxW) continue
                    val gx = ex - minW
                    val gz = ez - minW
                    val colIdx = gz * sizeXZ + gx
                    var colLight = 15
                    for (y in sizeY - 1 downTo 0) {
                        val c = y * sliceStride + colIdx
                        val op = opTable[blockIds[c].toInt() and 0xFF]
                        val expected = if (op >= 15) {
                            colLight = 0
                            0
                        } else {
                            if (op > 1) colLight = (colLight - (op - 1)).coerceAtLeast(0)
                            colLight
                        }
                        val oldV = skyOut[c].toInt() and 0xFF
                        if (expected < oldV) {
                            skyOut[c] = 0
                            markChanged(c)
                            pushRem(c, oldV)
                            if (expected > 0) touchCol(colIdx)
                        } else if (expected > oldV) {
                            skyOut[c] = expected.toByte()
                            markChanged(c)
                            if (expected > 1) pushAdd(c)
                        }
                    }
                    // If the edit opened a transparent cell, seed its neighbors to flood in
                    val ec = idx(ex, ey, ez)
                    if (opTable[blockIds[ec].toInt() and 0xFF] < 15) {
                        if (gx + 1 < sizeXZ && (skyOut[ec + 1].toInt() and 0xFF) > 1) pushAdd(ec + 1)
                        if (gx > 0 && (skyOut[ec - 1].toInt() and 0xFF) > 1) pushAdd(ec - 1)
                        if (gz + 1 < sizeXZ && (skyOut[ec + sizeXZ].toInt() and 0xFF) > 1) pushAdd(ec + sizeXZ)
                        if (gz > 0 && (skyOut[ec - sizeXZ].toInt() and 0xFF) > 1) pushAdd(ec - sizeXZ)
                        if (ey + 1 < sizeY && (skyOut[ec + sliceStride].toInt() and 0xFF) > 1) pushAdd(ec + sliceStride)
                        if (ey > 0 && (skyOut[ec - sliceStride].toInt() and 0xFF) > 1) pushAdd(ec - sliceStride)
                    }
                    if (overflow) break
                }

                // Removal BFS
                while (remHead < remTail && !overflow) {
                    val cur = remNodes[remHead]
                    val oldVal = remVals[remHead]
                    remHead++

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    fun visitSkyRem(nIdx: Int, nGx: Int, nGz: Int) {
                        val nVal = skyOut[nIdx].toInt() and 0xFF
                        if (nVal == 0) return
                        if (nVal < oldVal) {
                            skyOut[nIdx] = 0
                            markChanged(nIdx)
                            pushRem(nIdx, nVal)
                            touchCol(nGz * sizeXZ + nGx)
                        } else {
                            pushAdd(nIdx)
                        }
                    }

                    if (gx + 1 < sizeXZ) visitSkyRem(cur + 1, gx + 1, gz)
                    if (gx > 0) visitSkyRem(cur - 1, gx - 1, gz)
                    if (gz + 1 < sizeXZ) visitSkyRem(cur + sizeXZ, gx, gz + 1)
                    if (gz > 0) visitSkyRem(cur - sizeXZ, gx, gz - 1)
                    if (y + 1 < sizeY) visitSkyRem(cur + sliceStride, gx, gz)
                    if (y > 0) visitSkyRem(cur - sliceStride, gx, gz)
                }

                // Restore direct-from-sky column values for any column touched by removal (handles leaf canopies & partial attenuation)
                for (ti in 0 until touchedColCount) {
                    if (overflow) break
                    val colIdx = touchedCols[ti]
                    var colLight = 15
                    for (y in sizeY - 1 downTo 0) {
                        val c = y * sliceStride + colIdx
                        val op = opTable[blockIds[c].toInt() and 0xFF]
                        if (op >= 15) {
                            colLight = 0
                        } else {
                            if (op > 1) colLight = (colLight - (op - 1)).coerceAtLeast(0)
                            val curV = skyOut[c].toInt() and 0xFF
                            if (colLight > curV) {
                                skyOut[c] = colLight.toByte()
                                markChanged(c)
                                if (colLight > 1) pushAdd(c)
                            }
                        }
                    }
                }

                // Refill BFS
                while (addHead < addTail && !overflow) {
                    val cur = addQueue[addHead++]
                    val curLight = skyOut[cur].toInt() and 0xFF
                    if (curLight <= 1) continue

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    fun visitSkyAdd(nIdx: Int) {
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op >= 15) return
                        val target = curLight - op
                        if (target > (skyOut[nIdx].toInt() and 0xFF)) {
                            skyOut[nIdx] = target.toByte()
                            markChanged(nIdx)
                            if (target > 1) pushAdd(nIdx)
                        }
                    }

                    if (gx + 1 < sizeXZ) visitSkyAdd(cur + 1)
                    if (gx > 0) visitSkyAdd(cur - 1)
                    if (gz + 1 < sizeXZ) visitSkyAdd(cur + sizeXZ)
                    if (gz > 0) visitSkyAdd(cur - sizeXZ)
                    if (y + 1 < sizeY) visitSkyAdd(cur + sliceStride)
                    if (y > 0) visitSkyAdd(cur - sliceStride)
                }

                if (overflow) {
                    fallbackFull(sky = true, blk = blkCount > 0)
                    return
                }
                writeChangedLight(isSky = true, changedCount = changedCount)
            }

            // 2. Incremental BlockLight update
            if (blkCount > 0) {
                val stamp = nextStamp()
                var remHead = 0
                var remTail = 0
                var addHead = 0
                var addTail = 0
                var changedCount = 0
                var overflow = false

                fun markChanged(cell: Int) {
                    if (changedStamp[cell] != stamp) {
                        if (changedCount >= qCap) { overflow = true; return }
                        changedStamp[cell] = stamp
                        changedNodes[changedCount++] = cell
                    }
                }

                fun pushRem(cell: Int, oldV: Int) {
                    if (remTail >= qCap) { overflow = true; return }
                    remNodes[remTail] = cell
                    remVals[remTail] = oldV
                    remTail++
                }

                fun pushAdd(cell: Int) {
                    if (addTail >= qCap) { overflow = true; return }
                    addQueue[addTail++] = cell
                }

                for (i in 0 until blkCount) {
                    val ex = blkXs[i]
                    val ey = blkYs[i]
                    val ez = blkZs[i]
                    if (ex < minW || ex > maxW || ez < minW || ez > maxW || ey !in 0 until sizeY) continue
                    val ec = idx(ex, ey, ez)
                    val gx = ex - minW
                    val gz = ez - minW
                    val blkType = BlockType.fromId(blockIds[ec])
                    val newEmit = getBlockEmission(ex, ey, ez, blkType)
                    val oldVal = blkOut[ec].toInt() and 0xFF

                    if (newEmit < oldVal) {
                        blkOut[ec] = 0
                        markChanged(ec)
                        pushRem(ec, oldVal)
                    }
                    if (newEmit > 0 && newEmit > (blkOut[ec].toInt() and 0xFF)) {
                        blkOut[ec] = newEmit.toByte()
                        markChanged(ec)
                        if (newEmit > 1) pushAdd(ec)
                    }
                    if (opTable[blockIds[ec].toInt() and 0xFF] < 15) {
                        if (gx + 1 < sizeXZ && (blkOut[ec + 1].toInt() and 0xFF) > 1) pushAdd(ec + 1)
                        if (gx > 0 && (blkOut[ec - 1].toInt() and 0xFF) > 1) pushAdd(ec - 1)
                        if (gz + 1 < sizeXZ && (blkOut[ec + sizeXZ].toInt() and 0xFF) > 1) pushAdd(ec + sizeXZ)
                        if (gz > 0 && (blkOut[ec - sizeXZ].toInt() and 0xFF) > 1) pushAdd(ec - sizeXZ)
                        if (ey + 1 < sizeY && (blkOut[ec + sliceStride].toInt() and 0xFF) > 1) pushAdd(ec + sliceStride)
                        if (ey > 0 && (blkOut[ec - sliceStride].toInt() and 0xFF) > 1) pushAdd(ec - sliceStride)
                    }
                    if (overflow) break
                }

                // Removal BFS (preserve self-emission of nearby torches/glowstone/lamps)
                while (remHead < remTail && !overflow) {
                    val cur = remNodes[remHead]
                    val oldVal = remVals[remHead]
                    remHead++

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    fun visitBlkRem(nIdx: Int, nGx: Int, nGz: Int, nY: Int) {
                        val nVal = blkOut[nIdx].toInt() and 0xFF
                        if (nVal == 0) return
                        if (nVal < oldVal) {
                            val bType = BlockType.fromId(blockIds[nIdx])
                            val selfEmit = if (mayEmitLight(bType)) {
                                getBlockEmission(minW + nGx, nY, minW + nGz, bType)
                            } else 0
                            if (selfEmit >= nVal && selfEmit > 0) {
                                pushAdd(nIdx)
                                return
                            }
                            blkOut[nIdx] = 0
                            markChanged(nIdx)
                            pushRem(nIdx, nVal)
                            if (selfEmit > 0) {
                                blkOut[nIdx] = selfEmit.toByte()
                                pushAdd(nIdx)
                            }
                        } else {
                            pushAdd(nIdx)
                        }
                    }

                    if (gx + 1 < sizeXZ) visitBlkRem(cur + 1, gx + 1, gz, y)
                    if (gx > 0) visitBlkRem(cur - 1, gx - 1, gz, y)
                    if (gz + 1 < sizeXZ) visitBlkRem(cur + sizeXZ, gx, gz + 1, y)
                    if (gz > 0) visitBlkRem(cur - sizeXZ, gx, gz - 1, y)
                    if (y + 1 < sizeY) visitBlkRem(cur + sliceStride, gx, gz, y + 1)
                    if (y > 0) visitBlkRem(cur - sliceStride, gx, gz, y - 1)
                }

                // Refill BFS
                while (addHead < addTail && !overflow) {
                    val cur = addQueue[addHead++]
                    val curLight = blkOut[cur].toInt() and 0xFF
                    if (curLight <= 1) continue

                    val y = cur / sliceStride
                    val rem = cur - y * sliceStride
                    val gz = rem / sizeXZ
                    val gx = rem - gz * sizeXZ

                    fun visitBlkAdd(nIdx: Int) {
                        val op = opTable[blockIds[nIdx].toInt() and 0xFF]
                        if (op >= 15) return
                        val target = curLight - op
                        if (target > (blkOut[nIdx].toInt() and 0xFF)) {
                            blkOut[nIdx] = target.toByte()
                            markChanged(nIdx)
                            if (target > 1) pushAdd(nIdx)
                        }
                    }

                    if (gx + 1 < sizeXZ) visitBlkAdd(cur + 1)
                    if (gx > 0) visitBlkAdd(cur - 1)
                    if (gz + 1 < sizeXZ) visitBlkAdd(cur + sizeXZ)
                    if (gz > 0) visitBlkAdd(cur - sizeXZ)
                    if (y + 1 < sizeY) visitBlkAdd(cur + sliceStride)
                    if (y > 0) visitBlkAdd(cur - sliceStride)
                }

                if (overflow) {
                    fallbackFull(sky = false, blk = true)
                    return
                }
                writeChangedLight(isSky = false, changedCount = changedCount)
            }
        }
    }

    /**
     * Checks whether the block at (x, y, z) physically obstructs entities,
     * allowing open Oak Doors and Trapdoors to be walked through.
     */
    fun isBlockSolid(x: Int, y: Int, z: Int): Boolean {
        val block = getBlock(x, y, z)
        if (!block.isSolid) return false
        return when (block) {
            BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP -> !redstoneEngine.isDoorOpenAt(x, y, z, this)
            BlockType.OAK_TRAPDOOR -> !redstoneEngine.isTrapdoorOpenAt(x, y, z)
            BlockType.OAK_FENCE_GATE -> !redstoneEngine.isFenceGateOpenAt(x, y, z)
            else -> true
        }
    }

    fun setBlock(x: Int, y: Int, z: Int, type: BlockType) {
        if (y < 0 || y >= Chunk.HEIGHT) return
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = getChunk(cx, cz) ?: return
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16

        val oldBlock = chunk.getBlock(lx, y, lz)
        chunk.setBlock(lx, y, lz, type)
        // Record modification delta for auto-save persistence
        blockDeltas["$x,$y,$z"] = type.id
        val oldOp = opacityOfBlock(oldBlock)
        val newOp = opacityOfBlock(type)
        if (oldOp != newOp) {
            enqueueSkyLightEdit(x, y, z)
            markBlockLightDirtyAt(x, y, z)
        } else if (mayEmitLight(oldBlock) || mayEmitLight(type)) {
            markBlockLightDirtyAt(x, y, z)
        }

        // Mark neighbor chunks dirty if modified on chunk boundaries
        if (lx == 0) getChunk(cx - 1, cz)?.isDirty = true
        if (lx == 15) getChunk(cx + 1, cz)?.isDirty = true
        if (lz == 0) getChunk(cx, cz - 1)?.isDirty = true
        if (lz == 15) getChunk(cx, cz + 1)?.isDirty = true

        redstoneEngine.onBlockChanged(x, y, z, oldBlock, type, this)
    }

    private fun getBlockFrom(map: Map<Long, Chunk>, x: Int, y: Int, z: Int): BlockType {
        if (y < 0 || y >= Chunk.HEIGHT) return BlockType.AIR
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = map[chunkKey(cx, cz)] ?: return BlockType.AIR
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        return chunk.getBlock(lx, y, lz)
    }

    private fun setBlockGenerated(map: Map<Long, Chunk>, x: Int, y: Int, z: Int, type: BlockType) {
        if (y < 0 || y >= Chunk.HEIGHT) return
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        val chunk = map[chunkKey(cx, cz)] ?: return
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        chunk.setBlockFast(lx, y, lz, type.id)
    }

    private fun getTopSolidBlockYFrom(map: Map<Long, Chunk>, x: Int, z: Int): Int {
        if (worldType.equals("flat", ignoreCase = true)) return 3
        for (y in Chunk.HEIGHT - 1 downTo 0) {
            val b = getBlockFrom(map, x, y, z)
            if (b != BlockType.AIR && !b.isFluid) return y
        }
        return SEA_LEVEL
    }

    /**
     * Resets world parameters, regenerates base terrain, and applies saved block deltas.
     */
    fun resetWith(newSeed: Long, newWorldType: String, deltas: Map<String, Byte> = emptyMap()) {
        synchronized(generationLock) {
            this.seed = newSeed
            this.worldType = if (newWorldType.equals("flat", ignoreCase = true)) "flat" else "infinite"
            this.perlin = PerlinNoise(newSeed)
            this.blockDeltas.clear()

            val newChunks = buildWorldChunks()
            if (deltas.isNotEmpty()) {
                applyBlockDeltasTo(newChunks, deltas)
            }
            chunks.clear()
            chunks.putAll(newChunks)
        }
        containers.clear()
        redstoneEngine.rebuildFromWorld(this)
        recomputeLighting()
        worldEpoch++
    }

    /**
     * Applies saved block modifications on top of the generated base terrain.
     */
    fun applyBlockDeltas(deltas: Map<String, Byte>) {
        applyBlockDeltasTo(chunks, deltas)
        lightingDirty = true
    }

    private fun applyBlockDeltasTo(targetChunks: Map<Long, Chunk>, deltas: Map<String, Byte>) {
        blockDeltas.putAll(deltas)
        for ((key, byteId) in deltas) {
            val parts = key.split(",")
            if (parts.size == 3) {
                val x = parts[0].toIntOrNull() ?: continue
                val y = parts[1].toIntOrNull() ?: continue
                val z = parts[2].toIntOrNull() ?: continue
                if (y in 0 until Chunk.HEIGHT) {
                    val cx = floor(x / 16.0).toInt()
                    val cz = floor(z / 16.0).toInt()
                    val chunk = targetChunks[chunkKey(cx, cz)] ?: continue
                    val lx = (x % 16 + 16) % 16
                    val lz = (z % 16 + 16) % 16
                    chunk.setBlock(lx, y, lz, BlockType.fromId(byteId))
                }
            }
        }
    }

    fun getBiomeAt(wx: Int, wz: Int): BiomeType {
        val temp = perlin.octaveNoise2D((wx + 512) * 0.014f, (wz - 317) * 0.014f, 2, 0.5f)
        val moisture = perlin.octaveNoise2D((wx - 841) * 0.016f, (wz + 619) * 0.016f, 2, 0.5f)
        val ridge = perlin.octaveNoise2D((wx + 193) * 0.018f, (wz + 743) * 0.018f, 3, 0.5f)

        return when {
            ridge > 0.22f -> BiomeType.MOUNTAINS
            temp > 0.16f && moisture < 0.02f -> BiomeType.DESERT
            temp < -0.14f -> BiomeType.SPRUCE_TAIGA
            moisture > 0.14f -> BiomeType.DARK_FOREST
            moisture > -0.04f && temp > -0.08f -> BiomeType.BIRCH_FOREST
            else -> BiomeType.PLAINS
        }
    }

    /**
     * Procedurally generates multi-biome terrain with rolling hills, deserts, mountains,
     * water lakes, 3D underground caves, Coal/Iron/Gold/Diamond ores, and 4 tree species.
     */
    fun generateWorld() {
        synchronized(generationLock) {
            val newChunks = buildWorldChunks()
            chunks.clear()
            chunks.putAll(newChunks)
        }
        containers.clear()
        redstoneEngine.rebuildFromWorld(this)
        recomputeLighting()
        worldEpoch++
    }

    /**
     * Pre-builds all dirty chunk meshes off the UI thread so entering a world renders immediately
     * without spawn-in frame drops. Reports (completed, total) progress for the loading screen.
     */
    fun buildDirtyChunksWithProgress(onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        ensureLightingReady()
        val dirty = chunks.values.filter { it.isDirty }
            .sortedBy { it.chunkX * it.chunkX + it.chunkZ * it.chunkZ }
        val total = dirty.size
        if (total == 0) {
            onProgress(1, 1)
            return
        }
        dirty.forEachIndexed { index, chunk ->
            chunk.buildMesh(this)
            onProgress(index + 1, total)
        }
    }

    private fun buildWorldChunks(): HashMap<Long, Chunk> {
        val newChunks = HashMap<Long, Chunk>()

        if (worldType.equals("flat", ignoreCase = true)) {
            // Authentic Minecraft Bedrock Flat: 1 Bedrock (Y=0), 2 Dirt (Y=1, 2), 1 Grass (Y=3)
            for (cz in -WORLD_RADIUS..WORLD_RADIUS) {
                for (cx in -WORLD_RADIUS..WORLD_RADIUS) {
                    val chunk = Chunk(cx, cz)
                    for (lz in 0 until Chunk.SIZE_Z) {
                        for (lx in 0 until Chunk.SIZE_X) {
                            chunk.setBlockFast(lx, 0, lz, BlockType.BEDROCK.id)
                            chunk.setBlockFast(lx, 1, lz, BlockType.DIRT.id)
                            chunk.setBlockFast(lx, 2, lz, BlockType.DIRT.id)
                            chunk.setBlockFast(lx, 3, lz, BlockType.GRASS.id)
                        }
                    }
                    chunk.isDirty = true
                    newChunks[chunkKey(cx, cz)] = chunk
                }
            }
            return newChunks
        }

        // 1. Multi-Biome Terrain, Caves & Ores
        for (cz in -WORLD_RADIUS..WORLD_RADIUS) {
            for (cx in -WORLD_RADIUS..WORLD_RADIUS) {
                val chunk = Chunk(cx, cz)
                val baseWorldX = cx * Chunk.SIZE_X
                val baseWorldZ = cz * Chunk.SIZE_Z

                for (lz in 0 until Chunk.SIZE_Z) {
                    for (lx in 0 until Chunk.SIZE_X) {
                        val wx = baseWorldX + lx
                        val wz = baseWorldZ + lz
                        val biome = getBiomeAt(wx, wz)

                        // Smooth multi-octave terrain elevation
                        val baseElev = perlin.octaveNoise2D(wx * 0.018f, wz * 0.018f, 4, 0.48f)
                        val detail = perlin.octaveNoise2D(wx * 0.07f, wz * 0.07f, 2, 0.5f) * 2.5f
                        val mountainBoost = if (biome == BiomeType.MOUNTAINS) {
                            val peakNoise = abs(perlin.octaveNoise2D((wx + 99) * 0.03f, (wz - 99) * 0.03f, 3, 0.5f))
                            10f + peakNoise * 20f
                        } else if (biome == BiomeType.DESERT) {
                            -2f
                        } else {
                            0f
                        }

                        val rawHeight = 23f + baseElev * 15f + detail + mountainBoost
                        val height = rawHeight.toInt().coerceIn(5, Chunk.HEIGHT - 10)

                        // Layer 0: Bedrock floor
                        chunk.setBlockFast(lx, 0, lz, BlockType.BEDROCK.id)

                        // Subsurface stone & ores
                        val stoneTop = (height - 4).coerceAtLeast(1)
                        for (y in 1..stoneTop) {
                            // 3D Cave carving for y >= 3 (avoid flooding ocean floors near sea level)
                            if (y >= 3 && (height > SEA_LEVEL + 1 || y < SEA_LEVEL - 4)) {
                                val c1 = perlin.noise3D(wx * 0.075f, y * 0.095f, wz * 0.075f)
                                val c2 = perlin.noise3D((wx + 211) * 0.085f, (y + 37) * 0.105f, (wz - 149) * 0.085f)
                                if (abs(c1) < 0.085f && abs(c2) < 0.14f) {
                                    // Carved cave air pocket
                                    continue
                                }
                            }

                            // Natural clustered ore veins using 3D noise pockets
                            val oreNoise = perlin.noise3D(wx * 0.24f, y * 0.26f, wz * 0.24f)
                            val blockId = when {
                                y in 2..11 && oreNoise > 0.42f -> BlockType.DIAMOND_ORE.id
                                y in 4..18 && oreNoise < -0.40f -> BlockType.GOLD_ORE.id
                                y in 4..32 && oreNoise in 0.30f..0.41f -> BlockType.IRON_ORE.id
                                y in 6..44 && oreNoise in -0.39f..-0.28f -> BlockType.COAL_ORE.id
                                else -> BlockType.STONE.id
                            }
                            chunk.setBlockFast(lx, y, lz, blockId)
                        }

                        // Sub-surface & surface layers by Biome
                        when (biome) {
                            BiomeType.DESERT -> {
                                for (y in (stoneTop + 1)..height) {
                                    chunk.setBlockFast(lx, y, lz, BlockType.SAND.id)
                                }
                            }
                            BiomeType.MOUNTAINS -> {
                                for (y in (stoneTop + 1) until height) {
                                    chunk.setBlockFast(
                                        lx, y, lz,
                                        if (height >= 36) BlockType.COBBLESTONE.id else BlockType.DIRT.id
                                    )
                                }
                                val surfaceId = when {
                                    height >= 36 -> BlockType.STONE.id
                                    height <= SEA_LEVEL + 1 -> BlockType.SAND.id
                                    else -> BlockType.GRASS.id
                                }
                                chunk.setBlockFast(lx, height, lz, surfaceId)
                            }
                            else -> {
                                for (y in (stoneTop + 1) until height) {
                                    chunk.setBlockFast(lx, y, lz, BlockType.DIRT.id)
                                }
                                val surfaceId = if (height <= SEA_LEVEL + 1) BlockType.SAND.id else BlockType.GRASS.id
                                chunk.setBlockFast(lx, height, lz, surfaceId)
                            }
                        }

                        // Fill water lakes & ocean basins up to SEA_LEVEL
                        if (height < SEA_LEVEL) {
                            for (y in (height + 1)..SEA_LEVEL) {
                                chunk.setBlockFast(lx, y, lz, BlockType.WATER.id)
                            }
                        }
                    }
                }
                chunk.isDirty = true
                newChunks[chunkKey(cx, cz)] = chunk
            }
        }

        // 2. Biome-Specific Trees (Oak, Birch, Spruce, Dark Oak)
        val treeRng = java.util.Random(seed + 999)
        for (cz in -WORLD_RADIUS..WORLD_RADIUS) {
            for (cx in -WORLD_RADIUS..WORLD_RADIUS) {
                val baseWorldX = cx * Chunk.SIZE_X
                val baseWorldZ = cz * Chunk.SIZE_Z

                for (lz in 2 until Chunk.SIZE_Z - 2) {
                    for (lx in 2 until Chunk.SIZE_X - 2) {
                        val wx = baseWorldX + lx
                        val wz = baseWorldZ + lz

                        // Keep spawn point (0, 0) unobstructed
                        if (abs(wx) <= 2 && abs(wz) <= 2) continue

                        val topY = getTopSolidBlockYFrom(newChunks, wx, wz)
                        if (topY <= SEA_LEVEL || getBlockFrom(newChunks, wx, topY, wz) != BlockType.GRASS) continue

                        val biome = getBiomeAt(wx, wz)
                        val chance = when (biome) {
                            BiomeType.DESERT -> 0f
                            BiomeType.PLAINS -> 0.012f
                            BiomeType.BIRCH_FOREST -> 0.055f
                            BiomeType.DARK_FOREST -> 0.065f
                            BiomeType.SPRUCE_TAIGA -> 0.050f
                            BiomeType.MOUNTAINS -> 0.022f
                        }

                        if (treeRng.nextFloat() < chance) {
                            when (biome) {
                                BiomeType.BIRCH_FOREST -> placeStandardTree(
                                    newChunks, wx, topY + 1, wz,
                                    log = BlockType.BIRCH_LOG,
                                    leaves = BlockType.BIRCH_LEAVES,
                                    trunkHeight = 5 + treeRng.nextInt(2)
                                )
                                BiomeType.SPRUCE_TAIGA, BiomeType.MOUNTAINS -> placeSpruceTree(
                                    newChunks, wx, topY + 1, wz,
                                    height = 6 + treeRng.nextInt(3)
                                )
                                BiomeType.DARK_FOREST -> placeDarkOakTree(
                                    newChunks, wx, topY + 1, wz,
                                    trunkHeight = 4 + treeRng.nextInt(2)
                                )
                                else -> placeStandardTree(
                                    newChunks, wx, topY + 1, wz,
                                    log = BlockType.OAK_WOOD,
                                    leaves = BlockType.OAK_LEAVES,
                                    trunkHeight = 4 + treeRng.nextInt(2)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Mark all chunks dirty for progressive background meshing
        for (chunk in newChunks.values) {
            chunk.isDirty = true
        }
        return newChunks
    }

    private fun placeStandardTree(
        targetChunks: Map<Long, Chunk>,
        rootX: Int, rootY: Int, rootZ: Int,
        log: BlockType, leaves: BlockType, trunkHeight: Int
    ) {
        for (y in 0 until trunkHeight) {
            setBlockGenerated(targetChunks, rootX, rootY + y, rootZ, log)
        }

        val leafBaseY = rootY + trunkHeight - 2
        for (dy in 0..2) {
            val radius = if (dy == 2) 1 else 2
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (abs(dx) == radius && abs(dz) == radius && dy != 0) continue
                    val targetX = rootX + dx
                    val targetY = leafBaseY + dy
                    val targetZ = rootZ + dz
                    if (getBlockFrom(targetChunks, targetX, targetY, targetZ) == BlockType.AIR) {
                        setBlockGenerated(targetChunks, targetX, targetY, targetZ, leaves)
                    }
                }
            }
        }
    }

    private fun placeSpruceTree(targetChunks: Map<Long, Chunk>, rootX: Int, rootY: Int, rootZ: Int, height: Int) {
        for (y in 0 until height) {
            setBlockGenerated(targetChunks, rootX, rootY + y, rootZ, BlockType.SPRUCE_LOG)
        }

        // Conical pine needle tiers
        for (y in 2..height) {
            val distFromTop = height - y
            val radius = when {
                distFromTop == 0 -> 0
                distFromTop == 1 || distFromTop == 3 -> 1
                else -> 2
            }
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (radius == 2 && abs(dx) == 2 && abs(dz) == 2) continue
                    val tx = rootX + dx
                    val ty = rootY + y
                    val tz = rootZ + dz
                    if (getBlockFrom(targetChunks, tx, ty, tz) == BlockType.AIR) {
                        setBlockGenerated(targetChunks, tx, ty, tz, BlockType.SPRUCE_LEAVES)
                    }
                }
            }
        }
        // Top cap leaf
        if (getBlockFrom(targetChunks, rootX, rootY + height, rootZ) == BlockType.AIR) {
            setBlockGenerated(targetChunks, rootX, rootY + height, rootZ, BlockType.SPRUCE_LEAVES)
        }
    }

    private fun placeDarkOakTree(targetChunks: Map<Long, Chunk>, rootX: Int, rootY: Int, rootZ: Int, trunkHeight: Int) {
        for (y in 0 until trunkHeight) {
            setBlockGenerated(targetChunks, rootX, rootY + y, rootZ, BlockType.DARK_OAK_LOG)
        }

        val canopyBase = rootY + trunkHeight - 1
        for (dy in 0..2) {
            val radius = if (dy == 2) 1 else 2
            for (dx in -radius..radius) {
                for (dz in -radius..radius) {
                    if (dy == 2 && abs(dx) == 1 && abs(dz) == 1) continue
                    val tx = rootX + dx
                    val ty = canopyBase + dy
                    val tz = rootZ + dz
                    if (getBlockFrom(targetChunks, tx, ty, tz) == BlockType.AIR) {
                        setBlockGenerated(targetChunks, tx, ty, tz, BlockType.DARK_OAK_LEAVES)
                    }
                }
            }
        }
    }

    /**
     * Returns exact sub-voxel hitboxes in [0..1]^3 local coordinates for special non-full blocks
     * (Redstone dust, Repeaters, Torches, Levers, Buttons, Pressure Plates, Doors, Trapdoors, Pistons)
     * so rays aimed around them do not accidentally break or target them.
     */
    fun getBlockHitboxes(x: Int, y: Int, z: Int, block: BlockType = getBlock(x, y, z)): List<AabbBox> {
        return when (block) {
            BlockType.REDSTONE -> {
                fun connectsDir(dx: Int, dz: Int): Boolean {
                    val nb = getBlock(x + dx, y, z + dz)
                    val connectable = nb == BlockType.REDSTONE ||
                        nb == BlockType.REPEATER ||
                        nb == BlockType.REDSTONE_LAMP ||
                        nb == BlockType.REDSTONE_LAMP_ON ||
                        nb == BlockType.PISTON ||
                        nb == BlockType.STICKY_PISTON ||
                        nb == BlockType.REDSTONE_TORCH ||
                        nb == BlockType.LEVER ||
                        nb == BlockType.STONE_BUTTON ||
                        nb == BlockType.PRESSURE_PLATE ||
                        nb == BlockType.REDSTONE_BLOCK ||
                        nb == BlockType.TNT ||
                        nb == BlockType.OAK_DOOR ||
                        nb == BlockType.OAK_DOOR_TOP ||
                        nb == BlockType.OAK_TRAPDOOR ||
                        nb == BlockType.OAK_FENCE_GATE
                    if (connectable) return true
                    if (!getBlock(x, y + 1, z).isSolid && getBlock(x + dx, y + 1, z + dz) == BlockType.REDSTONE) return true
                    if (!getBlock(x + dx, y, z + dz).isSolid && getBlock(x + dx, y - 1, z + dz) == BlockType.REDSTONE) return true
                    return false
                }

                val cN = connectsDir(0, 1)
                val cS = connectsDir(0, -1)
                val cE = connectsDir(1, 0)
                val cW = connectsDir(-1, 0)
                val isolated = !cN && !cS && !cE && !cW
                val topY = 0.055f
                val boxes = ArrayList<AabbBox>(5)
                boxes.add(AabbBox(0.25f, 0f, 0.25f, 0.75f, topY, 0.75f))
                if (cN || isolated) boxes.add(AabbBox(0.25f, 0f, 0.75f, 0.75f, topY, if (cN) 1.0f else 0.80f))
                if (cS || isolated) boxes.add(AabbBox(0.25f, 0f, if (cS) 0f else 0.20f, 0.75f, topY, 0.25f))
                if (cE || isolated) boxes.add(AabbBox(0.75f, 0f, 0.25f, if (cE) 1.0f else 0.80f, topY, 0.75f))
                if (cW || isolated) boxes.add(AabbBox(if (cW) 0f else 0.20f, 0f, 0.25f, 0.25f, topY, 0.75f))
                boxes
            }

            BlockType.REPEATER -> {
                listOf(AabbBox(0.0f, 0f, 0.0f, 1.0f, 0.145f, 1.0f))
            }

            BlockType.CHEST -> {
                listOf(AabbBox(0.0625f, 0f, 0.0625f, 0.9375f, 0.875f, 0.9375f))
            }

            BlockType.PRESSURE_PLATE -> {
                val pressed = redstoneEngine.getPressurePlateState(x, y, z)?.isPressed == true
                listOf(AabbBox(0.0625f, 0f, 0.0625f, 0.9375f, if (pressed) 0.055f else 0.09f, 0.9375f))
            }

            BlockType.TORCH, BlockType.REDSTONE_TORCH -> {
                val attached = if (block == BlockType.REDSTONE_TORCH) {
                    redstoneEngine.getRedstoneTorchState(x, y, z)?.attachedDir ?: BlockFacing.DOWN
                } else {
                    redstoneEngine.getTorchAttachedDir(x, y, z)
                }
                val r = 0.0625f
                val bx = when (attached) {
                    BlockFacing.EAST -> 1f - r
                    BlockFacing.WEST -> r
                    else -> 0.5f
                }
                val bz = when (attached) {
                    BlockFacing.NORTH -> 1f - r
                    BlockFacing.SOUTH -> r
                    else -> 0.5f
                }
                val by = if (attached == BlockFacing.DOWN || attached == BlockFacing.UP) 0f else 0.22f
                val lean = 0.24f
                val tx = bx - attached.dx * lean
                val tz = bz - attached.dz * lean
                val ty = by + 0.625f
                val pad = 0.11f
                listOf(
                    AabbBox(
                        minOf(bx, tx) - pad,
                        by,
                        minOf(bz, tz) - pad,
                        maxOf(bx, tx) + pad,
                        (ty + 0.04f).coerceAtMost(1f),
                        maxOf(bz, tz) + pad
                    )
                )
            }

            BlockType.LEVER -> {
                val state = redstoneEngine.getLeverState(x, y, z) ?: LeverState()
                val w = 0.1875f
                val h = 0.1875f
                val bx0: Float; val bx1: Float
                val by0: Float; val by1: Float
                val bz0: Float; val bz1: Float
                val px: Float; val py: Float; val pz: Float
                val tx: Float; val ty: Float; val tz: Float
                when (state.attachedDir) {
                    BlockFacing.DOWN -> {
                        bx0 = 0.5f - w; bx1 = 0.5f + w; by0 = 0f; by1 = h; bz0 = 0.25f; bz1 = 0.75f
                        px = 0.5f; py = 0.12f; pz = 0.5f
                        val s = if (state.isOn) 1f else -1f
                        tx = px + state.handleAxis.dx * 0.26f * s; tz = pz + state.handleAxis.dz * 0.26f * s; ty = py + 0.44f
                    }
                    BlockFacing.UP -> {
                        bx0 = 0.5f - w; bx1 = 0.5f + w; by0 = 1f - h; by1 = 1f; bz0 = 0.25f; bz1 = 0.75f
                        px = 0.5f; py = 0.88f; pz = 0.5f
                        val s = if (state.isOn) 1f else -1f
                        tx = px + state.handleAxis.dx * 0.26f * s; tz = pz + state.handleAxis.dz * 0.26f * s; ty = py - 0.44f
                    }
                    BlockFacing.NORTH -> {
                        bx0 = 0.5f - w; bx1 = 0.5f + w; by0 = 0.25f; by1 = 0.75f; bz0 = 1f - h; bz1 = 1f
                        px = 0.5f; py = 0.5f; pz = 0.88f
                        tx = px; tz = pz - 0.42f; ty = py + if (state.isOn) -0.28f else 0.28f
                    }
                    BlockFacing.SOUTH -> {
                        bx0 = 0.5f - w; bx1 = 0.5f + w; by0 = 0.25f; by1 = 0.75f; bz0 = 0f; bz1 = h
                        px = 0.5f; py = 0.5f; pz = 0.12f
                        tx = px; tz = pz + 0.42f; ty = py + if (state.isOn) -0.28f else 0.28f
                    }
                    BlockFacing.EAST -> {
                        bx0 = 1f - h; bx1 = 1f; by0 = 0.25f; by1 = 0.75f; bz0 = 0.5f - w; bz1 = 0.5f + w
                        px = 0.88f; py = 0.5f; pz = 0.5f
                        tx = px - 0.42f; tz = pz; ty = py + if (state.isOn) -0.28f else 0.28f
                    }
                    BlockFacing.WEST -> {
                        bx0 = 0f; bx1 = h; by0 = 0.25f; by1 = 0.75f; bz0 = 0.5f - w; bz1 = 0.5f + w
                        px = 0.12f; py = 0.5f; pz = 0.5f
                        tx = px + 0.42f; tz = pz; ty = py + if (state.isOn) -0.28f else 0.28f
                    }
                }
                val stickPad = 0.08f
                listOf(
                    AabbBox(bx0, by0, bz0, bx1, by1, bz1),
                    AabbBox(
                        (minOf(px, tx) - stickPad).coerceIn(0f, 1f),
                        (minOf(py, ty) - stickPad).coerceIn(0f, 1f),
                        (minOf(pz, tz) - stickPad).coerceIn(0f, 1f),
                        (maxOf(px, tx) + stickPad).coerceIn(0f, 1f),
                        (maxOf(py, ty) + stickPad).coerceIn(0f, 1f),
                        (maxOf(pz, tz) + stickPad).coerceIn(0f, 1f)
                    )
                )
            }

            BlockType.STONE_BUTTON -> {
                val state = redstoneEngine.getButtonState(x, y, z) ?: ButtonState()
                val depth = if (state.isPressed) 0.08f else 0.145f
                val hw = 0.20f
                val hh = 0.145f
                val box = when (state.attachedDir) {
                    BlockFacing.DOWN -> AabbBox(0.5f - hw, 0f, 0.5f - hh, 0.5f + hw, depth, 0.5f + hh)
                    BlockFacing.UP -> AabbBox(0.5f - hw, 1f - depth, 0.5f - hh, 0.5f + hw, 1f, 0.5f + hh)
                    BlockFacing.NORTH -> AabbBox(0.5f - hw, 0.5f - hh, 1f - depth, 0.5f + hw, 0.5f + hh, 1f)
                    BlockFacing.SOUTH -> AabbBox(0.5f - hw, 0.5f - hh, 0f, 0.5f + hw, 0.5f + hh, depth)
                    BlockFacing.EAST -> AabbBox(1f - depth, 0.5f - hh, 0.5f - hw, 1f, 0.5f + hh, 0.5f + hw)
                    BlockFacing.WEST -> AabbBox(0f, 0.5f - hh, 0.5f - hw, depth, 0.5f + hh, 0.5f + hw)
                }
                listOf(box)
            }

            BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP -> {
                val baseY = if (block == BlockType.OAK_DOOR_TOP) y - 1 else y
                val state = redstoneEngine.getDoorState(x, baseY, z) ?: DoorState()
                val t = 0.1875f
                val effectiveSide = if (!state.isOpen) {
                    state.facing
                } else {
                    when (state.facing) {
                        BlockFacing.NORTH -> BlockFacing.WEST
                        BlockFacing.SOUTH -> BlockFacing.EAST
                        BlockFacing.EAST -> BlockFacing.NORTH
                        else -> BlockFacing.SOUTH
                    }
                }
                val box = when (effectiveSide) {
                    BlockFacing.NORTH -> AabbBox(0f, 0f, 1f - t, 1f, 1f, 1f)
                    BlockFacing.SOUTH -> AabbBox(0f, 0f, 0f, 1f, 1f, t)
                    BlockFacing.EAST -> AabbBox(1f - t, 0f, 0f, 1f, 1f, 1f)
                    else -> AabbBox(0f, 0f, 0f, t, 1f, 1f)
                }
                listOf(box)
            }

            BlockType.OAK_TRAPDOOR -> {
                val state = redstoneEngine.getTrapdoorState(x, y, z) ?: TrapdoorState()
                val t = 0.1875f
                val box = if (!state.isOpen) {
                    AabbBox(0f, 0f, 0f, 1f, t, 1f)
                } else {
                    when (state.facing) {
                        BlockFacing.NORTH -> AabbBox(0f, 0f, 1f - t, 1f, 1f, 1f)
                        BlockFacing.SOUTH -> AabbBox(0f, 0f, 0f, 1f, 1f, t)
                        BlockFacing.EAST -> AabbBox(1f - t, 0f, 0f, 1f, 1f, 1f)
                        else -> AabbBox(0f, 0f, 0f, t, 1f, 1f)
                    }
                }
                listOf(box)
            }

            BlockType.OAK_FENCE -> {
                fun connects(dx: Int, dz: Int): Boolean {
                    val nb = getBlock(x + dx, y, z + dz)
                    if (nb == BlockType.OAK_FENCE) return true
                    if (nb == BlockType.OAK_FENCE_GATE) {
                        val gf = redstoneEngine.getFenceGateState(x + dx, y, z + dz)?.facing ?: BlockFacing.NORTH
                        val spansX = (gf == BlockFacing.NORTH || gf == BlockFacing.SOUTH)
                        return if (dx != 0) spansX else !spansX
                    }
                    return nb.isSolid && !nb.isTransparent
                }
                val boxes = ArrayList<AabbBox>(5)
                boxes.add(AabbBox(0.375f, 0f, 0.375f, 0.625f, 1.0f, 0.625f))
                if (connects(0, 1)) boxes.add(AabbBox(0.42f, 0.36f, 0.625f, 0.58f, 0.96f, 1.0f))
                if (connects(0, -1)) boxes.add(AabbBox(0.42f, 0.36f, 0f, 0.58f, 0.96f, 0.375f))
                if (connects(1, 0)) boxes.add(AabbBox(0.625f, 0.36f, 0.42f, 1.0f, 0.96f, 0.58f))
                if (connects(-1, 0)) boxes.add(AabbBox(0f, 0.36f, 0.42f, 0.375f, 0.96f, 0.58f))
                boxes
            }

            BlockType.OAK_FENCE_GATE -> {
                val state = redstoneEngine.getFenceGateState(x, y, z) ?: FenceGateState()
                val spansX = (state.facing == BlockFacing.NORTH || state.facing == BlockFacing.SOUTH)
                if (!state.isOpen) {
                    val box = if (spansX) {
                        AabbBox(0f, 0.3125f, 0.375f, 1f, 1.0f, 0.625f)
                    } else {
                        AabbBox(0.375f, 0.3125f, 0f, 0.625f, 1.0f, 1f)
                    }
                    listOf(box)
                } else {
                    // Two outer leaf hitboxes remain targetable so tapping an open fence gate closes it easily
                    if (spansX) {
                        val (z0, z1) = if (state.facing == BlockFacing.NORTH) 0.4375f to 0.95f else 0.05f to 0.5625f
                        listOf(
                            AabbBox(0f, 0.3125f, z0, 0.16f, 1.0f, z1),
                            AabbBox(0.84f, 0.3125f, z0, 1.0f, 1.0f, z1)
                        )
                    } else {
                        val (x0, x1) = if (state.facing == BlockFacing.EAST) 0.4375f to 0.95f else 0.05f to 0.5625f
                        listOf(
                            AabbBox(x0, 0.3125f, 0f, x1, 1.0f, 0.16f),
                            AabbBox(x0, 0.3125f, 0.84f, x1, 1.0f, 1.0f)
                        )
                    }
                }
            }

            BlockType.PISTON, BlockType.STICKY_PISTON -> {
                val state = redstoneEngine.getPistonState(x, y, z) ?: PistonState(BlockFacing.UP, false)
                if (!state.isExtended) {
                    listOf(AabbBox.FULL_BLOCK)
                } else {
                    listOf(
                        AabbBox(
                            minX = if (state.facing == BlockFacing.WEST) 0.25f else 0f,
                            minY = if (state.facing == BlockFacing.DOWN) 0.25f else 0f,
                            minZ = if (state.facing == BlockFacing.SOUTH) 0.25f else 0f,
                            maxX = if (state.facing == BlockFacing.EAST) 0.75f else 1f,
                            maxY = if (state.facing == BlockFacing.UP) 0.75f else 1f,
                            maxZ = if (state.facing == BlockFacing.NORTH) 0.75f else 1f
                        )
                    )
                }
            }

            BlockType.PISTON_HEAD, BlockType.STICKY_PISTON_HEAD -> {
                val facing = redstoneEngine.getPistonHeadFacing(x, y, z) ?: BlockFacing.UP
                val headPlate = AabbBox(
                    minX = if (facing == BlockFacing.EAST) 0.75f else 0f,
                    minY = if (facing == BlockFacing.UP) 0.75f else 0f,
                    minZ = if (facing == BlockFacing.NORTH) 0.75f else 0f,
                    maxX = if (facing == BlockFacing.WEST) 0.25f else 1f,
                    maxY = if (facing == BlockFacing.DOWN) 0.25f else 1f,
                    maxZ = if (facing == BlockFacing.SOUTH) 0.25f else 1f
                )
                val sr = 0.14f
                val shaft = AabbBox(
                    minX = when (facing) {
                        BlockFacing.EAST -> 0f
                        BlockFacing.WEST -> 0.25f
                        else -> 0.5f - sr
                    },
                    minY = when (facing) {
                        BlockFacing.UP -> 0f
                        BlockFacing.DOWN -> 0.25f
                        else -> 0.5f - sr
                    },
                    minZ = when (facing) {
                        BlockFacing.NORTH -> 0f
                        BlockFacing.SOUTH -> 0.25f
                        else -> 0.5f - sr
                    },
                    maxX = when (facing) {
                        BlockFacing.EAST -> 0.75f
                        BlockFacing.WEST -> 1f
                        else -> 0.5f + sr
                    },
                    maxY = when (facing) {
                        BlockFacing.UP -> 0.75f
                        BlockFacing.DOWN -> 1f
                        else -> 0.5f + sr
                    },
                    maxZ = when (facing) {
                        BlockFacing.NORTH -> 0.75f
                        BlockFacing.SOUTH -> 1f
                        else -> 0.5f + sr
                    }
                )
                listOf(headPlate, shaft)
            }

            else -> listOf(AabbBox.FULL_BLOCK)
        }
    }

    fun getCombinedHitbox(x: Int, y: Int, z: Int, block: BlockType = getBlock(x, y, z)): AabbBox {
        val boxes = getBlockHitboxes(x, y, z, block)
        if (boxes.size == 1) return boxes[0]
        var minX = 1f; var minY = 1f; var minZ = 1f
        var maxX = 0f; var maxY = 0f; var maxZ = 0f
        for (b in boxes) {
            if (b.minX < minX) minX = b.minX
            if (b.minY < minY) minY = b.minY
            if (b.minZ < minZ) minZ = b.minZ
            if (b.maxX > maxX) maxX = b.maxX
            if (b.maxY > maxY) maxY = b.maxY
            if (b.maxZ > maxZ) maxZ = b.maxZ
        }
        return AabbBox(minX, minY, minZ, maxX, maxY, maxZ)
    }

    /**
     * Returns physical collision boxes for entity movement in local block coordinates.
     * Fences and closed Fence Gates extend vertically to 1.56 blocks (preventing jumping over),
     * while open Doors, open Trapdoors, open Fence Gates, and non-solid blocks return empty lists.
     */
    fun getCollisionBoxes(x: Int, y: Int, z: Int, block: BlockType = getBlock(x, y, z)): List<AabbBox> {
        if (!isBlockSolid(x, y, z)) return emptyList()
        return when (block) {
            BlockType.OAK_FENCE -> {
                getBlockHitboxes(x, y, z, block).map {
                    AabbBox(it.minX, 0f, it.minZ, it.maxX, 1.56f, it.maxZ)
                }
            }
            BlockType.OAK_FENCE_GATE -> {
                val state = redstoneEngine.getFenceGateState(x, y, z) ?: FenceGateState()
                if (state.isOpen) return emptyList()
                val spansX = (state.facing == BlockFacing.NORTH || state.facing == BlockFacing.SOUTH)
                val box = if (spansX) {
                    AabbBox(0f, 0f, 0.375f, 1f, 1.56f, 0.625f)
                } else {
                    AabbBox(0.375f, 0f, 0f, 0.625f, 1.56f, 1f)
                }
                listOf(box)
            }
            else -> getBlockHitboxes(x, y, z, block)
        }
    }

    fun collidesWithBox(
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Boolean {
        val bx0 = floor(minX.toDouble()).toInt()
        val bx1 = floor(maxX.toDouble()).toInt()
        // Include 1 voxel below minY so 1.56-tall Fences and Fence Gates catch entities above y+1
        val by0 = (floor((minY - 0.65f).toDouble()).toInt()).coerceAtLeast(0)
        val by1 = floor(maxY.toDouble()).toInt().coerceAtMost(Chunk.HEIGHT - 1)
        val bz0 = floor(minZ.toDouble()).toInt()
        val bz1 = floor(maxZ.toDouble()).toInt()

        for (vy in by0..by1) {
            for (vz in bz0..bz1) {
                for (vx in bx0..bx1) {
                    val b = getBlock(vx, vy, vz)
                    if (!b.isSolid) continue
                    val boxes = getCollisionBoxes(vx, vy, vz, b)
                    for (box in boxes) {
                        if (minX < vx + box.maxX && maxX > vx + box.minX &&
                            minY < vy + box.maxY && maxY > vy + box.minY &&
                            minZ < vz + box.maxZ && maxZ > vz + box.minZ
                        ) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    private data class SubBoxHit(
        val t: Float,
        val normalX: Int,
        val normalY: Int,
        val normalZ: Int
    )

    private fun intersectRayBoxes(
        originX: Float, originY: Float, originZ: Float,
        dirX: Float, dirY: Float, dirZ: Float,
        vx: Int, vy: Int, vz: Int,
        boxes: List<AabbBox>,
        maxDistance: Float
    ): SubBoxHit? {
        var bestT = Float.MAX_VALUE
        var bestNx = 0
        var bestNy = 0
        var bestNz = 0

        for (box in boxes) {
            val bMinX = vx + box.minX
            val bMinY = vy + box.minY
            val bMinZ = vz + box.minZ
            val bMaxX = vx + box.maxX
            val bMaxY = vy + box.maxY
            val bMaxZ = vz + box.maxZ

            var tMin = 0f
            var tMax = maxDistance
            var hitNx = 0
            var hitNy = 0
            var hitNz = 0

            // X slab
            if (abs(dirX) < 1e-6f) {
                if (originX < bMinX || originX > bMaxX) continue
            } else {
                val invX = 1f / dirX
                var t1 = (bMinX - originX) * invX
                var t2 = (bMaxX - originX) * invX
                var nx = -1
                if (t1 > t2) {
                    val tmp = t1; t1 = t2; t2 = tmp
                    nx = 1
                }
                if (t1 > tMin) {
                    tMin = t1
                    hitNx = nx; hitNy = 0; hitNz = 0
                }
                if (t2 < tMax) tMax = t2
                if (tMin > tMax) continue
            }

            // Y slab
            if (abs(dirY) < 1e-6f) {
                if (originY < bMinY || originY > bMaxY) continue
            } else {
                val invY = 1f / dirY
                var t1 = (bMinY - originY) * invY
                var t2 = (bMaxY - originY) * invY
                var ny = -1
                if (t1 > t2) {
                    val tmp = t1; t1 = t2; t2 = tmp
                    ny = 1
                }
                if (t1 > tMin) {
                    tMin = t1
                    hitNx = 0; hitNy = ny; hitNz = 0
                }
                if (t2 < tMax) tMax = t2
                if (tMin > tMax) continue
            }

            // Z slab
            if (abs(dirZ) < 1e-6f) {
                if (originZ < bMinZ || originZ > bMaxZ) continue
            } else {
                val invZ = 1f / dirZ
                var t1 = (bMinZ - originZ) * invZ
                var t2 = (bMaxZ - originZ) * invZ
                var nz = -1
                if (t1 > t2) {
                    val tmp = t1; t1 = t2; t2 = tmp
                    nz = 1
                }
                if (t1 > tMin) {
                    tMin = t1
                    hitNx = 0; hitNy = 0; hitNz = nz
                }
                if (t2 < tMax) tMax = t2
                if (tMin > tMax) continue
            }

            if (tMin <= maxDistance && tMax >= 0f && tMin < bestT) {
                bestT = tMin
                bestNx = hitNx
                bestNy = hitNy
                bestNz = hitNz
            }
        }

        return if (bestT < Float.MAX_VALUE) SubBoxHit(bestT, bestNx, bestNy, bestNz) else null
    }

    /**
     * Raycasts from (origin) along (direction) up to maxDistance using
     * the Amanatides & Woo 3D DDA traversal combined with exact sub-voxel AABB intersection
     * for special blocks (Redstone dust, Repeaters, Torches, Levers, Buttons, Doors, Pistons).
     */
    fun raycast(
        originX: Float, originY: Float, originZ: Float,
        dirX: Float, dirY: Float, dirZ: Float,
        maxDistance: Float = 6.0f
    ): RaycastHit? {
        var currentX = floor(originX.toDouble()).toInt()
        var currentY = floor(originY.toDouble()).toInt()
        var currentZ = floor(originZ.toDouble()).toInt()

        val stepX = sign(dirX).toInt()
        val stepY = sign(dirY).toInt()
        val stepZ = sign(dirZ).toInt()

        val tDeltaX = if (dirX != 0f) abs(1.0f / dirX) else Float.MAX_VALUE
        val tDeltaY = if (dirY != 0f) abs(1.0f / dirY) else Float.MAX_VALUE
        val tDeltaZ = if (dirZ != 0f) abs(1.0f / dirZ) else Float.MAX_VALUE

        val nextVoxelBoundaryX = if (stepX > 0) currentX + 1.0f else currentX.toFloat()
        val nextVoxelBoundaryY = if (stepY > 0) currentY + 1.0f else currentY.toFloat()
        val nextVoxelBoundaryZ = if (stepZ > 0) currentZ + 1.0f else currentZ.toFloat()

        var tMaxX = if (dirX != 0f) (nextVoxelBoundaryX - originX) / dirX else Float.MAX_VALUE
        var tMaxY = if (dirY != 0f) (nextVoxelBoundaryY - originY) / dirY else Float.MAX_VALUE
        var tMaxZ = if (dirZ != 0f) (nextVoxelBoundaryZ - originZ) / dirZ else Float.MAX_VALUE

        var normalX = 0
        var normalY = 0
        var normalZ = 0
        var distanceTraveled = 0f

        while (distanceTraveled <= maxDistance) {
            val block = getBlock(currentX, currentY, currentZ)
            if (block != BlockType.AIR && !block.isFluid) {
                val boxes = getBlockHitboxes(currentX, currentY, currentZ, block)
                if (boxes.size == 1 && boxes[0] == AabbBox.FULL_BLOCK) {
                    return RaycastHit(currentX, currentY, currentZ, normalX, normalY, normalZ, block, AabbBox.FULL_BLOCK)
                } else {
                    val subHit = intersectRayBoxes(
                        originX, originY, originZ,
                        dirX, dirY, dirZ,
                        currentX, currentY, currentZ,
                        boxes, maxDistance
                    )
                    if (subHit != null) {
                        val useNx = if (subHit.normalX != 0 || subHit.normalY != 0 || subHit.normalZ != 0) subHit.normalX else normalX
                        val useNy = if (subHit.normalX != 0 || subHit.normalY != 0 || subHit.normalZ != 0) subHit.normalY else normalY
                        val useNz = if (subHit.normalX != 0 || subHit.normalY != 0 || subHit.normalZ != 0) subHit.normalZ else normalZ
                        return RaycastHit(
                            currentX, currentY, currentZ,
                            useNx, useNy, useNz,
                            block,
                            getCombinedHitbox(currentX, currentY, currentZ, block)
                        )
                    }
                    // Missed this special block's sub-voxel geometry — continue DDA traversal
                }
            }

            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    distanceTraveled = tMaxX
                    tMaxX += tDeltaX
                    currentX += stepX
                    normalX = -stepX
                    normalY = 0
                    normalZ = 0
                } else {
                    distanceTraveled = tMaxZ
                    tMaxZ += tDeltaZ
                    currentZ += stepZ
                    normalX = 0
                    normalY = 0
                    normalZ = -stepZ
                }
            } else {
                if (tMaxY < tMaxZ) {
                    distanceTraveled = tMaxY
                    tMaxY += tDeltaY
                    currentY += stepY
                    normalX = 0
                    normalY = -stepY
                    normalZ = 0
                } else {
                    distanceTraveled = tMaxZ
                    tMaxZ += tDeltaZ
                    currentZ += stepZ
                    normalX = 0
                    normalY = 0
                    normalZ = -stepZ
                }
            }
        }
        return null
    }

    /**
     * Returns the highest solid block Y coordinate at world coordinate (x, z).
     */
    fun getTopSolidBlockY(x: Int, z: Int): Int {
        if (worldType.equals("flat", ignoreCase = true)) return 3
        for (y in Chunk.HEIGHT - 1 downTo 0) {
            val b = getBlock(x, y, z)
            if (b != BlockType.AIR && !b.isFluid) return y
        }
        return SEA_LEVEL
    }
}
