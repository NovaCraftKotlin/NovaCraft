package com.example.game.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLUtils

/**
 * Generates an authentic 64x64 classic Minecraft Steve skin texture with crisp pixel art:
 * - Head (8x8x8): textured brown hair, sideburns, eyes with indigo irises, nose, classic goatee/smile
 * - Torso (8x12x4): iconic cyan t-shirt with skin V-neck collar, folds, and tucked hem
 * - Arms (4x12x4): cyan sleeves (top 4px) + cuff shadow + warm skin forearm & hand (bottom 8px)
 * - Legs (4x12x4): indigo denim jeans (top 10px) + charcoal-gray boots (bottom 2px)
 */
object SteveSkin {

    const val SKIN_SIZE = 64

    @Volatile
    private var cachedBitmap: Bitmap? = null

    @Volatile
    var skinRevision: Int = 0
        private set

    private val lock = Any()

    fun preload() {
        ensureBitmap()
    }

    private fun ensureBitmap(): Bitmap {
        cachedBitmap?.let { return it }
        synchronized(lock) {
            cachedBitmap?.let { return it }
            return buildSteveBitmap().also { cachedBitmap = it }
        }
    }

    fun loadTexture(): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val texId = textures[0]

        val bmp = ensureBitmap()
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.GL_TEXTURE_2D.let { target ->
            GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        return texId
    }

    fun getSkinBitmap(): Bitmap = ensureBitmap()

    /**
     * Installs a normalized 64x64 custom skin bitmap and increments [skinRevision]
     * so both OpenGL ES textures and Compose previews refresh immediately.
     */
    fun setCustomSkin(source: Bitmap): Boolean {
        val normalized = normalizeSkinBitmap(source) ?: return false
        synchronized(lock) {
            cachedBitmap = normalized
            skinRevision++
        }
        return true
    }

    /**
     * Restores the built-in classic Steve skin texture.
     */
    fun resetToDefault() {
        synchronized(lock) {
            cachedBitmap = buildSteveBitmap()
            skinRevision++
        }
    }

    /**
     * Normalizes standard Minecraft skins (64x64, HD square 128x128+, or legacy 64x32)
     * into a crisp ARGB_8888 64x64 skin texture.
     */
    fun normalizeSkinBitmap(source: Bitmap): Bitmap? {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return null

        val isLegacy2To1 = (w == h * 2)
        val isSquare = (w == h)
        if (!isLegacy2To1 && !isSquare) return null

        return if (isLegacy2To1) {
            val scaledLegacy = if (w == 64 && h == 32) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(source, 64, 32, false)
            }
            val upgraded = Bitmap.createBitmap(SKIN_SIZE, SKIN_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(upgraded)
            canvas.drawBitmap(scaledLegacy, 0f, 0f, null)

            // Upgrade 64x32 -> 64x64 by mirroring right leg & right arm into left leg & left arm
            val srcLeg = android.graphics.Rect(0, 16, 16, 32)
            val dstLeftLeg = android.graphics.Rect(16, 48, 32, 64)
            canvas.drawBitmap(scaledLegacy, srcLeg, dstLeftLeg, null)

            val srcArm = android.graphics.Rect(40, 16, 56, 32)
            val dstLeftArm = android.graphics.Rect(32, 48, 48, 64)
            canvas.drawBitmap(scaledLegacy, srcArm, dstLeftArm, null)

            if (scaledLegacy !== source) scaledLegacy.recycle()
            upgraded
        } else {
            if (w == SKIN_SIZE && h == SKIN_SIZE) {
                if (source.config == Bitmap.Config.ARGB_8888 && !source.isMutable) {
                    source
                } else {
                    source.copy(Bitmap.Config.ARGB_8888, false)
                }
            } else {
                Bitmap.createScaledBitmap(source, SKIN_SIZE, SKIN_SIZE, false)
            }
        }
    }

    /**
     * Returns UV rect [uMin, vMin, uMax, vMax] for a pixel rectangle (px, py, pw, ph)
     * inside the 64x64 Steve skin texture.
     */
    fun uvRect(px: Int, py: Int, pw: Int, ph: Int): FloatArray {
        val eps = 0.05f / SKIN_SIZE
        val uMin = px / SKIN_SIZE.toFloat() + eps
        val vMin = py / SKIN_SIZE.toFloat() + eps
        val uMax = (px + pw) / SKIN_SIZE.toFloat() - eps
        val vMax = (py + ph) / SKIN_SIZE.toFloat() - eps
        return floatArrayOf(uMin, vMin, uMax, vMax)
    }

    fun getDefaultPixels(): IntArray = DefaultSteveSkinData.PIXELS.copyOf()

    private fun buildSteveBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(SKIN_SIZE, SKIN_SIZE, Bitmap.Config.ARGB_8888)
        bmp.setPixels(DefaultSteveSkinData.PIXELS, 0, SKIN_SIZE, 0, 0, SKIN_SIZE, SKIN_SIZE)
        return bmp
    }
}
