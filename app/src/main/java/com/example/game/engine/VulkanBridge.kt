package com.example.game.engine

import android.graphics.Bitmap
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * JNI bridge to the native C++ Vulkan 1.0 renderer (`libnovacraft_vk.so`).
 */
object VulkanBridge {

    const val PIPE_VOXEL_OPAQUE = 0
    const val PIPE_VOXEL_TRANSLUCENT = 1
    const val PIPE_ENTITY_OPAQUE = 2
    const val PIPE_ENTITY_TRANSLUCENT = 3
    const val PIPE_SKY_COLOR_NO_DEPTH_WRITE = 4
    const val PIPE_CLOUDS_COLOR = 5
    const val PIPE_SKY_TEX = 6
    const val PIPE_WIREFRAME = 7

    const val TEX_ATLAS = 0
    const val TEX_STEVE = 1
    const val TEX_COW = 2

    const val STATIC_STARS = 1
    const val STATIC_CLOUDS = 2
    const val STATIC_WIREFRAME = 3

    private val libraryLoaded: Boolean = try {
        System.loadLibrary("novacraft_vk")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    fun isAvailable(): Boolean = libraryLoaded && nativeIsSupported()

    fun getDeviceInfo(): String = if (libraryLoaded) nativeGetDeviceInfo() else "Unavailable"

    fun initSurface(surface: Surface, width: Int, height: Int): Boolean {
        if (!libraryLoaded) return false
        return nativeInitSurface(surface, width, height)
    }

    fun resizeSurface(width: Int, height: Int): Boolean {
        if (!libraryLoaded) return false
        return nativeResizeSurface(width, height)
    }

    fun destroySurface() {
        if (libraryLoaded) nativeDestroySurface()
    }

    fun uploadTextureBitmap(slot: Int, bitmap: Bitmap): Boolean {
        if (!libraryLoaded) return false
        val rgba = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val bytes = ByteBuffer.allocate(rgba.byteCount)
        rgba.copyPixelsToBuffer(bytes)
        return nativeUploadTextureRGBA(slot, bytes.array(), rgba.width, rgba.height)
    }

    fun hasChunkMeshVersion(chunkX: Int, chunkZ: Int, translucent: Boolean, version: Int): Boolean {
        if (!libraryLoaded) return false
        return nativeHasChunkMeshVersion(chunkX, chunkZ, translucent, version)
    }

    fun uploadChunkMesh(chunkX: Int, chunkZ: Int, translucent: Boolean, version: Int, buffer: FloatBuffer?, floatCount: Int) {
        if (!libraryLoaded) return
        nativeUploadChunkMeshDirect(chunkX, chunkZ, translucent, version, buffer, floatCount)
    }

    fun clearChunkMeshes() {
        if (libraryLoaded) nativeClearChunkMeshes()
    }

    fun uploadStaticMesh(staticId: Int, buffer: FloatBuffer, floatCount: Int) {
        if (libraryLoaded) nativeUploadStaticMeshDirect(staticId, buffer, floatCount)
    }

    fun beginFrame(clearR: Float, clearG: Float, clearB: Float): Boolean {
        if (!libraryLoaded) return false
        return nativeBeginFrame(clearR, clearG, clearB)
    }

    fun clearDepth() {
        if (libraryLoaded) nativeClearDepth()
    }

    fun bindPipeline(kind: Int) {
        if (libraryLoaded) nativeBindPipeline(kind)
    }

    fun bindTexture(slot: Int) {
        if (libraryLoaded) nativeBindTexture(slot)
    }

    fun pushSceneUBO(
        camX: Float, camY: Float, camZ: Float, skyIntensity: Float,
        sunR: Float, sunG: Float, sunB: Float, fogStart: Float,
        ambR: Float, ambG: Float, ambB: Float, fogEnd: Float,
        fogR: Float, fogG: Float, fogB: Float, alphaMultiplier: Float
    ) {
        if (libraryLoaded) {
            nativePushSceneUBO(
                camX, camY, camZ, skyIntensity,
                sunR, sunG, sunB, fogStart,
                ambR, ambG, ambB, fogEnd,
                fogR, fogG, fogB, alphaMultiplier
            )
        }
    }

    fun setPushConstants(
        mvp: FloatArray,
        ax: Float = 0f, ay: Float = 0f, az: Float = 0f, aw: Float = 0f,
        bx: Float = 0f, by: Float = 0f, bz: Float = 0f, bw: Float = 0f
    ) {
        if (libraryLoaded) nativeSetPushConstants(mvp, ax, ay, az, aw, bx, by, bz, bw)
    }

    fun drawChunk(chunkX: Int, chunkZ: Int, translucent: Boolean) {
        if (libraryLoaded) nativeDrawChunk(chunkX, chunkZ, translucent)
    }

    fun drawStatic(staticId: Int, vertexCount: Int) {
        if (libraryLoaded) nativeDrawStatic(staticId, vertexCount)
    }

    fun drawDynamic(buffer: FloatBuffer, floatCount: Int, vertexCount: Int) {
        if (libraryLoaded) nativeDrawDynamicDirect(buffer, floatCount, vertexCount)
    }

    fun endFrame() {
        if (libraryLoaded) nativeEndFrame()
    }

    private external fun nativeIsSupported(): Boolean
    private external fun nativeGetDeviceInfo(): String
    private external fun nativeInitSurface(surface: Surface, width: Int, height: Int): Boolean
    private external fun nativeResizeSurface(width: Int, height: Int): Boolean
    private external fun nativeDestroySurface()
    private external fun nativeUploadTextureRGBA(slot: Int, rgbaBytes: ByteArray, width: Int, height: Int): Boolean
    private external fun nativeHasChunkMeshVersion(chunkX: Int, chunkZ: Int, translucent: Boolean, version: Int): Boolean
    private external fun nativeUploadChunkMeshDirect(
        chunkX: Int, chunkZ: Int, translucent: Boolean, version: Int,
        directFloatBuffer: FloatBuffer?, floatCount: Int
    )
    private external fun nativeClearChunkMeshes()
    private external fun nativeUploadStaticMeshDirect(staticId: Int, directFloatBuffer: FloatBuffer?, floatCount: Int)
    private external fun nativeBeginFrame(r: Float, g: Float, b: Float): Boolean
    private external fun nativeClearDepth()
    private external fun nativeBindPipeline(kind: Int)
    private external fun nativeBindTexture(slot: Int)
    private external fun nativePushSceneUBO(
        camX: Float, camY: Float, camZ: Float, skyIntensity: Float,
        sunR: Float, sunG: Float, sunB: Float, fogStart: Float,
        ambR: Float, ambG: Float, ambB: Float, fogEnd: Float,
        fogR: Float, fogG: Float, fogB: Float, alphaMultiplier: Float
    )
    private external fun nativeSetPushConstants(
        mvp: FloatArray,
        ax: Float, ay: Float, az: Float, aw: Float,
        bx: Float, by: Float, bz: Float, bw: Float
    )
    private external fun nativeDrawChunk(chunkX: Int, chunkZ: Int, translucent: Boolean)
    private external fun nativeDrawStatic(staticId: Int, vertexCount: Int)
    private external fun nativeDrawDynamicDirect(directFloatBuffer: FloatBuffer, floatCount: Int, vertexCount: Int)
    private external fun nativeEndFrame()
}
