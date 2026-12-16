package com.example.game.engine

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.floor
import kotlin.math.sin

/**
 * Renders 3D Minecraft Cow mobs (Head + Horns + Torso + Udder + 4 Legs) with
 * 64x64 CowSkin texturing, quadruped walk animation, head grazing pitch, red hurt flash,
 * and death fall animation, plus 3D dropped item entities (Steak) with spin & hover bob.
 */
class CowModelRenderer {

    companion object {
        // 16 skin pixels = 1.0 block (Minecraft Cow proportions: torso 12x10x18, legs 12px tall)
        private const val P = 0.0625f
        private const val DEATH_ANIM_DURATION = 0.34f
    }

    private val modelMatrix = FloatArray(16)
    private val partMatrix = FloatArray(16)
    private val worldPart = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var torsoBuffer: FloatBuffer? = null
    private var headBuffer: FloatBuffer? = null
    private var hornBuffer: FloatBuffer? = null
    private var udderBuffer: FloatBuffer? = null
    private var legBuffer: FloatBuffer? = null

    private val itemBuffers = HashMap<BlockType, Pair<FloatBuffer, Int>>()
    private var primedTntBuffer: FloatBuffer? = null

    fun renderCows(
        shader: VoxelShader,
        world: VoxelWorld,
        cowTextureId: Int,
        cows: List<CowEntity>,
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
        if (cows.isEmpty() || cowTextureId == 0) return
        ensureCowBuffers()

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(shader.uFogStartLoc, fogEnd * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, fogEnd)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cowTextureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        for (cow in cows) {
            val isHurt = cow.hurtTimer > 0f || cow.deathTimer >= 0f
            val wx = floor(cow.posX.toDouble()).toInt()
            val wy = (floor(cow.posY.toDouble()).toInt() + 1).coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(cow.posZ.toDouble()).toInt()
            val skyL = if (isHurt) 1.0f else world.getSkyLight(wx, wy, wz) / 15f
            val blkL = if (isHurt) 0.0f else world.getBlockLight(wx, wy, wz) / 15f

            if (isHurt) {
                // Classic Minecraft bright red hurt/death tint
                GLES20.glUniform3f(shader.uSunColorLoc, 0.42f, 0.05f, 0.05f)
                GLES20.glUniform3f(shader.uAmbientColorLoc, 1.32f, 0.24f, 0.24f)
            } else {
                GLES20.glUniform3f(shader.uSunColorLoc, sunColor[0], sunColor[1], sunColor[2])
                GLES20.glUniform3f(shader.uAmbientColorLoc, ambColor[0], ambColor[1], ambColor[2])
            }

            // Approximate camera distance relative to cow origin for accurate world fog
            GLES20.glUniform3f(
                shader.uCameraPosLoc,
                camX - cow.posX,
                camY - cow.posY,
                camZ - cow.posZ
            )

            // Base transform at cow's feet facing cow.yaw (+Z when yaw = 0)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cow.posX, cow.posY, cow.posZ)
            if (cow.deathTimer >= 0f) {
                val t = (cow.deathTimer / DEATH_ANIM_DURATION).coerceIn(0f, 1f)
                val fallAngle = t * t * 90f
                Matrix.rotateM(modelMatrix, 0, fallAngle, 0f, 0f, 1f)
            }
            Matrix.rotateM(modelMatrix, 0, -cow.yaw, 0f, 1f, 0f)

            val legSwing = sin(cow.walkCycle) * 38f * cow.walkBlend

            // 1. Torso (12w x 10h x 18l) centered at y = 17*P
            torsoBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 17f * P, 0f)
                drawBuffer(shader, vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
            }

            // 2. Udder beneath rear belly
            udderBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 11.4f * P, -5.5f * P)
                drawBuffer(shader, vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
            }

            // 3. Head + Left/Right Horns (neck pivot at y = 19*P, z = 9*P)
            headBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 19f * P, 9f * P)
                Matrix.rotateM(partMatrix, 0, -cow.headPitch, 1f, 0f, 0f)
                Matrix.translateM(partMatrix, 0, 0f, 1f * P, 3f * P)
                drawBuffer(shader, vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)

                hornBuffer?.let { hBuf ->
                    val hornOffsets = arrayOf(-3.8f * P, 3.8f * P)
                    for (hxOff in hornOffsets) {
                        val hornMatrix = FloatArray(16)
                        System.arraycopy(partMatrix, 0, hornMatrix, 0, 16)
                        Matrix.translateM(hornMatrix, 0, hxOff, 5.2f * P, 1.8f * P)
                        drawBuffer(shader, vpMatrix, hornMatrix, hBuf, 36, sunDir, skyL, blkL)
                    }
                }
            }

            // 4. Four Legs (hip pivot at y = 12*P, center offset -6*P -> hooves at y = 0)
            legBuffer?.let { buf ->
                drawLeg(shader, vpMatrix, buf, sunDir, x = 4f * P, z = 7f * P, swingDeg = legSwing, skyL, blkL)
                drawLeg(shader, vpMatrix, buf, sunDir, x = -4f * P, z = 7f * P, swingDeg = -legSwing, skyL, blkL)
                drawLeg(shader, vpMatrix, buf, sunDir, x = 4f * P, z = -7f * P, swingDeg = -legSwing, skyL, blkL)
                drawLeg(shader, vpMatrix, buf, sunDir, x = -4f * P, z = -7f * P, swingDeg = legSwing, skyL, blkL)
            }
        }
    }

    private fun drawLeg(
        shader: VoxelShader,
        vpMatrix: FloatArray,
        buffer: FloatBuffer,
        sunDir: FloatArray,
        x: Float,
        z: Float,
        swingDeg: Float,
        skyL: Float,
        blkL: Float
    ) {
        Matrix.setIdentityM(partMatrix, 0)
        Matrix.translateM(partMatrix, 0, x, 12f * P, z)
        Matrix.rotateM(partMatrix, 0, swingDeg, 1f, 0f, 0f)
        Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
        drawBuffer(shader, vpMatrix, partMatrix, buffer, 36, sunDir, skyL, blkL)
    }

    fun renderDroppedItems(
        shader: VoxelShader,
        world: VoxelWorld,
        blockTextureId: Int,
        items: List<DroppedItem>,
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
        if (items.isEmpty() || blockTextureId == 0) return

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

        for (item in items) {
            val (buf, vertCount) = itemBuffers.getOrPut(item.type) { buildItemDropBuffer(item.type) }
            val bobOffset = sin(item.bobPhase) * 0.065f + if (item.type.isFlatItemIcon) 0.28f else 0.20f

            val wx = floor(item.posX.toDouble()).toInt()
            val wy = floor((item.posY + 0.25f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(item.posZ.toDouble()).toInt()
            val skyL = world.getSkyLight(wx, wy, wz) / 15f
            val blkL = world.getBlockLight(wx, wy, wz) / 15f

            GLES20.glUniform3f(
                shader.uCameraPosLoc,
                camX - item.posX,
                camY - item.posY,
                camZ - item.posZ
            )

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, item.posX, item.posY + bobOffset, item.posZ)
            Matrix.rotateM(modelMatrix, 0, item.rotYaw, 0f, 1f, 0f)

            Matrix.setIdentityM(partMatrix, 0)
            drawBuffer(shader, vpMatrix, partMatrix, buf, vertCount, sunDir, skyL, blkL)
        }
    }

    fun renderPrimedTnts(
        shader: VoxelShader,
        world: VoxelWorld,
        blockTextureId: Int,
        tnts: List<PrimedTntEntity>,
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
        if (tnts.isEmpty() || blockTextureId == 0) return
        val buf = primedTntBuffer ?: buildBoxUV(
            hx = 0.5f, hy = 0.5f, hz = 0.5f,
            topUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_TOP),
            bottomUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_BOTTOM),
            frontUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            backUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            eastUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            westUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE)
        ).also { primedTntBuffer = it }

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(shader.uFogStartLoc, fogEnd * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, fogEnd)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blockTextureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        for (tnt in tnts) {
            val blinkSpeed = if (tnt.fuseSec < 1.0f) 14f else 6f
            val isWhiteFlash = (tnt.fuseSec * blinkSpeed).toInt() % 2 == 0
            val wx = floor(tnt.posX.toDouble()).toInt()
            val wy = floor((tnt.posY + 0.5f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(tnt.posZ.toDouble()).toInt()
            val skyL = if (isWhiteFlash) 1.0f else world.getSkyLight(wx, wy, wz) / 15f
            val blkL = if (isWhiteFlash) 1.0f else world.getBlockLight(wx, wy, wz) / 15f

            if (isWhiteFlash) {
                GLES20.glUniform3f(shader.uSunColorLoc, 1.8f, 1.8f, 1.8f)
                GLES20.glUniform3f(shader.uAmbientColorLoc, 2.2f, 2.2f, 2.2f)
            } else {
                GLES20.glUniform3f(shader.uSunColorLoc, sunColor[0], sunColor[1], sunColor[2])
                GLES20.glUniform3f(shader.uAmbientColorLoc, ambColor[0], ambColor[1], ambColor[2])
            }

            GLES20.glUniform3f(shader.uCameraPosLoc, camX - tnt.posX, camY - tnt.posY, camZ - tnt.posZ)

            val swell = if (tnt.fuseSec < 0.35f) 1.0f + (0.35f - tnt.fuseSec) * 0.7f else 1.0f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tnt.posX, tnt.posY + 0.5f * swell, tnt.posZ)
            Matrix.scaleM(modelMatrix, 0, swell, swell, swell)

            Matrix.setIdentityM(partMatrix, 0)
            drawBuffer(shader, vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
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

    fun renderCowsVulkan(
        world: VoxelWorld,
        cows: List<CowEntity>,
        vpMatrix: FloatArray,
        camX: Float, camY: Float, camZ: Float,
        sunDir: FloatArray, sunColor: FloatArray, ambColor: FloatArray,
        skyIntensity: Float, fogColor: FloatArray, fogEnd: Float
    ) {
        if (cows.isEmpty()) return
        ensureCowBuffers()

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_OPAQUE)
        VulkanBridge.bindTexture(VulkanBridge.TEX_COW)

        for (cow in cows) {
            val isHurt = cow.hurtTimer > 0f || cow.deathTimer >= 0f
            val wx = floor(cow.posX.toDouble()).toInt()
            val wy = (floor(cow.posY.toDouble()).toInt() + 1).coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(cow.posZ.toDouble()).toInt()
            val skyL = if (isHurt) 1.0f else world.getSkyLight(wx, wy, wz) / 15f
            val blkL = if (isHurt) 0.0f else world.getBlockLight(wx, wy, wz) / 15f

            val sR = if (isHurt) 0.42f else sunColor[0]
            val sG = if (isHurt) 0.05f else sunColor[1]
            val sB = if (isHurt) 0.05f else sunColor[2]
            val aR = if (isHurt) 1.32f else ambColor[0]
            val aG = if (isHurt) 0.24f else ambColor[1]
            val aB = if (isHurt) 0.24f else ambColor[2]

            VulkanBridge.pushSceneUBO(
                camX - cow.posX, camY - cow.posY, camZ - cow.posZ, skyIntensity,
                sR, sG, sB, fogEnd * 0.4f,
                aR, aG, aB, fogEnd,
                fogColor[0], fogColor[1], fogColor[2], 1.0f
            )

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cow.posX, cow.posY, cow.posZ)
            if (cow.deathTimer >= 0f) {
                val t = (cow.deathTimer / DEATH_ANIM_DURATION).coerceIn(0f, 1f)
                val fallAngle = t * t * 90f
                Matrix.rotateM(modelMatrix, 0, fallAngle, 0f, 0f, 1f)
            }
            Matrix.rotateM(modelMatrix, 0, -cow.yaw, 0f, 1f, 0f)

            val legSwing = sin(cow.walkCycle) * 38f * cow.walkBlend

            torsoBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 17f * P, 0f)
                drawBufferVulkan(vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
            }
            udderBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 11.4f * P, -5.5f * P)
                drawBufferVulkan(vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
            }
            headBuffer?.let { buf ->
                Matrix.setIdentityM(partMatrix, 0)
                Matrix.translateM(partMatrix, 0, 0f, 19f * P, 9f * P)
                Matrix.rotateM(partMatrix, 0, -cow.headPitch, 1f, 0f, 0f)
                Matrix.translateM(partMatrix, 0, 0f, 1f * P, 3f * P)
                drawBufferVulkan(vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)

                hornBuffer?.let { hBuf ->
                    val hornOffsets = arrayOf(-3.8f * P, 3.8f * P)
                    for (hxOff in hornOffsets) {
                        val hornMatrix = FloatArray(16)
                        System.arraycopy(partMatrix, 0, hornMatrix, 0, 16)
                        Matrix.translateM(hornMatrix, 0, hxOff, 5.2f * P, 1.8f * P)
                        drawBufferVulkan(vpMatrix, hornMatrix, hBuf, 36, sunDir, skyL, blkL)
                    }
                }
            }
            legBuffer?.let { buf ->
                drawLegVulkan(vpMatrix, buf, sunDir, x = 4f * P, z = 7f * P, swingDeg = legSwing, skyL, blkL)
                drawLegVulkan(vpMatrix, buf, sunDir, x = -4f * P, z = 7f * P, swingDeg = -legSwing, skyL, blkL)
                drawLegVulkan(vpMatrix, buf, sunDir, x = 4f * P, z = -7f * P, swingDeg = -legSwing, skyL, blkL)
                drawLegVulkan(vpMatrix, buf, sunDir, x = -4f * P, z = -7f * P, swingDeg = legSwing, skyL, blkL)
            }
        }
    }

    private fun drawLegVulkan(
        vpMatrix: FloatArray,
        buffer: FloatBuffer,
        sunDir: FloatArray,
        x: Float, z: Float, swingDeg: Float,
        skyL: Float, blkL: Float
    ) {
        Matrix.setIdentityM(partMatrix, 0)
        Matrix.translateM(partMatrix, 0, x, 12f * P, z)
        Matrix.rotateM(partMatrix, 0, swingDeg, 1f, 0f, 0f)
        Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
        drawBufferVulkan(vpMatrix, partMatrix, buffer, 36, sunDir, skyL, blkL)
    }

    fun renderDroppedItemsVulkan(
        world: VoxelWorld,
        items: List<DroppedItem>,
        vpMatrix: FloatArray,
        camX: Float, camY: Float, camZ: Float,
        sunDir: FloatArray, sunColor: FloatArray, ambColor: FloatArray,
        skyIntensity: Float, fogColor: FloatArray, fogEnd: Float
    ) {
        if (items.isEmpty()) return

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_OPAQUE)
        VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)

        for (item in items) {
            val (buf, vertCount) = itemBuffers.getOrPut(item.type) { buildItemDropBuffer(item.type) }
            val bobOffset = sin(item.bobPhase) * 0.065f + if (item.type.isFlatItemIcon) 0.28f else 0.20f

            val wx = floor(item.posX.toDouble()).toInt()
            val wy = floor((item.posY + 0.25f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(item.posZ.toDouble()).toInt()
            val skyL = world.getSkyLight(wx, wy, wz) / 15f
            val blkL = world.getBlockLight(wx, wy, wz) / 15f

            VulkanBridge.pushSceneUBO(
                camX - item.posX, camY - item.posY, camZ - item.posZ, skyIntensity,
                sunColor[0], sunColor[1], sunColor[2], fogEnd * 0.4f,
                ambColor[0], ambColor[1], ambColor[2], fogEnd,
                fogColor[0], fogColor[1], fogColor[2], 1.0f
            )

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, item.posX, item.posY + bobOffset, item.posZ)
            Matrix.rotateM(modelMatrix, 0, item.rotYaw, 0f, 1f, 0f)

            Matrix.setIdentityM(partMatrix, 0)
            drawBufferVulkan(vpMatrix, partMatrix, buf, vertCount, sunDir, skyL, blkL)
        }
    }

    fun renderPrimedTntsVulkan(
        world: VoxelWorld,
        tnts: List<PrimedTntEntity>,
        vpMatrix: FloatArray,
        camX: Float, camY: Float, camZ: Float,
        sunDir: FloatArray, sunColor: FloatArray, ambColor: FloatArray,
        skyIntensity: Float, fogColor: FloatArray, fogEnd: Float
    ) {
        if (tnts.isEmpty()) return
        val buf = primedTntBuffer ?: buildBoxUV(
            hx = 0.5f, hy = 0.5f, hz = 0.5f,
            topUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_TOP),
            bottomUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_BOTTOM),
            frontUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            backUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            eastUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE),
            westUV = TextureAtlas.getTileUV(TextureAtlas.TILE_TNT_SIDE)
        ).also { primedTntBuffer = it }

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_OPAQUE)
        VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)

        for (tnt in tnts) {
            val blinkSpeed = if (tnt.fuseSec < 1.0f) 14f else 6f
            val isWhiteFlash = (tnt.fuseSec * blinkSpeed).toInt() % 2 == 0
            val wx = floor(tnt.posX.toDouble()).toInt()
            val wy = floor((tnt.posY + 0.5f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
            val wz = floor(tnt.posZ.toDouble()).toInt()
            val skyL = if (isWhiteFlash) 1.0f else world.getSkyLight(wx, wy, wz) / 15f
            val blkL = if (isWhiteFlash) 1.0f else world.getBlockLight(wx, wy, wz) / 15f

            val sR = if (isWhiteFlash) 1.8f else sunColor[0]
            val sG = if (isWhiteFlash) 1.8f else sunColor[1]
            val sB = if (isWhiteFlash) 1.8f else sunColor[2]
            val aR = if (isWhiteFlash) 2.2f else ambColor[0]
            val aG = if (isWhiteFlash) 2.2f else ambColor[1]
            val aB = if (isWhiteFlash) 2.2f else ambColor[2]

            VulkanBridge.pushSceneUBO(
                camX - tnt.posX, camY - tnt.posY, camZ - tnt.posZ, skyIntensity,
                sR, sG, sB, fogEnd * 0.4f,
                aR, aG, aB, fogEnd,
                fogColor[0], fogColor[1], fogColor[2], 1.0f
            )

            val swell = if (tnt.fuseSec < 0.35f) 1.0f + (0.35f - tnt.fuseSec) * 0.7f else 1.0f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tnt.posX, tnt.posY + 0.5f * swell, tnt.posZ)
            Matrix.scaleM(modelMatrix, 0, swell, swell, swell)

            Matrix.setIdentityM(partMatrix, 0)
            drawBufferVulkan(vpMatrix, partMatrix, buf, 36, sunDir, skyL, blkL)
        }
    }

    private fun drawBufferVulkan(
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
        val lSunX = worldPart[0] * sunDir[0] + worldPart[1] * sunDir[1] + worldPart[2] * sunDir[2]
        val lSunY = worldPart[4] * sunDir[0] + worldPart[5] * sunDir[1] + worldPart[6] * sunDir[2]
        val lSunZ = worldPart[8] * sunDir[0] + worldPart[9] * sunDir[1] + worldPart[10] * sunDir[2]
        VulkanBridge.setPushConstants(
            mvpMatrix,
            lSunX, lSunY, lSunZ, 1.0f,
            skyL, blkL, 0f, 0f
        )
        VulkanBridge.drawDynamic(buffer, vertexCount * Chunk.ENTITY_FLOATS_PER_VERTEX, vertexCount)
    }

    private fun ensureCowBuffers() {
        if (torsoBuffer == null) {
            torsoBuffer = buildBoxUV(
                hx = 6f * P, hy = 5f * P, hz = 9f * P,
                topUV = CowSkin.uvRect(0, 16, 12, 18),
                bottomUV = CowSkin.uvRect(12, 16, 12, 18),
                frontUV = CowSkin.uvRect(0, 36, 12, 10),
                backUV = CowSkin.uvRect(12, 36, 12, 10),
                eastUV = CowSkin.uvRect(24, 16, 18, 10),
                westUV = CowSkin.uvRect(42, 16, 18, 10)
            )
        }
        if (headBuffer == null) {
            headBuffer = buildBoxUV(
                hx = 4f * P, hy = 4f * P, hz = 3f * P,
                topUV = CowSkin.uvRect(6, 0, 8, 6),
                bottomUV = CowSkin.uvRect(14, 0, 8, 6),
                frontUV = CowSkin.uvRect(6, 6, 8, 8),
                backUV = CowSkin.uvRect(20, 6, 8, 8),
                eastUV = CowSkin.uvRect(14, 6, 6, 8),
                westUV = CowSkin.uvRect(0, 6, 6, 8)
            )
        }
        if (hornBuffer == null) {
            val hUV = CowSkin.uvRect(28, 0, 4, 4)
            hornBuffer = buildBoxUV(
                hx = 0.8f * P, hy = 1.5f * P, hz = 0.8f * P,
                topUV = hUV, bottomUV = hUV, frontUV = hUV,
                backUV = hUV, eastUV = hUV, westUV = hUV
            )
        }
        if (udderBuffer == null) {
            val uUV = CowSkin.uvRect(32, 0, 6, 4)
            udderBuffer = buildBoxUV(
                hx = 2f * P, hy = 0.6f * P, hz = 3f * P,
                topUV = uUV, bottomUV = uUV, frontUV = uUV,
                backUV = uUV, eastUV = uUV, westUV = uUV
            )
        }
        if (legBuffer == null) {
            legBuffer = buildBoxUV(
                hx = 2f * P, hy = 6f * P, hz = 2f * P,
                topUV = CowSkin.uvRect(56, 0, 4, 4),
                bottomUV = CowSkin.uvRect(60, 0, 4, 4),
                frontUV = CowSkin.uvRect(44, 0, 4, 12),
                backUV = CowSkin.uvRect(52, 0, 4, 12),
                eastUV = CowSkin.uvRect(48, 0, 4, 12),
                westUV = CowSkin.uvRect(40, 0, 4, 12)
            )
        }
    }

    private fun buildItemDropBuffer(type: BlockType): Pair<FloatBuffer, Int> {
        if (!type.isFlatItemIcon) {
            val cubeBuf = buildBoxUV(
                hx = 0.145f, hy = 0.145f, hz = 0.145f,
                topUV = TextureAtlas.getTileUV(type.topTex),
                bottomUV = TextureAtlas.getTileUV(type.bottomTex),
                frontUV = TextureAtlas.getTileUV(type.frontTex),
                backUV = TextureAtlas.getTileUV(type.sideTex),
                eastUV = TextureAtlas.getTileUV(type.sideTex),
                westUV = TextureAtlas.getTileUV(type.sideTex)
            )
            return cubeBuf to 36
        }

        val mesh = ExtrudedItemMesh.getOrBuild(
            tileIndex = type.sideTex,
            halfExtent = 0.20f,
            halfDepth = 0.020f
        )
        return mesh.buffer to mesh.vertexCount
    }

    private fun buildBoxUV(
        hx: Float, hy: Float, hz: Float,
        topUV: FloatArray,
        bottomUV: FloatArray,
        frontUV: FloatArray,
        backUV: FloatArray,
        eastUV: FloatArray,
        westUV: FloatArray
    ): FloatBuffer {
        val list = ArrayList<Float>(36 * Chunk.ENTITY_FLOATS_PER_VERTEX)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, hy, hz, -hx, hy, hz, 0f, 1f, 0f, topUV, 1.0f)
        addQuad(list, -hx, -hy, hz, hx, -hy, hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, -1f, 0f, bottomUV, 0.62f)
        addQuad(list, hx, hy, hz, -hx, hy, hz, -hx, -hy, hz, hx, -hy, hz, 0f, 0f, 1f, frontUV, 0.96f)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, 0f, -1f, backUV, 0.86f)
        addQuad(list, hx, hy, hz, hx, hy, -hz, hx, -hy, -hz, hx, -hy, hz, 1f, 0f, 0f, eastUV, 0.84f)
        addQuad(list, -hx, hy, -hz, -hx, hy, hz, -hx, -hy, hz, -hx, -hy, -hz, -1f, 0f, 0f, westUV, 0.84f)

        val buf = ByteBuffer.allocateDirect(list.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (f in list) buf.put(f)
        buf.position(0)
        return buf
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
