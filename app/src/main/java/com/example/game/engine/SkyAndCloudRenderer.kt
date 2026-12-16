package com.example.game.engine

import android.opengl.GLES20
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renders NovaCraft 0.2.0 celestial sky dome elements & volumetric Minecraft clouds:
 * - Sun & Moon textured billboards orbiting across the 20-minute (10m day / 10m night) cycle
 * - Twinkling blocky night stars & sunrise/sunset horizon glow
 * - Drifting 3D volumetric voxel cloud layer at Y = 58
 */
class SkyAndCloudRenderer {

    companion object {
        private const val TAG = "SkyAndCloudRenderer"
        private const val CLOUD_GRID = 32
        private const val CLOUD_CELL_SIZE = 10.5f
        private const val CLOUD_TILE_SPAN = CLOUD_GRID * CLOUD_CELL_SIZE // 336m seamless cloud sheet
        private const val CLOUD_HEIGHT = 3.2f
        private const val CLOUD_Y = 74.0f

        private const val UNLIT_COLOR_VERT_ES3 = """#version 300 es
            uniform mat4 u_MVPMatrix;
            in vec3 a_Position;
            in vec4 a_Color;
            out vec4 v_Color;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_Color = a_Color;
            }
        """

        private const val UNLIT_COLOR_FRAG_ES3 = """#version 300 es
            precision mediump float;
            uniform vec4 u_Tint;
            in vec4 v_Color;
            out vec4 fragColor;
            void main() {
                fragColor = v_Color * u_Tint;
            }
        """

        private const val UNLIT_COLOR_VERT_ES2 = """
            uniform mat4 u_MVPMatrix;
            attribute vec3 a_Position;
            attribute vec4 a_Color;
            varying vec4 v_Color;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_Color = a_Color;
            }
        """

        private const val UNLIT_COLOR_FRAG_ES2 = """
            precision mediump float;
            uniform vec4 u_Tint;
            varying vec4 v_Color;
            void main() {
                gl_FragColor = v_Color * u_Tint;
            }
        """

        private const val CELESTIAL_VERT_ES3 = """#version 300 es
            uniform mat4 u_MVPMatrix;
            in vec3 a_Position;
            in vec2 a_TexCoord;
            out vec2 v_TexCoord;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_TexCoord = a_TexCoord;
            }
        """

        private const val CELESTIAL_FRAG_ES3 = """#version 300 es
            precision mediump float;
            uniform sampler2D u_Texture;
            uniform vec4 u_Tint;
            in vec2 v_TexCoord;
            out vec4 fragColor;
            void main() {
                vec4 c = texture(u_Texture, v_TexCoord) * u_Tint;
                if (c.a < 0.05) discard;
                fragColor = c;
            }
        """

        private const val CELESTIAL_VERT_ES2 = """
            uniform mat4 u_MVPMatrix;
            attribute vec3 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_TexCoord = a_TexCoord;
            }
        """

        private const val CELESTIAL_FRAG_ES2 = """
            precision mediump float;
            uniform sampler2D u_Texture;
            uniform vec4 u_Tint;
            varying vec2 v_TexCoord;
            void main() {
                vec4 c = texture2D(u_Texture, v_TexCoord) * u_Tint;
                if (c.a < 0.05) discard;
                gl_FragColor = c;
            }
        """
    }

    private var colorProgram = 0
    private var cMvpLoc = 0
    private var cTintLoc = 0
    private var cPosLoc = 0
    private var cColLoc = 0

    private var texProgram = 0
    private var tMvpLoc = 0
    private var tTexLoc = 0
    private var tTintLoc = 0
    private var tPosLoc = 0
    private var tUvLoc = 0

    private var starBuffer: FloatBuffer? = null
    private var starVertexCount = 0

    private var cloudBuffer: FloatBuffer? = null
    private var cloudVertexCount = 0

    private var quadBuffer: FloatBuffer? = null
    private val quadData = FloatArray(6 * 5) // 6 vertices * (x,y,z,u,v)

    private var cloudDrift = 0f
    private var skyTimer = 0f

    private val workMatrix = FloatArray(16)
    private val modelMvp = FloatArray(16)
    private val cloudTintScratch = FloatArray(4)

    fun ensureGeometryBuffers() {
        if (starBuffer == null) buildStarBuffer()
        if (cloudBuffer == null) buildCloudMesh()
        if (quadBuffer == null) {
            quadBuffer = ByteBuffer.allocateDirect(quadData.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }
    }

    fun uploadStaticMeshesToVulkan() {
        ensureGeometryBuffers()
        starBuffer?.let { buf ->
            if (starVertexCount > 0) {
                buf.position(0)
                VulkanBridge.uploadStaticMesh(VulkanBridge.STATIC_STARS, buf, starVertexCount * 7)
            }
        }
        cloudBuffer?.let { buf ->
            if (cloudVertexCount > 0) {
                buf.position(0)
                VulkanBridge.uploadStaticMesh(VulkanBridge.STATIC_CLOUDS, buf, cloudVertexCount * 7)
            }
        }
    }

    fun initialize(useEs3: Boolean) {
        colorProgram = compileWithFallback(
            useEs3,
            UNLIT_COLOR_VERT_ES3, UNLIT_COLOR_FRAG_ES3,
            UNLIT_COLOR_VERT_ES2, UNLIT_COLOR_FRAG_ES2
        )
        cMvpLoc = GLES20.glGetUniformLocation(colorProgram, "u_MVPMatrix")
        cTintLoc = GLES20.glGetUniformLocation(colorProgram, "u_Tint")
        cPosLoc = GLES20.glGetAttribLocation(colorProgram, "a_Position")
        cColLoc = GLES20.glGetAttribLocation(colorProgram, "a_Color")

        texProgram = compileWithFallback(
            useEs3,
            CELESTIAL_VERT_ES3, CELESTIAL_FRAG_ES3,
            CELESTIAL_VERT_ES2, CELESTIAL_FRAG_ES2
        )
        tMvpLoc = GLES20.glGetUniformLocation(texProgram, "u_MVPMatrix")
        tTexLoc = GLES20.glGetUniformLocation(texProgram, "u_Texture")
        tTintLoc = GLES20.glGetUniformLocation(texProgram, "u_Tint")
        tPosLoc = GLES20.glGetAttribLocation(texProgram, "a_Position")
        tUvLoc = GLES20.glGetAttribLocation(texProgram, "a_TexCoord")

        ensureGeometryBuffers()
    }

    fun update(deltaSec: Float) {
        skyTimer += deltaSec
        cloudDrift = (cloudDrift + deltaSec * 0.85f) % CLOUD_TILE_SPAN
    }

    /**
     * Renders twinkling stars, sun, and moon in sky coordinates centered on camera (sky-relative VP).
     */
    fun renderSkyBodies(
        vpMatrix: FloatArray,
        camX: Float,
        camY: Float,
        camZ: Float,
        sunDirX: Float,
        sunDirY: Float,
        sunDirZ: Float,
        timeOfDay: Float,
        atlasTextureId: Int
    ) {
        if (colorProgram == 0 || texProgram == 0) return

        GLES20.glDepthMask(false)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        // Translate VP around camera so sky bodies stay infinitely far regardless of player movement
        Matrix.setIdentityM(workMatrix, 0)
        Matrix.translateM(workMatrix, 0, camX, camY, camZ)
        Matrix.multiplyMM(modelMvp, 0, vpMatrix, 0, workMatrix, 0)

        // 1. Night Stars (visible between sunset ~0.48 and sunrise ~0.02)
        val nightAlpha = computeNightFactor(timeOfDay)
        if (nightAlpha > 0.02f && starVertexCount > 0) {
            val twinkle = 0.85f + 0.15f * sin(skyTimer * 2.4f)
            GLES20.glUseProgram(colorProgram)
            GLES20.glUniformMatrix4fv(cMvpLoc, 1, false, modelMvp, 0)
            GLES20.glUniform4f(cTintLoc, 1f, 1f, 1f, (nightAlpha * twinkle).coerceIn(0f, 1f))
            drawColoredBuffer(starBuffer!!, starVertexCount)
        }

        // Normalize celestial direction
        val len = sqrt(sunDirX * sunDirX + sunDirY * sunDirY + sunDirZ * sunDirZ).coerceAtLeast(0.001f)
        val sx = sunDirX / len
        val sy = sunDirY / len
        val sz = sunDirZ / len

        // 2. Sun & Moon billboards (bright crisp pixel-art quads)
        GLES20.glUseProgram(texProgram)
        GLES20.glUniformMatrix4fv(tMvpLoc, 1, false, modelMvp, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlasTextureId)
        GLES20.glUniform1i(tTexLoc, 0)

        if (sy > -0.25f) {
            val sunAlpha = ((sy + 0.25f) / 0.30f).coerceIn(0f, 1f)
            val sunTintG = if (sy < 0.25f) 0.82f + 0.18f * (sy / 0.25f).coerceIn(0f, 1f) else 1.0f
            val sunTintB = if (sy < 0.25f) 0.62f + 0.38f * (sy / 0.25f).coerceIn(0f, 1f) else 1.0f
            GLES20.glUniform4f(tTintLoc, 1.0f, sunTintG, sunTintB, sunAlpha)
            drawBillboard(
                dirX = sx, dirY = sy, dirZ = sz,
                distance = 92f,
                halfSize = 11.5f,
                uv = TextureAtlas.getTileUV(TextureAtlas.TILE_SUN)
            )
        }

        val mx = -sx
        val my = -sy
        val mz = -sz
        if (my > -0.25f) {
            val moonAlpha = ((my + 0.25f) / 0.30f).coerceIn(0f, 1f)
            GLES20.glUniform4f(tTintLoc, 0.94f, 0.96f, 1.0f, moonAlpha)
            drawBillboard(
                dirX = mx, dirY = my, dirZ = mz,
                distance = 92f,
                halfSize = 9.5f,
                uv = TextureAtlas.getTileUV(TextureAtlas.TILE_MOON)
            )
        }

        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
    }

    /**
     * Renders Minecraft-style 3D volumetric voxel clouds drifting overhead at Y = 74.
     */
    fun renderClouds(
        vpMatrix: FloatArray,
        camX: Float,
        camZ: Float,
        skyR: Float,
        skyG: Float,
        skyB: Float,
        timeOfDay: Float
    ) {
        val buf = cloudBuffer ?: return
        if (colorProgram == 0 || cloudVertexCount <= 0) return

        val tint = computeCloudTint(skyR, skyG, skyB, timeOfDay)
        val tintR = tint[0]; val tintG = tint[1]; val tintB = tint[2]; val cloudAlpha = tint[3]

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(colorProgram)
        GLES20.glUniform4f(cTintLoc, tintR, tintG, tintB, cloudAlpha)

        // Snap a symmetric 2x2 grid of 336m patches around nearest tile corner to eliminate popping
        val nearestX = Math.round((camX - cloudDrift) / CLOUD_TILE_SPAN).toFloat() * CLOUD_TILE_SPAN + cloudDrift
        val nearestZ = Math.round(camZ / CLOUD_TILE_SPAN).toFloat() * CLOUD_TILE_SPAN

        for (tz in -1..0) {
            for (tx in -1..0) {
                val offX = nearestX + tx * CLOUD_TILE_SPAN
                val offZ = nearestZ + tz * CLOUD_TILE_SPAN
                Matrix.setIdentityM(workMatrix, 0)
                Matrix.translateM(workMatrix, 0, offX, CLOUD_Y, offZ)
                Matrix.multiplyMM(modelMvp, 0, vpMatrix, 0, workMatrix, 0)
                GLES20.glUniformMatrix4fv(cMvpLoc, 1, false, modelMvp, 0)
                drawColoredBuffer(buf, cloudVertexCount)
            }
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    fun renderSkyBodiesVulkan(
        vpMatrix: FloatArray,
        camX: Float, camY: Float, camZ: Float,
        sunDirX: Float, sunDirY: Float, sunDirZ: Float,
        timeOfDay: Float
    ) {
        ensureGeometryBuffers()

        Matrix.setIdentityM(workMatrix, 0)
        Matrix.translateM(workMatrix, 0, camX, camY, camZ)
        Matrix.multiplyMM(modelMvp, 0, vpMatrix, 0, workMatrix, 0)

        val nightAlpha = computeNightFactor(timeOfDay)
        if (nightAlpha > 0.02f && starVertexCount > 0) {
            val twinkle = 0.85f + 0.15f * sin(skyTimer * 2.4f)
            VulkanBridge.bindPipeline(VulkanBridge.PIPE_SKY_COLOR_NO_DEPTH_WRITE)
            VulkanBridge.setPushConstants(modelMvp, 1f, 1f, 1f, (nightAlpha * twinkle).coerceIn(0f, 1f))
            VulkanBridge.drawStatic(VulkanBridge.STATIC_STARS, starVertexCount)
        }

        val len = sqrt(sunDirX * sunDirX + sunDirY * sunDirY + sunDirZ * sunDirZ).coerceAtLeast(0.001f)
        val sx = sunDirX / len
        val sy = sunDirY / len
        val sz = sunDirZ / len

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_SKY_TEX)
        VulkanBridge.bindTexture(VulkanBridge.TEX_ATLAS)

        if (sy > -0.25f) {
            val sunAlpha = ((sy + 0.25f) / 0.30f).coerceIn(0f, 1f)
            val sunTintG = if (sy < 0.25f) 0.82f + 0.18f * (sy / 0.25f).coerceIn(0f, 1f) else 1.0f
            val sunTintB = if (sy < 0.25f) 0.62f + 0.38f * (sy / 0.25f).coerceIn(0f, 1f) else 1.0f
            VulkanBridge.setPushConstants(modelMvp, 1.0f, sunTintG, sunTintB, sunAlpha)
            fillBillboardQuad(sx, sy, sz, 92f, 11.5f, TextureAtlas.getTileUV(TextureAtlas.TILE_SUN))
            quadBuffer?.let { VulkanBridge.drawDynamic(it, quadData.size, 6) }
        }

        val mx = -sx; val my = -sy; val mz = -sz
        if (my > -0.25f) {
            val moonAlpha = ((my + 0.25f) / 0.30f).coerceIn(0f, 1f)
            VulkanBridge.setPushConstants(modelMvp, 0.94f, 0.96f, 1.0f, moonAlpha)
            fillBillboardQuad(mx, my, mz, 92f, 9.5f, TextureAtlas.getTileUV(TextureAtlas.TILE_MOON))
            quadBuffer?.let { VulkanBridge.drawDynamic(it, quadData.size, 6) }
        }
    }

    fun renderCloudsVulkan(
        vpMatrix: FloatArray,
        camX: Float, camZ: Float,
        skyR: Float, skyG: Float, skyB: Float,
        timeOfDay: Float
    ) {
        if (cloudVertexCount <= 0) return

        val tint = computeCloudTint(skyR, skyG, skyB, timeOfDay)
        val tintR = tint[0]; val tintG = tint[1]; val tintB = tint[2]; val cloudAlpha = tint[3]

        VulkanBridge.bindPipeline(VulkanBridge.PIPE_CLOUDS_COLOR)

        val nearestX = Math.round((camX - cloudDrift) / CLOUD_TILE_SPAN).toFloat() * CLOUD_TILE_SPAN + cloudDrift
        val nearestZ = Math.round(camZ / CLOUD_TILE_SPAN).toFloat() * CLOUD_TILE_SPAN

        for (tz in -1..0) {
            for (tx in -1..0) {
                val offX = nearestX + tx * CLOUD_TILE_SPAN
                val offZ = nearestZ + tz * CLOUD_TILE_SPAN
                Matrix.setIdentityM(workMatrix, 0)
                Matrix.translateM(workMatrix, 0, offX, CLOUD_Y, offZ)
                Matrix.multiplyMM(modelMvp, 0, vpMatrix, 0, workMatrix, 0)
                VulkanBridge.setPushConstants(modelMvp, tintR, tintG, tintB, cloudAlpha)
                VulkanBridge.drawStatic(VulkanBridge.STATIC_CLOUDS, cloudVertexCount)
            }
        }
    }

    private fun computeCloudTint(
        skyR: Float,
        skyG: Float,
        skyB: Float,
        timeOfDay: Float
    ): FloatArray {
        val sunElev = sin(timeOfDay * 2.0 * PI).toFloat()
        val dayStrength = ((sunElev + 0.14f) / 0.62f).coerceIn(0f, 1f)
        val twilight = (1f - abs(sunElev) * 3.4f).coerceIn(0f, 1f)

        val nightR = 0.22f
        val nightG = 0.27f
        val nightB = 0.39f

        cloudTintScratch[0] = (nightR + (0.98f - nightR) * dayStrength + twilight * 0.24f + skyR * 0.06f).coerceIn(0f, 1f)
        cloudTintScratch[1] = (nightG + (0.98f - nightG) * dayStrength + twilight * 0.08f + skyG * 0.06f).coerceIn(0f, 1f)
        cloudTintScratch[2] = (nightB + (1.00f - nightB) * dayStrength - twilight * 0.04f + skyB * 0.06f).coerceIn(0f, 1f)
        cloudTintScratch[3] = (0.70f + 0.19f * dayStrength).coerceIn(0.68f, 0.90f)
        return cloudTintScratch
    }

    private fun fillBillboardQuad(
        dirX: Float, dirY: Float, dirZ: Float,
        distance: Float,
        halfSize: Float,
        uv: FloatArray
    ) {
        val buf = quadBuffer ?: return
        val cx = dirX * distance
        val cy = dirY * distance
        val cz = dirZ * distance

        val refX = 0f
        val refY = if (abs(dirY) > 0.92f) 0f else 1f
        val refZ = if (abs(dirY) > 0.92f) 1f else 0f

        var rx = refY * dirZ - refZ * dirY
        var ry = refZ * dirX - refX * dirZ
        var rz = refX * dirY - refY * dirX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val ux = dirY * rz - dirZ * ry
        val uy = dirZ * rx - dirX * rz
        val uz = dirX * ry - dirY * rx

        val ax = rx * halfSize; val ay = ry * halfSize; val az = rz * halfSize
        val bx = ux * halfSize; val by = uy * halfSize; val bz = uz * halfSize

        val tlX = cx - ax + bx; val tlY = cy - ay + by; val tlZ = cz - az + bz
        val trX = cx + ax + bx; val trY = cy + ay + by; val trZ = cz + az + bz
        val brX = cx + ax - bx; val brY = cy + ay - by; val brZ = cz + az - bz
        val blX = cx - ax - bx; val blY = cy - ay - by; val blZ = cz - az - bz

        val uMin = uv[0]; val vMin = uv[1]
        val uMax = uv[2]; val vMax = uv[3]

        var i = 0
        fun putV(x: Float, y: Float, z: Float, u: Float, v: Float) {
            quadData[i++] = x; quadData[i++] = y; quadData[i++] = z
            quadData[i++] = u; quadData[i++] = v
        }
        putV(tlX, tlY, tlZ, uMin, vMin)
        putV(blX, blY, blZ, uMin, vMax)
        putV(brX, brY, brZ, uMax, vMax)

        putV(tlX, tlY, tlZ, uMin, vMin)
        putV(brX, brY, brZ, uMax, vMax)
        putV(trX, trY, trZ, uMax, vMin)

        buf.clear()
        buf.put(quadData)
        buf.position(0)
    }

    private fun computeNightFactor(timeOfDay: Float): Float {
        // 0.0 = sunrise, 0.25 = noon, 0.50 = sunset, 0.75 = midnight
        val sunY = sin(timeOfDay * 2.0 * PI).toFloat()
        return ((-sunY - 0.05f) / 0.35f).coerceIn(0f, 1f)
    }

    private fun drawBillboard(
        dirX: Float, dirY: Float, dirZ: Float,
        distance: Float,
        halfSize: Float,
        uv: FloatArray
    ) {
        val buf = quadBuffer ?: return
        val cx = dirX * distance
        val cy = dirY * distance
        val cz = dirZ * distance

        // Orthonormal basis perpendicular to look vector (-dir)
        val refX = if (abs(dirY) > 0.92f) 0f else 0f
        val refY = if (abs(dirY) > 0.92f) 0f else 1f
        val refZ = if (abs(dirY) > 0.92f) 1f else 0f

        var rx = refY * dirZ - refZ * dirY
        var ry = refZ * dirX - refX * dirZ
        var rz = refX * dirY - refY * dirX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(0.001f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val ux = dirY * rz - dirZ * ry
        val uy = dirZ * rx - dirX * rz
        val uz = dirX * ry - dirY * rx

        val ax = rx * halfSize; val ay = ry * halfSize; val az = rz * halfSize
        val bx = ux * halfSize; val by = uy * halfSize; val bz = uz * halfSize

        // 4 corners around (cx, cy, cz)
        val tlX = cx - ax + bx; val tlY = cy - ay + by; val tlZ = cz - az + bz
        val trX = cx + ax + bx; val trY = cy + ay + by; val trZ = cz + az + bz
        val brX = cx + ax - bx; val brY = cy + ay - by; val brZ = cz + az - bz
        val blX = cx - ax - bx; val blY = cy - ay - by; val blZ = cz - az - bz

        val uMin = uv[0]; val vMin = uv[1]
        val uMax = uv[2]; val vMax = uv[3]

        var i = 0
        fun putV(x: Float, y: Float, z: Float, u: Float, v: Float) {
            quadData[i++] = x; quadData[i++] = y; quadData[i++] = z
            quadData[i++] = u; quadData[i++] = v
        }
        putV(tlX, tlY, tlZ, uMin, vMin)
        putV(blX, blY, blZ, uMin, vMax)
        putV(brX, brY, brZ, uMax, vMax)

        putV(tlX, tlY, tlZ, uMin, vMin)
        putV(brX, brY, brZ, uMax, vMax)
        putV(trX, trY, trZ, uMax, vMin)

        buf.clear()
        buf.put(quadData)
        buf.position(0)

        val stride = 5 * 4
        buf.position(0)
        GLES20.glEnableVertexAttribArray(tPosLoc)
        GLES20.glVertexAttribPointer(tPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(tUvLoc)
        GLES20.glVertexAttribPointer(tUvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)

        GLES20.glDisableVertexAttribArray(tPosLoc)
        GLES20.glDisableVertexAttribArray(tUvLoc)
    }

    private fun drawColoredBuffer(buffer: FloatBuffer, vertexCount: Int) {
        val stride = 7 * 4
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(cPosLoc)
        GLES20.glVertexAttribPointer(cPosLoc, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(cColLoc)
        GLES20.glVertexAttribPointer(cColLoc, 4, GLES20.GL_FLOAT, false, stride, buffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        GLES20.glDisableVertexAttribArray(cPosLoc)
        GLES20.glDisableVertexAttribArray(cColLoc)
    }

    private fun buildStarBuffer() {
        val rng = Random(2026020L)
        val count = 170
        val list = ArrayList<Float>(count * 6 * 7)

        for (i in 0 until count) {
            val u = rng.nextFloat() * 2f - 1f
            val theta = rng.nextFloat() * 2.0 * PI
            val phi = rng.nextFloat() * 0.44 * PI // Above horizon
            val cosPhi = cos(phi).toFloat()
            val dx = (cos(theta) * cosPhi).toFloat()
            val dy = sin(phi).toFloat().coerceAtLeast(0.10f)
            val dz = (sin(theta) * cosPhi).toFloat()

            val dist = 94f
            val cx = dx * dist
            val cy = dy * dist
            val cz = dz * dist
            val half = 0.24f + abs(u) * 0.24f
            val alpha = 0.55f + rng.nextFloat() * 0.42f
            val blueHint = 0.90f + rng.nextFloat() * 0.10f

            // Simple tangent axes
            var rx = -dz; var rz = dx
            val rl = sqrt(rx * rx + rz * rz).coerceAtLeast(0.001f)
            rx = (rx / rl) * half
            rz = (rz / rl) * half
            val ux = -dx * dy * half
            val uy = (dx * dx + dz * dz) * half
            val uz = -dz * dy * half

            fun v(x: Float, y: Float, z: Float) {
                list.add(x); list.add(y); list.add(z)
                list.add(blueHint); list.add(0.96f); list.add(1.0f); list.add(alpha)
            }

            val tlX = cx - rx + ux; val tlY = cy + uy; val tlZ = cz - rz + uz
            val trX = cx + rx + ux; val trY = cy + uy; val trZ = cz + rz + uz
            val brX = cx + rx - ux; val brY = cy - uy; val brZ = cz + rz - uz
            val blX = cx - rx - ux; val blY = cy - uy; val blZ = cz - rz - uz

            v(tlX, tlY, tlZ); v(blX, blY, blZ); v(brX, brY, brZ)
            v(tlX, tlY, tlZ); v(brX, brY, brZ); v(trX, trY, trZ)
        }

        starVertexCount = count * 6
        starBuffer = ByteBuffer.allocateDirect(list.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                for (f in list) put(f)
                position(0)
            }
    }

    private fun buildCloudMesh() {
        var grid = Array(CLOUD_GRID) { BooleanArray(CLOUD_GRID) }

        // Multi-octave periodic wrapped harmonic noise creates broad, sweeping wind-elongated
        // Minecraft-style cloud continents that tile with zero seams across boundaries.
        for (z in 0 until CLOUD_GRID) {
            val az = z.toDouble() * 2.0 * PI / CLOUD_GRID
            for (x in 0 until CLOUD_GRID) {
                val ax = x.toDouble() * 2.0 * PI / CLOUD_GRID

                val f1 = sin(ax + 0.4) * cos(2.0 * az - 0.7) * 0.55
                val f2 = cos(2.0 * ax - az + 1.1) * sin(3.0 * az + 0.2) * 0.36
                val f3 = sin(3.0 * ax + 2.0 * az + 2.3) * cos(4.0 * az - ax) * 0.24
                val f4 = cos(5.0 * ax + 4.0 * az - 0.9) * 0.14
                val density = f1 + f2 + f3 + f4
                grid[x][z] = density > 0.15
            }
        }

        // Cellular smoothing pass eliminates isolated 1-cell flecks and shapes crisp voxel cloud banks
        repeat(2) {
            val next = Array(CLOUD_GRID) { BooleanArray(CLOUD_GRID) }
            for (z in 0 until CLOUD_GRID) {
                for (x in 0 until CLOUD_GRID) {
                    var n = 0
                    for (dz in -1..1) {
                        for (dx in -1..1) {
                            if (dx == 0 && dz == 0) continue
                            val nx = (x + dx + CLOUD_GRID) % CLOUD_GRID
                            val nz = (z + dz + CLOUD_GRID) % CLOUD_GRID
                            if (grid[nx][nz]) n++
                        }
                    }
                    next[x][z] = if (grid[x][z]) n >= 3 else n >= 5
                }
            }
            grid = next
        }

        val list = ArrayList<Float>(32768)
        var verts = 0

        fun addQuad(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            r: Float, g: Float, b: Float
        ) {
            fun v(x: Float, y: Float, z: Float) {
                list.add(x); list.add(y); list.add(z)
                list.add(r); list.add(g); list.add(b); list.add(1.0f)
            }
            v(x0, y0, z0); v(x3, y3, z3); v(x2, y2, z2)
            v(x0, y0, z0); v(x2, y2, z2); v(x1, y1, z1)
            verts += 6
        }

        for (z in 0 until CLOUD_GRID) {
            for (x in 0 until CLOUD_GRID) {
                if (!grid[x][z]) continue
                val x0 = x * CLOUD_CELL_SIZE
                val x1 = x0 + CLOUD_CELL_SIZE
                val z0 = z * CLOUD_CELL_SIZE
                val z1 = z0 + CLOUD_CELL_SIZE
                val y0 = 0f
                val y1 = CLOUD_HEIGHT

                // Top (+Y): bright sunlit cloud crown
                addQuad(x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 1.00f, 1.00f, 1.00f)
                // Bottom (-Y): soft sky-tinted shadow underside
                addQuad(x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0.78f, 0.82f, 0.89f)

                // Exposed Perimeter Side Faces with crisp directional volume
                if (!grid[x][(z + 1) % CLOUD_GRID]) {
                    addQuad(x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, 0.94f, 0.95f, 0.98f)
                }
                if (!grid[x][(z - 1 + CLOUD_GRID) % CLOUD_GRID]) {
                    addQuad(x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, 0.90f, 0.92f, 0.96f)
                }
                if (!grid[(x + 1) % CLOUD_GRID][z]) {
                    addQuad(x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1, 0.88f, 0.90f, 0.95f)
                }
                if (!grid[(x - 1 + CLOUD_GRID) % CLOUD_GRID][z]) {
                    addQuad(x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0, 0.85f, 0.88f, 0.93f)
                }
            }
        }

        cloudVertexCount = verts
        cloudBuffer = ByteBuffer.allocateDirect(list.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                for (f in list) put(f)
                position(0)
            }
    }

    private fun compileWithFallback(
        useEs3: Boolean,
        vertEs3: String, fragEs3: String,
        vertEs2: String, fragEs2: String
    ): Int {
        if (useEs3) {
            val prog = createProgram(vertEs3, fragEs3)
            if (prog != 0) return prog
        }
        return createProgram(vertEs2, fragEs2)
    }

    private fun createProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vs == 0 || fs == 0) return 0
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            Log.e(TAG, "Sky shader link error: ${GLES20.glGetProgramInfoLog(program)}")
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun loadShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "Sky shader compile error: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
