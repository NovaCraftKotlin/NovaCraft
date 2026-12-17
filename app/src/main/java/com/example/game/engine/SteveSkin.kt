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

    private fun buildSteveBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(SKIN_SIZE, SKIN_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SKIN_SIZE * SKIN_SIZE) { Color.TRANSPARENT }

        fun setPx(x: Int, y: Int, color: Int) {
            if (x in 0 until SKIN_SIZE && y in 0 until SKIN_SIZE) {
                pixels[y * SKIN_SIZE + x] = color
            }
        }

        // Classic Steve Palette
        val hairDark = Color.rgb(47, 29, 15)
        val hairMid = Color.rgb(66, 42, 23)
        val hairLight = Color.rgb(82, 53, 30)

        val skinBase = Color.rgb(198, 144, 114)
        val skinLight = Color.rgb(212, 159, 129)
        val skinShade = Color.rgb(176, 121, 91)
        val skinDeep = Color.rgb(152, 99, 71)

        val eyeWhite = Color.rgb(245, 245, 248)
        val eyeIris = Color.rgb(73, 65, 168)
        val noseColor = Color.rgb(162, 102, 74)
        val goateeDark = Color.rgb(104, 60, 40)
        val mouthShade = Color.rgb(138, 82, 61)

        val cyanBase = Color.rgb(0, 170, 170)
        val cyanLight = Color.rgb(22, 190, 190)
        val cyanShade = Color.rgb(0, 142, 142)
        val cyanDeep = Color.rgb(0, 114, 114)

        val denimBase = Color.rgb(45, 58, 142)
        val denimLight = Color.rgb(58, 74, 168)
        val denimShade = Color.rgb(34, 44, 114)
        val denimDeep = Color.rgb(26, 33, 92)

        val shoeBase = Color.rgb(92, 92, 98)
        val shoeDark = Color.rgb(66, 66, 72)
        val shoeSole = Color.rgb(48, 48, 52)

        fun hairTex(x: Int, y: Int): Int = when {
            (x * 3 + y * 5) % 7 == 0 -> hairLight
            (x + y * 2) % 4 == 0 -> hairDark
            else -> hairMid
        }

        fun skinTex(x: Int, y: Int): Int = when {
            (x * 5 + y * 3) % 9 == 0 -> skinLight
            (x + y * 4) % 7 == 0 -> skinShade
            else -> skinBase
        }

        fun cyanTex(x: Int, y: Int): Int = when {
            (x * 3 + y * 7) % 8 == 0 -> cyanLight
            (x + y * 3) % 5 == 0 -> cyanShade
            else -> cyanBase
        }

        fun denimTex(x: Int, y: Int): Int = when {
            (x * 3 + y * 5) % 8 == 0 -> denimLight
            (x + y * 2) % 5 == 0 -> denimShade
            else -> denimBase
        }

        // ============================================================
        // 1. HEAD (8x8x8)
        // ============================================================
        // Top (8, 0, 8x8) - full hair
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                setPx(8 + x, y, hairTex(x, y))
            }
        }
        // Bottom (16, 0, 8x8) - skin neck base
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                setPx(16 + x, y, if (x in 2..5 && y in 2..5) skinShade else skinBase)
            }
        }
        // Front (8, 8, 8x8) - Classic Steve face!
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isHair = y <= 1 || (y == 2 && (x == 0 || x == 7))
                val isLeftWhite = (y == 4 && x == 1)
                val isLeftIris = (y == 4 && x == 2)
                val isRightIris = (y == 4 && x == 5)
                val isRightWhite = (y == 4 && x == 6)
                val isNose = (y == 5 && x in 3..4)
                val isGoatee = (y == 6 && (x == 2 || x == 5)) || (y == 7 && x in 2..5)
                val isMouth = (y == 6 && x in 3..4)

                val c = when {
                    isHair -> hairTex(x, y)
                    isLeftWhite || isRightWhite -> eyeWhite
                    isLeftIris || isRightIris -> eyeIris
                    isNose -> noseColor
                    isGoatee -> goateeDark
                    isMouth -> mouthShade
                    else -> skinTex(x, y)
                }
                setPx(8 + x, 8 + y, c)
            }
        }
        // Right side of head (0, 8, 8x8) - x=0 is back (-Z), x=7 is front (+Z)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isHair = when {
                    y <= 2 -> true
                    y in 3..4 -> x <= 3
                    y in 5..6 -> x <= 2
                    else -> false
                }
                setPx(x, 8 + y, if (isHair) hairTex(x, y) else skinTex(x, y))
            }
        }
        // Left side of head (16, 8, 8x8) - x=0 is front (+Z), x=7 is back (-Z)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isHair = when {
                    y <= 2 -> true
                    y in 3..4 -> x >= 4
                    y in 5..6 -> x >= 5
                    else -> false
                }
                setPx(16 + x, 8 + y, if (isHair) hairTex(x, y) else skinTex(x, y))
            }
        }
        // Back of head (24, 8, 8x8) - hair down to nape
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val isHair = y <= 6 || x == 0 || x == 7
                setPx(24 + x, 8 + y, if (isHair) hairTex(x, y) else skinShade)
            }
        }

        // ============================================================
        // 2. TORSO (8x12x4)
        // ============================================================
        // Top (20, 16, 8x4)
        for (y in 0 until 4) {
            for (x in 0 until 8) {
                val isNeck = (x in 2..5 && y in 1..2)
                setPx(20 + x, 16 + y, if (isNeck) skinShade else cyanTex(x, y))
            }
        }
        // Bottom (28, 16, 8x4)
        for (y in 0 until 4) {
            for (x in 0 until 8) {
                setPx(28 + x, 16 + y, denimTex(x, y))
            }
        }
        // Right side (16, 20, 4x12)
        for (y in 0 until 12) {
            for (x in 0 until 4) {
                val c = if (y == 11) cyanDeep else cyanTex(x, y)
                setPx(16 + x, 20 + y, c)
            }
        }
        // Front (20, 20, 8x12) - Cyan shirt + iconic V-neck skin notch + tucked hem
        for (y in 0 until 12) {
            for (x in 0 until 8) {
                val isCollarSkin = (y == 0 && x in 2..5) || (y == 1 && x in 3..4)
                val isCollarRim = (y == 0 && (x == 1 || x == 6)) || (y == 1 && (x == 2 || x == 5)) || (y == 2 && x in 3..4)
                val isDenimCorner = (y == 11 && x in 5..7) || (y == 10 && x == 7)
                val isHemShade = (y == 11 && !isDenimCorner) || (y == 9 && x in 1..4)

                val c = when {
                    isCollarSkin -> skinBase
                    isCollarRim -> cyanDeep
                    isDenimCorner -> denimShade
                    isHemShade -> cyanShade
                    else -> cyanTex(x, y)
                }
                setPx(20 + x, 20 + y, c)
            }
        }
        // Left side (28, 20, 4x12)
        for (y in 0 until 12) {
            for (x in 0 until 4) {
                val c = if (y == 11) denimShade else cyanTex(x, y)
                setPx(28 + x, 20 + y, c)
            }
        }
        // Back (32, 20, 8x12)
        for (y in 0 until 12) {
            for (x in 0 until 8) {
                val c = when {
                    y == 11 -> cyanDeep
                    y in 0..1 && x in 2..5 -> cyanShade
                    else -> cyanTex(x, y)
                }
                setPx(32 + x, 20 + y, c)
            }
        }

        // ============================================================
        // 3. RIGHT ARM (4x12x4) at (40, 16) & LEFT ARM (4x12x4) at (32, 48)
        // ============================================================
        fun paintArm(baseX: Int, baseY: Int) {
            // Top shoulder cap (baseX+4, baseY, 4x4)
            for (y in 0 until 4) {
                for (x in 0 until 4) {
                    setPx(baseX + 4 + x, baseY + y, cyanTex(x, y))
                }
            }
            // Bottom fist/palm (baseX+8, baseY, 4x4)
            for (y in 0 until 4) {
                for (x in 0 until 4) {
                    setPx(baseX + 8 + x, baseY + y, if (x in 1..2 && y in 1..2) skinDeep else skinShade)
                }
            }
            // 4 vertical sides: Outer, Front, Inner, Back (width 16 total, height 12)
            for (y in 0 until 12) {
                for (x in 0 until 16) {
                    val c = when {
                        y <= 2 -> cyanTex(x, y)
                        y == 3 -> cyanDeep // Crisp sleeve cuff
                        y == 4 -> skinShade // Wrist shadow below sleeve
                        y == 11 -> skinDeep // Knuckle / bottom fist edge
                        y == 10 && x % 2 == 0 -> skinShade
                        else -> skinTex(x, y)
                    }
                    setPx(baseX + x, baseY + 4 + y, c)
                }
            }
        }
        paintArm(40, 16)
        paintArm(32, 48)

        // ============================================================
        // 4. RIGHT LEG (4x12x4) at (0, 16) & LEFT LEG at (16, 48)
        // ============================================================
        fun paintLeg(baseX: Int, baseY: Int) {
            // Top hip (baseX+4, baseY, 4x4)
            for (y in 0 until 4) {
                for (x in 0 until 4) {
                    setPx(baseX + 4 + x, baseY + y, denimShade)
                }
            }
            // Bottom shoe sole (baseX+8, baseY, 4x4)
            for (y in 0 until 4) {
                for (x in 0 until 4) {
                    setPx(baseX + 8 + x, baseY + y, shoeSole)
                }
            }
            // 4 vertical leg sides
            for (y in 0 until 12) {
                for (x in 0 until 16) {
                    val c = when {
                        y == 0 -> denimDeep // Waistband
                        y == 5 && (x % 4 in 1..2) -> denimLight // Knee highlight
                        y <= 9 -> denimTex(x, y)
                        y == 10 -> shoeBase // Upper sneaker/boot
                        else -> shoeDark // Boot heel/sole trim
                    }
                    setPx(baseX + x, baseY + 4 + y, c)
                }
            }
        }
        paintLeg(0, 16)
        paintLeg(16, 48)

        bmp.setPixels(pixels, 0, SKIN_SIZE, 0, 0, SKIN_SIZE, SKIN_SIZE)
        return bmp
    }
}
