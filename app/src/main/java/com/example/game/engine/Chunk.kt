package com.example.game.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * High-performance primitive float builder avoiding heap object boxing.
 */
class FastFloatList(initialCapacity: Int = 16384) {
    var data = FloatArray(initialCapacity)
        private set
    var size = 0
        private set

    fun clear() {
        size = 0
    }

    fun add(f: Float) {
        if (size >= data.size) {
            data = data.copyOf(data.size * 2)
        }
        data[size++] = f
    }

    fun toDirectBuffer(reuse: FloatBuffer? = null): FloatBuffer {
        val buf = if (reuse != null && reuse.capacity() >= size) {
            reuse.clear()
            reuse
        } else {
            // Allocate slightly larger capacity to minimize future reallocations when blocks change
            val allocFloats = maxOf(size, (size * 5) / 4)
            ByteBuffer.allocateDirect(allocFloats * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }
        buf.put(data, 0, size)
        buf.flip()
        return buf
    }
}

/**
 * Represents a 16x16x64 column of voxels with hidden-face-culled OpenGL mesh buffers
 * and strictly aligned face UV mapping.
 */
class Chunk(val chunkX: Int, val chunkZ: Int) {

    companion object {
        const val SIZE_X = 16
        const val SIZE_Z = 16
        const val WIDTH = 16
        const val DEPTH = 16
        const val HEIGHT = 64
        const val TOTAL_BLOCKS = SIZE_X * SIZE_Z * HEIGHT
        const val FLOATS_PER_VERTEX = 11 // x, y, z, nx, ny, nz, u, v, ao, skyLight, blockLight
        const val ENTITY_FLOATS_PER_VERTEX = 9 // x, y, z, nx, ny, nz, u, v, ao

        private val threadScratch = object : ThreadLocal<MeshScratch>() {
            override fun initialValue(): MeshScratch = MeshScratch()
        }
    }

    private class MeshScratch {
        val opaqueFloats = FastFloatList(16384)
        val transFloats = FastFloatList(4096)
        val cAo = FloatArray(4)
        val cSky = FloatArray(4)
        val cBlk = FloatArray(4)
    }

    val blocks = ByteArray(TOTAL_BLOCKS)
    val skyLight = ByteArray(TOTAL_BLOCKS) { 15 }
    val blockLight = ByteArray(TOTAL_BLOCKS)

    @Volatile
    var isDirty = true

    var opaqueBuffer: FloatBuffer? = null
    var opaqueVertexCount = 0

    var translucentBuffer: FloatBuffer? = null
    var translucentVertexCount = 0

    @Volatile
    var meshVersion = 0

    // OpenGL ES GPU VBO handles & cache invalidation state (GL-thread owned)
    var opaqueVboId = 0
    var translucentVboId = 0
    var uploadedGlEpoch = -1
    var uploadedGlVersion = -1
    var uploadedGlSessionId = -1

    inline fun getIndex(x: Int, y: Int, z: Int): Int {
        return (y * SIZE_Z + z) * SIZE_X + x
    }

    fun getBlock(x: Int, y: Int, z: Int): BlockType {
        if (x !in 0 until SIZE_X || y !in 0 until HEIGHT || z !in 0 until SIZE_Z) {
            return BlockType.AIR
        }
        return BlockType.fromId(blocks[getIndex(x, y, z)])
    }

    fun getSkyLight(x: Int, y: Int, z: Int): Int {
        if (x !in 0 until SIZE_X || z !in 0 until SIZE_Z) return 15
        if (y >= HEIGHT) return 15
        if (y < 0) return 0
        return skyLight[getIndex(x, y, z)].toInt() and 0xFF
    }

    fun getBlockLight(x: Int, y: Int, z: Int): Int {
        if (x !in 0 until SIZE_X || y !in 0 until HEIGHT || z !in 0 until SIZE_Z) return 0
        return blockLight[getIndex(x, y, z)].toInt() and 0xFF
    }

    fun setBlock(x: Int, y: Int, z: Int, type: BlockType) {
        if (x in 0 until SIZE_X && y in 0 until HEIGHT && z in 0 until SIZE_Z) {
            blocks[getIndex(x, y, z)] = type.id
            isDirty = true
        }
    }

    fun setBlockFast(x: Int, y: Int, z: Int, typeId: Byte) {
        if (x in 0 until SIZE_X && y in 0 until HEIGHT && z in 0 until SIZE_Z) {
            blocks[getIndex(x, y, z)] = typeId
        }
    }

    private fun getNeighborBlock(
        world: VoxelWorld,
        lx: Int, y: Int, lz: Int,
        dx: Int, dy: Int, dz: Int,
        worldBaseX: Int, worldBaseZ: Int
    ): BlockType {
        val ny = y + dy
        if (ny < 0 || ny >= HEIGHT) return BlockType.AIR
        val nx = lx + dx
        val nz = lz + dz
        return if (nx in 0 until SIZE_X && nz in 0 until SIZE_Z) {
            BlockType.fromId(blocks[getIndex(nx, ny, nz)])
        } else {
            world.getBlock(worldBaseX + nx, ny, worldBaseZ + nz)
        }
    }

    private fun getNeighborSky(
        world: VoxelWorld,
        lx: Int, y: Int, lz: Int,
        dx: Int, dy: Int, dz: Int,
        worldBaseX: Int, worldBaseZ: Int
    ): Int {
        val ny = y + dy
        if (ny >= HEIGHT) return 15
        if (ny < 0) return 0
        val nx = lx + dx
        val nz = lz + dz
        return if (nx in 0 until SIZE_X && nz in 0 until SIZE_Z) {
            skyLight[getIndex(nx, ny, nz)].toInt() and 0xFF
        } else {
            world.getSkyLight(worldBaseX + nx, ny, worldBaseZ + nz)
        }
    }

    private fun getNeighborBlk(
        world: VoxelWorld,
        lx: Int, y: Int, lz: Int,
        dx: Int, dy: Int, dz: Int,
        worldBaseX: Int, worldBaseZ: Int
    ): Int {
        val ny = y + dy
        if (ny < 0 || ny >= HEIGHT) return 0
        val nx = lx + dx
        val nz = lz + dz
        return if (nx in 0 until SIZE_X && nz in 0 until SIZE_Z) {
            blockLight[getIndex(nx, ny, nz)].toInt() and 0xFF
        } else {
            world.getBlockLight(worldBaseX + nx, ny, worldBaseZ + nz)
        }
    }

    private inline fun isAoOccluder(b: BlockType): Boolean {
        return b != BlockType.AIR && !b.isTransparent
    }

    /**
     * Computes smooth 4-voxel vertex Ambient Occlusion and interpolated (skyLight, blockLight)
     * into preallocated corner arrays to avoid heap allocations while meshing chunks.
     */
    private fun sampleCorner(
        world: VoxelWorld,
        lx: Int, y: Int, lz: Int,
        worldBaseX: Int, worldBaseZ: Int,
        nx: Int, ny: Int, nz: Int,
        sx: Int, sy: Int, sz: Int,
        faceShade: Float,
        selfEmit: Int,
        outIdx: Int,
        outAo: FloatArray,
        outSky: FloatArray,
        outBlk: FloatArray
    ) {
        val d1x: Int; val d1y: Int; val d1z: Int
        val d2x: Int; val d2y: Int; val d2z: Int
        val d3x: Int; val d3y: Int; val d3z: Int

        when {
            nx != 0 -> {
                d1x = nx; d1y = sy; d1z = 0
                d2x = nx; d2y = 0;  d2z = sz
                d3x = nx; d3y = sy; d3z = sz
            }
            ny != 0 -> {
                d1x = sx; d1y = ny; d1z = 0
                d2x = 0;  d2y = ny; d2z = sz
                d3x = sx; d3y = ny; d3z = sz
            }
            else -> {
                d1x = sx; d1y = 0;  d1z = nz
                d2x = 0;  d2y = sy; d2z = nz
                d3x = sx; d3y = sy; d3z = nz
            }
        }

        val b1 = getNeighborBlock(world, lx, y, lz, d1x, d1y, d1z, worldBaseX, worldBaseZ)
        val b2 = getNeighborBlock(world, lx, y, lz, d2x, d2y, d2z, worldBaseX, worldBaseZ)
        val b3 = getNeighborBlock(world, lx, y, lz, d3x, d3y, d3z, worldBaseX, worldBaseZ)

        val occ1 = isAoOccluder(b1)
        val occ2 = isAoOccluder(b2)
        val occ3 = isAoOccluder(b3)

        val occCount = if (occ1 && occ2) 3 else (if (occ1) 1 else 0) + (if (occ2) 1 else 0) + (if (occ3) 1 else 0)
        val aoFactor = when (occCount) {
            0 -> 1.00f
            1 -> 0.80f
            2 -> 0.62f
            else -> 0.44f
        }
        outAo[outIdx] = faceShade * aoFactor

        var sumSky = getNeighborSky(world, lx, y, lz, nx, ny, nz, worldBaseX, worldBaseZ)
        var sumBlk = getNeighborBlk(world, lx, y, lz, nx, ny, nz, worldBaseX, worldBaseZ)
        var count = 1

        if (!occ1) {
            sumSky += getNeighborSky(world, lx, y, lz, d1x, d1y, d1z, worldBaseX, worldBaseZ)
            sumBlk += getNeighborBlk(world, lx, y, lz, d1x, d1y, d1z, worldBaseX, worldBaseZ)
            count++
        }
        if (!occ2) {
            sumSky += getNeighborSky(world, lx, y, lz, d2x, d2y, d2z, worldBaseX, worldBaseZ)
            sumBlk += getNeighborBlk(world, lx, y, lz, d2x, d2y, d2z, worldBaseX, worldBaseZ)
            count++
        }
        if (!(occ1 && occ2) && !occ3) {
            sumSky += getNeighborSky(world, lx, y, lz, d3x, d3y, d3z, worldBaseX, worldBaseZ)
            sumBlk += getNeighborBlk(world, lx, y, lz, d3x, d3y, d3z, worldBaseX, worldBaseZ)
            count++
        }

        outSky[outIdx] = (sumSky.toFloat() / count) / 15.0f
        val avgBlk = sumBlk.toFloat() / count
        outBlk[outIdx] = maxOf(avgBlk, selfEmit.toFloat()) / 15.0f
    }

    /**
     * Builds OpenGL/Vulkan vertex buffers using Hidden-Face Culling, smooth 4-corner AO with diagonal flip,
     * and dual-channel skyLight/blockLight vertex data.
     */
    fun buildMesh(world: VoxelWorld) {
        val scratch = threadScratch.get() ?: MeshScratch().also { threadScratch.set(it) }
        val opaqueFloats = scratch.opaqueFloats
        val transFloats = scratch.transFloats
        opaqueFloats.clear()
        transFloats.clear()

        val worldBaseX = chunkX * SIZE_X
        val worldBaseZ = chunkZ * SIZE_Z

        val cAo = scratch.cAo
        val cSky = scratch.cSky
        val cBlk = scratch.cBlk

        for (y in 0 until HEIGHT) {
            for (z in 0 until SIZE_Z) {
                for (x in 0 until SIZE_X) {
                    val block = BlockType.fromId(blocks[getIndex(x, y, z)])
                    if (block == BlockType.AIR) continue

                    val wx = (worldBaseX + x).toFloat()
                    val wy = y.toFloat()
                    val wz = (worldBaseZ + z).toFloat()
                    val worldX = worldBaseX + x
                    val worldZ = worldBaseZ + z

                    val cellSky = (skyLight[getIndex(x, y, z)].toInt() and 0xFF) / 15.0f
                    val cellEmit = world.getBlockEmission(worldX, y, worldZ, block)
                    val cellBlk = maxOf(blockLight[getIndex(x, y, z)].toInt() and 0xFF, cellEmit) / 15.0f

                    if (world.redstoneEngine.isBlockHiddenByPistonAnim(worldX, y, worldZ)) {
                        continue
                    }

                    when (block) {
                        BlockType.REDSTONE -> {
                            buildRedstoneWireMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.REPEATER -> {
                            buildRepeaterMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.CHEST -> {
                            if (!world.containers.shouldRenderChestDynamically(worldX, y, worldZ)) {
                                buildChestMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            }
                            continue
                        }
                        BlockType.PISTON, BlockType.STICKY_PISTON -> {
                            buildPistonMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, block, cellSky, cellBlk)
                            continue
                        }
                        BlockType.PISTON_HEAD, BlockType.STICKY_PISTON_HEAD -> {
                            buildPistonHeadMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, block, cellSky, cellBlk)
                            continue
                        }
                        BlockType.REDSTONE_TORCH -> {
                            buildRedstoneTorchMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.TORCH -> {
                            buildTorchMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.LEVER -> {
                            buildLeverMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.STONE_BUTTON -> {
                            buildButtonMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.PRESSURE_PLATE -> {
                            buildPressurePlateMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP -> {
                            buildDoorMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, block == BlockType.OAK_DOOR_TOP, cellSky, cellBlk)
                            continue
                        }
                        BlockType.OAK_TRAPDOOR -> {
                            buildTrapdoorMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.OAK_FENCE -> {
                            buildFenceMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        BlockType.OAK_FENCE_GATE -> {
                            buildFenceGateMesh(opaqueFloats, world, worldX, y, worldZ, wx, wy, wz, cellSky, cellBlk)
                            continue
                        }
                        else -> Unit
                    }

                    val targetList = if (block.isFluid || block == BlockType.GLASS) transFloats else opaqueFloats
                    val blockFacing = if (block == BlockType.CHEST || block == BlockType.FURNACE ||
                        block == BlockType.FURNACE_LIT || block == BlockType.CRAFTING_TABLE
                    ) {
                        world.redstoneEngine.getBlockFacing(worldX, y, worldZ)
                    } else {
                        BlockFacing.NORTH
                    }

                    // TOP Face (+Y)
                    val topBlock = getNeighborBlock(world, x, y, z, 0, 1, 0, worldBaseX, worldBaseZ)
                    val topExtendedPiston = (topBlock == BlockType.PISTON || topBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX, y + 1, worldZ)
                    if (topExtendedPiston || shouldRenderFace(block, topBlock)) {
                        val uv = TextureAtlas.getTileUV(block.topTex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 1, 0, -1, 0, -1, 1.0f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 1, 0,  1, 0, -1, 1.0f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 1, 0,  1, 0,  1, 1.0f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 1, 0, -1, 0,  1, 1.0f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx, wy + 1f, wz,
                            wx + 1f, wy + 1f, wz,
                            wx + 1f, wy + 1f, wz + 1f,
                            wx, wy + 1f, wz + 1f,
                            0f, 1f, 0f, uv,
                            cAo, cSky, cBlk
                        )
                    }

                    // BOTTOM Face (-Y)
                    val bottomBlock = getNeighborBlock(world, x, y, z, 0, -1, 0, worldBaseX, worldBaseZ)
                    val bottomExt = (bottomBlock == BlockType.PISTON || bottomBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX, y - 1, worldZ)
                    if (bottomExt || shouldRenderFace(block, bottomBlock)) {
                        val uv = TextureAtlas.getTileUV(block.bottomTex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, -1, 0, -1, 0,  1, 0.55f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, -1, 0,  1, 0,  1, 0.55f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, -1, 0,  1, 0, -1, 0.55f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, -1, 0, -1, 0, -1, 0.55f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx, wy, wz + 1f,
                            wx + 1f, wy, wz + 1f,
                            wx + 1f, wy, wz,
                            wx, wy, wz,
                            0f, -1f, 0f, uv,
                            cAo, cSky, cBlk
                        )
                    }

                    // NORTH Face (+Z)
                    val northBlock = getNeighborBlock(world, x, y, z, 0, 0, 1, worldBaseX, worldBaseZ)
                    val northExt = (northBlock == BlockType.PISTON || northBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX, y, worldZ + 1)
                    if (northExt || shouldRenderFace(block, northBlock)) {
                        val tex = if (blockFacing == BlockFacing.NORTH) block.frontTex else block.sideTex
                        val uv = TextureAtlas.getTileUV(tex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, 1,  1,  1, 0, 0.84f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, 1, -1,  1, 0, 0.84f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, 1, -1, -1, 0, 0.84f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, 1,  1, -1, 0, 0.84f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx + 1f, wy + 1f, wz + 1f,
                            wx, wy + 1f, wz + 1f,
                            wx, wy, wz + 1f,
                            wx + 1f, wy, wz + 1f,
                            0f, 0f, 1f, uv,
                            cAo, cSky, cBlk
                        )
                    }

                    // SOUTH Face (-Z)
                    val southBlock = getNeighborBlock(world, x, y, z, 0, 0, -1, worldBaseX, worldBaseZ)
                    val southExt = (southBlock == BlockType.PISTON || southBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX, y, worldZ - 1)
                    if (southExt || shouldRenderFace(block, southBlock)) {
                        val tex = if (blockFacing == BlockFacing.SOUTH) block.frontTex else block.sideTex
                        val uv = TextureAtlas.getTileUV(tex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, -1, -1,  1, 0, 0.84f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, -1,  1,  1, 0, 0.84f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, -1,  1, -1, 0, 0.84f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 0, 0, -1, -1, -1, 0, 0.84f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx, wy + 1f, wz,
                            wx + 1f, wy + 1f, wz,
                            wx + 1f, wy, wz,
                            wx, wy, wz,
                            0f, 0f, -1f, uv,
                            cAo, cSky, cBlk
                        )
                    }

                    // EAST Face (+X)
                    val eastBlock = getNeighborBlock(world, x, y, z, 1, 0, 0, worldBaseX, worldBaseZ)
                    val eastExt = (eastBlock == BlockType.PISTON || eastBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX + 1, y, worldZ)
                    if (eastExt || shouldRenderFace(block, eastBlock)) {
                        val tex = if (blockFacing == BlockFacing.EAST) block.frontTex else block.sideTex
                        val uv = TextureAtlas.getTileUV(tex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 1, 0, 0, 0,  1,  1, 0.70f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 1, 0, 0, 0,  1, -1, 0.70f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 1, 0, 0, 0, -1, -1, 0.70f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, 1, 0, 0, 0, -1,  1, 0.70f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx + 1f, wy + 1f, wz + 1f,
                            wx + 1f, wy + 1f, wz,
                            wx + 1f, wy, wz,
                            wx + 1f, wy, wz + 1f,
                            1f, 0f, 0f, uv,
                            cAo, cSky, cBlk
                        )
                    }

                    // WEST Face (-X)
                    val westBlock = getNeighborBlock(world, x, y, z, -1, 0, 0, worldBaseX, worldBaseZ)
                    val westExt = (westBlock == BlockType.PISTON || westBlock == BlockType.STICKY_PISTON) &&
                        world.redstoneEngine.isPistonExtended(worldX - 1, y, worldZ)
                    if (westExt || shouldRenderFace(block, westBlock)) {
                        val tex = if (blockFacing == BlockFacing.WEST) block.frontTex else block.sideTex
                        val uv = TextureAtlas.getTileUV(tex)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, -1, 0, 0, 0,  1, -1, 0.70f, cellEmit, 0, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, -1, 0, 0, 0,  1,  1, 0.70f, cellEmit, 1, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, -1, 0, 0, 0, -1,  1, 0.70f, cellEmit, 2, cAo, cSky, cBlk)
                        sampleCorner(world, x, y, z, worldBaseX, worldBaseZ, -1, 0, 0, 0, -1, -1, 0.70f, cellEmit, 3, cAo, cSky, cBlk)
                        addLitQuad(
                            targetList,
                            wx, wy + 1f, wz,
                            wx, wy + 1f, wz + 1f,
                            wx, wy, wz + 1f,
                            wx, wy, wz,
                            -1f, 0f, 0f, uv,
                            cAo, cSky, cBlk
                        )
                    }
                }
            }
        }

        opaqueVertexCount = opaqueFloats.size / FLOATS_PER_VERTEX
        opaqueBuffer = if (opaqueVertexCount > 0) opaqueFloats.toDirectBuffer(opaqueBuffer) else null

        translucentVertexCount = transFloats.size / FLOATS_PER_VERTEX
        translucentBuffer = if (translucentVertexCount > 0) transFloats.toDirectBuffer(translucentBuffer) else null

        meshVersion++
        isDirty = false
    }

    private inline fun shouldRenderFace(current: BlockType, neighbor: BlockType): Boolean {
        if (neighbor == BlockType.AIR) return true
        if (current == neighbor && (current.isFluid || current == BlockType.GLASS)) return false
        if (!current.isTransparent && neighbor.isTransparent) return true
        if (current.isTransparent && !neighbor.isTransparent) return false
        return neighbor.isFluid && !current.isFluid
    }

    private fun isWireConnectable(block: BlockType): Boolean {
        return block == BlockType.REDSTONE ||
            block == BlockType.REPEATER ||
            block == BlockType.REDSTONE_LAMP ||
            block == BlockType.REDSTONE_LAMP_ON ||
            block == BlockType.PISTON ||
            block == BlockType.STICKY_PISTON ||
            block == BlockType.REDSTONE_TORCH ||
            block == BlockType.LEVER ||
            block == BlockType.STONE_BUTTON ||
            block == BlockType.PRESSURE_PLATE ||
            block == BlockType.REDSTONE_BLOCK ||
            block == BlockType.TNT ||
            block == BlockType.OAK_DOOR ||
            block == BlockType.OAK_DOOR_TOP ||
            block == BlockType.OAK_TRAPDOOR ||
            block == BlockType.OAK_FENCE_GATE ||
            RedstoneEngine.isMetalConductor(block)
    }

    private fun buildRedstoneWireMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val power = world.redstoneEngine.getRedstonePowerLevel(x, y, z)
        val lit = power > 0
        val tile = if (lit) TextureAtlas.TILE_REDSTONE_WIRE_ON else TextureAtlas.TILE_REDSTONE_WIRE_OFF
        val powerRatio = (power / 15.0f).coerceIn(0f, 1f)
        val ao = if (lit) 0.48f + powerRatio * 0.82f else 0.72f
        val effectiveBlk = if (lit) maxOf(blkL, 0.22f + powerRatio * 0.62f) else blkL
        val yGround = wy + 0.014f

        fun isOpaqueCutoff(b: BlockType): Boolean = b.isSolid && !b.isTransparent

        fun climbsUp(dx: Int, dz: Int): Boolean {
            return y + 1 < Chunk.HEIGHT &&
                !isOpaqueCutoff(world.getBlock(x, y + 1, z)) &&
                world.getBlock(x + dx, y + 1, z + dz) == BlockType.REDSTONE
        }

        fun connectsDir(dx: Int, dz: Int): Boolean {
            if (isWireConnectable(world.getBlock(x + dx, y, z + dz))) return true
            if (climbsUp(dx, dz)) return true
            if (y - 1 >= 0 &&
                !isOpaqueCutoff(world.getBlock(x + dx, y, z + dz)) &&
                world.getBlock(x + dx, y - 1, z + dz) == BlockType.REDSTONE
            ) return true
            return false
        }

        val cNorth = connectsDir(0, 1)
        val cSouth = connectsDir(0, -1)
        val cEast = connectsDir(1, 0)
        val cWest = connectsDir(-1, 0)
        val isolated = !cNorth && !cSouth && !cEast && !cWest

        val centerUV = TextureAtlas.getTileSubUV(tile, 4, 4, 8, 8)
        val northUV = TextureAtlas.getTileSubUV(tile, 4, 12, 8, 4)
        val southUV = TextureAtlas.getTileSubUV(tile, 4, 0, 8, 4)
        val eastUV = TextureAtlas.getTileSubUV(tile, 12, 4, 4, 8)
        val westUV = TextureAtlas.getTileSubUV(tile, 0, 4, 4, 8)
        val climbUV = TextureAtlas.getTileSubUV(tile, 4, 0, 8, 16)

        if (isolated) {
            val dotUV = TextureAtlas.getTileSubUV(tile, 3, 3, 10, 10)
            addQuad(
                list,
                wx + 0.20f, yGround, wz + 0.20f,
                wx + 0.80f, yGround, wz + 0.20f,
                wx + 0.80f, yGround, wz + 0.80f,
                wx + 0.20f, yGround, wz + 0.80f,
                0f, 1f, 0f, dotUV, ao, skyL, effectiveBlk
            )
            return
        }

        // Flat 2D ground center dust node
        addQuad(
            list,
            wx + 0.25f, yGround, wz + 0.25f,
            wx + 0.75f, yGround, wz + 0.25f,
            wx + 0.75f, yGround, wz + 0.75f,
            wx + 0.25f, yGround, wz + 0.75f,
            0f, 1f, 0f, centerUV, ao, skyL, effectiveBlk
        )

        if (cNorth) {
            addQuad(
                list,
                wx + 0.25f, yGround, wz + 0.75f,
                wx + 0.75f, yGround, wz + 0.75f,
                wx + 0.75f, yGround, wz + 1.0f,
                wx + 0.25f, yGround, wz + 1.0f,
                0f, 1f, 0f, northUV, ao, skyL, effectiveBlk
            )
            if (climbsUp(0, 1)) {
                val zWall = wz + 0.985f
                addQuad(
                    list,
                    wx + 0.25f, wy + 1.004f, zWall,
                    wx + 0.75f, wy + 1.004f, zWall,
                    wx + 0.75f, yGround, zWall,
                    wx + 0.25f, yGround, zWall,
                    0f, 0f, -1f, climbUV, ao, skyL, effectiveBlk
                )
            }
        }
        if (cSouth) {
            addQuad(
                list,
                wx + 0.25f, yGround, wz,
                wx + 0.75f, yGround, wz,
                wx + 0.75f, yGround, wz + 0.25f,
                wx + 0.25f, yGround, wz + 0.25f,
                0f, 1f, 0f, southUV, ao, skyL, effectiveBlk
            )
            if (climbsUp(0, -1)) {
                val zWall = wz + 0.015f
                addQuad(
                    list,
                    wx + 0.75f, wy + 1.004f, zWall,
                    wx + 0.25f, wy + 1.004f, zWall,
                    wx + 0.25f, yGround, zWall,
                    wx + 0.75f, yGround, zWall,
                    0f, 0f, 1f, climbUV, ao, skyL, effectiveBlk
                )
            }
        }
        if (cEast) {
            addQuad(
                list,
                wx + 0.75f, yGround, wz + 0.25f,
                wx + 1.0f, yGround, wz + 0.25f,
                wx + 1.0f, yGround, wz + 0.75f,
                wx + 0.75f, yGround, wz + 0.75f,
                0f, 1f, 0f, eastUV, ao, skyL, effectiveBlk
            )
            if (climbsUp(1, 0)) {
                val xWall = wx + 0.985f
                addQuad(
                    list,
                    xWall, wy + 1.004f, wz + 0.25f,
                    xWall, wy + 1.004f, wz + 0.75f,
                    xWall, yGround, wz + 0.75f,
                    xWall, yGround, wz + 0.25f,
                    -1f, 0f, 0f, climbUV, ao, skyL, effectiveBlk
                )
            }
        }
        if (cWest) {
            addQuad(
                list,
                wx, yGround, wz + 0.25f,
                wx + 0.25f, yGround, wz + 0.25f,
                wx + 0.25f, yGround, wz + 0.75f,
                wx, yGround, wz + 0.75f,
                0f, 1f, 0f, westUV, ao, skyL, effectiveBlk
            )
            if (climbsUp(-1, 0)) {
                val xWall = wx + 0.015f
                addQuad(
                    list,
                    xWall, wy + 1.004f, wz + 0.75f,
                    xWall, wy + 1.004f, wz + 0.25f,
                    xWall, yGround, wz + 0.25f,
                    xWall, yGround, wz + 0.75f,
                    1f, 0f, 0f, climbUV, ao, skyL, effectiveBlk
                )
            }
        }
    }

    private fun buildRepeaterMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getRepeaterState(x, y, z) ?: RepeaterState()
        val topUV = TextureAtlas.getTileUV(
            if (state.isPowered) TextureAtlas.TILE_REPEATER_TOP_ON else TextureAtlas.TILE_REPEATER_TOP_OFF
        )
        val sideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_REPEATER_SIDE, 0, 12, 16, 4)
        val bottomUV = TextureAtlas.getTileUV(BlockType.STONE.topTex)
        val torchTile = if (state.isPowered) TextureAtlas.TILE_TORCH_REDSTONE_ON else TextureAtlas.TILE_TORCH_REDSTONE_OFF
        val torchShaftUV = if (state.isPowered) {
            TextureAtlas.getTileSubUV(torchTile, 7, 9, 2, 7)
        } else {
            TextureAtlas.getTileSubUV(torchTile, 7, 8, 2, 8)
        }
        val torchHeadUV = TextureAtlas.getTileSubUV(torchTile, 7, 6, 2, 2)

        val ySlabTop = wy + 0.125f
        val x0 = wx
        val x1 = wx + 1f
        val z0 = wz
        val z1 = wz + 1f

        // 3D Stone Repeater Slab (0..2/16 high)
        when (state.facing) {
            BlockFacing.SOUTH -> addQuad(list, x0, ySlabTop, z0, x1, ySlabTop, z0, x1, ySlabTop, z1, x0, ySlabTop, z1, 0f, 1f, 0f, topUV, 1.0f, skyL, blkL)
            BlockFacing.NORTH -> addQuad(list, x1, ySlabTop, z1, x0, ySlabTop, z1, x0, ySlabTop, z0, x1, ySlabTop, z0, 0f, 1f, 0f, topUV, 1.0f, skyL, blkL)
            BlockFacing.EAST -> addQuad(list, x1, ySlabTop, z0, x1, ySlabTop, z1, x0, ySlabTop, z1, x0, ySlabTop, z0, 0f, 1f, 0f, topUV, 1.0f, skyL, blkL)
            else -> addQuad(list, x0, ySlabTop, z1, x0, ySlabTop, z0, x1, ySlabTop, z0, x1, ySlabTop, z1, 0f, 1f, 0f, topUV, 1.0f, skyL, blkL)
        }
        addQuad(list, x0, wy, z1, x1, wy, z1, x1, wy, z0, x0, wy, z0, 0f, -1f, 0f, bottomUV, 0.58f, skyL, blkL)
        addQuad(list, x1, ySlabTop, z1, x0, ySlabTop, z1, x0, wy, z1, x1, wy, z1, 0f, 0f, 1f, sideUV, 0.84f, skyL, blkL)
        addQuad(list, x0, ySlabTop, z0, x1, ySlabTop, z0, x1, wy, z0, x0, wy, z0, 0f, 0f, -1f, sideUV, 0.84f, skyL, blkL)
        addQuad(list, x1, ySlabTop, z1, x1, ySlabTop, z0, x1, wy, z0, x1, wy, z1, 1f, 0f, 0f, sideUV, 0.72f, skyL, blkL)
        addQuad(list, x0, ySlabTop, z0, x0, ySlabTop, z1, x0, wy, z1, x0, wy, z0, -1f, 0f, 0f, sideUV, 0.72f, skyL, blkL)

        // Two 3D Redstone Torches rising above the slab (fixed front + delay-tick movable rear)
        val backOffset = 0.0625f - (state.delayTicks - 1) * 0.125f
        val torchPositions = floatArrayOf(0.3125f, backOffset)
        val tBlk = if (state.isPowered) maxOf(blkL, 0.76f) else blkL
        val headAo = if (state.isPowered) 1.24f else 0.84f
        val r = 0.0625f
        for (fwdDist in torchPositions) {
            val cx = wx + 0.5f + state.facing.dx * fwdDist
            val cz = wz + 0.5f + state.facing.dz * fwdDist
            // Torch shaft (2/16..5/16)
            addBox(
                list,
                cx - r, ySlabTop, cz - r,
                cx + r, ySlabTop + 0.1875f, cz + r,
                torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV,
                aoScale = 0.94f, skyL = skyL, blkL = blkL
            )
            // Torch glowing cap (5/16..7/16)
            addBox(
                list,
                cx - r * 1.06f, ySlabTop + 0.1875f, cz - r * 1.06f,
                cx + r * 1.06f, ySlabTop + 0.3125f, cz + r * 1.06f,
                torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV,
                aoScale = headAo, skyL = skyL, blkL = tBlk
            )
        }

        // Raised 3D Bedrock crossbar when locked by a perpendicular repeater
        if (state.isLocked) {
            val lockUV = TextureAtlas.getTileSubUV(BlockType.BEDROCK.topTex, 0, 4, 16, 4)
            val cx = wx + 0.5f + state.facing.dx * backOffset
            val cz = wz + 0.5f + state.facing.dz * backOffset
            val halfLen = 0.375f
            val halfThk = 0.0625f
            if (state.facing == BlockFacing.NORTH || state.facing == BlockFacing.SOUTH) {
                addBox(
                    list,
                    cx - halfLen, ySlabTop, cz - halfThk,
                    cx + halfLen, ySlabTop + 0.125f, cz + halfThk,
                    lockUV, lockUV, lockUV, lockUV, lockUV, lockUV,
                    aoScale = 0.92f, skyL = skyL, blkL = blkL
                )
            } else {
                addBox(
                    list,
                    cx - halfThk, ySlabTop, cz - halfLen,
                    cx + halfThk, ySlabTop + 0.125f, cz + halfLen,
                    lockUV, lockUV, lockUV, lockUV, lockUV, lockUV,
                    aoScale = 0.92f, skyL = skyL, blkL = blkL
                )
            }
        }
    }

    private fun buildChestMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val facing = world.redstoneEngine.getBlockFacing(x, y, z)
        val topUV = TextureAtlas.getTileUV(BlockType.CHEST.topTex)
        val sideBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 6, 16, 10)
        val sideLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 0, 16, 5)
        val frontBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 6, 16, 10)
        val frontLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 0, 16, 5)
        val latchUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 6, 4, 4, 4)

        val minX = wx + 0.0625f
        val maxX = wx + 0.9375f
        val minZ = wz + 0.0625f
        val maxZ = wz + 0.9375f
        val seamY = wy + 0.625f
        val topY = wy + 0.875f
        val avgSky = maxOf(skyL, world.getSkyLight(x, y + 1, z) / 15f)

        // Lower Chest Base Box (14x10x14)
        emitChestFacingBox(
            list, minX, wy, minZ, maxX, seamY, maxZ,
            facing, topUV, topUV, frontBaseUV, sideBaseUV,
            1.0f, avgSky, blkL
        )
        // Upper Chest Lid Box (14x4x14)
        emitChestFacingBox(
            list, minX, seamY, minZ, maxX, topY, maxZ,
            facing, topUV, topUV, frontLidUV, sideLidUV,
            1.02f, avgSky, blkL
        )

        // Protruding 3D Silver Latch on the front face
        val lx0: Float; val lx1: Float
        val lz0: Float; val lz1: Float
        when (facing) {
            BlockFacing.NORTH -> { lx0 = wx + 0.4375f; lx1 = wx + 0.5625f; lz0 = maxZ; lz1 = maxZ + 0.0625f }
            BlockFacing.SOUTH -> { lx0 = wx + 0.4375f; lx1 = wx + 0.5625f; lz0 = minZ - 0.0625f; lz1 = minZ }
            BlockFacing.EAST -> { lx0 = maxX; lx1 = maxX + 0.0625f; lz0 = wz + 0.4375f; lz1 = wz + 0.5625f }
            else -> { lx0 = minX - 0.0625f; lx1 = minX; lz0 = wz + 0.4375f; lz1 = wz + 0.5625f }
        }
        addBox(
            list,
            lx0, wy + 0.4375f, lz0,
            lx1, wy + 0.6875f, lz1,
            latchUV, latchUV, latchUV, latchUV, latchUV, latchUV,
            aoScale = 1.08f, skyL = avgSky, blkL = blkL
        )
    }

    private fun emitChestFacingBox(
        list: FastFloatList,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        facing: BlockFacing,
        topUV: FloatArray,
        bottomUV: FloatArray,
        frontUV: FloatArray,
        sideUV: FloatArray,
        ao: Float,
        skyL: Float,
        blkL: Float
    ) {
        addQuad(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, topUV, ao, skyL, blkL)
        addQuad(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, bottomUV, ao * 0.58f, skyL, blkL)
        val nUV = if (facing == BlockFacing.NORTH) frontUV else sideUV
        val sUV = if (facing == BlockFacing.SOUTH) frontUV else sideUV
        val eUV = if (facing == BlockFacing.EAST) frontUV else sideUV
        val wUV = if (facing == BlockFacing.WEST) frontUV else sideUV
        addQuad(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, nUV, ao * 0.86f, skyL, blkL)
        addQuad(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, sUV, ao * 0.86f, skyL, blkL)
        addQuad(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, eUV, ao * 0.72f, skyL, blkL)
        addQuad(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, wUV, ao * 0.72f, skyL, blkL)
    }

    private fun buildPistonMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        block: BlockType,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getPistonState(x, y, z) ?: PistonState(BlockFacing.UP, false)
        val isSticky = block == BlockType.STICKY_PISTON
        val facing = state.facing
        val ext = state.isExtended || world.redstoneEngine.isPistonBodyRetracting(x, y, z)

        val frontTile = when {
            ext -> TextureAtlas.TILE_PISTON_INNER
            isSticky -> TextureAtlas.TILE_PISTON_TOP_STICKY
            else -> TextureAtlas.TILE_PISTON_TOP_WOOD
        }
        val frontUV = TextureAtlas.getTileUV(frontTile)
        val backUV = TextureAtlas.getTileUV(TextureAtlas.TILE_PISTON_BOTTOM)
        // When extended, the 4px wooden head rim moved onto the piston head, leaving only the 12px iron/stone body
        val sideUV = if (ext) {
            TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SIDE, 0, 4, 16, 12)
        } else {
            TextureAtlas.getTileUV(TextureAtlas.TILE_PISTON_SIDE)
        }

        val x0 = wx + if (ext && facing == BlockFacing.WEST) 0.25f else 0f
        val x1 = wx + if (ext && facing == BlockFacing.EAST) 0.75f else 1f
        val y0 = wy + if (ext && facing == BlockFacing.DOWN) 0.25f else 0f
        val y1 = wy + if (ext && facing == BlockFacing.UP) 0.75f else 1f
        val z0 = wz + if (ext && facing == BlockFacing.SOUTH) 0.25f else 0f
        val z1 = wz + if (ext && facing == BlockFacing.NORTH) 0.75f else 1f

        val avgSky = maxOf(skyL, world.getSkyLight(x, y + 1, z) / 15f)
        emitDirectionalBox(list, x0, y0, z0, x1, y1, z1, facing, frontUV, backUV, sideUV, 1.0f, avgSky, blkL)
    }

    private fun buildPistonHeadMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        block: BlockType,
        skyL: Float, blkL: Float
    ) {
        val facing = world.redstoneEngine.getPistonHeadFacing(x, y, z) ?: BlockFacing.UP
        val isSticky = block == BlockType.STICKY_PISTON_HEAD
        val headFaceUV = TextureAtlas.getTileUV(
            if (isSticky) TextureAtlas.TILE_PISTON_TOP_STICKY else TextureAtlas.TILE_PISTON_TOP_WOOD
        )
        val backFaceUV = TextureAtlas.getTileUV(TextureAtlas.TILE_PISTON_TOP_WOOD)
        val rimUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_HEAD_RIM, 0, 0, 16, 4)
        val shaftSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SHAFT, 6, 0, 4, 16)
        val shaftCapUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SHAFT, 6, 0, 4, 4)

        val px0 = wx + if (facing == BlockFacing.EAST) 0.75f else 0f
        val px1 = wx + if (facing == BlockFacing.WEST) 0.25f else 1f
        val py0 = wy + if (facing == BlockFacing.UP) 0.75f else 0f
        val py1 = wy + if (facing == BlockFacing.DOWN) 0.25f else 1f
        val pz0 = wz + if (facing == BlockFacing.NORTH) 0.75f else 0f
        val pz1 = wz + if (facing == BlockFacing.SOUTH) 0.25f else 1f

        val avgSky = maxOf(skyL, world.getSkyLight(x, y + 1, z) / 15f)
        emitDirectionalBox(list, px0, py0, pz0, px1, py1, pz1, facing, headFaceUV, backFaceUV, rimUV, 1.0f, avgSky, blkL)

        val sr = 0.125f
        val sx0 = when (facing) {
            BlockFacing.EAST -> wx - 0.25f
            BlockFacing.WEST -> wx + 0.25f
            else -> wx + 0.5f - sr
        }
        val sx1 = when (facing) {
            BlockFacing.EAST -> wx + 0.75f
            BlockFacing.WEST -> wx + 1.25f
            else -> wx + 0.5f + sr
        }
        val sy0 = when (facing) {
            BlockFacing.UP -> wy - 0.25f
            BlockFacing.DOWN -> wy + 0.25f
            else -> wy + 0.5f - sr
        }
        val sy1 = when (facing) {
            BlockFacing.UP -> wy + 0.75f
            BlockFacing.DOWN -> wy + 1.25f
            else -> wy + 0.5f + sr
        }
        val sz0 = when (facing) {
            BlockFacing.NORTH -> wz - 0.25f
            BlockFacing.SOUTH -> wz + 0.25f
            else -> wz + 0.5f - sr
        }
        val sz1 = when (facing) {
            BlockFacing.NORTH -> wz + 0.75f
            BlockFacing.SOUTH -> wz + 1.25f
            else -> wz + 0.5f + sr
        }
        emitDirectionalBox(list, sx0, sy0, sz0, sx1, sy1, sz1, facing, shaftCapUV, shaftCapUV, shaftSideUV, 0.95f, avgSky, blkL)
    }

    private fun buildRedstoneTorchMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getRedstoneTorchState(x, y, z) ?: RedstoneTorchState()
        val tile = if (state.isLit) TextureAtlas.TILE_TORCH_REDSTONE_ON else TextureAtlas.TILE_TORCH_REDSTONE_OFF
        // 14w07a redstone torch pixels: lit spans y=5..15 (stick x=7..8, head y=5..8), unlit spans y=6..15
        val sideUV = TextureAtlas.getTileSubUV(tile, 7, if (state.isLit) 5 else 6, 2, if (state.isLit) 11 else 10)
        val topUV = TextureAtlas.getTileSubUV(tile, 7, 6, 2, 2)
        val botUV = TextureAtlas.getTileSubUV(tile, 7, 14, 2, 2)
        val ao = if (state.isLit) 1.25f else 0.80f
        val useBlk = if (state.isLit) maxOf(blkL, 0.72f) else blkL
        buildStickOrTorch(list, wx, wy, wz, state.attachedDir, topUV, botUV, sideUV, ao, height = 0.625f, radius = 0.0625f, skyL = skyL, blkL = useBlk)
    }

    private fun buildTorchMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val attached = world.redstoneEngine.getTorchAttachedDir(x, y, z)
        // 14w07a wooden torch pixels: opaque stem & flame span exactly x=7..8, y=6..15
        val sideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_TORCH_3D, 7, 6, 2, 10)
        val topUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_TORCH_3D, 7, 6, 2, 2)
        val botUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_TORCH_3D, 7, 14, 2, 2)
        buildStickOrTorch(list, wx, wy, wz, attached, topUV, botUV, sideUV, ao = 1.25f, height = 0.625f, radius = 0.0625f, skyL = skyL, blkL = maxOf(blkL, 0.95f))
    }

    private fun buildStickOrTorch(
        list: FastFloatList,
        wx: Float, wy: Float, wz: Float,
        attachedDir: BlockFacing,
        topUV: FloatArray,
        botUV: FloatArray,
        sideUV: FloatArray,
        ao: Float,
        height: Float,
        radius: Float,
        skyL: Float,
        blkL: Float
    ) {
        val bx = when (attachedDir) {
            BlockFacing.EAST -> wx + 1f - radius
            BlockFacing.WEST -> wx + radius
            else -> wx + 0.5f
        }
        val bz = when (attachedDir) {
            BlockFacing.NORTH -> wz + 1f - radius
            BlockFacing.SOUTH -> wz + radius
            else -> wz + 0.5f
        }
        val by = if (attachedDir == BlockFacing.DOWN || attachedDir == BlockFacing.UP) wy else wy + 0.22f
        val lean = 0.24f
        val tx = bx - attachedDir.dx * lean
        val tz = bz - attachedDir.dz * lean
        val ty = by + height

        addSlantedBox(list, bx, by, bz, tx, ty, tz, radius, topUV, botUV, sideUV, ao, skyL, blkL)
    }

    private fun buildLeverMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getLeverState(x, y, z) ?: LeverState()
        val cobbleUV = TextureAtlas.getTileUV(BlockType.COBBLESTONE.topTex)
        val stickSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 0, 4, 16)
        val stickTopUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 1, 4, 2)
        val stickBotUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 8, 4, 4)

        val w = 0.1875f
        val h = 0.1875f
        val bx0: Float; val bx1: Float
        val by0: Float; val by1: Float
        val bz0: Float; val bz1: Float
        val pivotX: Float; val pivotY: Float; val pivotZ: Float
        val tipX: Float; val tipY: Float; val tipZ: Float

        when (state.attachedDir) {
            BlockFacing.DOWN -> {
                bx0 = wx + 0.5f - w; bx1 = wx + 0.5f + w
                by0 = wy; by1 = wy + h
                bz0 = wz + 0.5f - 0.25f; bz1 = wz + 0.5f + 0.25f
                pivotX = wx + 0.5f; pivotY = wy + 0.12f; pivotZ = wz + 0.5f
                val dirSign = if (state.isOn) 1f else -1f
                tipX = pivotX + state.handleAxis.dx * 0.26f * dirSign
                tipZ = pivotZ + state.handleAxis.dz * 0.26f * dirSign
                tipY = pivotY + 0.44f
            }
            BlockFacing.UP -> {
                bx0 = wx + 0.5f - w; bx1 = wx + 0.5f + w
                by0 = wy + 1f - h; by1 = wy + 1f
                bz0 = wz + 0.5f - 0.25f; bz1 = wz + 0.5f + 0.25f
                pivotX = wx + 0.5f; pivotY = wy + 0.88f; pivotZ = wz + 0.5f
                val dirSign = if (state.isOn) 1f else -1f
                tipX = pivotX + state.handleAxis.dx * 0.26f * dirSign
                tipZ = pivotZ + state.handleAxis.dz * 0.26f * dirSign
                tipY = pivotY - 0.44f
            }
            BlockFacing.NORTH -> {
                bx0 = wx + 0.5f - w; bx1 = wx + 0.5f + w
                by0 = wy + 0.25f; by1 = wy + 0.75f
                bz0 = wz + 1f - h; bz1 = wz + 1f
                pivotX = wx + 0.5f; pivotY = wy + 0.5f; pivotZ = wz + 0.88f
                tipX = pivotX; tipZ = pivotZ - 0.42f
                tipY = pivotY + if (state.isOn) -0.28f else 0.28f
            }
            BlockFacing.SOUTH -> {
                bx0 = wx + 0.5f - w; bx1 = wx + 0.5f + w
                by0 = wy + 0.25f; by1 = wy + 0.75f
                bz0 = wz; bz1 = wz + h
                pivotX = wx + 0.5f; pivotY = wy + 0.5f; pivotZ = wz + 0.12f
                tipX = pivotX; tipZ = pivotZ + 0.42f
                tipY = pivotY + if (state.isOn) -0.28f else 0.28f
            }
            BlockFacing.EAST -> {
                bx0 = wx + 1f - h; bx1 = wx + 1f
                by0 = wy + 0.25f; by1 = wy + 0.75f
                bz0 = wz + 0.5f - w; bz1 = wz + 0.5f + w
                pivotX = wx + 0.88f; pivotY = wy + 0.5f; pivotZ = wz + 0.5f
                tipX = pivotX - 0.42f; tipZ = pivotZ
                tipY = pivotY + if (state.isOn) -0.28f else 0.28f
            }
            BlockFacing.WEST -> {
                bx0 = wx; bx1 = wx + h
                by0 = wy + 0.25f; by1 = wy + 0.75f
                bz0 = wz + 0.5f - w; bz1 = wz + 0.5f + w
                pivotX = wx + 0.12f; pivotY = wy + 0.5f; pivotZ = wz + 0.5f
                tipX = pivotX + 0.42f; tipZ = pivotZ
                tipY = pivotY + if (state.isOn) -0.28f else 0.28f
            }
        }

        addBox(list, bx0, by0, bz0, bx1, by1, bz1, cobbleUV, cobbleUV, cobbleUV, cobbleUV, cobbleUV, cobbleUV, 0.95f, skyL, blkL)
        addSlantedBox(list, pivotX, pivotY, pivotZ, tipX, tipY, tipZ, 0.055f, stickTopUV, stickBotUV, stickSideUV, if (state.isOn) 1.15f else 0.95f, skyL, blkL)
    }

    private fun buildButtonMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getButtonState(x, y, z) ?: ButtonState()
        val stoneUV = TextureAtlas.getTileSubUV(BlockType.STONE.topTex, 5, 6, 6, 4)
        val depth = if (state.isPressed) 0.0625f else 0.125f
        val hw = 0.1875f
        val hh = 0.125f
        val ao = if (state.isPressed) 0.85f else 1.0f

        when (state.attachedDir) {
            BlockFacing.DOWN -> addBox(list, wx + 0.5f - hw, wy, wz + 0.5f - hh, wx + 0.5f + hw, wy + depth, wz + 0.5f + hh, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
            BlockFacing.UP -> addBox(list, wx + 0.5f - hw, wy + 1f - depth, wz + 0.5f - hh, wx + 0.5f + hw, wy + 1f, wz + 0.5f + hh, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
            BlockFacing.NORTH -> addBox(list, wx + 0.5f - hw, wy + 0.5f - hh, wz + 1f - depth, wx + 0.5f + hw, wy + 0.5f + hh, wz + 1f, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
            BlockFacing.SOUTH -> addBox(list, wx + 0.5f - hw, wy + 0.5f - hh, wz, wx + 0.5f + hw, wy + 0.5f + hh, wz + depth, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
            BlockFacing.EAST -> addBox(list, wx + 1f - depth, wy + 0.5f - hh, wz + 0.5f - hw, wx + 1f, wy + 0.5f + hh, wz + 0.5f + hw, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
            BlockFacing.WEST -> addBox(list, wx, wy + 0.5f - hh, wz + 0.5f - hw, wx + depth, wy + 0.5f + hh, wz + 0.5f + hw, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, stoneUV, ao, skyL, blkL)
        }
    }

    private fun buildPressurePlateMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getPressurePlateState(x, y, z) ?: PressurePlateState()
        val uv = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 1, 1, 14, 14)
        val sideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 1, 0, 14, 2)
        val height = if (state.isPressed) 0.032f else 0.068f
        addBox(
            list,
            wx + 0.0625f, wy, wz + 0.0625f,
            wx + 0.9375f, wy + height, wz + 0.9375f,
            uv, uv, sideUV, sideUV, sideUV, sideUV,
            if (state.isPressed) 0.90f else 1.0f,
            skyL, blkL
        )
    }

    private fun buildDoorMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        isTopHalf: Boolean,
        skyL: Float, blkL: Float
    ) {
        val baseY = if (isTopHalf) y - 1 else y
        val state = world.redstoneEngine.getDoorState(x, baseY, z) ?: DoorState()
        val uv = TextureAtlas.getTileUV(if (isTopHalf) TextureAtlas.TILE_DOOR_TOP else TextureAtlas.TILE_DOOR_BOTTOM)
        // Mirror horizontally on back face so hinges and doorknob align physically on both sides
        val mirrorUv = floatArrayOf(uv[2], uv[1], uv[0], uv[3])
        val hTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 0, 16, 3)
        val vTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 5, 0, 3, 16)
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

        when (effectiveSide) {
            BlockFacing.NORTH -> addBox(list, wx, wy, wz + 1f - t, wx + 1f, wy + 1f, wz + 1f, hTrimUV, hTrimUV, uv, mirrorUv, vTrimUV, vTrimUV, 1.0f, skyL, blkL)
            BlockFacing.SOUTH -> addBox(list, wx, wy, wz, wx + 1f, wy + 1f, wz + t, hTrimUV, hTrimUV, mirrorUv, uv, vTrimUV, vTrimUV, 1.0f, skyL, blkL)
            BlockFacing.EAST -> addBox(list, wx + 1f - t, wy, wz, wx + 1f, wy + 1f, wz + 1f, hTrimUV, hTrimUV, vTrimUV, vTrimUV, uv, mirrorUv, 1.0f, skyL, blkL)
            else -> addBox(list, wx, wy, wz, wx + t, wy + 1f, wz + 1f, hTrimUV, hTrimUV, vTrimUV, vTrimUV, mirrorUv, uv, 1.0f, skyL, blkL)
        }
    }

    private fun buildTrapdoorMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getTrapdoorState(x, y, z) ?: TrapdoorState()
        val uv = TextureAtlas.getTileUV(TextureAtlas.TILE_TRAPDOOR)
        val mirrorUv = floatArrayOf(uv[2], uv[1], uv[0], uv[3])
        val hTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 0, 16, 3)
        val vTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 5, 0, 3, 16)
        val t = 0.1875f

        if (!state.isOpen) {
            addBox(list, wx, wy, wz, wx + 1f, wy + t, wz + 1f, uv, uv, hTrimUV, hTrimUV, hTrimUV, hTrimUV, 1.0f, skyL, blkL)
        } else {
            when (state.facing) {
                BlockFacing.NORTH -> addBox(list, wx, wy, wz + 1f - t, wx + 1f, wy + 1f, wz + 1f, hTrimUV, hTrimUV, uv, mirrorUv, vTrimUV, vTrimUV, 1.0f, skyL, blkL)
                BlockFacing.SOUTH -> addBox(list, wx, wy, wz, wx + 1f, wy + 1f, wz + t, hTrimUV, hTrimUV, mirrorUv, uv, vTrimUV, vTrimUV, 1.0f, skyL, blkL)
                BlockFacing.EAST -> addBox(list, wx + 1f - t, wy, wz, wx + 1f, wy + 1f, wz + 1f, hTrimUV, hTrimUV, vTrimUV, vTrimUV, uv, mirrorUv, 1.0f, skyL, blkL)
                else -> addBox(list, wx, wy, wz, wx + t, wy + 1f, wz + 1f, hTrimUV, hTrimUV, vTrimUV, vTrimUV, mirrorUv, uv, 1.0f, skyL, blkL)
            }
        }
    }

    private fun buildFenceMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val postSideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 6, 0, 4, 16)
        val postCapUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 6, 6, 4, 4)
        val railSideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 4, 6, 3)
        val railTopUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 6, 6, 2)
        val railEndUV = TextureAtlas.getTileSubUV(BlockType.OAK_WOOD.sideTex, 6, 4, 2, 3)
        val avgSky = maxOf(skyL, world.getSkyLight(x, y + 1, z) / 15f)

        // Central 4x16x4 fence post
        addBox(list, wx + 0.375f, wy, wz + 0.375f, wx + 0.625f, wy + 1.0f, wz + 0.625f, postCapUV, postCapUV, postSideUV, postSideUV, postSideUV, postSideUV, 1.0f, avgSky, blkL)

        fun connects(dx: Int, dz: Int): Boolean {
            val nb = world.getBlock(x + dx, y, z + dz)
            if (nb == BlockType.OAK_FENCE) return true
            if (nb == BlockType.OAK_FENCE_GATE) {
                val gateFacing = world.redstoneEngine.getFenceGateState(x + dx, y, z + dz)?.facing ?: BlockFacing.NORTH
                val gateSpansX = (gateFacing == BlockFacing.NORTH || gateFacing == BlockFacing.SOUTH)
                return if (dx != 0) gateSpansX else !gateSpansX
            }
            return nb.isSolid && !nb.isTransparent
        }

        val barMin = 0.4375f
        val barMax = 0.5625f
        val lowY0 = wy + 0.375f
        val lowY1 = wy + 0.5625f
        val highY0 = wy + 0.75f
        val highY1 = wy + 0.9375f

        if (connects(0, 1)) { // North (+Z)
            addBox(list, wx + barMin, lowY0, wz + 0.625f, wx + barMax, lowY1, wz + 1.0f, railTopUV, railTopUV, railEndUV, railEndUV, railSideUV, railSideUV, 0.94f, avgSky, blkL)
            addBox(list, wx + barMin, highY0, wz + 0.625f, wx + barMax, highY1, wz + 1.0f, railTopUV, railTopUV, railEndUV, railEndUV, railSideUV, railSideUV, 0.98f, avgSky, blkL)
        }
        if (connects(0, -1)) { // South (-Z)
            addBox(list, wx + barMin, lowY0, wz, wx + barMax, lowY1, wz + 0.375f, railTopUV, railTopUV, railEndUV, railEndUV, railSideUV, railSideUV, 0.94f, avgSky, blkL)
            addBox(list, wx + barMin, highY0, wz, wx + barMax, highY1, wz + 0.375f, railTopUV, railTopUV, railEndUV, railEndUV, railSideUV, railSideUV, 0.98f, avgSky, blkL)
        }
        if (connects(1, 0)) { // East (+X)
            addBox(list, wx + 0.625f, lowY0, wz + barMin, wx + 1.0f, lowY1, wz + barMax, railTopUV, railTopUV, railSideUV, railSideUV, railEndUV, railEndUV, 0.94f, avgSky, blkL)
            addBox(list, wx + 0.625f, highY0, wz + barMin, wx + 1.0f, highY1, wz + barMax, railTopUV, railTopUV, railSideUV, railSideUV, railEndUV, railEndUV, 0.98f, avgSky, blkL)
        }
        if (connects(-1, 0)) { // West (-X)
            addBox(list, wx, lowY0, wz + barMin, wx + 0.375f, lowY1, wz + barMax, railTopUV, railTopUV, railSideUV, railSideUV, railEndUV, railEndUV, 0.94f, avgSky, blkL)
            addBox(list, wx, highY0, wz + barMin, wx + 0.375f, highY1, wz + barMax, railTopUV, railTopUV, railSideUV, railSideUV, railEndUV, railEndUV, 0.98f, avgSky, blkL)
        }
    }

    private fun buildFenceGateMesh(
        list: FastFloatList,
        world: VoxelWorld,
        x: Int, y: Int, z: Int,
        wx: Float, wy: Float, wz: Float,
        skyL: Float, blkL: Float
    ) {
        val state = world.redstoneEngine.getFenceGateState(x, y, z) ?: FenceGateState()
        val trimSideUV = TextureAtlas.getTileSubUV(BlockType.OAK_WOOD.sideTex, 6, 0, 2, 11)
        val trimCapUV = TextureAtlas.getTileSubUV(BlockType.OAK_WOOD.sideTex, 6, 6, 2, 2)
        val barSideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 4, 12, 3)
        val barTopUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 6, 12, 2)
        val barEndUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 6, 4, 2, 3)
        val latchUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 6, 4, 4, 9)
        val avgSky = maxOf(skyL, world.getSkyLight(x, y + 1, z) / 15f)
        val spansX = (state.facing == BlockFacing.NORTH || state.facing == BlockFacing.SOUTH)

        // Outer hinge posts (always present at doorway sides)
        if (spansX) {
            addBox(list, wx, wy + 0.3125f, wz + 0.4375f, wx + 0.125f, wy + 1.0f, wz + 0.5625f, trimCapUV, trimCapUV, trimSideUV, trimSideUV, trimSideUV, trimSideUV, 0.95f, avgSky, blkL)
            addBox(list, wx + 0.875f, wy + 0.3125f, wz + 0.4375f, wx + 1.0f, wy + 1.0f, wz + 0.5625f, trimCapUV, trimCapUV, trimSideUV, trimSideUV, trimSideUV, trimSideUV, 0.95f, avgSky, blkL)
        } else {
            addBox(list, wx + 0.4375f, wy + 0.3125f, wz, wx + 0.5625f, wy + 1.0f, wz + 0.125f, trimCapUV, trimCapUV, trimSideUV, trimSideUV, trimSideUV, trimSideUV, 0.95f, avgSky, blkL)
            addBox(list, wx + 0.4375f, wy + 0.3125f, wz + 0.875f, wx + 0.5625f, wy + 1.0f, wz + 1.0f, trimCapUV, trimCapUV, trimSideUV, trimSideUV, trimSideUV, trimSideUV, 0.95f, avgSky, blkL)
        }

        if (!state.isOpen) {
            // Closed double gate bars + central meeting latch stile
            if (spansX) {
                addBox(list, wx + 0.125f, wy + 0.375f, wz + 0.4375f, wx + 0.875f, wy + 0.5625f, wz + 0.5625f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.125f, wy + 0.75f, wz + 0.4375f, wx + 0.875f, wy + 0.9375f, wz + 0.5625f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.375f, wy + 0.375f, wz + 0.4375f, wx + 0.625f, wy + 0.9375f, wz + 0.5625f, barTopUV, barTopUV, latchUV, latchUV, barEndUV, barEndUV, 1.04f, avgSky, blkL)
            } else {
                addBox(list, wx + 0.4375f, wy + 0.375f, wz + 0.125f, wx + 0.5625f, wy + 0.5625f, wz + 0.875f, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.4375f, wy + 0.75f, wz + 0.125f, wx + 0.5625f, wy + 0.9375f, wz + 0.875f, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.4375f, wy + 0.375f, wz + 0.375f, wx + 0.5625f, wy + 0.9375f, wz + 0.625f, barTopUV, barTopUV, barEndUV, barEndUV, latchUV, latchUV, 1.04f, avgSky, blkL)
            }
        } else {
            // Swung open along facing direction (two double gate leaves)
            if (spansX) {
                val (z0, z1) = if (state.facing == BlockFacing.NORTH) (wz + 0.50f) to (wz + 0.94f) else (wz + 0.06f) to (wz + 0.50f)
                val (tip0, tip1) = if (state.facing == BlockFacing.NORTH) (wz + 0.815f) to (wz + 0.94f) else (wz + 0.06f) to (wz + 0.185f)
                addBox(list, wx, wy + 0.375f, z0, wx + 0.125f, wy + 0.5625f, z1, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx, wy + 0.75f, z0, wx + 0.125f, wy + 0.9375f, z1, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx, wy + 0.5625f, tip0, wx + 0.125f, wy + 0.75f, tip1, barTopUV, barTopUV, barEndUV, barEndUV, barEndUV, barEndUV, 1.02f, avgSky, blkL)
                addBox(list, wx + 0.875f, wy + 0.375f, z0, wx + 1.0f, wy + 0.5625f, z1, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.875f, wy + 0.75f, z0, wx + 1.0f, wy + 0.9375f, z1, barTopUV, barTopUV, barEndUV, barEndUV, barSideUV, barSideUV, 1.0f, avgSky, blkL)
                addBox(list, wx + 0.875f, wy + 0.5625f, tip0, wx + 1.0f, wy + 0.75f, tip1, barTopUV, barTopUV, barEndUV, barEndUV, barEndUV, barEndUV, 1.02f, avgSky, blkL)
            } else {
                val (x0, x1) = if (state.facing == BlockFacing.EAST) (wx + 0.50f) to (wx + 0.94f) else (wx + 0.06f) to (wx + 0.50f)
                val (tip0, tip1) = if (state.facing == BlockFacing.EAST) (wx + 0.815f) to (wx + 0.94f) else (wx + 0.06f) to (wx + 0.185f)
                addBox(list, x0, wy + 0.375f, wz, x1, wy + 0.5625f, wz + 0.125f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, x0, wy + 0.75f, wz, x1, wy + 0.9375f, wz + 0.125f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, tip0, wy + 0.5625f, wz, tip1, wy + 0.75f, wz + 0.125f, barTopUV, barTopUV, barEndUV, barEndUV, barEndUV, barEndUV, 1.02f, avgSky, blkL)
                addBox(list, x0, wy + 0.375f, wz + 0.875f, x1, wy + 0.5625f, wz + 1.0f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, x0, wy + 0.75f, wz + 0.875f, x1, wy + 0.9375f, wz + 1.0f, barTopUV, barTopUV, barSideUV, barSideUV, barEndUV, barEndUV, 1.0f, avgSky, blkL)
                addBox(list, tip0, wy + 0.5625f, wz + 0.875f, tip1, wy + 0.75f, wz + 1.0f, barTopUV, barTopUV, barEndUV, barEndUV, barEndUV, barEndUV, 1.02f, avgSky, blkL)
            }
        }
    }

    private data class QuadBounds(val x0: Float, val x1: Float, val z0: Float, val z1: Float)

    private fun addSlantedBox(
        list: FastFloatList,
        bx: Float, by: Float, bz: Float,
        tx: Float, ty: Float, tz: Float,
        r: Float,
        topUV: FloatArray,
        botUV: FloatArray,
        sideUV: FloatArray,
        ao: Float,
        skyL: Float,
        blkL: Float
    ) {
        addQuad(list, tx - r, ty, tz - r, tx + r, ty, tz - r, tx + r, ty, tz + r, tx - r, ty, tz + r, 0f, 1f, 0f, topUV, ao, skyL, blkL)
        addQuad(list, bx - r, by, bz + r, bx + r, by, bz + r, bx + r, by, bz - r, bx - r, by, bz - r, 0f, -1f, 0f, botUV, ao * 0.6f, skyL, blkL)
        addQuad(list, tx + r, ty, tz + r, tx - r, ty, tz + r, bx - r, by, bz + r, bx + r, by, bz + r, 0f, 0f, 1f, sideUV, ao * 0.9f, skyL, blkL)
        addQuad(list, tx - r, ty, tz - r, tx + r, ty, tz - r, bx + r, by, bz - r, bx - r, by, bz - r, 0f, 0f, -1f, sideUV, ao * 0.9f, skyL, blkL)
        addQuad(list, tx + r, ty, tz + r, tx + r, ty, tz - r, bx + r, by, bz - r, bx + r, by, bz + r, 1f, 0f, 0f, sideUV, ao * 0.8f, skyL, blkL)
        addQuad(list, tx - r, ty, tz - r, tx - r, ty, tz + r, bx - r, by, bz + r, bx - r, by, bz - r, -1f, 0f, 0f, sideUV, ao * 0.8f, skyL, blkL)
    }

    /**
     * Emits a 6-sided box where [frontUV] sits on the [facing] face, [backUV] on the opposite face,
     * and [sideUV] wraps around all 4 lateral faces with its texture top (vMin) always pointing toward [facing].
     */
    private fun emitDirectionalBox(
        list: FastFloatList,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        facing: BlockFacing,
        frontUV: FloatArray,
        backUV: FloatArray,
        sideUV: FloatArray,
        aoScale: Float,
        skyL: Float,
        blkL: Float
    ) {
        // Top (+Y): tl=(x0,z0), tr=(x1,z0), br=(x1,z1), bl=(x0,z1)
        when (facing) {
            BlockFacing.UP -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, frontUV, 0, 1.0f * aoScale, skyL, blkL)
            BlockFacing.DOWN -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, backUV, 0, 1.0f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, sideUV, topRotForFacing(facing), 1.0f * aoScale, skyL, blkL)
        }
        // Bottom (-Y): tl=(x0,z1), tr=(x1,z1), br=(x1,z0), bl=(x0,z0)
        when (facing) {
            BlockFacing.DOWN -> addQuadRotated(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, frontUV, 0, 0.55f * aoScale, skyL, blkL)
            BlockFacing.UP -> addQuadRotated(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, backUV, 0, 0.55f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, sideUV, bottomRotForFacing(facing), 0.55f * aoScale, skyL, blkL)
        }
        // North (+Z): tl=(x1,y1), tr=(x0,y1), br=(x0,y0), bl=(x1,y0)
        when (facing) {
            BlockFacing.NORTH -> addQuadRotated(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, frontUV, 0, 0.85f * aoScale, skyL, blkL)
            BlockFacing.SOUTH -> addQuadRotated(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, backUV, 0, 0.85f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, sideUV, northRotForFacing(facing), 0.85f * aoScale, skyL, blkL)
        }
        // South (-Z): tl=(x0,y1), tr=(x1,y1), br=(x1,y0), bl=(x0,y0)
        when (facing) {
            BlockFacing.SOUTH -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, frontUV, 0, 0.85f * aoScale, skyL, blkL)
            BlockFacing.NORTH -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, backUV, 0, 0.85f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, sideUV, southRotForFacing(facing), 0.85f * aoScale, skyL, blkL)
        }
        // East (+X): tl=(y1,z1), tr=(y1,z0), br=(y0,z0), bl=(y0,z1)
        when (facing) {
            BlockFacing.EAST -> addQuadRotated(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, frontUV, 0, 0.72f * aoScale, skyL, blkL)
            BlockFacing.WEST -> addQuadRotated(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, backUV, 0, 0.72f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, sideUV, eastRotForFacing(facing), 0.72f * aoScale, skyL, blkL)
        }
        // West (-X): tl=(y1,z0), tr=(y1,z1), br=(y0,z1), bl=(y0,z0)
        when (facing) {
            BlockFacing.WEST -> addQuadRotated(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, frontUV, 0, 0.72f * aoScale, skyL, blkL)
            BlockFacing.EAST -> addQuadRotated(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, backUV, 0, 0.72f * aoScale, skyL, blkL)
            else -> addQuadRotated(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, sideUV, westRotForFacing(facing), 0.72f * aoScale, skyL, blkL)
        }
    }

    private fun topRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.SOUTH -> 0
        BlockFacing.EAST -> 1
        BlockFacing.NORTH -> 2
        BlockFacing.WEST -> 3
        else -> 0
    }

    private fun bottomRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.NORTH -> 0
        BlockFacing.EAST -> 1
        BlockFacing.SOUTH -> 2
        BlockFacing.WEST -> 3
        else -> 0
    }

    private fun northRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.UP -> 0
        BlockFacing.WEST -> 1
        BlockFacing.DOWN -> 2
        BlockFacing.EAST -> 3
        else -> 0
    }

    private fun southRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.UP -> 0
        BlockFacing.EAST -> 1
        BlockFacing.DOWN -> 2
        BlockFacing.WEST -> 3
        else -> 0
    }

    private fun eastRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.UP -> 0
        BlockFacing.SOUTH -> 1
        BlockFacing.DOWN -> 2
        BlockFacing.NORTH -> 3
        else -> 0
    }

    private fun westRotForFacing(facing: BlockFacing): Int = when (facing) {
        BlockFacing.UP -> 0
        BlockFacing.NORTH -> 1
        BlockFacing.DOWN -> 2
        BlockFacing.SOUTH -> 3
        else -> 0
    }

    private fun addQuadRotated(
        list: FastFloatList,
        tlX: Float, tlY: Float, tlZ: Float,
        trX: Float, trY: Float, trZ: Float,
        brX: Float, brY: Float, brZ: Float,
        blX: Float, blY: Float, blZ: Float,
        nx: Float, ny: Float, nz: Float,
        uv: FloatArray,
        rotSteps: Int,
        ao: Float,
        skyL: Float,
        blkL: Float
    ) {
        val uMin = uv[0]
        val vMin = uv[1]
        val uMax = uv[2]
        val vMax = uv[3]

        val tlU: Float; val tlV: Float
        val trU: Float; val trV: Float
        val brU: Float; val brV: Float
        val blU: Float; val blV: Float

        when (rotSteps and 3) {
            1 -> { // vMin on tr->br
                tlU = uMin; tlV = vMax
                trU = uMin; trV = vMin
                brU = uMax; brV = vMin
                blU = uMax; blV = vMax
            }
            2 -> { // vMin on br->bl
                tlU = uMax; tlV = vMax
                trU = uMin; trV = vMax
                brU = uMin; brV = vMin
                blU = uMax; blV = vMin
            }
            3 -> { // vMin on bl->tl
                tlU = uMax; tlV = vMin
                trU = uMax; trV = vMax
                brU = uMin; brV = vMax
                blU = uMin; blV = vMin
            }
            else -> { // vMin on tl->tr
                tlU = uMin; tlV = vMin
                trU = uMax; trV = vMin
                brU = uMax; brV = vMax
                blU = uMin; blV = vMax
            }
        }

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, tlU, tlV, ao, skyL, blkL)
        addVertex(list, blX, blY, blZ, nx, ny, nz, blU, blV, ao, skyL, blkL)
        addVertex(list, brX, brY, brZ, nx, ny, nz, brU, brV, ao, skyL, blkL)

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, tlU, tlV, ao, skyL, blkL)
        addVertex(list, brX, brY, brZ, nx, ny, nz, brU, brV, ao, skyL, blkL)
        addVertex(list, trX, trY, trZ, nx, ny, nz, trU, trV, ao, skyL, blkL)
    }

    private fun addBox(
        list: FastFloatList,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        topUV: FloatArray?,
        bottomUV: FloatArray?,
        northUV: FloatArray?,
        southUV: FloatArray?,
        eastUV: FloatArray?,
        westUV: FloatArray?,
        aoScale: Float,
        skyL: Float,
        blkL: Float
    ) {
        topUV?.let {
            addQuad(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, it, 1.0f * aoScale, skyL, blkL)
        }
        bottomUV?.let {
            addQuad(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, it, 0.55f * aoScale, skyL, blkL)
        }
        northUV?.let {
            addQuad(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, it, 0.85f * aoScale, skyL, blkL)
        }
        southUV?.let {
            addQuad(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, it, 0.85f * aoScale, skyL, blkL)
        }
        eastUV?.let {
            addQuad(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, it, 0.72f * aoScale, skyL, blkL)
        }
        westUV?.let {
            addQuad(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, it, 0.72f * aoScale, skyL, blkL)
        }
    }

    private fun addLitQuad(
        list: FastFloatList,
        tlX: Float, tlY: Float, tlZ: Float,
        trX: Float, trY: Float, trZ: Float,
        brX: Float, brY: Float, brZ: Float,
        blX: Float, blY: Float, blZ: Float,
        nx: Float, ny: Float, nz: Float,
        uv: FloatArray,
        ao: FloatArray,
        sky: FloatArray,
        blk: FloatArray
    ) {
        val uMin = uv[0]; val vMin = uv[1]
        val uMax = uv[2]; val vMax = uv[3]

        if (ao[0] + ao[2] >= ao[1] + ao[3]) {
            // Diagonal TL-BR
            addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao[0], sky[0], blk[0])
            addVertex(list, blX, blY, blZ, nx, ny, nz, uMin, vMax, ao[3], sky[3], blk[3])
            addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao[2], sky[2], blk[2])

            addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao[0], sky[0], blk[0])
            addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao[2], sky[2], blk[2])
            addVertex(list, trX, trY, trZ, nx, ny, nz, uMax, vMin, ao[1], sky[1], blk[1])
        } else {
            // Flip diagonal to TR-BL to avoid AO interpolation crease
            addVertex(list, trX, trY, trZ, nx, ny, nz, uMax, vMin, ao[1], sky[1], blk[1])
            addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao[0], sky[0], blk[0])
            addVertex(list, blX, blY, blZ, nx, ny, nz, uMin, vMax, ao[3], sky[3], blk[3])

            addVertex(list, trX, trY, trZ, nx, ny, nz, uMax, vMin, ao[1], sky[1], blk[1])
            addVertex(list, blX, blY, blZ, nx, ny, nz, uMin, vMax, ao[3], sky[3], blk[3])
            addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao[2], sky[2], blk[2])
        }
    }

    private fun addQuad(
        list: FastFloatList,
        tlX: Float, tlY: Float, tlZ: Float,
        trX: Float, trY: Float, trZ: Float,
        brX: Float, brY: Float, brZ: Float,
        blX: Float, blY: Float, blZ: Float,
        nx: Float, ny: Float, nz: Float,
        uv: FloatArray,
        ao: Float,
        skyL: Float,
        blkL: Float
    ) {
        val uMin = uv[0]
        val vMin = uv[1]
        val uMax = uv[2]
        val vMax = uv[3]

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao, skyL, blkL)
        addVertex(list, blX, blY, blZ, nx, ny, nz, uMin, vMax, ao, skyL, blkL)
        addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao, skyL, blkL)

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao, skyL, blkL)
        addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao, skyL, blkL)
        addVertex(list, trX, trY, trZ, nx, ny, nz, uMax, vMin, ao, skyL, blkL)
    }

    private inline fun addVertex(
        list: FastFloatList,
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        ao: Float,
        skyL: Float,
        blkL: Float
    ) {
        list.add(x)
        list.add(y)
        list.add(z)
        list.add(nx)
        list.add(ny)
        list.add(nz)
        list.add(u)
        list.add(v)
        list.add(ao)
        list.add(skyL)
        list.add(blkL)
    }
}
