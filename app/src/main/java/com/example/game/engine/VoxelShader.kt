package com.example.game.engine

import android.opengl.GLES20
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * High-performance OpenGL ES 3.0 / 2.0 shaders for NovaCraft 0.2.0:
 * - Primary GLSL 3.00 ES shaders (#version 300 es) with automatic ES 2.0 fallback
 * - Dual-channel voxel lighting (skyLight + warm emissive blockLight)
 * - Smooth per-vertex ambient occlusion, directional sunlight, and atmospheric distance fog
 */
class VoxelShader {

    companion object {
        private const val TAG = "VoxelShader"

        private const val VERTEX_SHADER_ES3 = """#version 300 es
            uniform mat4 u_MVPMatrix;
            uniform vec3 u_CameraPos;
            uniform vec3 u_SunDir;
            uniform vec3 u_SunColor;
            uniform vec3 u_AmbientColor;
            uniform float u_SkyIntensity;

            in vec3 a_Position;
            in vec3 a_Normal;
            in vec2 a_TexCoord;
            in float a_AO;
            in vec2 a_Light;

            out vec2 v_TexCoord;
            out vec3 v_Lighting;
            out float v_Distance;

            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_TexCoord = a_TexCoord;

                float skyL = clamp(a_Light.x, 0.0, 1.0);
                float blockL = clamp(a_Light.y, 0.0, 1.0);

                float diffuse = max(dot(a_Normal, u_SunDir), 0.0);
                vec3 skyDirect = u_SunColor * diffuse;
                vec3 skyBase = u_AmbientColor;
                vec3 skyTerm = (skyBase + skyDirect * u_SkyIntensity) * skyL;

                // Warm torch / glowstone / redstone lamp illumination curve
                float warmCurve = pow(blockL, 1.25);
                vec3 blockTerm = vec3(1.06, 0.78, 0.44) * warmCurve;

                // Deep cave minimum ambient floor so pitch-dark caves remain navigable
                vec3 caveFloor = vec3(0.055, 0.060, 0.080);

                vec3 combined = max(caveFloor, max(skyTerm, blockTerm) + min(skyTerm, blockTerm) * 0.28);
                v_Lighting = combined * a_AO;
                v_Distance = length(u_CameraPos - a_Position);
            }
        """

        private const val FRAGMENT_SHADER_ES3 = """#version 300 es
            precision mediump float;

            uniform sampler2D u_Texture;
            uniform vec3 u_FogColor;
            uniform float u_FogStart;
            uniform float u_FogEnd;
            uniform float u_AlphaMultiplier;

            in vec2 v_TexCoord;
            in vec3 v_Lighting;
            in float v_Distance;

            out vec4 fragColor;

            void main() {
                vec4 texColor = texture(u_Texture, v_TexCoord);
                if (texColor.a < 0.1) {
                    discard;
                }

                vec3 rgb = texColor.rgb * v_Lighting;
                float fogFactor = clamp((v_Distance - u_FogStart) / (u_FogEnd - u_FogStart), 0.0, 1.0);
                vec3 finalColor = mix(rgb, u_FogColor, fogFactor);
                fragColor = vec4(finalColor, texColor.a * u_AlphaMultiplier);
            }
        """

        private const val VERTEX_SHADER_ES2 = """
            uniform mat4 u_MVPMatrix;
            uniform vec3 u_CameraPos;
            uniform vec3 u_SunDir;
            uniform vec3 u_SunColor;
            uniform vec3 u_AmbientColor;
            uniform float u_SkyIntensity;

            attribute vec3 a_Position;
            attribute vec3 a_Normal;
            attribute vec2 a_TexCoord;
            attribute float a_AO;
            attribute vec2 a_Light;

            varying vec2 v_TexCoord;
            varying vec3 v_Lighting;
            varying float v_Distance;

            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
                v_TexCoord = a_TexCoord;

                float skyL = clamp(a_Light.x, 0.0, 1.0);
                float blockL = clamp(a_Light.y, 0.0, 1.0);

                float diffuse = max(dot(a_Normal, u_SunDir), 0.0);
                vec3 skyTerm = (u_AmbientColor + u_SunColor * diffuse * u_SkyIntensity) * skyL;

                float warmCurve = pow(blockL, 1.25);
                vec3 blockTerm = vec3(1.06, 0.78, 0.44) * warmCurve;
                vec3 caveFloor = vec3(0.055, 0.060, 0.080);

                vec3 combined = max(caveFloor, max(skyTerm, blockTerm) + min(skyTerm, blockTerm) * 0.28);
                v_Lighting = combined * a_AO;
                v_Distance = length(u_CameraPos - a_Position);
            }
        """

        private const val FRAGMENT_SHADER_ES2 = """
            precision mediump float;

            uniform sampler2D u_Texture;
            uniform vec3 u_FogColor;
            uniform float u_FogStart;
            uniform float u_FogEnd;
            uniform float u_AlphaMultiplier;

            varying vec2 v_TexCoord;
            varying vec3 v_Lighting;
            varying float v_Distance;

            void main() {
                vec4 texColor = texture2D(u_Texture, v_TexCoord);
                if (texColor.a < 0.1) {
                    discard;
                }

                vec3 rgb = texColor.rgb * v_Lighting;
                float fogFactor = clamp((v_Distance - u_FogStart) / (u_FogEnd - u_FogStart), 0.0, 1.0);
                vec3 finalColor = mix(rgb, u_FogColor, fogFactor);
                gl_FragColor = vec4(finalColor, texColor.a * u_AlphaMultiplier);
            }
        """

        private const val WIREFRAME_VERTEX_ES3 = """#version 300 es
            uniform mat4 u_MVPMatrix;
            in vec3 a_Position;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
            }
        """

        private const val WIREFRAME_FRAGMENT_ES3 = """#version 300 es
            precision mediump float;
            uniform vec4 u_Color;
            out vec4 fragColor;
            void main() {
                fragColor = u_Color;
            }
        """

        private const val WIREFRAME_VERTEX_ES2 = """
            uniform mat4 u_MVPMatrix;
            attribute vec3 a_Position;
            void main() {
                gl_Position = u_MVPMatrix * vec4(a_Position, 1.0);
            }
        """

        private const val WIREFRAME_FRAGMENT_ES2 = """
            precision mediump float;
            uniform vec4 u_Color;
            void main() {
                gl_FragColor = u_Color;
            }
        """
    }

    var programId = 0
        private set
    var activeGlslVersion = "GLSL ES 1.00 (ES 2.0)"
        private set

    var uMVPMatrixLoc = 0
    var uCameraPosLoc = 0
    var uSunDirLoc = 0
    var uSunColorLoc = 0
    var uAmbientColorLoc = 0
    var uSkyIntensityLoc = 0
    var uTextureLoc = 0
    var uFogColorLoc = 0
    var uFogStartLoc = 0
    var uFogEndLoc = 0
    var uAlphaMultiplierLoc = 0

    var aPositionLoc = 0
    var aNormalLoc = 0
    var aTexCoordLoc = 0
    var aAOLoc = 0
    var aLightLoc = 0

    var wireframeProgram = 0
    var wfMVPLoc = 0
    var wfColorLoc = 0
    var wfPosLoc = 0

    private var wireframeBuffer: FloatBuffer? = null
    private var crackCubeBuffer: FloatBuffer? = null
    private var crackTempBuffer: FloatBuffer? = null
    private var crackEntityBuffer: FloatBuffer? = null

    fun ensureGeometryBuffers() {
        if (wireframeBuffer == null) {
            val e = 0.002f
            val min = -e
            val max = 1.0f + e

            val lines = floatArrayOf(
                min, min, min, max, min, min,
                max, min, min, max, min, max,
                max, min, max, min, min, max,
                min, min, max, min, min, min,
                min, max, min, max, max, min,
                max, max, min, max, max, max,
                max, max, max, min, max, max,
                min, max, max, min, max, min,
                min, min, min, min, max, min,
                max, min, min, max, max, min,
                max, min, max, max, max, max,
                min, min, max, min, max, max
            )

            wireframeBuffer = ByteBuffer.allocateDirect(lines.size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(lines)
                    position(0)
                }
        }
        if (crackCubeBuffer == null) {
            initCrackBuffers()
        }
    }

    fun getWireframeBuffer(): FloatBuffer? {
        ensureGeometryBuffers()
        return wireframeBuffer
    }

    fun buildBreakingCrackEntityVertices(stage: Int): FloatBuffer? {
        ensureGeometryBuffers()
        val buf = crackCubeBuffer ?: return null
        if (crackEntityBuffer == null) {
            crackEntityBuffer = ByteBuffer.allocateDirect(36 * Chunk.ENTITY_FLOATS_PER_VERTEX * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
        }
        val out = crackEntityBuffer!!
        val clampedStage = stage.coerceIn(0, 9)
        val tileIndex = TextureAtlas.TILE_CRACK_START + clampedStage
        val uv = TextureAtlas.getTileUV(tileIndex)
        val uMin = uv[0]
        val vMin = uv[1]
        val uMax = uv[2]
        val vMax = uv[3]

        buf.position(0)
        out.clear()
        for (i in 0 until 36) {
            val vx = buf.get()
            val vy = buf.get()
            val vz = buf.get()
            val localU = buf.get()
            val localV = buf.get()
            out.put(vx); out.put(vy); out.put(vz)
            out.put(0f); out.put(1f); out.put(0f)
            out.put(if (localU > 0.5f) uMax else uMin)
            out.put(if (localV > 0.5f) vMax else vMin)
            out.put(1.0f)
        }
        out.position(0)
        return out
    }

    fun initialize(preferEs3: Boolean = true) {
        if (preferEs3) {
            val progEs3 = createProgram(VERTEX_SHADER_ES3, FRAGMENT_SHADER_ES3)
            if (progEs3 != 0) {
                programId = progEs3
                activeGlslVersion = "OpenGL ES 3.0 (GLSL 300 es)"
            }
        }
        if (programId == 0) {
            programId = createProgram(VERTEX_SHADER_ES2, FRAGMENT_SHADER_ES2)
            activeGlslVersion = "OpenGL ES 2.0 (GLSL 100)"
        }

        uMVPMatrixLoc = GLES20.glGetUniformLocation(programId, "u_MVPMatrix")
        uCameraPosLoc = GLES20.glGetUniformLocation(programId, "u_CameraPos")
        uSunDirLoc = GLES20.glGetUniformLocation(programId, "u_SunDir")
        uSunColorLoc = GLES20.glGetUniformLocation(programId, "u_SunColor")
        uAmbientColorLoc = GLES20.glGetUniformLocation(programId, "u_AmbientColor")
        uSkyIntensityLoc = GLES20.glGetUniformLocation(programId, "u_SkyIntensity")
        uTextureLoc = GLES20.glGetUniformLocation(programId, "u_Texture")
        uFogColorLoc = GLES20.glGetUniformLocation(programId, "u_FogColor")
        uFogStartLoc = GLES20.glGetUniformLocation(programId, "u_FogStart")
        uFogEndLoc = GLES20.glGetUniformLocation(programId, "u_FogEnd")
        uAlphaMultiplierLoc = GLES20.glGetUniformLocation(programId, "u_AlphaMultiplier")

        aPositionLoc = GLES20.glGetAttribLocation(programId, "a_Position")
        aNormalLoc = GLES20.glGetAttribLocation(programId, "a_Normal")
        aTexCoordLoc = GLES20.glGetAttribLocation(programId, "a_TexCoord")
        aAOLoc = GLES20.glGetAttribLocation(programId, "a_AO")
        aLightLoc = GLES20.glGetAttribLocation(programId, "a_Light")

        initWireframeShader(preferEs3)
    }

    private fun initWireframeShader(preferEs3: Boolean) {
        wireframeProgram = if (preferEs3) {
            createProgram(WIREFRAME_VERTEX_ES3, WIREFRAME_FRAGMENT_ES3).takeIf { it != 0 }
                ?: createProgram(WIREFRAME_VERTEX_ES2, WIREFRAME_FRAGMENT_ES2)
        } else {
            createProgram(WIREFRAME_VERTEX_ES2, WIREFRAME_FRAGMENT_ES2)
        }
        wfMVPLoc = GLES20.glGetUniformLocation(wireframeProgram, "u_MVPMatrix")
        wfColorLoc = GLES20.glGetUniformLocation(wireframeProgram, "u_Color")
        wfPosLoc = GLES20.glGetAttribLocation(wireframeProgram, "a_Position")

        ensureGeometryBuffers()
    }

    private fun initCrackBuffers() {
        val e = 0.004f
        val min = -e
        val max = 1.0f + e

        val verts = floatArrayOf(
            min, max, max, 0f, 1f, max, max, max, 1f, 1f, max, max, min, 1f, 0f,
            min, max, max, 0f, 1f, max, max, min, 1f, 0f, min, max, min, 0f, 0f,

            min, min, min, 0f, 1f, max, min, min, 1f, 1f, max, min, max, 1f, 0f,
            min, min, min, 0f, 1f, max, min, max, 1f, 0f, min, min, max, 0f, 0f,

            min, min, max, 0f, 1f, max, min, max, 1f, 1f, max, max, max, 1f, 0f,
            min, min, max, 0f, 1f, max, max, max, 1f, 0f, min, max, max, 0f, 0f,

            max, min, min, 0f, 1f, min, min, min, 1f, 1f, min, max, min, 1f, 0f,
            max, min, min, 0f, 1f, min, max, min, 1f, 0f, max, max, min, 0f, 0f,

            max, min, max, 0f, 1f, max, min, min, 1f, 1f, max, max, min, 1f, 0f,
            max, min, max, 0f, 1f, max, max, min, 1f, 0f, max, max, max, 0f, 0f,

            min, min, min, 0f, 1f, min, min, max, 1f, 1f, min, max, max, 1f, 0f,
            min, min, min, 0f, 1f, min, max, max, 1f, 0f, min, max, min, 0f, 0f
        )

        crackCubeBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(verts)
                position(0)
            }

        crackTempBuffer = ByteBuffer.allocateDirect(36 * 5 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    fun drawSelectionBox(mvpMatrix: FloatArray) {
        val buf = wireframeBuffer ?: return
        GLES20.glUseProgram(wireframeProgram)
        GLES20.glUniformMatrix4fv(wfMVPLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(wfColorLoc, 0.0f, 0.0f, 0.0f, 0.68f)

        GLES20.glEnableVertexAttribArray(wfPosLoc)
        GLES20.glVertexAttribPointer(wfPosLoc, 3, GLES20.GL_FLOAT, false, 0, buf)

        GLES20.glLineWidth(3.0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, 24)

        GLES20.glDisableVertexAttribArray(wfPosLoc)
    }

    fun drawBreakingCracks(mvpMatrix: FloatArray, textureId: Int, stage: Int) {
        val buf = crackCubeBuffer ?: return
        val tempBuf = crackTempBuffer ?: return
        val clampedStage = stage.coerceIn(0, 9)
        val tileIndex = TextureAtlas.TILE_CRACK_START + clampedStage
        val uv = TextureAtlas.getTileUV(tileIndex)

        val uMin = uv[0]
        val vMin = uv[1]
        val uMax = uv[2]
        val vMax = uv[3]

        buf.position(0)
        tempBuf.clear()
        for (i in 0 until 36) {
            val vx = buf.get()
            val vy = buf.get()
            val vz = buf.get()
            val localU = buf.get()
            val localV = buf.get()

            tempBuf.put(vx)
            tempBuf.put(vy)
            tempBuf.put(vz)
            tempBuf.put(if (localU > 0.5f) uMax else uMin)
            tempBuf.put(if (localV > 0.5f) vMax else vMin)
        }
        tempBuf.position(0)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        GLES20.glUseProgram(programId)
        GLES20.glUniformMatrix4fv(uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(uSunColorLoc, 0f, 0f, 0f)
        GLES20.glUniform3f(uAmbientColorLoc, 1f, 1f, 1f)
        GLES20.glUniform1f(uSkyIntensityLoc, 1.0f)
        GLES20.glUniform1f(uAlphaMultiplierLoc, 1.0f)
        GLES20.glUniform1f(uFogStartLoc, 9999f)
        GLES20.glUniform1f(uFogEndLoc, 10000f)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(uTextureLoc, 0)

        val stride = 5 * 4
        tempBuf.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, stride, tempBuf)

        tempBuf.position(3)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, stride, tempBuf)

        GLES20.glDisableVertexAttribArray(aNormalLoc)
        GLES20.glDisableVertexAttribArray(aAOLoc)
        if (aLightLoc >= 0) {
            GLES20.glDisableVertexAttribArray(aLightLoc)
            GLES20.glVertexAttrib2f(aLightLoc, 1.0f, 0.0f)
        }
        GLES20.glVertexAttrib3f(aNormalLoc, 0f, 1f, 0f)
        GLES20.glVertexAttrib1f(aAOLoc, 1.0f)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun createProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vertexShader == 0 || fragmentShader == 0) return 0
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertexShader)
        GLES20.glAttachShader(program, fragmentShader)
        GLES20.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(program)
            Log.e(TAG, "Shader link error: $log")
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun loadShader(type: Int, shaderCode: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, shaderCode)
        GLES20.glCompileShader(shader)

        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compilation error ($type): $log")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}
