package com.example.game.engine

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/**
 * Renders smoothly animated 3D Redstone Pistons (sliding piston head, rod, and pushed/pulled blocks)
 * and smoothly hinged 3D Chests (14x10x14 base with dark oak interior + rotating lid & silver latch)
 * using VoxelShader lighting and block atlas UVs.
 */
class MechanismAndChestRenderer {

    private var chestBaseBuffer: FloatBuffer? = null
    private var chestBaseVertCount = 0
    private var chestLidBuffer: FloatBuffer? = null
    private var chestLidVertCount = 0

    private var pistonHeadWoodBuf: FloatBuffer? = null
    private var pistonHeadStickyBuf: FloatBuffer? = null
    private var pistonShaftBuf: FloatBuffer? = null

    private val movedBlockBuffers = ConcurrentHashMap<BlockType, Pair<FloatBuffer, Int>>()

    private val modelMatrix = FloatArray(16)
    private val partMatrix = FloatArray(16)
    private val worldPart = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    fun render(
        shader: VoxelShader,
        world: VoxelWorld,
        blockTextureId: Int,
        vpMatrix: FloatArray,
        camX: Float,
        camY: Float,
        camZ: Float,
        sunDir: FloatArray,
        sunColor: FloatArray,
        ambColor: FloatArray,
        skyIntensity: Float,
        fogColor: FloatArray,
        fogEnd: Float
    ) {
        val pistonAnims = world.redstoneEngine.getActivePistonAnimations()
        val chestAnims = world.containers.getAnimatingChests()
        if ((pistonAnims.isEmpty() && chestAnims.isEmpty()) || blockTextureId == 0) return

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uSunColorLoc, sunColor[0], sunColor[1], sunColor[2])
        GLES20.glUniform3f(shader.uAmbientColorLoc, ambColor[0], ambColor[1], ambColor[2])
        GLES20.glUniform3f(shader.uFogColorLoc, fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(shader.uFogStartLoc, fogEnd * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, fogEnd)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blockTextureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        if (chestAnims.isNotEmpty()) {
            ensureChestBuffers()
            for (anim in chestAnims) {
                renderAnimatedChest(shader, world, anim, vpMatrix, camX, camY, camZ, sunDir)
            }
        }

        if (pistonAnims.isNotEmpty()) {
            ensurePistonBuffers()
            for (anim in pistonAnims) {
                renderAnimatedPiston(shader, world, anim, vpMatrix, camX, camY, camZ, sunDir)
            }
        }
    }

    private fun renderAnimatedChest(
        shader: VoxelShader,
        world: VoxelWorld,
        anim: BlockContainerManager.ChestAnimState,
        vpMatrix: FloatArray,
        camX: Float,
        camY: Float,
        camZ: Float,
        sunDir: FloatArray
    ) {
        val baseBuf = chestBaseBuffer ?: return
        val lidBuf = chestLidBuffer ?: return
        val facing = world.redstoneEngine.getBlockFacing(anim.x, anim.y, anim.z)
        val yaw = facingYawY(facing)

        val skyL = maxOf(
            world.getSkyLight(anim.x, anim.y + 1, anim.z),
            world.getSkyLight(anim.x, anim.y, anim.z)
        ) / 15f
        val blkL = maxOf(
            world.getBlockLight(anim.x, anim.y + 1, anim.z),
            world.getBlockLight(anim.x, anim.y, anim.z)
        ) / 15f

        GLES20.glUniform3f(
            shader.uCameraPosLoc,
            camX - (anim.x + 0.5f),
            camY - (anim.y + 0.5f),
            camZ - (anim.z + 0.5f)
        )

        // Base stationary model centered around block center
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, anim.x + 0.5f, anim.y.toFloat(), anim.z + 0.5f)
        Matrix.rotateM(modelMatrix, 0, yaw, 0f, 1f, 0f)

        Matrix.setIdentityM(partMatrix, 0)
        drawBuffer(shader, vpMatrix, partMatrix, baseBuf, chestBaseVertCount, sunDir, skyL, blkL)

        // Hinged lid rotating upward around back-top seam (z = -7/16, y = 10/16)
        Matrix.setIdentityM(partMatrix, 0)
        Matrix.translateM(partMatrix, 0, 0f, 0.625f, -0.4375f)
        Matrix.rotateM(partMatrix, 0, -anim.angleDeg, 1f, 0f, 0f)
        drawBuffer(shader, vpMatrix, partMatrix, lidBuf, chestLidVertCount, sunDir, skyL, blkL)
    }

    private fun renderAnimatedPiston(
        shader: VoxelShader,
        world: VoxelWorld,
        anim: PistonAnimation,
        vpMatrix: FloatArray,
        camX: Float,
        camY: Float,
        camZ: Float,
        sunDir: FloatArray
    ) {
        val t = anim.progress.coerceIn(0f, 1f)
        val eased = 1f - (1f - t) * (1f - t)
        val f = anim.facing

        // 1. Piston Head + Extending Iron/Wood Shaft
        val headTravel = if (anim.extending) eased else (1f - eased)
        val hx = anim.px + 0.5f + f.dx * headTravel
        val hy = anim.py + 0.5f + f.dy * headTravel
        val hz = anim.pz + 0.5f + f.dz * headTravel

        val wx = floor(hx.toDouble()).toInt()
        val wy = floor(hy.toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
        val wz = floor(hz.toDouble()).toInt()
        val skyL = maxOf(world.getSkyLight(wx, wy, wz), world.getSkyLight(anim.px, (anim.py + 1).coerceAtMost(Chunk.HEIGHT - 1), anim.pz)) / 15f
        val blkL = maxOf(world.getBlockLight(wx, wy, wz), world.getBlockLight(anim.px, anim.py, anim.pz)) / 15f

        GLES20.glUniform3f(shader.uCameraPosLoc, camX - hx, camY - hy, camZ - hz)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, hx, hy, hz)
        applyFacingRotation(modelMatrix, f)

        val headBuf = if (anim.isSticky) pistonHeadStickyBuf else pistonHeadWoodBuf
        if (headBuf != null) {
            Matrix.setIdentityM(partMatrix, 0)
            drawBuffer(shader, vpMatrix, partMatrix, headBuf, 36, sunDir, skyL, blkL)
        }
        val shaftBuf = pistonShaftBuf
        if (shaftBuf != null && headTravel > 0.04f) {
            Matrix.setIdentityM(partMatrix, 0)
            drawBuffer(shader, vpMatrix, partMatrix, shaftBuf, 36, sunDir, skyL, blkL)
        }

        // 2. Smoothly Sliding Pushed / Pulled Blocks
        val blockOffset = if (anim.extending) -(1f - eased) else (1f - eased)
        for (m in anim.movedBlocks) {
            val bx = m.targetX + 0.5f + f.dx * blockOffset
            val by = m.targetY + 0.5f + f.dy * blockOffset
            val bz = m.targetZ + 0.5f + f.dz * blockOffset
            val bSky = maxOf(
                world.getSkyLight(m.targetX, (m.targetY + 1).coerceAtMost(Chunk.HEIGHT - 1), m.targetZ),
                world.getSkyLight(m.targetX, m.targetY, m.targetZ)
            ) / 15f
            val bBlk = world.getBlockLight(m.targetX, m.targetY, m.targetZ) / 15f
            val (buf, verts) = getOrBuildMovedBlockBuffer(m.block)

            GLES20.glUniform3f(shader.uCameraPosLoc, camX - bx, camY - by, camZ - bz)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            if (m.block == BlockType.FURNACE || m.block == BlockType.FURNACE_LIT || m.block == BlockType.CRAFTING_TABLE) {
                Matrix.rotateM(modelMatrix, 0, facingYawY(m.facing), 0f, 1f, 0f)
            }
            Matrix.setIdentityM(partMatrix, 0)
            drawBuffer(shader, vpMatrix, partMatrix, buf, verts, sunDir, bSky, bBlk)
        }
    }

    private fun facingYawY(facing: BlockFacing): Float = when (facing) {
        BlockFacing.NORTH -> 0f
        BlockFacing.EAST -> 90f
        BlockFacing.SOUTH -> 180f
        BlockFacing.WEST -> 270f
        else -> 0f
    }

    private fun applyFacingRotation(mat: FloatArray, facing: BlockFacing) {
        when (facing) {
            BlockFacing.NORTH -> Unit // +Z default
            BlockFacing.EAST -> Matrix.rotateM(mat, 0, 90f, 0f, 1f, 0f)
            BlockFacing.SOUTH -> Matrix.rotateM(mat, 0, 180f, 0f, 1f, 0f)
            BlockFacing.WEST -> Matrix.rotateM(mat, 0, 270f, 0f, 1f, 0f)
            BlockFacing.UP -> Matrix.rotateM(mat, 0, -90f, 1f, 0f, 0f)
            BlockFacing.DOWN -> Matrix.rotateM(mat, 0, 90f, 1f, 0f, 0f)
        }
    }

    private fun ensureChestBuffers() {
        if (chestBaseBuffer != null && chestLidBuffer != null) return

        val topUV = TextureAtlas.getTileUV(BlockType.CHEST.topTex)
        val insideUV = TextureAtlas.getTileSubUV(BlockType.CHEST.topTex, 3, 3, 10, 10)
        val sideBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 6, 16, 10)
        val frontBaseUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 6, 16, 10)
        val sideLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.sideTex, 0, 0, 16, 5)
        val frontLidUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 0, 0, 16, 5)
        val latchUV = TextureAtlas.getTileSubUV(BlockType.CHEST.frontTex, 6, 4, 4, 4)

        val baseList = ArrayList<Float>(12 * 6 * Chunk.ENTITY_FLOATS_PER_VERTEX)
        // Outer base body (14x10x14 anchored at y=0..0.625, z=-7/16..7/16)
        addBox(
            baseList,
            -0.4375f, 0f, -0.4375f,
            0.4375f, 0.625f, 0.4375f,
            topUV, topUV, frontBaseUV, sideBaseUV, sideBaseUV, sideBaseUV,
            topAo = 0.85f
        )
        // Dark interior well top cap slightly inset at y = 0.626 so looking into open chest shows recessed wood
        addQuad(
            baseList,
            -0.375f, 0.626f, -0.375f,
            0.375f, 0.626f, -0.375f,
            0.375f, 0.626f, 0.375f,
            -0.375f, 0.626f, 0.375f,
            0f, 1f, 0f, insideUV, 0.38f
        )
        chestBaseVertCount = baseList.size / Chunk.ENTITY_FLOATS_PER_VERTEX
        chestBaseBuffer = toFloatBuffer(baseList)

        val lidList = ArrayList<Float>(16 * 6 * Chunk.ENTITY_FLOATS_PER_VERTEX)
        // Hinged lid centered relative to back hinge (0, 0.625, -0.4375) -> spans z: 0..0.875, y: 0..0.25
        addBox(
            lidList,
            -0.4375f, 0f, 0f,
            0.4375f, 0.25f, 0.875f,
            topUV, topUV, frontLidUV, sideLidUV, sideLidUV, sideLidUV,
            topAo = 1.04f
        )
        // Protruding 3D metallic clasp attached to front of lid
        addBox(
            lidList,
            -0.0625f, -0.1875f, 0.875f,
            0.0625f, 0.0625f, 0.9375f,
            latchUV, latchUV, latchUV, latchUV, latchUV, latchUV,
            topAo = 1.12f
        )
        chestLidVertCount = lidList.size / Chunk.ENTITY_FLOATS_PER_VERTEX
        chestLidBuffer = toFloatBuffer(lidList)
    }

    private fun ensurePistonBuffers() {
        if (pistonHeadWoodBuf == null) {
            pistonHeadWoodBuf = buildPistonHeadBuffer(sticky = false)
        }
        if (pistonHeadStickyBuf == null) {
            pistonHeadStickyBuf = buildPistonHeadBuffer(sticky = true)
        }
        if (pistonShaftBuf == null) {
            val list = ArrayList<Float>(36 * Chunk.ENTITY_FLOATS_PER_VERTEX)
            val shaftSideUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SHAFT, 6, 0, 4, 16)
            val shaftCapUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_SHAFT, 6, 0, 4, 4)
            addBox(
                list,
                -0.125f, -0.125f, -0.75f,
                0.125f, 0.125f, 0.25f,
                shaftSideUV, shaftSideUV, shaftCapUV, shaftCapUV, shaftSideUV, shaftSideUV,
                topAo = 0.95f
            )
            pistonShaftBuf = toFloatBuffer(list)
        }
    }

    private fun buildPistonHeadBuffer(sticky: Boolean): FloatBuffer {
        val list = ArrayList<Float>(36 * Chunk.ENTITY_FLOATS_PER_VERTEX)
        val frontUV = TextureAtlas.getTileUV(
            if (sticky) TextureAtlas.TILE_PISTON_TOP_STICKY else TextureAtlas.TILE_PISTON_TOP_WOOD
        )
        val backUV = TextureAtlas.getTileUV(TextureAtlas.TILE_PISTON_TOP_WOOD)
        val rimUV = TextureAtlas.getTileSubUV(TextureAtlas.TILE_PISTON_HEAD_RIM, 0, 0, 16, 4)
        addBox(
            list,
            -0.5f, -0.5f, 0.25f,
            0.5f, 0.5f, 0.5f,
            rimUV, rimUV, frontUV, backUV, rimUV, rimUV,
            topAo = 1.0f
        )
        return toFloatBuffer(list)
    }

    private fun getOrBuildMovedBlockBuffer(type: BlockType): Pair<FloatBuffer, Int> {
        return movedBlockBuffers.getOrPut(type) {
            val list = ArrayList<Float>(36 * Chunk.ENTITY_FLOATS_PER_VERTEX)
            val topUV = TextureAtlas.getTileUV(type.topTex)
            val botUV = TextureAtlas.getTileUV(type.bottomTex)
            val frontUV = TextureAtlas.getTileUV(type.frontTex)
            val sideUV = TextureAtlas.getTileUV(type.sideTex)
            addBox(
                list,
                -0.5f, -0.5f, -0.5f,
                0.5f, 0.5f, 0.5f,
                topUV, botUV, frontUV, sideUV, sideUV, sideUV,
                topAo = 1.0f
            )
            toFloatBuffer(list) to (list.size / Chunk.ENTITY_FLOATS_PER_VERTEX)
        }
    }

    private fun drawBuffer(
        shader: VoxelShader,
        vpMatrix: FloatArray,
        localMatrix: FloatArray,
        buffer: FloatBuffer,
        vertexCount: Int,
        sunDir: FloatArray,
        skyL: Float,
        blkL: Float
    ) {
        Matrix.multiplyMM(worldPart, 0, modelMatrix, 0, localMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, worldPart, 0)
        GLES20.glUniformMatrix4fv(shader.uMVPMatrixLoc, 1, false, mvpMatrix, 0)

        val lSunX = worldPart[0] * sunDir[0] + worldPart[1] * sunDir[1] + worldPart[2] * sunDir[2]
        val lSunY = worldPart[4] * sunDir[0] + worldPart[5] * sunDir[1] + worldPart[6] * sunDir[2]
        val lSunZ = worldPart[8] * sunDir[0] + worldPart[9] * sunDir[1] + worldPart[10] * sunDir[2]
        GLES20.glUniform3f(shader.uSunDirLoc, lSunX, lSunY, lSunZ)

        val stride = Chunk.ENTITY_FLOATS_PER_VERTEX * 4
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(shader.aPositionLoc)
        GLES20.glVertexAttribPointer(shader.aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(shader.aNormalLoc)
        GLES20.glVertexAttribPointer(shader.aNormalLoc, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(6)
        GLES20.glEnableVertexAttribArray(shader.aTexCoordLoc)
        GLES20.glVertexAttribPointer(shader.aTexCoordLoc, 2, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(8)
        GLES20.glEnableVertexAttribArray(shader.aAOLoc)
        GLES20.glVertexAttribPointer(shader.aAOLoc, 1, GLES20.GL_FLOAT, false, stride, buffer)

        if (shader.aLightLoc >= 0) {
            GLES20.glDisableVertexAttribArray(shader.aLightLoc)
            GLES20.glVertexAttrib2f(shader.aLightLoc, skyL, blkL)
        }

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(shader.aPositionLoc)
        GLES20.glDisableVertexAttribArray(shader.aNormalLoc)
        GLES20.glDisableVertexAttribArray(shader.aTexCoordLoc)
        GLES20.glDisableVertexAttribArray(shader.aAOLoc)
    }

    private fun toFloatBuffer(list: ArrayList<Float>): FloatBuffer {
        val buf = ByteBuffer.allocateDirect(list.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (f in list) buf.put(f)
        buf.position(0)
        return buf
    }

    private fun addBox(
        list: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        topUV: FloatArray,
        bottomUV: FloatArray,
        northUV: FloatArray,
        southUV: FloatArray,
        eastUV: FloatArray,
        westUV: FloatArray,
        topAo: Float = 1.0f
    ) {
        addQuad(list, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0f, 1f, 0f, topUV, topAo)
        addQuad(list, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0f, -1f, 0f, bottomUV, topAo * 0.58f)
        addQuad(list, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0f, 0f, 1f, northUV, topAo * 0.86f)
        addQuad(list, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0f, 0f, -1f, southUV, topAo * 0.86f)
        addQuad(list, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 1f, 0f, 0f, eastUV, topAo * 0.72f)
        addQuad(list, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, -1f, 0f, 0f, westUV, topAo * 0.72f)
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

    private fun addVertex(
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
