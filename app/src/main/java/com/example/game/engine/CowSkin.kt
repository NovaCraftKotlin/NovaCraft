package com.example.game.engine

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils

/**
 * Redesigned 64x64 Minecraft Cow skin texture (NovaCraft 1.1.5 Part 3):
 * - Rich mottled chocolate & chestnut coat with asymmetrical cream-white dairy patches
 * - Detailed face with expressive glossy eyes, subtle brow shading, and 3D muzzle snout
 * - Anatomical UV regions for flared Ears (8, 48, 4x4), Snout (0, 48, 6x4), Tail (14, 48, 4x8),
 *   banded Horns (28, 0, 4x4), and 4-teat Udder (32, 0, 6x4)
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
            val pixels = generateCowPixels()
            val bmp = Bitmap.createBitmap(SKIN_SIZE, SKIN_SIZE, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, SKIN_SIZE, 0, 0, SKIN_SIZE, SKIN_SIZE)
            return bmp.also { cachedBitmap = it }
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

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun generateCowPixels(): IntArray {
        val pixels = IntArray(SKIN_SIZE * SKIN_SIZE) // 0 = transparent

        fun setPx(x: Int, y: Int, color: Int) {
            if (x in 0 until SKIN_SIZE && y in 0 until SKIN_SIZE) {
                pixels[y * SKIN_SIZE + x] = color
            }
        }

        val brownDeep = rgb(52, 37, 25)
        val brownDark = rgb(68, 49, 34)
        val brownBase = rgb(86, 63, 44)
        val brownWarm = rgb(104, 78, 56)

        val whiteBright = rgb(236, 232, 224)
        val whiteBase = rgb(222, 217, 208)
        val whiteShade = rgb(198, 192, 182)

        val eyeWhite = rgb(246, 246, 246)
        val eyeIris = rgb(24, 20, 20)
        val eyeGlint = rgb(82, 72, 70)

        val snoutLight = rgb(220, 174, 170)
        val snoutBase = rgb(198, 148, 146)
        val snoutShade = rgb(168, 118, 116)
        val nostril = rgb(72, 42, 42)

        val hornTip = rgb(206, 200, 188)
        val hornMid = rgb(160, 152, 140)
        val hornBase = rgb(112, 104, 94)

        val earInner = rgb(212, 154, 156)

        val udderPink = rgb(238, 168, 176)
        val udderTeat = rgb(206, 124, 136)

        val hoofDark = rgb(36, 30, 26)
        val hoofMid = rgb(54, 46, 40)

        fun brownTex(x: Int, y: Int): Int {
            val h = (x * 7 + y * 13 + x * y * 3) and 15
            return when {
                h <= 2 -> brownDeep
                h <= 6 -> brownDark
                h >= 13 -> brownWarm
                else -> brownBase
            }
        }

        fun whiteTex(x: Int, y: Int): Int {
            val h = (x * 5 + y * 11) % 7
            return when {
                h == 0 -> whiteShade
                h >= 5 -> whiteBright
                else -> whiteBase
            }
        }

        // ============================================================
        // 1. HEAD (8w x 8h x 6d) in y = 0..13
        // ============================================================
        // Top (6, 0, 8x6)
        for (y in 0 until 6) {
            for (x in 0 until 8) {
                val isWhite = (x in 2..4 && y in 1..5) || (x == 5 && y in 0..2)
                setPx(6 + x, y, if (isWhite) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Bottom (14, 0, 8x6)
        for (y in 0 until 6) {
            for (x in 0 until 8) {
                setPx(14 + x, y, if (x in 2..5 && y <= 2) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // West / Right side (0, 6, 6x8)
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
                val isBrow = (y == 2 && (x <= 1 || x >= 6))
                val isWhiteBlaze = (x in 3..4 && y in 0..4) || (x == 2 && y in 0..1)
                val c = when {
                    isNostril -> nostril
                    isSnout -> if (y == 7) snoutShade else if (y == 5 && x in 2..5) snoutLight else snoutBase
                    isLeftEyeW || isRightEyeW -> eyeWhite
                    isLeftEyeP || isRightEyeP -> eyeIris
                    isBrow -> brownDeep
                    isWhiteBlaze -> whiteTex(x, y)
                    else -> brownTex(x, y)
                }
                setPx(6 + x, 6 + y, c)
            }
        }
        // East / Left side (14, 6, 6x8)
        for (y in 0 until 8) {
            for (x in 0 until 6) {
                val isWhite = (x in 1..3 && y in 3..6)
                setPx(14 + x, 6 + y, if (isWhite) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Back head (20, 6, 8x8)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isSpot = (x in 2..4 && y in 2..4)
                setPx(20 + x, 6 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }

        // ============================================================
        // 2. HORNS (28, 0, 4x4) & 4-TEAT UDDER (32, 0, 6x4)
        // ============================================================
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                setPx(
                    28 + x, y,
                    when (y) {
                        0 -> hornTip
                        1 -> hornMid
                        2 -> if (x % 2 == 0) hornMid else hornBase
                        else -> hornBase
                    }
                )
            }
        }
        for (y in 0 until 4) {
            for (x in 0 until 6) {
                val isTeat = (y == 1 || y == 2) && (x == 1 || x == 4)
                setPx(32 + x, y, if (isTeat) udderTeat else udderPink)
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
                        isHoof -> if (y == 10 && x % 2 == 0) hoofMid else hoofDark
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
                setPx(60 + x, y, hoofDark)
            }
        }

        // ============================================================
        // 4. TORSO (12w x 10h x 18l) in y = 16..45
        // ============================================================
        // Top (+Y, 12x18) at (0, 16)
        for (y in 0 until 18) {
            for (x in 0 until 12) {
                val isSpot = (x in 1..5 && y in 2..6) ||
                    (x in 6..10 && y in 8..14) ||
                    (x in 0..3 && y in 12..16)
                setPx(x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // Bottom (-Y, 12x18) at (12, 16)
        for (y in 0 until 18) {
            for (x in 0 until 12) {
                val isSpot = (x in 2..9 && y in 4..12)
                setPx(12 + x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // East flank (+X, 18x10) at (24, 16)
        for (y in 0 until 10) {
            for (x in 0 until 18) {
                val isSpot = (x in 2..7 && y in 1..6) ||
                    (x in 11..15 && y in 3..8) ||
                    (x in 8..10 && y in 0..2)
                setPx(24 + x, 16 + y, if (isSpot) whiteTex(x, y) else brownTex(x, y))
            }
        }
        // West flank (-X, 18x10) at (42, 16)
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
                val isSpot = (x in 3..8 && y in 2..7)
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

        // ============================================================
        // 5. NEW REDESIGNED 3D ANATOMY PARTS IN y = 48..55
        // ============================================================
        // Protruding 3D Snout / Muzzle (0, 48, 6x4)
        for (y in 0 until 4) {
            for (x in 0 until 6) {
                val isNostril = (y == 1 && (x == 1 || x == 4))
                val c = when {
                    isNostril -> nostril
                    y == 0 -> snoutLight
                    y == 3 -> snoutShade
                    else -> snoutBase
                }
                setPx(x, 48 + y, c)
            }
        }

        // Flared 3D Ears (8, 48, 4x4)
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                val isInner = (x in 1..2 && y in 1..2)
                setPx(8 + x, 48 + y, if (isInner) earInner else brownDark)
            }
        }

        // Swishing 3D Tail with dark tuft (14, 48, 4x8)
        for (y in 0 until 8) {
            for (x in 0 until 4) {
                val c = when {
                    y >= 6 -> hoofDark
                    y == 5 -> brownDeep
                    else -> brownTex(x, y)
                }
                setPx(14 + x, 48 + y, c)
            }
        }

        // Subtle glint highlight on front eye iris pixels so they catch the light cleanly
        setPx(7, 9, eyeGlint)
        setPx(12, 9, eyeGlint)

        return pixels
    }
}
