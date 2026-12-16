package com.example.game.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Generates solid, extruded 3D pixel-voxel meshes for 16x16 flat items (swords, pickaxes,
 * food, ingots, redstone, doors, fences, torches) matching Minecraft's held and dropped item look.
 * Uses Chunk.ENTITY_FLOATS_PER_VERTEX (9 floats/vertex: pos3, normal3, uv2, ao1).
 */
object ExtrudedItemMesh {

    data class MeshData(
        val buffer: FloatBuffer,
        val vertexCount: Int
    )

    private val cache = ConcurrentHashMap<String, MeshData>()

    fun getOrBuild(
        tileIndex: Int,
        halfExtent: Float,
        halfDepth: Float
    ): MeshData {
        val key = "$tileIndex:$halfExtent:$halfDepth"
        cache[key]?.let { return it }
        return build(tileIndex, halfExtent, halfDepth).also {
            cache[key] = it
        }
    }

    fun build(
        tileIndex: Int,
        halfExtent: Float,
        halfDepth: Float
    ): MeshData {
        val pixels = TextureAtlas.getTilePixels(tileIndex)
        val size = TextureAtlas.TILE_PIXELS
        val cell = (halfExtent * 2.0f) / size.toFloat()

        fun isOpaque(px: Int, py: Int): Boolean {
            if (px !in 0 until size || py !in 0 until size) return false
            return (pixels[py * size + px] ushr 24) >= 128
        }

        // Pre-size array cleanly (~100..600 quads -> ~600..3600 vertices)
        val list = ArrayList<Float>(1600 * Chunk.ENTITY_FLOATS_PER_VERTEX)

        for (py in 0 until size) {
            val yTop = halfExtent - py * cell
            val yBot = halfExtent - (py + 1) * cell

            for (px in 0 until size) {
                if (!isOpaque(px, py)) continue

                val x0 = -halfExtent + px * cell
                val x1 = -halfExtent + (px + 1) * cell
                val uv = TextureAtlas.getTilePixelUV(tileIndex, px, py)

                // Front (+Z)
                addQuad(
                    list,
                    x0, yTop, halfDepth,
                    x1, yTop, halfDepth,
                    x1, yBot, halfDepth,
                    x0, yBot, halfDepth,
                    0f, 0f, 1f, uv, 1.0f
                )

                // Back (-Z)
                addQuad(
                    list,
                    x1, yTop, -halfDepth,
                    x0, yTop, -halfDepth,
                    x0, yBot, -halfDepth,
                    x1, yBot, -halfDepth,
                    0f, 0f, -1f, uv, 0.90f
                )

                // Exposed Left edge (-X)
                if (!isOpaque(px - 1, py)) {
                    addQuad(
                        list,
                        x0, yTop, -halfDepth,
                        x0, yTop, halfDepth,
                        x0, yBot, halfDepth,
                        x0, yBot, -halfDepth,
                        -1f, 0f, 0f, uv, 0.78f
                    )
                }

                // Exposed Right edge (+X)
                if (!isOpaque(px + 1, py)) {
                    addQuad(
                        list,
                        x1, yTop, halfDepth,
                        x1, yTop, -halfDepth,
                        x1, yBot, -halfDepth,
                        x1, yBot, halfDepth,
                        1f, 0f, 0f, uv, 0.80f
                    )
                }

                // Exposed Top edge (+Y)
                if (!isOpaque(px, py - 1)) {
                    addQuad(
                        list,
                        x0, yTop, -halfDepth,
                        x1, yTop, -halfDepth,
                        x1, yTop, halfDepth,
                        x0, yTop, halfDepth,
                        0f, 1f, 0f, uv, 0.94f
                    )
                }

                // Exposed Bottom edge (-Y)
                if (!isOpaque(px, py + 1)) {
                    addQuad(
                        list,
                        x0, yBot, halfDepth,
                        x1, yBot, halfDepth,
                        x1, yBot, -halfDepth,
                        x0, yBot, -halfDepth,
                        0f, -1f, 0f, uv, 0.68f
                    )
                }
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
        list.add(x)
        list.add(y)
        list.add(z)
        list.add(nx)
        list.add(ny)
        list.add(nz)
        list.add(u)
        list.add(v)
        list.add(ao)
    }
}
