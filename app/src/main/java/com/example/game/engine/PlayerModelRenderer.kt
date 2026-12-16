package com.example.game.engine

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders the authentic 3D Minecraft Steve character model (Head 8x8x8, Torso 8x12x4,
 * Arms 4x12x4, Legs 4x12x4) in Third Person Back and Third Person Front perspectives,
 * complete with classic 64x64 Steve skin mapping, walking animation, idle arm sway,
 * punch/mine swing, and held block in Steve's right hand.
 */
class PlayerModelRenderer {

    companion object {
        // Exact Minecraft player scale: 32 skin pixels = 1.80m -> 0.05625m per pixel
        private const val P = 1.8f / 32f
        private const val SWING_DURATION = 0.24f
    }

    private val modelMatrix = FloatArray(16)
    private val partMatrix = FloatArray(16)
    private val worldPart = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var headBuffer: FloatBuffer? = null
    private var torsoBuffer: FloatBuffer? = null
    private var rightArmBuffer: FloatBuffer? = null
    private var leftArmBuffer: FloatBuffer? = null
    private var legBuffer: FloatBuffer? = null

    private var heldBlockBuffer: FloatBuffer? = null
    private var heldBlockVertexCount: Int = 36
    private var lastHeldBlock: BlockType? = null

    private var walkCycle = 0f
    private var walkBlend = 0f
    private var idleTimer = 0f
    private var swingProgress = 1.0f

    fun triggerSwing() {
        swingProgress = 0.0f
    }

    fun update(deltaSec: Float, player: Player) {
        idleTimer += deltaSec
        val horizSpeedSq = player.velX * player.velX + player.velZ * player.velZ
        val isMoving = horizSpeedSq > 0.04f
        val targetBlend = if (isMoving) 1f else 0f
        walkBlend += (targetBlend - walkBlend) * (deltaSec * 10f).coerceIn(0f, 1f)
        if (walkBlend > 0.01f) {
            val speed = sqrt(horizSpeedSq).coerceIn(1f, 7f)
            walkCycle += deltaSec * speed * 1.9f
        }
        if (swingProgress < 1.0f) {
            swingProgress = (swingProgress + deltaSec / SWING_DURATION).coerceAtMost(1.0f)
        }
    }

    fun render(
        shader: VoxelShader,
        world: VoxelWorld,
        steveTextureId: Int,
        blockTextureId: Int,
        heldBlock: BlockType,
        vpMatrix: FloatArray,
        player: Player,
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
        ensureBuffers()

        val wx = floor(player.posX.toDouble()).toInt()
        val wy = floor((player.posY + 1.0f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
        val wz = floor(player.posZ.toDouble()).toInt()
        val skyL = world.getSkyLight(wx, wy, wz) / 15f
        val baseBlkL = world.getBlockLight(wx, wy, wz) / 15f
        val isHeldEmissive = heldBlock == BlockType.TORCH || heldBlock == BlockType.GLOWSTONE ||
            heldBlock == BlockType.REDSTONE_LAMP || heldBlock == BlockType.REDSTONE_LAMP_ON
        val blkL = if (isHeldEmissive) maxOf(baseBlkL, 0.85f) else baseBlkL

        val walkSwing = sin(walkCycle) * 42f * walkBlend
        val idleSway = (sin(idleTimer * 2.1f) * 2.2f + 2.5f) * (1f - walkBlend)
        val isSwinging = swingProgress < 1.0f
        val swingSin = if (isSwinging) sin(swingProgress * PI.toFloat()) else 0f
        val holdTilt = if (heldBlock != BlockType.AIR) -18f else 0f

        GLES20.glUseProgram(shader.programId)
        GLES20.glUniform3f(shader.uCameraPosLoc, camX, camY, camZ)
        GLES20.glUniform3f(shader.uSunDirLoc, sunDir[0], sunDir[1], sunDir[2])
        GLES20.glUniform3f(shader.uSunColorLoc, sunColor[0], sunColor[1], sunColor[2])
        GLES20.glUniform3f(shader.uAmbientColorLoc, ambColor[0], ambColor[1], ambColor[2])
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, fogColor[0], fogColor[1], fogColor[2])
        GLES20.glUniform1f(shader.uFogStartLoc, fogEnd * 0.4f)
        GLES20.glUniform1f(shader.uFogEndLoc, fogEnd)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, steveTextureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        // Base player transform at feet (posX, posY, posZ), facing player.yaw (+Z when yaw=0)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, player.posX, player.posY, player.posZ)
        Matrix.rotateM(modelMatrix, 0, -player.yaw, 0f, 1f, 0f)

        // 1. Torso (12*P to 24*P -> center 18*P)
        torsoBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 0f, 18f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        // 2. Head (pivot at neck 24*P, center +4*P above neck)
        headBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 0f, 24f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -player.pitch.coerceIn(-75f, 75f), 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, 4f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        // 3. Left Arm (+X = +6*P, shoulder pivot at y = 22*P, center offset -4*P)
        leftArmBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 6f * P, 22f * P, 0f)
            Matrix.rotateM(partMatrix, 0, walkSwing, 1f, 0f, 0f)
            Matrix.rotateM(partMatrix, 0, idleSway, 0f, 0f, 1f)
            Matrix.translateM(partMatrix, 0, 0f, -4f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        // 4. Right Arm (-X = -6*P, shoulder pivot at y = 22*P, center offset -4*P) + Held Block
        rightArmBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, -6f * P, 22f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -walkSwing - swingSin * 75f + holdTilt, 1f, 0f, 0f)
            Matrix.rotateM(partMatrix, 0, -idleSway + swingSin * 18f, 0f, 0f, 1f)
            Matrix.translateM(partMatrix, 0, 0f, -4f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)

            if (heldBlock != BlockType.AIR) {
                if (heldBlock != lastHeldBlock || heldBlockBuffer == null) {
                    lastHeldBlock = heldBlock
                    val mesh = buildHeldBlockBuffer(heldBlock)
                    heldBlockBuffer = mesh.first
                    heldBlockVertexCount = mesh.second
                }
                heldBlockBuffer?.let { blockBuf ->
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, blockTextureId)
                    if (heldBlock.isSword || heldBlock.isPickaxe) {
                        Matrix.translateM(partMatrix, 0, -0.01f, -6.2f * P, 4.2f * P)
                        Matrix.rotateM(partMatrix, 0, 52f, 1f, 0f, 0f)
                        Matrix.rotateM(partMatrix, 0, -88f, 0f, 1f, 0f)
                        Matrix.rotateM(partMatrix, 0, -15f, 0f, 0f, 1f)
                    } else {
                        Matrix.translateM(partMatrix, 0, -0.01f, -5.8f * P, 3.0f * P)
                        Matrix.rotateM(partMatrix, 0, 20f, 1f, 0f, 0f)
                        Matrix.rotateM(partMatrix, 0, -25f, 0f, 1f, 0f)
                    }
                    drawPart(shader, vpMatrix, partMatrix, blockBuf, sunDir, skyL, blkL, heldBlockVertexCount)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, steveTextureId)
                }
            }
        }

        // 5. Left & Right Legs (hip pivot at y = 12*P, center offset -6*P -> feet at y = 0)
        legBuffer?.let { buf ->
            // Left leg (+X = +2*P)
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 2f * P, 12f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -walkSwing, 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)

            // Right leg (-X = -2*P)
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, -2f * P, 12f * P, 0f)
            Matrix.rotateM(partMatrix, 0, walkSwing, 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
            drawPart(shader, vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }
    }

    private fun drawPart(
        shader: VoxelShader,
        vpMatrix: FloatArray,
        localMatrix: FloatArray,
        buffer: FloatBuffer,
        sunDir: FloatArray,
        skyL: Float,
        blkL: Float,
        vertexCount: Int = 36
    ) {
        Matrix.multiplyMM(worldPart, 0, modelMatrix, 0, localMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, worldPart, 0)
        GLES20.glUniformMatrix4fv(shader.uMVPMatrixLoc, 1, false, mvpMatrix, 0)

        // Transform world sun direction into this body part's local space (transpose of 3x3 rotation)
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

    fun renderVulkan(
        world: VoxelWorld,
        heldBlock: BlockType,
        vpMatrix: FloatArray,
        player: Player,
        camX: Float, camY: Float, camZ: Float,
        sunDir: FloatArray, sunColor: FloatArray, ambColor: FloatArray,
        skyIntensity: Float, fogColor: FloatArray, fogEnd: Float
    ) {
        ensureBuffers()

        val wx = floor(player.posX.toDouble()).toInt()
        val wy = floor((player.posY + 1.0f).toDouble()).toInt().coerceIn(0, Chunk.HEIGHT - 1)
        val wz = floor(player.posZ.toDouble()).toInt()
        val skyL = world.getSkyLight(wx, wy, wz) / 15f
        val baseBlkL = world.getBlockLight(wx, wy, wz) / 15f
        val isHeldEmissive = heldBlock == BlockType.TORCH || heldBlock == BlockType.GLOWSTONE ||
            heldBlock == BlockType.REDSTONE_LAMP || heldBlock == BlockType.REDSTONE_LAMP_ON
        val blkL = if (isHeldEmissive) maxOf(baseBlkL, 0.85f) else baseBlkL

        val walkSwing = sin(walkCycle) * 42f * walkBlend
        val idleSway = (sin(idleTimer * 2.1f) * 2.2f + 2.5f) * (1f - walkBlend)
        val isSwinging = swingProgress < 1.0f
        val swingSin = if (isSwinging) sin(swingProgress * PI.toFloat()) else 0f
        val holdTilt = if (heldBlock != BlockType.AIR) -18f else 0f

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_OPAQUE)
        VulkanBridge.bindTexture(VulkanBridge.TEX_STEVE)
        VulkanBridge.pushSceneUBO(
            camX - player.posX, camY - player.posY, camZ - player.posZ, skyIntensity,
            sunColor[0], sunColor[1], sunColor[2], fogEnd * 0.4f,
            ambColor[0], ambColor[1], ambColor[2], fogEnd,
            fogColor[0], fogColor[1], fogColor[2], 1.0f
        )

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, player.posX, player.posY, player.posZ)
        Matrix.rotateM(modelMatrix, 0, -player.yaw, 0f, 1f, 0f)

        torsoBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 0f, 18f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        headBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 0f, 24f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -player.pitch.coerceIn(-75f, 75f), 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, 4f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        leftArmBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 6f * P, 22f * P, 0f)
            Matrix.rotateM(partMatrix, 0, walkSwing, 1f, 0f, 0f)
            Matrix.rotateM(partMatrix, 0, idleSway, 0f, 0f, 1f)
            Matrix.translateM(partMatrix, 0, 0f, -4f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }

        rightArmBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, -6f * P, 22f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -walkSwing - swingSin * 75f + holdTilt, 1f, 0f, 0f)
            Matrix.rotateM(partMatrix, 0, -idleSway + swingSin * 18f, 0f, 0f, 1f)
            Matrix.translateM(partMatrix, 0, 0f, -4f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)

            if (heldBlock != BlockType.AIR) {
                if (heldBlock != lastHeldBlock || heldBlockBuffer == null) {
                    lastHeldBlock = heldBlock
                    val mesh = buildHeldBlockBuffer(heldBlock)
                    heldBlockBuffer = mesh.first
                    heldBlockVertexCount = mesh.second
                }
                heldBlockBuffer?.let { blockBuf ->
                    VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)
                    if (heldBlock.isSword || heldBlock.isPickaxe) {
                        Matrix.translateM(partMatrix, 0, -0.01f, -6.2f * P, 4.2f * P)
                        Matrix.rotateM(partMatrix, 0, 52f, 1f, 0f, 0f)
                        Matrix.rotateM(partMatrix, 0, -88f, 0f, 1f, 0f)
                        Matrix.rotateM(partMatrix, 0, -15f, 0f, 0f, 1f)
                    } else {
                        Matrix.translateM(partMatrix, 0, -0.01f, -5.8f * P, 3.0f * P)
                        Matrix.rotateM(partMatrix, 0, 20f, 1f, 0f, 0f)
                        Matrix.rotateM(partMatrix, 0, -25f, 0f, 1f, 0f)
                    }
                    drawPartVulkan(vpMatrix, partMatrix, blockBuf, sunDir, skyL, blkL, heldBlockVertexCount)
                    VulkanBridge.bindTexture(VulkanBridge.TEX_STEVE)
                }
            }
        }

        legBuffer?.let { buf ->
            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, 2f * P, 12f * P, 0f)
            Matrix.rotateM(partMatrix, 0, -walkSwing, 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)

            Matrix.setIdentityM(partMatrix, 0)
            Matrix.translateM(partMatrix, 0, -2f * P, 12f * P, 0f)
            Matrix.rotateM(partMatrix, 0, walkSwing, 1f, 0f, 0f)
            Matrix.translateM(partMatrix, 0, 0f, -6f * P, 0f)
            drawPartVulkan(vpMatrix, partMatrix, buf, sunDir, skyL, blkL)
        }
    }

    private fun drawPartVulkan(
        vpMatrix: FloatArray,
        localMatrix: FloatArray,
        buffer: FloatBuffer,
        sunDir: FloatArray,
        skyL: Float,
        blkL: Float,
        vertexCount: Int = 36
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

    private fun ensureBuffers() {
        if (headBuffer == null) {
            headBuffer = buildBoxUV(
                hx = 4f * P, hy = 4f * P, hz = 4f * P,
                topUV = SteveSkin.uvRect(8, 0, 8, 8),
                bottomUV = SteveSkin.uvRect(16, 0, 8, 8),
                frontUV = SteveSkin.uvRect(8, 8, 8, 8),
                backUV = SteveSkin.uvRect(24, 8, 8, 8),
                eastUV = SteveSkin.uvRect(16, 8, 8, 8), // Steve's Left (+X)
                westUV = SteveSkin.uvRect(0, 8, 8, 8)   // Steve's Right (-X)
            )
        }
        if (torsoBuffer == null) {
            torsoBuffer = buildBoxUV(
                hx = 4f * P, hy = 6f * P, hz = 2f * P,
                topUV = SteveSkin.uvRect(20, 16, 8, 4),
                bottomUV = SteveSkin.uvRect(28, 16, 8, 4),
                frontUV = SteveSkin.uvRect(20, 20, 8, 12),
                backUV = SteveSkin.uvRect(32, 20, 8, 12),
                eastUV = SteveSkin.uvRect(28, 20, 4, 12),
                westUV = SteveSkin.uvRect(16, 20, 4, 12)
            )
        }
        if (rightArmBuffer == null) {
            rightArmBuffer = buildBoxUV(
                hx = 2f * P, hy = 6f * P, hz = 2f * P,
                topUV = SteveSkin.uvRect(44, 16, 4, 4),
                bottomUV = SteveSkin.uvRect(48, 16, 4, 4),
                frontUV = SteveSkin.uvRect(44, 20, 4, 12),
                backUV = SteveSkin.uvRect(52, 20, 4, 12),
                eastUV = SteveSkin.uvRect(48, 20, 4, 12),
                westUV = SteveSkin.uvRect(40, 20, 4, 12)
            )
        }
        if (leftArmBuffer == null) {
            leftArmBuffer = buildBoxUV(
                hx = 2f * P, hy = 6f * P, hz = 2f * P,
                topUV = SteveSkin.uvRect(36, 48, 4, 4),
                bottomUV = SteveSkin.uvRect(40, 48, 4, 4),
                frontUV = SteveSkin.uvRect(36, 52, 4, 12),
                backUV = SteveSkin.uvRect(44, 52, 4, 12),
                eastUV = SteveSkin.uvRect(40, 52, 4, 12),
                westUV = SteveSkin.uvRect(32, 52, 4, 12)
            )
        }
        if (legBuffer == null) {
            legBuffer = buildBoxUV(
                hx = 2f * P, hy = 6f * P, hz = 2f * P,
                topUV = SteveSkin.uvRect(4, 16, 4, 4),
                bottomUV = SteveSkin.uvRect(8, 16, 4, 4),
                frontUV = SteveSkin.uvRect(4, 20, 4, 12),
                backUV = SteveSkin.uvRect(12, 20, 4, 12),
                eastUV = SteveSkin.uvRect(8, 20, 4, 12),
                westUV = SteveSkin.uvRect(0, 20, 4, 12)
            )
        }
    }

    private fun buildHeldBlockBuffer(block: BlockType): Pair<FloatBuffer, Int> {
        if (block.isFlatItemIcon) {
            val isWeaponOrTool = block.isSword || block.isPickaxe
            val mesh = ExtrudedItemMesh.getOrBuild(
                tileIndex = block.sideTex,
                halfExtent = if (isWeaponOrTool) 0.17f else 0.13f,
                halfDepth = 0.015f
            )
            return mesh.buffer to mesh.vertexCount
        }
        val s = 0.085f
        val box = buildBoxUV(
            hx = s, hy = s, hz = s,
            topUV = TextureAtlas.getTileUV(block.topTex),
            bottomUV = TextureAtlas.getTileUV(block.bottomTex),
            frontUV = TextureAtlas.getTileUV(block.frontTex),
            backUV = TextureAtlas.getTileUV(block.sideTex),
            eastUV = TextureAtlas.getTileUV(block.sideTex),
            westUV = TextureAtlas.getTileUV(block.sideTex)
        )
        return box to 36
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

        // Top (+Y)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, hy, hz, -hx, hy, hz, 0f, 1f, 0f, topUV, 1.0f)
        // Bottom (-Y)
        addQuad(list, -hx, -hy, hz, hx, -hy, hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, -1f, 0f, bottomUV, 0.58f)
        // Front (+Z)
        addQuad(list, hx, hy, hz, -hx, hy, hz, -hx, -hy, hz, hx, -hy, hz, 0f, 0f, 1f, frontUV, 0.94f)
        // Back (-Z)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, 0f, -1f, backUV, 0.84f)
        // East (+X, Steve's Left)
        addQuad(list, hx, hy, hz, hx, hy, -hz, hx, -hy, -hz, hx, -hy, hz, 1f, 0f, 0f, eastUV, 0.78f)
        // West (-X, Steve's Right)
        addQuad(list, -hx, hy, -hz, -hx, hy, hz, -hx, -hy, hz, -hx, -hy, -hz, -1f, 0f, 0f, westUV, 0.78f)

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
