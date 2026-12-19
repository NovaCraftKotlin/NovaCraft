package com.example.game.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Rect
import android.opengl.GLES20
import android.opengl.GLUtils

/**
 * Generates and manages the player's 64x64 classic Minecraft Steve / custom skin texture.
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
        val current = cachedBitmap
        if (current != null && !current.isRecycled) return current
        synchronized(lock) {
            val locked = cachedBitmap
            if (locked != null && !locked.isRecycled) return locked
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
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        return texId
    }

    fun getSkinBitmap(): Bitmap = ensureBitmap()

    /**
     * Installs an immutable normalized 64x64 custom skin bitmap and increments [skinRevision]
     * so both OpenGL ES textures and Compose previews refresh immediately.
     */
    fun setCustomSkin(source: Bitmap): Boolean {
        if (source.isRecycled) return false
        val normalized = normalizeSkinBitmap(source) ?: return false
        val immutable = if (normalized.isMutable || normalized.config != Bitmap.Config.ARGB_8888) {
            normalized.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            normalized
        }
        synchronized(lock) {
            cachedBitmap = immutable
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
     * into a crisp immutable ARGB_8888 64x64 skin texture.
     * Legacy 64x32 skins properly horizontally mirror right limb faces onto left limbs.
     */
    fun normalizeSkinBitmap(source: Bitmap): Bitmap? {
        if (source.isRecycled) return null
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
            val canvas = Canvas(upgraded)
            canvas.drawBitmap(scaledLegacy, 0f, 0f, null)

            // Upgrade 64x32 -> 64x64 by mirroring each right leg/arm UV face onto left leg/arm
            mirrorLegacyLimb(canvas, scaledLegacy, srcX = 0, srcY = 16, dstX = 16, dstY = 48)
            mirrorLegacyLimb(canvas, scaledLegacy, srcX = 40, srcY = 16, dstX = 32, dstY = 48)

            if (scaledLegacy !== source) scaledLegacy.recycle()
            upgraded.copy(Bitmap.Config.ARGB_8888, false).also { upgraded.recycle() }
        } else {
            if (w == SKIN_SIZE && h == SKIN_SIZE) {
                if (source.config == Bitmap.Config.ARGB_8888 && !source.isMutable) {
                    source
                } else {
                    source.copy(Bitmap.Config.ARGB_8888, false)
                }
            } else {
                val scaled = Bitmap.createScaledBitmap(source, SKIN_SIZE, SKIN_SIZE, false)
                if (scaled.isMutable || scaled.config != Bitmap.Config.ARGB_8888) {
                    scaled.copy(Bitmap.Config.ARGB_8888, false).also {
                        if (scaled !== source) scaled.recycle()
                    }
                } else {
                    scaled
                }
            }
        }
    }

    private fun mirrorLegacyLimb(canvas: Canvas, src: Bitmap, srcX: Int, srcY: Int, dstX: Int, dstY: Int) {
        fun drawFlipped(sx: Int, sy: Int, sw: Int, sh: Int, dx: Int, dy: Int) {
            val sub = Bitmap.createBitmap(src, sx, sy, sw, sh)
            val m = Matrix().apply { preScale(-1f, 1f) }
            val flipped = Bitmap.createBitmap(sub, 0, 0, sw, sh, m, false)
            canvas.drawBitmap(flipped, Rect(0, 0, sw, sh), Rect(dx, dy, dx + sw, dy + sh), null)
            sub.recycle()
            flipped.recycle()
        }
        // Top & bottom caps
        drawFlipped(srcX + 4, srcY + 0, 4, 4, dstX + 4, dstY + 0)
        drawFlipped(srcX + 8, srcY + 0, 4, 4, dstX + 8, dstY + 0)
        // Outer / Inner swap + horizontal flip so shading and sleeve seams match
        drawFlipped(srcX + 0, srcY + 4, 4, 12, dstX + 8, dstY + 4)
        drawFlipped(srcX + 8, srcY + 4, 4, 12, dstX + 0, dstY + 4)
        // Front & Back flipped horizontally
        drawFlipped(srcX + 4, srcY + 4, 4, 12, dstX + 4, dstY + 4)
        drawFlipped(srcX + 12, srcY + 4, 4, 12, dstX + 12, dstY + 4)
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
        return bmp.copy(Bitmap.Config.ARGB_8888, false).also { bmp.recycle() }
    }
}
