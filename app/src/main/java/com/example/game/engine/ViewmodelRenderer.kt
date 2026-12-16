package com.example.game.engine

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * First-person viewmodel renderer for NovaCraft:
 * - Renders Steve's classic Minecraft First-Person 3D POV right hand emerging cleanly from the
 *   bottom-right with a crisp diagonal 3D ridge, bright top-right face, and shaded left face.
 * - Renders a compact 3D held block in the lower-right corner when a block is selected.
 * - Transforms directional lighting into viewmodel-local space so 3D faces always stay crisply shaded.
 */
class ViewmodelRenderer {

    private val viewmodelProj = FloatArray(16)
    private val viewmodelMVP = FloatArray(16)
    private val viewmodelModel = FloatArray(16)

    // Animation state
    private var walkBobTimer = 0f
    private var bobIntensity = 0f
    private var swingProgress = 1.0f // 1.0 = idle, 0.0..1.0 = swinging
    private val SWING_DURATION = 0.24f // seconds
    private var eatProgress = 1.0f // 1.0 = idle, 0.0..1.0 = eating crunch
    private val EAT_DURATION = 0.34f // seconds

    // Cached buffers
    private var blockBuffer: FloatBuffer? = null
    private var blockVertexCount: Int = 36
    private var lastHeldBlock: BlockType? = null
    private var handBuffer: FloatBuffer? = null

    fun triggerSwing() {
        swingProgress = 0.0f
    }

    fun triggerEat() {
        eatProgress = 0.0f
    }

    fun update(deltaSec: Float, isMoving: Boolean) {
        val targetIntensity = if (isMoving) 1.0f else 0.0f
        bobIntensity += (targetIntensity - bobIntensity) * (deltaSec * 9.0f).coerceIn(0f, 1f)

        if (bobIntensity > 0.005f) {
            walkBobTimer += deltaSec * 8.5f
        }

        if (swingProgress < 1.0f) {
            swingProgress = (swingProgress + deltaSec / SWING_DURATION).coerceAtMost(1.0f)
        }
        if (eatProgress < 1.0f) {
            eatProgress = (eatProgress + deltaSec / EAT_DURATION).coerceAtMost(1.0f)
        }
    }

    /**
     * Renders either Steve's first-person 3D POV hand (when empty-handed / AIR)
     * or the compact 3D held block in the lower-right corner.
     */
    fun render(
        shader: VoxelShader,
        blockTextureId: Int,
        steveTextureId: Int,
        heldBlock: BlockType,
        aspect: Float,
        sunDir: FloatArray,
        sunColor: FloatArray,
        ambColor: FloatArray,
        skyLightNorm: Float = 1.0f,
        blockLightNorm: Float = 0.0f,
        skyIntensity: Float = 1.0f
    ) {
        // 1. Clear depth buffer so viewmodel never clips into nearby terrain/walls
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)

        val bobX = sin(walkBobTimer) * 0.015f * bobIntensity
        val bobY = -abs(cos(walkBobTimer)) * 0.014f * bobIntensity
        val bobRoll = sin(walkBobTimer) * 1.4f * bobIntensity

        val isSwinging = swingProgress < 1.0f
        val sqrtSwing = if (isSwinging) sin(sqrt(swingProgress) * PI.toFloat()) else 0.0f
        val sqSwing = if (isSwinging) sin(swingProgress * swingProgress * PI.toFloat()) else 0.0f
        val linSwing = if (isSwinging) sin(swingProgress * PI.toFloat()) else 0.0f

        Matrix.setIdentityM(viewmodelModel, 0)

        val activeTextureId: Int
        val activeBuffer: FloatBuffer?
        val activeVertexCount: Int
        val camLightX: Float
        val camLightY: Float
        val camLightZ: Float

        if (heldBlock == BlockType.AIR) {
            // ---------------- EMPTY-HANDED: CLASSIC MINECRAFT 3D POV HAND ----------------
            if (handBuffer == null) {
                handBuffer = buildPovHandMesh()
            }
            activeTextureId = steveTextureId
            activeBuffer = handBuffer
            activeVertexCount = 36

            // 70 deg viewmodel FOV matches classic Minecraft first-person perspective
            Matrix.perspectiveM(viewmodelProj, 0, 70.0f, aspect, 0.05f, 20.0f)

            val aspectScale = (aspect / 1.778f).coerceIn(0.80f, 1.25f)
            val swingTransX = -sqrtSwing * 0.20f
            val swingTransY = if (isSwinging) sin(sqrt(swingProgress) * 2.0f * PI.toFloat()) * 0.06f else 0.0f
            val swingTransZ = -linSwing * 0.12f

            val posX = 0.50f * aspectScale + bobX * 1.2f + swingTransX
            val posY = -0.62f + bobY * 1.2f + swingTransY
            val posZ = -0.71f + swingTransZ

            Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
            // Classic Minecraft first-person right arm angle: vertical left edge, diagonal ridge, crisp two-face peak
            Matrix.rotateM(viewmodelModel, 0, -24f + sqSwing * 28f, 0f, 1f, 0f)
            Matrix.rotateM(viewmodelModel, 0, -56f - sqrtSwing * 42f, 1f, 0f, 0f)
            Matrix.rotateM(viewmodelModel, 0, bobRoll, 0f, 0f, 1f)
            Matrix.rotateM(viewmodelModel, 0, -44f, 0f, 1f, 0f)

            // Light from upper-right-front so the top-right face glows brightly and the left face has crisp 3D shadow
            camLightX = 0.38f
            camLightY = 0.72f
            camLightZ = 0.58f
        } else {
            // ---------------- HOLDING A BLOCK OR ITEM ----------------
            if (heldBlock != lastHeldBlock || blockBuffer == null) {
                lastHeldBlock = heldBlock
                val mesh = buildHeldBlockMesh(heldBlock)
                blockBuffer = mesh.first
                blockVertexCount = mesh.second
            }
            activeTextureId = blockTextureId
            activeBuffer = blockBuffer
            activeVertexCount = blockVertexCount

            Matrix.perspectiveM(viewmodelProj, 0, 52.0f, aspect, 0.05f, 20.0f)
            applyHeldItemTransform(
                heldBlock = heldBlock,
                bobX = bobX,
                bobY = bobY,
                bobRoll = bobRoll,
                linSwing = linSwing,
                sqrtSwing = sqrtSwing
            )

            camLightX = -0.25f
            camLightY = 0.90f
            camLightZ = 0.36f
        }

        Matrix.multiplyMM(viewmodelMVP, 0, viewmodelProj, 0, viewmodelModel, 0)

        // Transform camera-space light into viewmodel-local space (transpose of 3x3 rotation)
        val localSunX = viewmodelModel[0] * camLightX + viewmodelModel[1] * camLightY + viewmodelModel[2] * camLightZ
        val localSunY = viewmodelModel[4] * camLightX + viewmodelModel[5] * camLightY + viewmodelModel[6] * camLightZ
        val localSunZ = viewmodelModel[8] * camLightX + viewmodelModel[9] * camLightY + viewmodelModel[10] * camLightZ

        val worldLum = max(ambColor[0] + sunColor[0] * 0.5f, 0.50f).coerceIn(0.40f, 1.0f)
        val effSunR = (sunColor[0].coerceAtLeast(0.55f) * 0.55f) * worldLum
        val effSunG = (sunColor[1].coerceAtLeast(0.55f) * 0.53f) * worldLum
        val effSunB = (sunColor[2].coerceAtLeast(0.52f) * 0.49f) * worldLum
        val effAmbR = max(ambColor[0], 0.58f * worldLum)
        val effAmbG = max(ambColor[1], 0.56f * worldLum)
        val effAmbB = max(ambColor[2], 0.55f * worldLum)

        val isEmissiveHeld = heldBlock == BlockType.TORCH || heldBlock == BlockType.GLOWSTONE ||
            heldBlock == BlockType.REDSTONE_LAMP || heldBlock == BlockType.REDSTONE_LAMP_ON ||
            heldBlock == BlockType.REDSTONE_TORCH
        val effSkyL = skyLightNorm.coerceIn(0.28f, 1.0f)
        val effBlockL = if (isEmissiveHeld) maxOf(blockLightNorm, 0.92f) else blockLightNorm

        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glUseProgram(shader.programId)
        GLES20.glUniformMatrix4fv(shader.uMVPMatrixLoc, 1, false, viewmodelMVP, 0)
        GLES20.glUniform3f(shader.uCameraPosLoc, 0f, 0f, 0f)
        GLES20.glUniform3f(shader.uSunDirLoc, localSunX, localSunY, localSunZ)
        GLES20.glUniform3f(shader.uSunColorLoc, effSunR, effSunG, effSunB)
        GLES20.glUniform3f(shader.uAmbientColorLoc, effAmbR, effAmbG, effAmbB)
        GLES20.glUniform1f(shader.uSkyIntensityLoc, skyIntensity)
        GLES20.glUniform3f(shader.uFogColorLoc, 0f, 0f, 0f)
        GLES20.glUniform1f(shader.uFogStartLoc, 100f)
        GLES20.glUniform1f(shader.uFogEndLoc, 200f)
        GLES20.glUniform1f(shader.uAlphaMultiplierLoc, 1.0f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTextureId)
        GLES20.glUniform1i(shader.uTextureLoc, 0)

        activeBuffer?.let { buf ->
            drawBuffer(shader, buf, activeVertexCount, effSkyL, effBlockL)
        }
    }

    private fun drawBuffer(shader: VoxelShader, buffer: FloatBuffer, count: Int, skyL: Float, blkL: Float) {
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

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)

        GLES20.glDisableVertexAttribArray(shader.aPositionLoc)
        GLES20.glDisableVertexAttribArray(shader.aNormalLoc)
        GLES20.glDisableVertexAttribArray(shader.aTexCoordLoc)
        GLES20.glDisableVertexAttribArray(shader.aAOLoc)
    }

    fun renderVulkan(
        heldBlock: BlockType,
        aspect: Float,
        sunColor: FloatArray,
        ambColor: FloatArray,
        skyLightNorm: Float = 1.0f,
        blockLightNorm: Float = 0.0f,
        skyIntensity: Float = 1.0f
    ) {
        VulkanBridge.clearDepth()

        val bobX = sin(walkBobTimer) * 0.015f * bobIntensity
        val bobY = -abs(cos(walkBobTimer)) * 0.014f * bobIntensity
        val bobRoll = sin(walkBobTimer) * 1.4f * bobIntensity

        val isSwinging = swingProgress < 1.0f
        val sqrtSwing = if (isSwinging) sin(sqrt(swingProgress) * PI.toFloat()) else 0.0f
        val sqSwing = if (isSwinging) sin(swingProgress * swingProgress * PI.toFloat()) else 0.0f
        val linSwing = if (isSwinging) sin(swingProgress * PI.toFloat()) else 0.0f

        Matrix.setIdentityM(viewmodelModel, 0)

        val activeTextureSlot: Int
        val activeBuffer: FloatBuffer?
        val activeVertexCount: Int
        val camLightX: Float
        val camLightY: Float
        val camLightZ: Float

        if (heldBlock == BlockType.AIR) {
            if (handBuffer == null) {
                handBuffer = buildPovHandMesh()
            }
            activeTextureSlot = VulkanBridge.TEX_STEVE
            activeBuffer = handBuffer
            activeVertexCount = 36

            Matrix.perspectiveM(viewmodelProj, 0, 70.0f, aspect, 0.05f, 20.0f)

            val aspectScale = (aspect / 1.778f).coerceIn(0.80f, 1.25f)
            val swingTransX = -sqrtSwing * 0.20f
            val swingTransY = if (isSwinging) sin(sqrt(swingProgress) * 2.0f * PI.toFloat()) * 0.06f else 0.0f
            val swingTransZ = -linSwing * 0.12f

            val posX = 0.50f * aspectScale + bobX * 1.2f + swingTransX
            val posY = -0.62f + bobY * 1.2f + swingTransY
            val posZ = -0.71f + swingTransZ

            Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
            Matrix.rotateM(viewmodelModel, 0, -24f + sqSwing * 28f, 0f, 1f, 0f)
            Matrix.rotateM(viewmodelModel, 0, -56f - sqrtSwing * 42f, 1f, 0f, 0f)
            Matrix.rotateM(viewmodelModel, 0, bobRoll, 0f, 0f, 1f)
            Matrix.rotateM(viewmodelModel, 0, -44f, 0f, 1f, 0f)

            camLightX = 0.38f
            camLightY = 0.72f
            camLightZ = 0.58f
        } else {
            if (heldBlock != lastHeldBlock || blockBuffer == null) {
                lastHeldBlock = heldBlock
                val mesh = buildHeldBlockMesh(heldBlock)
                blockBuffer = mesh.first
                blockVertexCount = mesh.second
            }
            activeTextureSlot = VulkanBridge.TEX_ATLAS
            activeBuffer = blockBuffer
            activeVertexCount = blockVertexCount

            Matrix.perspectiveM(viewmodelProj, 0, 52.0f, aspect, 0.05f, 20.0f)
            applyHeldItemTransform(
                heldBlock = heldBlock,
                bobX = bobX,
                bobY = bobY,
                bobRoll = bobRoll,
                linSwing = linSwing,
                sqrtSwing = sqrtSwing
            )

            camLightX = -0.25f
            camLightY = 0.90f
            camLightZ = 0.36f
        }

        Matrix.multiplyMM(viewmodelMVP, 0, viewmodelProj, 0, viewmodelModel, 0)

        val localSunX = viewmodelModel[0] * camLightX + viewmodelModel[1] * camLightY + viewmodelModel[2] * camLightZ
        val localSunY = viewmodelModel[4] * camLightX + viewmodelModel[5] * camLightY + viewmodelModel[6] * camLightZ
        val localSunZ = viewmodelModel[8] * camLightX + viewmodelModel[9] * camLightY + viewmodelModel[10] * camLightZ

        val worldLum = max(ambColor[0] + sunColor[0] * 0.5f, 0.50f).coerceIn(0.40f, 1.0f)
        val effSunR = (sunColor[0].coerceAtLeast(0.55f) * 0.55f) * worldLum
        val effSunG = (sunColor[1].coerceAtLeast(0.55f) * 0.53f) * worldLum
        val effSunB = (sunColor[2].coerceAtLeast(0.52f) * 0.49f) * worldLum
        val effAmbR = max(ambColor[0], 0.58f * worldLum)
        val effAmbG = max(ambColor[1], 0.56f * worldLum)
        val effAmbB = max(ambColor[2], 0.55f * worldLum)

        val isEmissiveHeld = heldBlock == BlockType.TORCH || heldBlock == BlockType.GLOWSTONE ||
            heldBlock == BlockType.REDSTONE_LAMP || heldBlock == BlockType.REDSTONE_LAMP_ON ||
            heldBlock == BlockType.REDSTONE_TORCH
        val effSkyL = skyLightNorm.coerceIn(0.28f, 1.0f)
        val effBlockL = if (isEmissiveHeld) maxOf(blockLightNorm, 0.92f) else blockLightNorm

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_ENTITY_OPAQUE)
        VulkanBridge.bindTexture(activeTextureSlot)
        VulkanBridge.pushSceneUBO(
            0f, 0f, 0f, skyIntensity,
            effSunR, effSunG, effSunB, 100f,
            effAmbR, effAmbG, effAmbB, 200f,
            0f, 0f, 0f, 1.0f
        )
        VulkanBridge.setPushConstants(
            viewmodelMVP,
            localSunX, localSunY, localSunZ, 1.0f,
            effSkyL, effBlockL, 0f, 0f
        )
        activeBuffer?.let { buf ->
            VulkanBridge.drawDynamic(buf, activeVertexCount * Chunk.ENTITY_FLOATS_PER_VERTEX, activeVertexCount)
        }
    }

    /**
     * Builds Steve's 4x12x4 right arm at authentic Minecraft block proportions (0.25 x 0.75 x 0.25)
     * with the skin fist/forearm at +Y (top/upper 8px) and cyan sleeve at -Y (bottom 4px).
     */
    private fun buildPovHandMesh(): FloatBuffer {
        val hx = 0.125f
        val hy = 0.375f
        val hz = 0.125f

        fun flipV(uv: FloatArray): FloatArray = floatArrayOf(uv[0], uv[3], uv[2], uv[1])

        return buildBoxMesh(
            hx = hx, hy = hy, hz = hz,
            topUV = SteveSkin.uvRect(48, 16, 4, 4),          // Fist/hand end (+Y)
            bottomUV = SteveSkin.uvRect(44, 16, 4, 4),       // Cyan sleeve shoulder (-Y)
            frontUV = flipV(SteveSkin.uvRect(44, 20, 4, 12)),
            backUV = flipV(SteveSkin.uvRect(52, 20, 4, 12)),
            eastUV = flipV(SteveSkin.uvRect(48, 20, 4, 12)),
            westUV = flipV(SteveSkin.uvRect(40, 20, 4, 12)),
            topAo = 0.96f,
            bottomAo = 0.85f,
            frontAo = 0.90f, // Shaded left face in view
            backAo = 0.88f,
            eastAo = 1.00f,  // Bright top-right face in view
            westAo = 0.88f
        )
    }

    private fun applyHeldItemTransform(
        heldBlock: BlockType,
        bobX: Float,
        bobY: Float,
        bobRoll: Float,
        linSwing: Float,
        sqrtSwing: Float
    ) {
        val swingRotX = linSwing * 30.0f
        val swingRotY = -linSwing * 35.0f
        val swingRotZ = linSwing * 12.0f
        val swingTransX = -linSwing * 0.04f
        val swingTransY = -linSwing * 0.10f
        val swingTransZ = linSwing * 0.06f

        val isEating = eatProgress < 1.0f && heldBlock.isFood
        val eatEnv = if (isEating) sin(eatProgress * PI.toFloat()) else 0.0f
        val eatCrunch = if (isEating) sin(eatProgress * 4.0f * PI.toFloat()) * eatEnv else 0.0f

        when {
            !heldBlock.isFlatItemIcon -> {
                val posX = 0.30f + bobX + swingTransX
                val posY = -0.22f + bobY + swingTransY
                val posZ = -0.52f + swingTransZ

                Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
                Matrix.rotateM(viewmodelModel, 0, 22f + swingRotX, 1f, 0f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -42f + swingRotY, 0f, 1f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -4f + bobRoll + swingRotZ, 0f, 0f, 1f)
            }
            heldBlock.isSword || heldBlock.isPickaxe -> {
                val slashX = -sqrtSwing * 46f
                val slashY = linSwing * 28f
                val slashZ = sqrtSwing * 24f
                val posX = 0.31f + bobX - sqrtSwing * 0.09f
                val posY = -0.15f + bobY - linSwing * 0.07f
                val posZ = -0.49f - linSwing * 0.06f

                Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
                Matrix.rotateM(viewmodelModel, 0, -18f + slashX, 1f, 0f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -46f + slashY, 0f, 1f, 0f)
                Matrix.rotateM(viewmodelModel, 0, 12f + bobRoll + slashZ, 0f, 0f, 1f)
            }
            heldBlock.isFood -> {
                val posX = 0.27f + bobX + swingTransX - eatEnv * 0.13f
                val posY = -0.18f + bobY + swingTransY + eatEnv * 0.06f + eatCrunch * 0.025f
                val posZ = -0.49f + swingTransZ + eatEnv * 0.06f

                Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
                Matrix.rotateM(viewmodelModel, 0, 14f + swingRotX + eatCrunch * 8f, 1f, 0f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -28f + swingRotY - eatEnv * 18f, 0f, 1f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -10f + bobRoll + swingRotZ, 0f, 0f, 1f)
            }
            else -> {
                val posX = 0.28f + bobX + swingTransX
                val posY = -0.19f + bobY + swingTransY
                val posZ = -0.50f + swingTransZ

                Matrix.translateM(viewmodelModel, 0, posX, posY, posZ)
                Matrix.rotateM(viewmodelModel, 0, 12f + swingRotX, 1f, 0f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -28f + swingRotY, 0f, 1f, 0f)
                Matrix.rotateM(viewmodelModel, 0, -10f + bobRoll + swingRotZ, 0f, 0f, 1f)
            }
        }
    }

    private fun buildHeldBlockMesh(block: BlockType): Pair<FloatBuffer, Int> {
        if (block.isFlatItemIcon) {
            val isWeaponOrTool = block.isSword || block.isPickaxe
            val mesh = ExtrudedItemMesh.getOrBuild(
                tileIndex = block.sideTex,
                halfExtent = if (isWeaponOrTool) 0.145f else 0.12f,
                halfDepth = 0.013f
            )
            return mesh.buffer to mesh.vertexCount
        }
        val s = 0.08f
        val sideUV = TextureAtlas.getTileUV(block.sideTex)
        val box = buildBoxMesh(
            hx = s, hy = s, hz = s,
            topUV = TextureAtlas.getTileUV(block.topTex),
            bottomUV = TextureAtlas.getTileUV(block.bottomTex),
            frontUV = TextureAtlas.getTileUV(block.frontTex),
            backUV = sideUV,
            eastUV = sideUV,
            westUV = sideUV,
            topAo = 1.0f,
            bottomAo = 0.55f,
            frontAo = 0.90f,
            backAo = 0.86f,
            eastAo = 0.76f,
            westAo = 0.76f
        )
        return box to 36
    }

    private fun buildBoxMesh(
        hx: Float, hy: Float, hz: Float,
        topUV: FloatArray,
        bottomUV: FloatArray,
        frontUV: FloatArray,
        backUV: FloatArray,
        eastUV: FloatArray,
        westUV: FloatArray,
        topAo: Float,
        bottomAo: Float,
        frontAo: Float,
        backAo: Float,
        eastAo: Float,
        westAo: Float
    ): FloatBuffer {
        val list = ArrayList<Float>(36 * Chunk.ENTITY_FLOATS_PER_VERTEX)

        // Top (+Y)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, hy, hz, -hx, hy, hz, 0f, 1f, 0f, topUV, topAo)
        // Bottom (-Y)
        addQuad(list, -hx, -hy, hz, hx, -hy, hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, -1f, 0f, bottomUV, bottomAo)
        // North (+Z)
        addQuad(list, hx, hy, hz, -hx, hy, hz, -hx, -hy, hz, hx, -hy, hz, 0f, 0f, 1f, frontUV, frontAo)
        // South (-Z)
        addQuad(list, -hx, hy, -hz, hx, hy, -hz, hx, -hy, -hz, -hx, -hy, -hz, 0f, 0f, -1f, backUV, backAo)
        // East (+X)
        addQuad(list, hx, hy, hz, hx, hy, -hz, hx, -hy, -hz, hx, -hy, hz, 1f, 0f, 0f, eastUV, eastAo)
        // West (-X)
        addQuad(list, -hx, hy, -hz, -hx, hy, hz, -hx, -hy, hz, -hx, -hy, -hz, -1f, 0f, 0f, westUV, westAo)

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
