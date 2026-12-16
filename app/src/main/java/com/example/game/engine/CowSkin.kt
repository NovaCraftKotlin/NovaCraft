package com.example.game.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLUtils

/**
 * Generates an authentic 64x64 classic Minecraft Cow skin texture:
 * - Head (8x8x6): brown coat, white forehead stripe, side-set cow eyes, pinkish-gray snout, horns
 * - Body (12x18x10): chocolate brown with dairy white/cream spots and pink udder
 * - Legs (4x12x4): brown & white patched legs with dark hooves
 */
object CowSkin {

    const val SKIN_SIZE = 64

    @Volatile
    private var cachedBitmap: Bitmap? = null
    private val lock = Any()

    fun preload() {
        ensureBitmap()
    }

    private fun ensureBitmap(): Bitmap {
        cachedBitmap?.let { return it }
        synchronized(lock) {
            cachedBitmap?.let { return it }
            return buildCowBitmap().also { cachedBitmap = it }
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

    fun uvRect(px: Int, py: Int, pw: Int, ph: Int): FloatArray {
        val eps = 0.05f / SKIN_SIZE
        val uMin = px / SKIN_SIZE.toFloat() + eps
        val vMin = py / SKIN_SIZE.toFloat() + eps
        val uMax = (px + pw) / SKIN_SIZE.toFloat() - eps
        val vMax = (py + ph) / SKIN_SIZE.toFloat() - eps
        return floatArrayOf(uMin, vMin, uMax, vMax)
    }

    private fun buildCowBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(SKIN_SIZE, SKIN_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SKIN_SIZE * SKIN_SIZE) { Color.TRANSPARENT }

        fun setPx(x: Int, y: Int, color: Int) {
            if (x in 0 until SKIN_SIZE && y in 0 until SKIN_SIZE) {
                pixels[y * SKIN_SIZE + x] = color
            }
        }

        val brownDark = Color.rgb(58, 44, 32)
        val brownBase = Color.rgb(72, 55, 41)
        val brownLight = Color.rgb(86, 66, 50)

        val whiteBase = Color.rgb(228, 224, 218)
        val whiteShade = Color.rgb(206, 202, 194)

        val eyeWhite = Color.rgb(245, 245, 245)
        val eyePupil = Color.rgb(28, 24, 24)

        val snoutBase = Color.rgb(198, 150, 148)
        val snoutShade = Color.rgb(174, 126, 124)
        val nostril = Color.rgb(74, 48, 48)

        val hornLight = Color.rgb(178, 172, 162)
        val hornDark = Color.rgb(138, 132, 122)

        val udderPink = Color.rgb(235, 162, 170)
        val udderShade = Color.rgb(212, 134, 144)

        val hoofColor = Color.rgb(38, 32, 28)

        fun brownTex(x: Int, y: Int): Int = when {
            (x * 3 + y * 5) % 7 == 0 -> brownLight
            (x + y * 2) % 4 == 0 -> brownDark
            else -> brownBase
        }

        fun whiteTex(x: Int, y: Int): Int = if ((x + y * 3) % 5 == 0) whiteShade else whiteBase

        // ============================================================
        // 1. HEAD (8w x 8h x 6d) in y = 0..13
        // ============================================================
        // Top (6, 0, 8x6)
        for (y in 0 until 6) {
            for (x in 0 until 8) {
                val isWhite = (x in 2..4 && y in 2..5) || (x in 5..6 && y in 0..2)
                setPx(6 + x, y, if (isWhite) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Bottom (14, 0, 8x6)
        for (y in 0 until 6) {
            for (x in 0 until 8) {
                setPx(14 + x, y, if (x in 2..5 && y <= 2) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Right side (0, 6, 6x8)
        for (y in 0 until 8) {
            for (x in 0 until 6) {
                val isWhite = (x in 1..4 && y in 2..5)
                setPx(x, 6 + y, if (isWhite) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Front face (6, 6, 8x8)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isSnout = (y in 5..7 && x in 1..6)
                val isNostril = (y == 6 && (x == 2 || x == 5))
                val isLeftEyeW = (y == 3 && x == 0)
                val isLeftEyeP = (y == 3 && x == 1)
                val isRightEyeP = (y == 3 && x == 6)
                val isRightEyeW = (y == 3 && x == 7)
                val isWhiteBlaze = (x in 3..4 && y in 0..4) || (x == 2 && y in 0..1)
                val c = when {
                    isNostril -> nostril
                    isSnout -> if (y == 7) snoutShade else snoutBase
                    isLeftEyeW || isRightEyeW -> eyeWhite
                    isLeftEyeP || isRightEyeP -> eyePupil
                    isWhiteBlaze -> whiteTex(x, y)
                    else -> brownTex(x, y)
                }
                setPx(6 + x, 6 + y, c)
            }
        }
        // Left side (14, 6, 6x8)
        for (y in 0 until 8) {
            for (x in 0 until 6) {
                val isWhite = (x in 1..3 && y in 3..6)
                setPx(14 + x, 6 + y, if (isWhite) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Back head (20, 6, 8x8)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                setPx(20 + x, 6 + y, brownTex(x, y))
            }
        }

        // ============================================================
        // 2. HORNS (28, 0, 4x4) & UDDER (32, 0, 6x4)
        // ============================================================
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                setPx(28 + x, y, if (y == 0) hornLight else if ((x + y) % 2 == 0) hornLight else hornDark)
            }
        }
        for (y in 0 until 4) {
            for (x in 0 until 6) {
                setPx(32 + x, y, if ((x + y) % 3 == 0) udderShade else udderPink)
            }
        }

        // ============================================================
        // 3. LEGS (4x12x4) in x = 40..63, y = 0..11
        // ============================================================
        for (y in 0 until 12) {
            for (x in 0 until 16) {
                val isHoof = y >= 10
                val isSpot = !isHoof && ((x % 4 in 1..2 && y in 2..5) || (x % 4 in 0..1 && y in 6..8))
                setPx(
                    40 + x, y,
                    when {
                        isHoof -> hoofColor
                        isSpot -> whiteTex(x, y)
                        else -> brownTex(x, y)
                    }
                )
            }
        }
        // Leg top (56, 0, 4x4) & bottom hoof (60, 0, 4x4)
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                setPx(56 + x, y, brownTex(x, y))
                setPx(60 + x, y, hoofColor)
            }
        }

        // ============================================================
        // 4. TORSO (12w x 10h x 18l) in y = 16..51
        // ============================================================
        // Top (+Y, 12x18) at (0, 16)
        for (y in 0 until 18) {
            for (x in 0 until 12) {
                val isSpot = (x in 1..5 && y in 2..6) ||
                    (x in 6..10 && y in 8..13) ||
                    (x in 0..3 && y in 12..16)
                setPx(x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Bottom (-Y, 12x18) at (12, 16)
        for (y in 0 until 18) {
            for (x in 0 until 12) {
                val isSpot = (x in 2..8 && y in 4..11)
                setPx(12 + x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Left flank (+X, 18x10) at (24, 16)
        for (y in 0 until 10) {
            for (x in 0 until 18) {
                val isSpot = (x in 2..7 && y in 1..6) ||
                    (x in 11..15 && y in 3..8) ||
                    (x in 8..10 && y in 0..2)
                setPx(24 + x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Right flank (-X, 18x10) at (42, 16)
        for (y in 0 until 10) {
            for (x in 0 until 18) {
                val isSpot = (x in 3..8 && y in 2..7) ||
                    (x in 12..16 && y in 0..5) ||
                    (x in 0..2 && y in 5..8)
                setPx(42 + x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Front chest (+Z, 12x10) at (0, 36)
        for (y in 0 until 10) {
            for (x in 0 until 12) {
                val isSpot = (x in 3..7 && y in 2..7)
                setPx(x, 36 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Back rump (-Z, 12x10) at (12, 36)
        for (y in 0 until 10) {
            for (x in 0 until 12) {
                val isSpot = (x in 1..4 && y in 1..5) || (x in 7..10 && y in 4..8)
                setPx(12 + x, 36 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }

        bmp.setPixels(pixels, 0, SKIN_SIZE, 0, 0, SKIN_SIZE, SKIN_SIZE)
        return bmp
    }
}
