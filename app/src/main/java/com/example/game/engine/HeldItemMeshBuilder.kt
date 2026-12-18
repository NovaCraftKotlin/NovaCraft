package com.example.game.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds and caches multi-part 3D voxel meshes for redesigned architectural & mechanism items
 * (Torches, Lever, Oak Door, Oak Trapdoor, Oak Fence, Oak Fence Gate, Stone Button, Pressure Plate)
 * so first-person hand, third-person character hand, and dropped item entities match their 3D icons
 * and placed world geometry instead of rendering outdated flat 16x16 sprites.
 */
object HeldItemMeshBuilder {

    data class MeshData(
        val buffer: FloatBuffer,
        val vertexCount: Int
    )

    private val cache = ConcurrentHashMap<String, MeshData>()

    fun isCustom3dHeldItem(block: BlockType): Boolean {
        return when (block) {
            BlockType.TORCH,
            BlockType.REDSTONE_TORCH,
            BlockType.LEVER,
            BlockType.OAK_DOOR,
            BlockType.OAK_TRAPDOOR,
            BlockType.OAK_FENCE,
            BlockType.OAK_FENCE_GATE,
            BlockType.STONE_BUTTON,
            BlockType.PRESSURE_PLATE,
            BlockType.REPEATER,
            BlockType.CHEST -> true
            else -> false
        }
    }

    fun getOrBuild(block: BlockType, scale: Float): MeshData {
        val key = "${block.name}:$scale"
        cache[key]?.let { return it }
        return build(block, scale).also { cache[key] = it }
    }

    fun build(block: BlockType, scale: Float = 0.145f): MeshData {
        val list = ArrayList<Float>(320 * Chunk.ENTITY_FLOATS_PER_VERTEX)

        val planksSideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 4, 16, 4)
        val planksTopUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 2, 2, 12, 12)
        val planksPostUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 6, 0, 4, 16)
        val oakSideUV = TextureAtlas.getTileSubUV(BlockType.OAK_WOOD.sideTex, 6, 0, 4, 16)
        val oakCapUV = TextureAtlas.getTileSubUV(BlockType.OAK_WOOD.sideTex, 6, 6, 4, 4)

        when (block) {
            BlockType.TORCH, BlockType.REDSTONE_TORCH -> {
                val isRedstone = block == BlockType.REDSTONE_TORCH
                val tile = if (isRedstone) TextureAtlas.TILE_TORCH_REDSTONE_ON else TextureAtlas.TILE_TORCH_3D
                val shaftSideUV = TextureAtlas.getTileSubUV(tile, 6, 4, 4, 12)
                val shaftCapUV = TextureAtlas.getTileSubUV(tile, 6, 12, 4, 4)
                val headUV = TextureAtlas.getTileSubUV(tile, 6, 0, 4, 4)
                // Shaft
                addScaledBox(
                    list, scale,
                    -0.12f, -0.78f, -0.12f, 0.12f, 0.44f, 0.12f,
                    shaftCapUV, shaftCapUV, shaftSideUV, shaftSideUV, shaftSideUV, shaftSideUV,
                    aoScale = 0.96f
                )
                // Glowing tip
                addScaledBox(
                    list, scale,
                    -0.145f, 0.44f, -0.145f, 0.145f, 0.78f, 0.145f,
                    headUV, headUV, headUV, headUV, headUV, headUV,
                    aoScale = 1.15f
                )
            }

            BlockType.LEVER -> {
                val cobbleUV = TextureAtlas.getTileUV(BlockType.COBBLESTONE.topTex)
                val stickSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 3, 4, 13)
                val stickBotUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 8, 4, 4)
                val tipUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_LEVER_STICK, 6, 0, 4, 3)

                // Cobblestone mounting base
                addScaledBox(
                    list, scale,
                    -0.38f, -0.52f, -0.44f, 0.38f, -0.16f, 0.44f,
                    cobbleUV, cobbleUV, cobbleUV, cobbleUV, cobbleUV, cobbleUV,
                    aoScale = 0.96f
                )
                // Slanted wooden lever arm
                addSlantedScaledBox(
                    list, scale,
                    0.0f, -0.22f, 0.04f,
                    0.06f, 0.46f, -0.18f,
                    0.085f,
                    stickBotUV, stickBotUV, stickSideUV,
                    aoScale = 1.0f
                )
                // Redstone indicator tip cap
                addSlantedScaledBox(
                    list, scale,
                    0.06f, 0.46f, -0.18f,
                    0.08f, 0.64f, -0.25f,
                    0.095f,
                    tipUV, tipUV, tipUV,
                    aoScale = 1.12f
                )
            }

            BlockType.OAK_DOOR -> {
                val topUV = TextureAtlas.getTileUV(TextureAtlas.TILE_DOOR_TOP)
                val botUV = TextureAtlas.getTileUV(TextureAtlas.TILE_DOOR_BOTTOM)
                val mirrorTopUV = floatArrayOf(topUV[2], topUV[1], topUV[0], topUV[3])
                val mirrorBotUV = floatArrayOf(botUV[2], botUV[1], botUV[0], botUV[3])
                val hTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 0, 16, 3)
                val vTrimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 5, 0, 3, 16)

                // Lower solid panel
                addScaledBox(
                    list, scale,
                    -0.46f, -0.88f, -0.11f, 0.46f, 0.0f, 0.11f,
                    hTrimUV, hTrimUV, botUV, mirrorBotUV, vTrimUV, vTrimUV,
                    aoScale = 1.0f
                )
                // Upper windowed panel
                addScaledBox(
                    list, scale,
                    -0.46f, 0.0f, -0.11f, 0.46f, 0.88f, 0.11f,
                    hTrimUV, hTrimUV, topUV, mirrorTopUV, vTrimUV, vTrimUV,
                    aoScale = 1.0f
                )
            }

            BlockType.OAK_TRAPDOOR -> {
                val trapUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TRAPDOOR)
                val trimUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 0, 0, 16, 3)
                addScaledBox(
                    list, scale,
                    -0.66f, -0.16f, -0.66f, 0.66f, 0.16f, 0.66f,
                    trapUV, trapUV, trimUV, trimUV, trimUV, trimUV,
                    aoScale = 1.0f
                )
            }

            BlockType.OAK_FENCE -> {
                // Left & right vertical fence posts
                addScaledBox(
                    list, scale,
                    -0.54f, -0.66f, -0.16f, -0.22f, 0.66f, 0.16f,
                    oakCapUV, oakCapUV, oakSideUV, oakSideUV, oakSideUV, oakSideUV,
                    aoScale = 0.96f
                )
                addScaledBox(
                    list, scale,
                    0.22f, -0.66f, -0.16f, 0.54f, 0.66f, 0.16f,
                    oakCapUV, oakCapUV, oakSideUV, oakSideUV, oakSideUV, oakSideUV,
                    aoScale = 0.96f
                )
                // Lower & upper horizontal rails
                addScaledBox(
                    list, scale,
                    -0.70f, -0.24f, -0.09f, 0.70f, -0.02f, 0.09f,
                    planksTopUV, planksTopUV, planksSideUV, planksSideUV, oakCapUV, oakCapUV,
                    aoScale = 1.0f
                )
                addScaledBox(
                    list, scale,
                    -0.70f, 0.24f, -0.09f, 0.70f, 0.46f, 0.09f,
                    planksTopUV, planksTopUV, planksSideUV, planksSideUV, oakCapUV, oakCapUV,
                    aoScale = 1.02f
                )
            }

            BlockType.OAK_FENCE_GATE -> {
                // Outer hinge posts
                addScaledBox(
                    list, scale,
                    -0.68f, -0.52f, -0.16f, -0.44f, 0.58f, 0.16f,
                    oakCapUV, oakCapUV, oakSideUV, oakSideUV, oakSideUV, oakSideUV,
                    aoScale = 0.95f
                )
                addScaledBox(
                    list, scale,
                    0.44f, -0.52f, -0.16f, 0.68f, 0.58f, 0.16f,
                    oakCapUV, oakCapUV, oakSideUV, oakSideUV, oakSideUV, oakSideUV,
                    aoScale = 0.95f
                )
                // Inner horizontal gate rails
                addScaledBox(
                    list, scale,
                    -0.44f, -0.34f, -0.09f, 0.44f, -0.10f, 0.09f,
                    planksTopUV, planksTopUV, planksSideUV, planksSideUV, oakCapUV, oakCapUV,
                    aoScale = 1.0f
                )
                addScaledBox(
                    list, scale,
                    -0.44f, 0.14f, -0.09f, 0.44f, 0.38f, 0.09f,
                    planksTopUV, planksTopUV, planksSideUV, planksSideUV, oakCapUV, oakCapUV,
                    aoScale = 1.0f
                )
                // Central meeting latch stile
                addScaledBox(
                    list, scale,
                    -0.14f, -0.34f, -0.11f, 0.14f, 0.40f, 0.11f,
                    planksTopUV, planksTopUV, planksPostUV, planksPostUV, planksPostUV, planksPostUV,
                    aoScale = 1.06f
                )
            }

            BlockType.STONE_BUTTON -> {
                val stoneTopUV = TextureAtlas.getTileSubUV(BlockType.STONE.topTex, 4, 5, 8, 6)
                val stoneSideUV = TextureAtlas.getTileSubUV(BlockType.STONE.topTex, 4, 6, 8, 4)
                addScaledBox(
                    list, scale,
                    -0.46f, -0.22f, -0.32f, 0.46f, 0.22f, 0.32f,
                    stoneTopUV, stoneTopUV, stoneSideUV, stoneSideUV, stoneSideUV, stoneSideUV,
                    aoScale = 1.0f
                )
            }

            BlockType.PRESSURE_PLATE -> {
                val topUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 1, 1, 14, 14)
                val sideUV = TextureAtlas.getTileSubUV(BlockType.WOOD_PLANKS.topTex, 1, 0, 14, 2)
                addScaledBox(
                    list, scale,
                    -0.68f, -0.12f, -0.68f, 0.68f, 0.12f, 0.68f,
                    topUV, topUV, sideUV, sideUV, sideUV, sideUV,
                    aoScale = 1.0f
                )
            }

            BlockType.REPEATER -> {
                val repTopUV = TextureAtlas.getTileUV(TextureAtlas.TILE_REPEATER_TOP_ON)
                val repSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_REPEATER_SIDE, 0, 12, 16, 4)
                val repBotUV = TextureAtlas.getTileUV(BlockType.STONE.topTex)
                val torchShaftUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_TORCH_REDSTONE_ON, 6, 4, 4, 10)
                val torchHeadUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_TORCH_REDSTONE_ON, 6, 0, 4, 4)
                // 3D Stone Repeater Slab
                addScaledBox(
                    list, scale,
                    -0.64f, -0.24f, -0.64f, 0.64f, -0.06f, 0.64f,
                    repTopUV, repBotUV, repSideUV, repSideUV, repSideUV, repSideUV,
                    aoScale = 1.0f
                )
                // Front & Rear 3D Redstone Torches rising from the slab
                for (tz in floatArrayOf(0.36f, -0.22f)) {
                    addScaledBox(
                        list, scale,
                        -0.09f, -0.06f, tz - 0.09f, 0.09f, 0.22f, tz + 0.09f,
                        torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV, torchShaftUV,
                        aoScale = 0.96f
                    )
                    addScaledBox(
                        list, scale,
                        -0.11f, 0.22f, tz - 0.11f, 0.11f, 0.38f, tz + 0.11f,
                        torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV, torchHeadUV,
                        aoScale = 1.18f
                    )
                }
            }

            BlockType.CHEST -> {
                val topUV = TextureAtlas.getTileUV(BlockType.CHEST.topTex)
                val sideBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 6, 16, 10)
                val frontBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 6, 16, 10)
                val sideLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 0, 16, 5)
                val frontLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 0, 16, 5)
                val latchUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 6, 4, 4, 4)

                // Inset 14x10x14 base + 14x4x14 lid
                addScaledBox(
                    list, scale,
                    -0.48f, -0.50f, -0.48f, 0.48f, 0.18f, 0.48f,
                    topUV, topUV, frontBaseUV, sideBaseUV, sideBaseUV, sideBaseUV,
                    aoScale = 1.0f
                )
                addScaledBox(
                    list, scale,
                    -0.48f, 0.18f, -0.48f, 0.48f, 0.46f, 0.48f,
                    topUV, topUV, frontLidUV, sideLidUV, sideLidUV, sideLidUV,
                    aoScale = 1.04f
                )
                // Protruding 3D silver clasp
                addScaledBox(
                    list, scale,
                    -0.08f, -0.02f, 0.48f, 0.08f, 0.25f, 0.56f,
                    latchUV, latchUV, latchUV, latchUV, latchUV, latchUV,
                    aoScale = 1.12f
                )
            }

            else -> {
                val sideUV = TextureAtlas.getTileUV(block.sideTex)
                addScaledBox(
                    list, scale,
                    -0.55f, -0.55f, -0.55f, 0.55f, 0.55f, 0.55f,
                    TextureAtlas.getTileUV(block.topTex),
                    TextureAtlas.getTileUV(block.bottomTex),
                    TextureAtlas.getTileUV(block.frontTex),
                    sideUV, sideUV, sideUV,
                    aoScale = 1.0f
                )
            }
        }

        val vertexCount = list.size / Chunk.ENTITY_FLOATS_PER_VERTEX
        val buf = ByteBuffer.allocateDirect(list.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (f in list) buf.put(f)
        buf.position(0)
        return MeshData(buf, vertexCount)
    }

    private fun addScaledBox(
        list: ArrayList<Float>,
        s: Float,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        topUV: FloatArray,
        botUV: FloatArray,
        frontUV: FloatArray,
        backUV: FloatArray,
        eastUV: FloatArray,
        westUV: FloatArray,
        aoScale: Float
    ) {
        val ax0 = x0 * s; val ay0 = y0 * s; val az0 = z0 * s
        val ax1 = x1 * s; val ay1 = y1 * s; val az1 = z1 * s

        // Top (+Y)
        addQuad(list, ax0, ay1, az0, ax1, ay1, az0, ax1, ay1, az1, ax0, ay1, az1, 0f, 1f, 0f, topUV, (1.0f * aoScale).coerceAtMost(1.25f))
        // Bottom (-Y)
        addQuad(list, ax0, ay0, az1, ax1, ay0, az1, ax1, ay0, az0, ax0, ay0, az0, 0f, -1f, 0f, botUV, (0.58f * aoScale).coerceAtMost(1.25f))
        // Front (+Z)
        addQuad(list, ax1, ay1, az1, ax0, ay1, az1, ax0, ay0, az1, ax1, ay0, az1, 0f, 0f, 1f, frontUV, (0.94f * aoScale).coerceAtMost(1.25f))
        // Back (-Z)
        addQuad(list, ax0, ay1, az0, ax1, ay1, az0, ax1, ay0, az0, ax0, ay0, az0, 0f, 0f, -1f, backUV, (0.84f * aoScale).coerceAtMost(1.25f))
        // East (+X)
        addQuad(list, ax1, ay1, az1, ax1, ay1, az0, ax1, ay0, az0, ax1, ay0, az1, 1f, 0f, 0f, eastUV, (0.78f * aoScale).coerceAtMost(1.25f))
        // West (-X)
        addQuad(list, ax0, ay1, az0, ax0, ay1, az1, ax0, ay0, az1, ax0, ay0, az0, -1f, 0f, 0f, westUV, (0.78f * aoScale).coerceAtMost(1.25f))
    }

    private fun addSlantedScaledBox(
        list: ArrayList<Float>,
        s: Float,
        bx: Float, by: Float, bz: Float,
        tx: Float, ty: Float, tz: Float,
        r: Float,
        topUV: FloatArray,
        botUV: FloatArray,
        sideUV: FloatArray,
        aoScale: Float
    ) {
        val abx = bx * s; val aby = by * s; val abz = bz * s
        val atx = tx * s; val aty = ty * s; val atz = tz * s
        val ar = r * s

        addQuad(list, atx - ar, aty, atz - ar, atx + ar, aty, atz - ar, atx + ar, aty, atz + ar, atx - ar, aty, atz + ar, 0f, 1f, 0f, topUV, aoScale)
        addQuad(list, abx - ar, aby, abz + ar, abx + ar, aby, abz + ar, abx + ar, aby, abz - ar, abx - ar, aby, abz - ar, 0f, -1f, 0f, botUV, aoScale * 0.62f)
        addQuad(list, atx + ar, aty, atz + ar, atx - ar, aty, atz + ar, abx - ar, aby, abz + ar, abx + ar, aby, abz + ar, 0f, 0f, 1f, sideUV, aoScale * 0.92f)
        addQuad(list, atx - ar, aty, atz - ar, atx + ar, aty, atz - ar, abx + ar, aby, abz - ar, abx - ar, aby, abz - ar, 0f, 0f, -1f, sideUV, aoScale * 0.86f)
        addQuad(list, atx + ar, aty, atz + ar, atx + ar, aty, atz - ar, abx + ar, aby, abz - ar, abx + ar, aby, abz + ar, 1f, 0f, 0f, sideUV, aoScale * 0.80f)
        addQuad(list, atx - ar, aty, atz - ar, atx - ar, aty, atz + ar, abx - ar, aby, abz + ar, abx - ar, aby, abz - ar, -1f, 0f, 0f, sideUV, aoScale * 0.80f)
    }

    private fun addQuad(
        list: ArrayList<Float>,
        tlX: Float, tlY: Float, tlZ: Float,
        trX: Float, trY: Float, trZ: Float,
        brX: Float, brY: Float, brZ: Float,
        blX: Float, blY: Float, blZ: Float,
        nx: Float, ny: Float, nz: Float,
        uv: FloatArray,
        ao: Float
    ) {
        val uMin = uv[0]
        val vMin = uv[1]
        val uMax = uv[2]
        val vMax = uv[3]

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao)
        addVertex(list, blX, blY, blZ, nx, ny, nz, uMin, vMax, ao)
        addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao)

        addVertex(list, tlX, tlY, tlZ, nx, ny, nz, uMin, vMin, ao)
        addVertex(list, brX, brY, brZ, nx, ny, nz, uMax, vMax, ao)
        addVertex(list, trX, trY, trZ, nx, ny, nz, uMax, vMin, ao)
    }

    private inline fun addVertex(
        list: ArrayList<Float>,
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
        ao: Float
    ) {
        list.add(x); list.add(y); list.add(z)
        list.add(nx); list.add(ny); list.add(nz)
        list.add(u); list.add(v); list.add(ao)
    }
}
