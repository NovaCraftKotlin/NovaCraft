package com.example.game.engine

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * NovaCraft 0.2.0 Visual Update Texture Atlas:
 * Completely redesigned 16x16 cohesive pixel-art textures with layered shading,
 * directional highlights, organic stone strata, sculpted wood grain, crisp foliage,
 * vibrant ores/minerals, detailed mechanisms, and Sun/Moon celestial tiles.
 */
object TextureAtlas {

    const val ATLAS_GRID_SIZE = 16 // 16x16 tiles = 256 tiles
    const val TILE_PIXELS = 16
    const val ATLAS_SIZE = ATLAS_GRID_SIZE * TILE_PIXELS // 256x256 pixels

    const val TILE_STEVE_SLEEVE = 16
    const val TILE_STEVE_SKIN = 17
    const val TILE_STEVE_HEAD = 18
    const val TILE_STEVE_PANTS = 19
    const val TILE_CRACK_START = 20 // 20..29: 10 authentic MCPE destruction crack stages
    const val TILE_STEAK = 59

    // Redstone & Mechanism tiles (60..106)
    const val TILE_REDSTONE_DUST_ITEM = 60
    const val TILE_REDSTONE_WIRE_OFF = 61
    const val TILE_REDSTONE_WIRE_ON = 62
    const val TILE_REPEATER_ITEM = 63
    const val TILE_REPEATER_TOP_OFF = 64
    const val TILE_REPEATER_TOP_ON = 65
    const val TILE_REPEATER_SIDE = 66
    const val TILE_LAMP_OFF = 67
    const val TILE_LAMP_ON = 68
    const val TILE_PISTON_TOP_WOOD = 69
    const val TILE_PISTON_TOP_STICKY = 70
    const val TILE_PISTON_SIDE = 71
    const val TILE_PISTON_BOTTOM = 72
    const val TILE_PISTON_INNER = 73
    const val TILE_PISTON_SHAFT = 74
    const val TILE_TORCH_REDSTONE_ON = 75
    const val TILE_TORCH_REDSTONE_OFF = 76
    const val TILE_REDSTONE_TORCH_ITEM = 77
    const val TILE_LEVER_ITEM = 78
    const val TILE_LEVER_STICK = 79
    const val TILE_BUTTON_ITEM = 80
    const val TILE_PRESSURE_PLATE_ITEM = 81
    const val TILE_REDSTONE_BLOCK = 82
    const val TILE_TNT_TOP = 83
    const val TILE_TNT_SIDE = 84
    const val TILE_TNT_BOTTOM = 85
    const val TILE_DOOR_ITEM = 86
    const val TILE_DOOR_TOP = 87
    const val TILE_DOOR_BOTTOM = 88
    const val TILE_TRAPDOOR = 89
    const val TILE_TORCH_ITEM = 90
    const val TILE_TORCH_3D = 91
    const val TILE_STICK = 92
    const val TILE_COAL = 93
    const val TILE_IRON_INGOT = 94
    const val TILE_GOLD_INGOT = 95
    const val TILE_DIAMOND = 96
    const val TILE_WOOD_PICKAXE = 97
    const val TILE_STONE_PICKAXE = 98
    const val TILE_IRON_PICKAXE = 99
    const val TILE_DIAMOND_PICKAXE = 100
    const val TILE_IRON_SWORD = 101
    const val TILE_DIAMOND_SWORD = 102
    const val TILE_FLINT_AND_STEEL = 103
    const val TILE_SLIMEBALL = 104
    const val TILE_GUNPOWDER = 105
    const val TILE_FURNACE_FRONT_LIT = 106
    const val TILE_SUN = 107
    const val TILE_MOON = 108
    const val TILE_FENCE_ITEM = 109
    const val TILE_FENCE_GATE_ITEM = 110
    const val TILE_PISTON_HEAD_RIM = 111
    const val TILE_WOOD_SWORD = 112
    const val TILE_STONE_SWORD = 113
    const val TILE_GOLD_PICKAXE = 114
    const val TILE_GOLD_SWORD = 115
    const val TILE_APPLE = 116
    const val TILE_COW_SPAWN_EGG = 117
    const val TOTAL_TILES = 118

    @Volatile
    private var cachedBitmap: Bitmap? = null
    private val bitmapLock = Any()

    fun preload() {
        ensureAtlasBitmap()
        for (i in 0 until TOTAL_TILES) {
            getTilePixels(i)
        }
    }

    private fun ensureAtlasBitmap(): Bitmap {
        cachedBitmap?.let { return it }
        synchronized(bitmapLock) {
            cachedBitmap?.let { return it }
            return createAtlasBitmap().also { cachedBitmap = it }
        }
    }

    fun loadTexture(): Int {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val newTextureId = textures[0]

        val bitmap = ensureAtlasBitmap()

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, newTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        return newTextureId
    }

    fun getTileUV(tileIndex: Int): FloatArray {
        val col = tileIndex % ATLAS_GRID_SIZE
        val row = tileIndex / ATLAS_GRID_SIZE
        val step = 1.0f / ATLAS_GRID_SIZE
        val subTexel = 0.05f / ATLAS_SIZE

        val uMin = col * step + subTexel
        val vMin = row * step + subTexel
        val uMax = (col + 1) * step - subTexel
        val vMax = (row + 1) * step - subTexel

        return floatArrayOf(uMin, vMin, uMax, vMax)
    }

    /**
     * Returns UV rect [uMin, vMin, uMax, vMax] for a pixel sub-rectangle (px, py, pw, ph)
     * within a 16x16 tile so thin geometry (doors, fences, pistons, torches) never squishes UVs.
     */
    fun getTileSubUV(tileIndex: Int, px: Int, py: Int, pw: Int, ph: Int): FloatArray {
        val col = tileIndex % ATLAS_GRID_SIZE
        val row = tileIndex / ATLAS_GRID_SIZE
        val baseX = col * TILE_PIXELS
        val baseY = row * TILE_PIXELS
        val subTexel = 0.05f / ATLAS_SIZE

        val uMin = (baseX + px) / ATLAS_SIZE.toFloat() + subTexel
        val vMin = (baseY + py) / ATLAS_SIZE.toFloat() + subTexel
        val uMax = (baseX + px + pw) / ATLAS_SIZE.toFloat() - subTexel
        val vMax = (baseY + py + ph) / ATLAS_SIZE.toFloat() - subTexel
        return floatArrayOf(uMin, vMin, uMax, vMax)
    }

    /**
     * Returns tight texel-safe UV rect [uMin, vMin, uMax, vMax] for a single pixel (px, py)
     * in a 16x16 tile, preventing edge bleeding on 3D extruded item voxels.
     */
    fun getTilePixelUV(tileIndex: Int, px: Int, py: Int): FloatArray {
        val col = tileIndex % ATLAS_GRID_SIZE
        val row = tileIndex / ATLAS_GRID_SIZE
        val baseX = col * TILE_PIXELS
        val baseY = row * TILE_PIXELS
        val inset = 0.18f / ATLAS_SIZE.toFloat()

        val uMin = (baseX + px) / ATLAS_SIZE.toFloat() + inset
        val vMin = (baseY + py) / ATLAS_SIZE.toFloat() + inset
        val uMax = (baseX + px + 1) / ATLAS_SIZE.toFloat() - inset
        val vMax = (baseY + py + 1) / ATLAS_SIZE.toFloat() - inset
        return floatArrayOf(uMin, vMin, uMax, vMax)
    }

    fun getAtlasBitmap(): Bitmap = ensureAtlasBitmap()

    private fun createAtlasBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(ATLAS_SIZE, ATLAS_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(ATLAS_SIZE * ATLAS_SIZE)

        for (tileIndex in 0 until TOTAL_TILES) {
            val tilePixels = generateTilePixels(tileIndex)
            val tileCol = tileIndex % ATLAS_GRID_SIZE
            val tileRow = tileIndex / ATLAS_GRID_SIZE
            val startX = tileCol * TILE_PIXELS
            val startY = tileRow * TILE_PIXELS

            for (y in 0 until TILE_PIXELS) {
                for (x in 0 until TILE_PIXELS) {
                    val atlasX = startX + x
                    val atlasY = startY + y
                    pixels[atlasY * ATLAS_SIZE + atlasX] = tilePixels[y * TILE_PIXELS + x]
                }
            }
        }

        bmp.setPixels(pixels, 0, ATLAS_SIZE, 0, 0, ATLAS_SIZE, ATLAS_SIZE)
        return bmp
    }

    private val cachedTilePixels = ConcurrentHashMap<Int, IntArray>()

    fun getTilePixels(tileIndex: Int): IntArray {
        return cachedTilePixels.getOrPut(tileIndex) {
            generateTilePixels(tileIndex)
        }
    }

    // Smooth deterministic tileable hash value in [0f, 1f]
    private fun hash2(x: Int, y: Int, seed: Int): Float {
        val wx = (x and 15)
        val wy = (y and 15)
        var h = wx * 374761393 + wy * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535.0f
    }

    // Coherent tileable 16x16 soft noise combining two octaves so textures look sculpted instead of noisy
    private fun coherentNoise(x: Int, y: Int, seed: Int): Float {
        val gx = x / 2
        val gy = y / 2
        val fx = (x and 1) * 0.5f
        val fy = (y and 1) * 0.5f
        val n00 = hash2(gx, gy, seed)
        val n10 = hash2(gx + 1, gy, seed)
        val n01 = hash2(gx, gy + 1, seed)
        val n11 = hash2(gx + 1, gy + 1, seed)
        val top = n00 + (n10 - n00) * fx
        val bot = n01 + (n11 - n01) * fx
        val coarse = top + (bot - top) * fy
        val fine = hash2(x, y, seed + 91)
        return coarse * 0.68f + fine * 0.32f
    }

    private inline fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private inline fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun shadeColor(base: Int, factor: Float): Int {
        val a = (base ushr 24) and 0xFF
        val r = (((base ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((base ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((base and 0xFF) * factor).toInt().coerceIn(0, 255)
        return argb(a, r, g, b)
    }

    private fun generateTilePixels(tileIndex: Int): IntArray {
        Atlas14w07aData.getTileOrNull(tileIndex)?.let { return it }

        val p = IntArray(TILE_PIXELS * TILE_PIXELS)
        val rng = Random((tileIndex * 19937 + 777).toLong())

        when (tileIndex) {
            0 -> { // 0: Grass Top (Vibrant lush meadow tufts with micro-blade contrast)
                val palette = intArrayOf(
                    rgb(60, 114, 30),   // Deep tuft shadow
                    rgb(80, 144, 42),   // Rich grass
                    rgb(98, 168, 52),   // Meadow mid
                    rgb(118, 188, 66),  // Sunlit blade
                    rgb(142, 208, 82)   // Bright blade tip
                )
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val blade = coherentNoise(x, y / 2 + x / 4, 101)
                        val cluster = coherentNoise(x + 3, y + 7, 202)
                        val v = blade * 0.58f + cluster * 0.42f
                        val idx = when {
                            v < 0.20f -> 0
                            v < 0.44f -> 1
                            v < 0.68f -> 2
                            v < 0.87f -> 3
                            else -> 4
                        }
                        p[y * 16 + x] = palette[idx]
                    }
                }
            }
            1 -> { // 1: Grass Side (Sculpted grassy overhang + root border + rich dirt strata)
                val fringeDepths = intArrayOf(3, 4, 5, 4, 3, 5, 6, 4, 3, 4, 5, 6, 5, 4, 4, 3)
                val grassLights = intArrayOf(rgb(122, 192, 68), rgb(100, 168, 52), rgb(80, 142, 42))
                val grassShadow = rgb(54, 98, 26)
                val rootShadow = rgb(70, 46, 28)
                val dirtPalette = intArrayOf(
                    rgb(92, 62, 40),
                    rgb(120, 84, 56),
                    rgb(138, 98, 66),
                    rgb(156, 114, 78)
                )
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val depth = fringeDepths[x]
                        p[y * 16 + x] = when {
                            y < depth - 1 -> {
                                val n = coherentNoise(x, y, 11)
                                when {
                                    y == 0 || n > 0.66f -> grassLights[0]
                                    n > 0.34f -> grassLights[1]
                                    else -> grassLights[2]
                                }
                            }
                            y == depth - 1 -> grassShadow
                            y == depth -> rootShadow
                            else -> {
                                val n = coherentNoise(x, y, 22)
                                val pebble = (hash2(x, y, 33) > 0.86f)
                                when {
                                    pebble -> dirtPalette[0]
                                    n > 0.72f -> dirtPalette[3]
                                    n > 0.42f -> dirtPalette[2]
                                    else -> dirtPalette[1]
                                }
                            }
                        }
                    }
                }
            }
            2 -> { // 2: Dirt (Rich organic soil with rounded clay & pebble pockets)
                val dirtPalette = intArrayOf(
                    rgb(84, 56, 36),
                    rgb(110, 76, 50),
                    rgb(132, 94, 62),
                    rgb(150, 108, 74),
                    rgb(168, 124, 86)
                )
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val n = coherentNoise(x, y, 202)
                        val isPebble = (x == 3 && y == 4) || (x == 11 && y == 10) || (x == 7 && y == 13) || (x == 13 && y == 2)
                        val idx = when {
                            isPebble -> 0
                            n < 0.22f -> 0
                            n < 0.45f -> 1
                            n < 0.72f -> 2
                            n < 0.88f -> 3
                            else -> 4
                        }
                        p[y * 16 + x] = dirtPalette[idx]
                    }
                }
            }
            3 -> { // 3: Stone (Crisp layered horizontal mineral strata)
                val stonePalette = intArrayOf(
                    rgb(88, 90, 96),
                    rgb(108, 111, 116),
                    rgb(124, 128, 134),
                    rgb(140, 144, 150),
                    rgb(156, 160, 166)
                )
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val strata = coherentNoise(x / 2, y, 303)
                        val detail = coherentNoise(x, y, 304)
                        val v = strata * 0.70f + detail * 0.30f
                        val idx = when {
                            v < 0.22f -> 0
                            v < 0.46f -> 1
                            v < 0.70f -> 2
                            v < 0.86f -> 3
                            else -> 4
                        }
                        p[y * 16 + x] = stonePalette[idx]
                    }
                }
            }
            4 -> { // 4: Cobblestone (Sculpted rounded river cobbles with top-left highlight & deep cracks)
                val mortar = rgb(60, 62, 68)
                val cobbleDark = rgb(88, 90, 96)
                val cobbleMid = rgb(120, 123, 128)
                val cobbleLight = rgb(152, 155, 162)
                val cobbleSpec = rgb(176, 179, 186)

                val rows = arrayOf(
                    "msssslmssssslmms",
                    "sllllcsllllclmcs",
                    "slcccdsccdddclcd",
                    "mddddmddddddmddd",
                    "sslmsssssslmmssl",
                    "llcsllllllcmlllc",
                    "ccdsccccddcmccdd",
                    "dddmdddddddmdddd",
                    "mssssslmmsssslmc",
                    "slllllcmcllllcms",
                    "slccccdmclcccdcd",
                    "mddddddmdddddmdd",
                    "ssslmmssssslmmss",
                    "lllcmclllllcmlll",
                    "cccddmccccddcmcc",
                    "ddddmdddddddmddd"
                )
                for (y in 0 until TILE_PIXELS) {
                    val row = rows[y]
                    for (x in 0 until TILE_PIXELS) {
                        p[y * 16 + x] = when (row[x]) {
                            'm' -> mortar
                            'd' -> cobbleDark
                            'l' -> cobbleLight
                            's' -> cobbleSpec
                            else -> cobbleMid
                        }
                    }
                }
            }
            5 -> { // 5: Oak Wood Log Side (Deeply grooved fibrous vertical bark)
                val crevice = rgb(58, 40, 22)
                val dark = rgb(82, 58, 30)
                val mid = rgb(108, 76, 42)
                val light = rgb(132, 96, 54)
                val ridge = rgb(150, 112, 66)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val col = x % 4
                        val wobble = hash2(x, y / 2, 505)
                        p[y * 16 + x] = when {
                            col == 0 -> if (wobble > 0.4f) crevice else dark
                            col == 1 -> if (wobble > 0.65f) ridge else light
                            col == 2 -> if (wobble > 0.55f) mid else light
                            else -> if (wobble > 0.45f) dark else mid
                        }
                    }
                }
            }
            6 -> { // 6: Oak Wood Log Top (Clean concentric heartwood rings + dark bark border)
                val barkOuter = rgb(68, 48, 24)
                val barkInner = rgb(104, 74, 40)
                val ring = rgb(138, 102, 54)
                val woodMid = rgb(178, 140, 84)
                val woodLight = rgb(202, 164, 104)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val isOuter = x == 0 || x == 15 || y == 0 || y == 15
                        val isBark = x == 1 || x == 14 || y == 1 || y == 14
                        val dx = abs(x - 7.5f)
                        val dy = abs(y - 7.5f)
                        val ringDist = maxOf(dx, dy)
                        p[y * 16 + x] = when {
                            isOuter -> barkOuter
                            isBark -> barkInner
                            ringDist in 4.3f..5.1f || ringDist in 2.2f..2.9f -> ring
                            ringDist < 1.3f -> ring
                            (x + y) % 3 == 0 -> woodLight
                            else -> woodMid
                        }
                    }
                }
            }
            7 -> { // 7: Oak Leaves (Crisp clustered leaf canopy with clean alpha gaps)
                generateLeavesTile(
                    p, seed = 707,
                    deep = argb(255, 40, 82, 18),
                    dark = argb(255, 62, 118, 28),
                    mid = argb(255, 86, 148, 38),
                    light = argb(255, 112, 176, 54)
                )
            }
            8 -> { // 8: Oak Planks (Warm bevelled floorboards with subtle wood grain)
                generatePlanksTile(
                    p, seed = 808,
                    seam = rgb(82, 54, 26),
                    highlight = rgb(200, 158, 98),
                    light = rgb(182, 140, 84),
                    mid = rgb(164, 124, 72),
                    dark = rgb(142, 104, 58)
                )
            }
            9 -> { // 9: Bricks (Rich terracotta clay bricks with top bevel highlight & cream mortar)
                val mortar = rgb(212, 204, 188)
                val mortarShade = rgb(178, 170, 154)
                val brickDark = rgb(124, 48, 38)
                val brickMid = rgb(156, 66, 50)
                val brickLight = rgb(186, 86, 68)

                for (y in 0 until TILE_PIXELS) {
                    val row = y / 4
                    val offset = if (row % 2 == 0) 0 else 4
                    val inRowY = y % 4
                    for (x in 0 until TILE_PIXELS) {
                        val inBrickX = (x + offset) % 8
                        val isH = inRowY == 3
                        val isV = inBrickX == 7
                        p[y * 16 + x] = when {
                            isH && isV -> mortarShade
                            isH || isV -> mortar
                            inRowY == 0 || inBrickX == 0 -> brickLight
                            inRowY == 2 -> brickDark
                            else -> if (coherentNoise(x, y, 909) > 0.55f) brickLight else brickMid
                        }
                    }
                }
            }
            10 -> { // 10: Sand (Soft wind-rippled golden desert sand)
                val sandPalette = intArrayOf(
                    rgb(198, 182, 128),
                    rgb(214, 200, 146),
                    rgb(226, 214, 162),
                    rgb(238, 228, 180)
                )
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val ripple = coherentNoise((x + y / 2) and 15, y, 1010)
                        val idx = when {
                            ripple < 0.22f -> 0
                            ripple < 0.50f -> 1
                            ripple < 0.80f -> 2
                            else -> 3
                        }
                        p[y * 16 + x] = sandPalette[idx]
                    }
                }
            }
            11 -> { // 11: Glass (Clean crystal-clear pane with beveled cyan border & diagonal glint)
                val outerBorder = argb(235, 148, 202, 224)
                val innerBorder = argb(215, 206, 238, 250)
                val glint = argb(200, 255, 255, 255)
                val clear = argb(22, 198, 232, 248)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val isOuter = x == 0 || x == 15 || y == 0 || y == 15
                        val isInner = x == 1 || x == 14 || y == 1 || y == 14
                        val isGlint = (x + y == 5 && x in 2..3) || (x + y == 6 && x in 2..4) ||
                            (x + y == 22 && x in 10..12)
                        p[y * 16 + x] = when {
                            isOuter -> outerBorder
                            isInner -> innerBorder
                            isGlint -> glint
                            else -> clear
                        }
                    }
                }
            }
            12 -> { // 12: Water (Luminous cerulean water with soft caustic highlights)
                val deep = argb(192, 36, 86, 212)
                val mid = argb(192, 52, 108, 236)
                val crest = argb(198, 86, 146, 252)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val caustic = coherentNoise((x + y) and 15, (y - x / 2) and 15, 1212)
                        p[y * 16 + x] = when {
                            caustic > 0.72f -> crest
                            caustic > 0.36f -> mid
                            else -> deep
                        }
                    }
                }
            }
            13 -> { // 13: Glowstone (Luminous faceted amber lantern blocks with molten veins)
                val frame = rgb(122, 84, 34)
                val darkAmber = rgb(168, 120, 46)
                val gold = rgb(236, 190, 72)
                val bright = rgb(255, 236, 142)
                val core = rgb(255, 252, 216)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val isBorder = x == 0 || x == 15 || y == 0 || y == 15
                        val n = coherentNoise(x, y, 1313)
                        p[y * 16 + x] = when {
                            isBorder -> frame
                            n > 0.80f -> core
                            n > 0.58f -> bright
                            n > 0.34f -> gold
                            else -> darkAmber
                        }
                    }
                }
            }
            14 -> { // 14: Bedrock (Interlocking dark basalt plates)
                val dark = rgb(28, 28, 32)
                val mid = rgb(48, 48, 54)
                val light = rgb(74, 74, 82)
                val highlight = rgb(96, 96, 104)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val n = coherentNoise(x, y, 1414)
                        p[y * 16 + x] = when {
                            n < 0.28f -> dark
                            n < 0.56f -> mid
                            n < 0.80f -> light
                            else -> highlight
                        }
                    }
                }
            }
            15 -> { // 15: Bookshelf (Rich oak frame + staggered colorful leather-bound tomes)
                val oakRim = rgb(142, 106, 60)
                val oakShade = rgb(94, 66, 34)
                val red = rgb(176, 48, 48)
                val blue = rgb(52, 102, 178)
                val green = rgb(54, 142, 72)
                val gold = rgb(206, 164, 58)
                val pages = rgb(218, 206, 176)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val isShelf = y in 0..1 || y in 7..8 || y in 14..15 || x == 0 || x == 15
                        p[y * 16 + x] = when {
                            isShelf -> if (y == 7 || y == 14 || x == 0 || x == 15) oakShade else oakRim
                            y == 2 || y == 9 -> oakShade // Recessed gap above book tops
                            else -> {
                                val slot = (x + if (y > 8) 3 else 0) / 2
                                val band = y == 4 || y == 11
                                when {
                                    band && slot % 2 == 0 -> pages
                                    slot % 4 == 0 -> red
                                    slot % 4 == 1 -> blue
                                    slot % 4 == 2 -> green
                                    else -> gold
                                }
                            }
                        }
                    }
                }
            }
            16 -> { // 16: Steve sleeve sampled from uploaded classic Steve skin
                val skin = DefaultSteveSkinData.PIXELS
                for (y in 0 until TILE_PIXELS) {
                    val sy = 20 + (y / 4)
                    for (x in 0 until TILE_PIXELS) {
                        val sx = 44 + (x / 4)
                        p[y * 16 + x] = skin[sy * 64 + sx]
                    }
                }
            }
            17 -> { // 17: Steve skin hand sampled from uploaded classic Steve skin
                val skin = DefaultSteveSkinData.PIXELS
                for (y in 0 until TILE_PIXELS) {
                    val sy = 24 + (y / 2)
                    for (x in 0 until TILE_PIXELS) {
                        val sx = 44 + (x / 4)
                        p[y * 16 + x] = skin[sy * 64 + sx]
                    }
                }
            }
            18 -> { // 18: Classic Steve Face sampled 2x from uploaded 64x64 Steve skin
                val skin = DefaultSteveSkinData.PIXELS
                for (y in 0 until TILE_PIXELS) {
                    val sy = 8 + (y / 2)
                    for (x in 0 until TILE_PIXELS) {
                        val sx = 8 + (x / 2)
                        p[y * 16 + x] = skin[sy * 64 + sx]
                    }
                }
            }
            19 -> { // 19: Classic Denim Pants & Boots sampled from uploaded Steve skin
                val skin = DefaultSteveSkinData.PIXELS
                for (y in 0 until TILE_PIXELS) {
                    val sy = 20 + ((y * 12) / TILE_PIXELS)
                    for (x in 0 until TILE_PIXELS) {
                        val sx = 4 + (x / 4)
                        p[y * 16 + x] = skin[sy * 64 + sx]
                    }
                }
            }
            in 20..29 -> generateDestroyCrackTile(p, tileIndex - 20)
            30 -> { // 30: Birch Log Side (Silky creamy bark with crisp dark lenticel streaks)
                val whiteBase = rgb(232, 228, 222)
                val creamShade = rgb(212, 206, 198)
                val knotDark = rgb(48, 46, 44)
                val knotMid = rgb(112, 108, 102)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val isDarkKnot = (y == 2 && x in 2..5) || (y == 5 && x in 10..14) ||
                            (y == 9 && x in 4..8) || (y == 13 && x in 1..4) || (y == 12 && x in 11..13)
                        val isMidKnot = (y == 3 && x in 3..5) || (y == 8 && x in 11..14) || (y == 14 && x in 6..9)
                        p[y * 16 + x] = when {
                            isDarkKnot -> knotDark
                            isMidKnot -> knotMid
                            coherentNoise(x, y, 3030) < 0.35f -> creamShade
                            else -> whiteBase
                        }
                    }
                }
            }
            31 -> generateLogTopTile(
                p,
                barkOuter = rgb(206, 202, 194),
                barkInner = rgb(230, 226, 218),
                ring = rgb(168, 148, 104),
                woodMid = rgb(202, 184, 136),
                woodLight = rgb(218, 200, 152)
            )
            32 -> generateLeavesTile(
                p, seed = 3232,
                deep = argb(255, 68, 108, 42),
                dark = argb(255, 88, 134, 54),
                mid = argb(255, 112, 160, 72),
                light = argb(255, 134, 182, 90)
            )
            33 -> generatePlanksTile(
                p, seed = 3333,
                seam = rgb(144, 130, 90),
                highlight = rgb(224, 210, 154),
                light = rgb(210, 196, 140),
                mid = rgb(196, 182, 128),
                dark = rgb(180, 166, 114)
            )
            34 -> { // 34: Spruce Log Side
                val crevice = rgb(34, 22, 12)
                val dark = rgb(52, 35, 19)
                val mid = rgb(70, 48, 26)
                val light = rgb(88, 62, 34)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val col = x % 4
                        val wobble = hash2(x, y / 2, 3434)
                        p[y * 16 + x] = when {
                            col == 0 -> if (wobble > 0.45f) crevice else dark
                            col == 1 -> light
                            col == 2 -> mid
                            else -> if (wobble > 0.5f) dark else mid
                        }
                    }
                }
            }
            35 -> generateLogTopTile(
                p,
                barkOuter = rgb(42, 28, 15),
                barkInner = rgb(66, 44, 24),
                ring = rgb(98, 68, 38),
                woodMid = rgb(122, 88, 52),
                woodLight = rgb(138, 102, 64)
            )
            36 -> generateLeavesTile(
                p, seed = 3636,
                deep = argb(255, 32, 58, 34),
                dark = argb(255, 44, 78, 46),
                mid = argb(255, 58, 98, 60),
                light = argb(255, 74, 116, 74)
            )
            37 -> generatePlanksTile(
                p, seed = 3737,
                seam = rgb(64, 42, 22),
                highlight = rgb(142, 102, 62),
                light = rgb(128, 90, 52),
                mid = rgb(116, 80, 46),
                dark = rgb(100, 68, 38)
            )
            38 -> { // 38: Dark Oak Log Side
                val crevice = rgb(24, 16, 9)
                val dark = rgb(38, 26, 15)
                val mid = rgb(52, 36, 21)
                val light = rgb(66, 46, 28)
                for (y in 0 until TILE_PIXELS) {
                    for (x in 0 until TILE_PIXELS) {
                        val col = x % 4
                        p[y * 16 + x] = when (col) {
                            0 -> crevice
                            1 -> light
                            2 -> mid
                            else -> dark
                        }
                    }
                }
            }
            39 -> generateLogTopTile(
                p,
                barkOuter = rgb(28, 19, 11),
                barkInner = rgb(48, 33, 19),
                ring = rgb(64, 44, 24),
                woodMid = rgb(82, 56, 32),
                woodLight = rgb(96, 68, 40)
            )
            40 -> generateLeavesTile(
                p, seed = 4040,
                deep = argb(255, 28, 58, 16),
                dark = argb(255, 40, 82, 24),
                mid = argb(255, 54, 102, 32),
                light = argb(255, 68, 122, 42)
            )
            41 -> generatePlanksTile(
                p, seed = 4141,
                seam = rgb(32, 20, 10),
                highlight = rgb(92, 60, 34),
                light = rgb(80, 52, 28),
                mid = rgb(68, 44, 24),
                dark = rgb(56, 36, 18)
            )
            42 -> generateChestTopTile(p)
            43 -> generateChestSideTile(p)
            44 -> generateChestFrontTile(p)
            45 -> generateCraftingTableTopTile(p)
            46, 47 -> generateCraftingTableSideTile(p, front = tileIndex == 47)
            48 -> generateFurnaceTopTile(p)
            49 -> generateFurnaceSideTile(p)
            50 -> generateFurnaceFrontTile(p, lit = false)
            51 -> generateStoneBricksTile(p)
            52 -> generateOreTile(p, 52, rgb(24, 24, 28), rgb(52, 54, 60), rgb(78, 80, 88))
            53 -> generateOreTile(p, 53, rgb(154, 106, 76), rgb(212, 166, 132), rgb(242, 204, 174))
            54 -> generateOreTile(p, 54, rgb(186, 134, 18), rgb(248, 206, 52), rgb(255, 244, 138))
            55 -> generateOreTile(p, 55, rgb(26, 164, 168), rgb(62, 232, 228), rgb(174, 255, 252))
            56 -> generateMineralBlockTile(p, rgb(162, 168, 174), rgb(246, 250, 252), rgb(218, 222, 226), rgb(138, 144, 152))
            57 -> generateMineralBlockTile(p, rgb(192, 138, 18), rgb(255, 244, 132), rgb(246, 204, 52), rgb(176, 124, 16))
            58 -> generateMineralBlockTile(p, rgb(34, 166, 168), rgb(178, 254, 252), rgb(86, 228, 224), rgb(28, 148, 150))
            59 -> generateSteakTile(p)
            60 -> generateRedstoneDustItemTile(p)
            61 -> generateRedstoneWireTile(p, lit = false)
            62 -> generateRedstoneWireTile(p, lit = true)
            63 -> generateRepeaterItemTile(p)
            64 -> generateRepeaterTopTile(p, powered = false)
            65 -> generateRepeaterTopTile(p, powered = true)
            66 -> generateRepeaterSideTile(p)
            67 -> generateRedstoneLampTile(p, lit = false)
            68 -> generateRedstoneLampTile(p, lit = true)
            69 -> generatePistonHeadTile(p, sticky = false)
            70 -> generatePistonHeadTile(p, sticky = true)
            71 -> generatePistonSideTile(p)
            72 -> generatePistonBottomTile(p)
            73 -> generatePistonInnerTile(p)
            74 -> generatePistonShaftTile(p)
            75 -> generateRedstoneTorchTile(p, lit = true)
            76 -> generateRedstoneTorchTile(p, lit = false)
            77 -> generateTorchItemTile(p, redstone = true)
            78 -> generateLeverItemTile(p)
            79 -> generateLeverStickTile(p)
            80 -> generateButtonItemTile(p)
            81 -> generatePressurePlateItemTile(p)
            82 -> generateRedstoneBlockTile(p)
            83 -> generateTntTopTile(p)
            84 -> generateTntSideTile(p)
            85 -> generateTntBottomTile(p)
            86 -> generateDoorItemTile(p)
            87 -> generateDoorTopTile(p)
            88 -> generateDoorBottomTile(p)
            89 -> generateTrapdoorTile(p)
            90 -> generateTorchItemTile(p, redstone = false)
            91 -> generateTorch3DTile(p)
            92 -> generateStickTile(p)
            93 -> generateCoalTile(p)
            94 -> generateIngotTile(p, rgb(252, 254, 255), rgb(216, 222, 228), rgb(158, 166, 174), rgb(84, 90, 98))
            95 -> generateIngotTile(p, rgb(255, 250, 146), rgb(246, 206, 54), rgb(198, 144, 20), rgb(116, 74, 12))
            96 -> generateDiamondTile(p)
            97 -> generatePickaxeTile(p, rgb(184, 140, 84), rgb(140, 100, 54), rgb(82, 56, 28))
            98 -> generatePickaxeTile(p, rgb(174, 178, 184), rgb(126, 130, 136), rgb(72, 74, 78))
            99 -> generatePickaxeTile(p, rgb(248, 252, 255), rgb(200, 206, 214), rgb(108, 114, 122))
            100 -> generatePickaxeTile(p, rgb(164, 252, 248), rgb(56, 222, 218), rgb(22, 136, 136))
            101 -> generateSwordTile(p, rgb(248, 252, 255), rgb(198, 204, 212), rgb(108, 114, 122))
            102 -> generateSwordTile(p, rgb(164, 252, 248), rgb(56, 222, 218), rgb(22, 136, 136))
            103 -> generateFlintAndSteelTile(p)
            104 -> generateSlimeballTile(p)
            105 -> generateGunpowderTile(p, rng)
            106 -> generateFurnaceFrontTile(p, lit = true)
            TILE_SUN -> generateSunTile(p)
            TILE_MOON -> generateMoonTile(p)
            TILE_FENCE_ITEM -> generateFenceItemTile(p)
            TILE_FENCE_GATE_ITEM -> generateFenceGateItemTile(p)
            TILE_PISTON_HEAD_RIM -> generatePistonHeadRimTile(p)
            TILE_WOOD_SWORD -> generateSwordTile(p, rgb(184, 140, 84), rgb(140, 100, 54), rgb(82, 56, 28))
            TILE_STONE_SWORD -> generateSwordTile(p, rgb(186, 190, 196), rgb(132, 136, 142), rgb(72, 74, 78))
            TILE_GOLD_PICKAXE -> generatePickaxeTile(p, rgb(255, 250, 152), rgb(246, 204, 52), rgb(168, 114, 16))
            TILE_GOLD_SWORD -> generateSwordTile(p, rgb(255, 250, 152), rgb(246, 204, 52), rgb(168, 114, 16))
            TILE_APPLE -> generateAppleTile(p)
            TILE_COW_SPAWN_EGG -> generateCowSpawnEggTile(p)
        }
        return p
    }

    private fun generateLeavesTile(p: IntArray, seed: Int, deep: Int, dark: Int, mid: Int, light: Int) {
        val transparent = argb(0, 0, 0, 0)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val n = coherentNoise(x, y, seed)
                val isHole = (x % 4 == 1 && y % 4 == 2) || (x % 4 == 3 && y % 4 == 0)
                p[y * 16 + x] = when {
                    isHole -> transparent
                    n > 0.70f -> light
                    n > 0.44f -> mid
                    n > 0.22f -> dark
                    else -> deep
                }
            }
        }
    }

    private fun generateLogTopTile(p: IntArray, barkOuter: Int, barkInner: Int, ring: Int, woodMid: Int, woodLight: Int) {
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isOuter = x == 0 || x == 15 || y == 0 || y == 15
                val isBark = x == 1 || x == 14 || y == 1 || y == 14
                val dx = abs(x - 7.5f)
                val dy = abs(y - 7.5f)
                val r = maxOf(dx, dy)
                p[y * 16 + x] = when {
                    isOuter -> barkOuter
                    isBark -> barkInner
                    r in 4.3f..5.1f || r in 2.2f..2.9f || r < 1.3f -> ring
                    (x + y) % 3 == 0 -> woodLight
                    else -> woodMid
                }
            }
        }
    }

    private fun generatePlanksTile(p: IntArray, seed: Int, seam: Int, highlight: Int, light: Int, mid: Int, dark: Int) {
        for (y in 0 until TILE_PIXELS) {
            val rowY = y % 4
            val isH = (rowY == 3)
            for (x in 0 until TILE_PIXELS) {
                val isV = (y < 4 && x == 8) ||
                    (y in 4..7 && (x == 3 || x == 13)) ||
                    (y in 8..11 && x == 9) ||
                    (y in 12..15 && (x == 4 || x == 14))
                val grain = coherentNoise(x / 2, y, seed)
                p[y * 16 + x] = when {
                    isH || isV -> seam
                    rowY == 0 -> if (grain > 0.45f) highlight else light
                    rowY == 2 -> dark
                    else -> if (grain > 0.55f) light else mid
                }
            }
        }
    }

    private fun generateChestTopTile(p: IntArray) {
        val outer = rgb(52, 32, 12)
        val trim = rgb(108, 72, 32)
        val bevel = rgb(188, 138, 68)
        val mid = rgb(156, 110, 50)
        val dark = rgb(126, 86, 38)
        val rivet = rgb(88, 94, 104)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isOuter = x == 0 || x == 15 || y == 0 || y == 15
                val isCornerRivet = (x == 1 || x == 14) && (y == 1 || y == 14)
                val isTrim = x == 1 || x == 14 || y == 1 || y == 14
                val isPlankSeam = (y == 5 || y == 10) && x in 2..13
                p[y * 16 + x] = when {
                    isOuter -> outer
                    isCornerRivet -> rivet
                    isTrim -> trim
                    isPlankSeam -> dark
                    y == 2 || x == 2 -> bevel
                    (x + y) % 5 == 0 -> bevel
                    else -> mid
                }
            }
        }
    }

    private fun generateChestSideTile(p: IntArray) {
        val frame = rgb(52, 32, 12)
        val seamDark = rgb(40, 24, 10)
        val dark = rgb(118, 80, 34)
        val mid = rgb(158, 112, 50)
        val light = rgb(190, 140, 70)
        val brassCorner = rgb(106, 112, 124)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isRim = x == 0 || x == 15 || y == 0 || y == 15
                val isLidSeam = y == 5
                val isLidShadow = y == 6 && x in 1..14
                val isCornerStrap = (x == 1 || x == 14) && (y == 1 || y == 4 || y == 14)
                p[y * 16 + x] = when {
                    isLidSeam -> seamDark
                    isRim -> frame
                    isCornerStrap -> brassCorner
                    isLidShadow -> dark
                    y == 1 || (y == 7 && x in 2..13) -> light
                    y == 4 || y == 14 -> dark
                    x % 5 == 0 -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generateChestFrontTile(p: IntArray) {
        val frame = rgb(52, 32, 12)
        val seamDark = rgb(40, 24, 10)
        val dark = rgb(118, 80, 34)
        val mid = rgb(158, 112, 50)
        val light = rgb(190, 140, 70)
        val latchOuter = rgb(88, 94, 106)
        val latchRim = rgb(154, 162, 174)
        val latchSpec = rgb(236, 242, 248)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isLatchSpec = x in 7..8 && y == 5
                val isLatchCore = x in 7..8 && y in 5..6
                val isLatchInner = x in 6..9 && y in 4..7
                val isLatchFrame = x in 6..9 && y in 4..8
                val isLidSeam = y == 5
                val isBorder = x == 0 || x == 15 || y == 0 || y == 15
                p[y * 16 + x] = when {
                    isLatchSpec -> latchSpec
                    isLatchCore -> latchRim
                    isLatchInner -> latchOuter
                    isLatchFrame -> latchOuter
                    isLidSeam -> seamDark
                    isBorder -> frame
                    y == 1 || y == 7 -> light
                    y == 4 || y == 6 || y == 14 -> dark
                    x % 5 == 0 -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generateCraftingTableTopTile(p: IntArray) {
        val borderDark = rgb(86, 56, 26)
        val borderMid = rgb(118, 80, 40)
        val gridLine = rgb(64, 40, 18)
        val cellLight = rgb(188, 144, 88)
        val cellMid = rgb(166, 122, 70)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isEdge = x == 0 || x == 15 || y == 0 || y == 15
                val isFrame = x == 1 || x == 14 || y == 1 || y == 14
                val isGrid = (!isEdge && !isFrame) && (x == 5 || x == 10 || y == 5 || y == 10)
                p[y * 16 + x] = when {
                    isEdge -> borderDark
                    isFrame -> borderMid
                    isGrid -> gridLine
                    (x + y) % 2 == 0 -> cellLight
                    else -> cellMid
                }
            }
        }
    }

    private fun generateCraftingTableSideTile(p: IntArray, front: Boolean) {
        val frame = rgb(82, 54, 24)
        val wood = rgb(158, 118, 70)
        val woodLight = rgb(178, 136, 84)
        val steelLight = rgb(218, 224, 232)
        val steelDark = rgb(118, 124, 134)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isFrame = y in 0..2 || x == 0 || x == 15 || y == 15
                val isToolA = if (front) (x in 3..5 && y in 5..11) else (x in 4..6 && y in 5..10)
                val isToolB = if (front) ((x in 9..13 && y in 5..7) || (x == 11 && y in 8..12)) else (x in 9..11 && y in 6..12)
                p[y * 16 + x] = when {
                    isFrame -> frame
                    isToolA -> steelLight
                    isToolB -> if (y <= 7) steelDark else frame
                    y == 3 -> woodLight
                    else -> wood
                }
            }
        }
    }

    private fun generateFurnaceTopTile(p: IntArray) {
        val rim = rgb(68, 70, 74)
        val bevel = rgb(144, 147, 152)
        val stone = rgb(116, 119, 124)
        val dark = rgb(98, 101, 106)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val n = coherentNoise(x, y, 4848)
                p[y * 16 + x] = when {
                    x == 0 || x == 15 || y == 0 || y == 15 -> rim
                    x == 1 || y == 1 -> bevel
                    n > 0.62f -> bevel
                    n < 0.30f -> dark
                    else -> stone
                }
            }
        }
    }

    private fun generateFurnaceSideTile(p: IntArray) {
        val seam = rgb(66, 68, 72)
        val mid = rgb(118, 120, 125)
        val light = rgb(142, 145, 150)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isSeam = y == 0 || y == 7 || y == 15 || (x == 8 && y < 8) || (x == 4 && y >= 8)
                p[y * 16 + x] = when {
                    isSeam -> seam
                    y == 1 || y == 8 -> light
                    else -> mid
                }
            }
        }
    }

    private fun generateFurnaceFrontTile(p: IntArray, lit: Boolean) {
        val rim = rgb(64, 66, 70)
        val lightStone = rgb(144, 147, 152)
        val stone = rgb(118, 120, 125)
        val mouth = rgb(24, 20, 20)
        val ember = if (lit) rgb(255, 118, 20) else rgb(92, 42, 18)
        val flame = rgb(255, 224, 72)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isTopVent = y in 3..5 && x in 4..11
                val isArch = (y in 9..14 && x in 4..11) && !(y == 9 && (x == 4 || x == 11))
                val isFlameCore = lit && (y in 11..14 && x in 6..9)
                val isFlameOuter = if (lit) (y in 10..14 && x in 5..10) else (y == 14 && x in 5..10 && (x + y) % 2 == 0)
                val isBorder = x == 0 || x == 15 || y == 0 || y == 15 || y == 7
                p[y * 16 + x] = when {
                    isFlameCore -> flame
                    isFlameOuter -> ember
                    isArch || isTopVent -> mouth
                    isBorder -> rim
                    y == 1 || y == 8 -> lightStone
                    else -> stone
                }
            }
        }
    }

    private fun generateStoneBricksTile(p: IntArray) {
        val mortar = rgb(68, 70, 74)
        val light = rgb(148, 151, 156)
        val mid = rgb(122, 125, 130)
        val dark = rgb(98, 101, 106)
        for (y in 0 until TILE_PIXELS) {
            val row = y / 4
            val offset = if (row % 2 == 0) 0 else 4
            val inRowY = y % 4
            for (x in 0 until TILE_PIXELS) {
                val inBrickX = (x + offset) % 8
                p[y * 16 + x] = when {
                    inRowY == 3 || inBrickX == 7 -> mortar
                    inRowY == 0 || inBrickX == 0 -> light
                    inRowY == 2 -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generateOreTile(p: IntArray, seed: Int, oreDark: Int, oreMid: Int, oreSpec: Int) {
        val stonePalette = intArrayOf(
            rgb(94, 96, 100),
            rgb(112, 114, 118),
            rgb(126, 129, 134),
            rgb(140, 143, 148)
        )
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val n = coherentNoise(x / 2, y, seed)
                val idx = (n * 3.9f).toInt().coerceIn(0, 3)
                p[y * 16 + x] = stonePalette[idx]
            }
        }
        // Sculpted mineral clusters with bright crystal highlight and dark depth
        val clusters = listOf(
            Triple(3, 3, oreSpec), Triple(4, 3, oreMid), Triple(3, 4, oreMid), Triple(4, 4, oreDark),
            Triple(10, 2, oreSpec), Triple(11, 2, oreMid), Triple(11, 3, oreMid), Triple(12, 3, oreDark),
            Triple(6, 7, oreSpec), Triple(7, 7, oreMid), Triple(7, 8, oreMid), Triple(8, 8, oreDark),
            Triple(2, 10, oreSpec), Triple(3, 10, oreMid), Triple(3, 11, oreDark),
            Triple(11, 11, oreSpec), Triple(12, 11, oreMid), Triple(12, 12, oreMid), Triple(13, 12, oreDark),
            Triple(7, 13, oreMid), Triple(8, 13, oreSpec), Triple(8, 14, oreDark)
        )
        for ((x, y, col) in clusters) {
            p[y * 16 + x] = col
        }
    }

    private fun generateMineralBlockTile(p: IntArray, outer: Int, bevelLight: Int, mid: Int, bevelDark: Int) {
        val sheen = shadeColor(bevelLight, 1.04f)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    x == 0 || x == 15 || y == 0 || y == 15 -> outer
                    x == 1 || y == 1 -> bevelLight
                    x == 14 || y == 14 -> bevelDark
                    (x in 3..5 && y in 3..5) || (x == 6 && y == 3) -> sheen
                    (x + y in 18..20) && x in 9..12 -> bevelDark
                    else -> mid
                }
            }
        }
    }

    private fun generateDestroyCrackTile(p: IntArray, stage: Int) {
        val crackBlack = argb(225, 18, 18, 18)
        val crackShadow = argb(145, 8, 8, 8)
        val transparent = argb(0, 0, 0, 0)
        for (i in p.indices) p[i] = transparent

        val branches = listOf(
            Pair(8, 8) to 0, Pair(7, 7) to 0, Pair(9, 7) to 0, Pair(8, 9) to 0,
            Pair(6, 6) to 1, Pair(10, 6) to 1, Pair(7, 10) to 1, Pair(9, 10) to 1,
            Pair(5, 5) to 2, Pair(6, 4) to 2, Pair(11, 5) to 2, Pair(10, 4) to 2,
            Pair(6, 11) to 2, Pair(7, 12) to 2, Pair(10, 11) to 2, Pair(11, 12) to 2,
            Pair(4, 4) to 3, Pair(5, 3) to 3, Pair(12, 4) to 3, Pair(11, 3) to 3,
            Pair(5, 12) to 3, Pair(6, 13) to 3, Pair(12, 11) to 3, Pair(13, 10) to 3,
            Pair(3, 3) to 4, Pair(4, 2) to 4, Pair(13, 3) to 4, Pair(12, 2) to 4,
            Pair(4, 13) to 4, Pair(5, 14) to 4, Pair(13, 12) to 4, Pair(14, 11) to 4,
            Pair(2, 2) to 5, Pair(3, 1) to 5, Pair(14, 2) to 5, Pair(13, 1) to 5,
            Pair(3, 14) to 5, Pair(4, 15) to 5, Pair(14, 13) to 5, Pair(15, 12) to 5,
            Pair(1, 1) to 6, Pair(2, 0) to 6, Pair(15, 1) to 6, Pair(14, 0) to 6,
            Pair(2, 15) to 6, Pair(8, 5) to 6, Pair(8, 11) to 6, Pair(5, 8) to 6, Pair(11, 8) to 6,
            Pair(0, 0) to 7, Pair(15, 0) to 7, Pair(0, 15) to 7, Pair(15, 15) to 7,
            Pair(8, 3) to 7, Pair(8, 13) to 7, Pair(3, 8) to 7, Pair(13, 8) to 7,
            Pair(1, 8) to 8, Pair(14, 8) to 8, Pair(8, 1) to 8, Pair(8, 14) to 8,
            Pair(4, 7) to 8, Pair(12, 7) to 8, Pair(7, 4) to 8, Pair(7, 12) to 8,
            Pair(0, 8) to 9, Pair(15, 8) to 9, Pair(8, 0) to 9, Pair(8, 15) to 9,
            Pair(3, 6) to 9, Pair(12, 6) to 9, Pair(6, 3) to 9, Pair(6, 12) to 9
        )
        for ((pt, reqStage) in branches) {
            if (stage >= reqStage) {
                val (x, y) = pt
                if (x in 0 until 16 && y in 0 until 16) {
                    p[y * 16 + x] = crackBlack
                    if (x + 1 < 16 && p[y * 16 + x + 1] == transparent) p[y * 16 + x + 1] = crackShadow
                    if (y + 1 < 16 && p[(y + 1) * 16 + x] == transparent) p[(y + 1) * 16 + x] = crackShadow
                }
            }
        }
    }

    private fun generateSteakTile(p: IntArray) {
        val palette = mapOf(
            'c' to rgb(58, 24, 10),
            's' to rgb(104, 44, 18),
            'm' to rgb(148, 68, 32),
            'w' to rgb(184, 94, 48),
            'f' to rgb(232, 186, 142)
        )
        val rows = arrayOf(
            "................",
            "................",
            ".......ccccc....",
            ".....ccmmmmmc...",
            "....cmffwwwmmc..",
            "...cmfwwmmmmmsc.",
            "..cmwmmmmmfmmsc.",
            "..cmmmmmffmmmsc.",
            "..cmmmmmmmmmmsc.",
            "..csmmfmmmmmscc.",
            "...csmmmmfmscc..",
            "...cssmmmsscc...",
            "....ccsssscc....",
            "......cccc......",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateRedstoneDustItemTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(84, 4, 6),
            'd' to rgb(148, 10, 12),
            'm' to rgb(216, 22, 18),
            'b' to rgb(255, 58, 42),
            's' to rgb(255, 214, 192)
        )
        val rows = arrayOf(
            "................",
            ".......oo.......",
            "......odbo......",
            ".....odbbmo.....",
            "....odbssbmo....",
            "...odbbssbbmo...",
            "..odmbbbbbbmdo..",
            "..odmmbbbbmmbdo.",
            ".ooddmmbbmmmddoo",
            ".oddddmmmmmmdddo",
            "..oodddmmmmddoo.",
            "...ooodddddooo..",
            "..dm..ooooo..bm.",
            "..oo..db.od..oo.",
            "......oo.oo.....",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateRedstoneWireTile(p: IntArray, lit: Boolean) {
        // Authentic 2D pixel-art redstone dust cross & powdered tracks on transparent background
        // Row 0 mixes transparent margin + center dust track so wireOff borderColors.size > 1
        val transparent = argb(0, 0, 0, 0)
        val cEdge = if (lit) rgb(176, 12, 10) else rgb(64, 4, 6)
        val cBase = if (lit) rgb(236, 24, 16) else rgb(96, 8, 10)
        val cCore = if (lit) rgb(255, 86, 54) else rgb(124, 14, 14)
        val cSpark = if (lit) rgb(255, 210, 180) else rgb(152, 24, 22)

        val rows = arrayOf(
            "......edde......",
            "......ebce......",
            ".....edbcbe.....",
            "......ecbe......",
            ".....edccde.....",
            "..ee.ebscbe.ee..",
            "eebceebssbceebce",
            "ebccbbssssbbccbe",
            "edbbcbssssbcbbde",
            "..eedcbssbcdee..",
            ".....edccde.....",
            "......ebce......",
            ".....edbcbe.....",
            "......ecde......",
            "......ebce......",
            "......edde......"
        )
        for (y in 0 until TILE_PIXELS) {
            val row = rows[y]
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when (row[x]) {
                    'e' -> cEdge
                    'd' -> cEdge
                    'b' -> cBase
                    'c' -> cCore
                    's' -> cSpark
                    else -> transparent
                }
            }
        }
    }

    private fun generateRepeaterItemTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(38, 42, 50),
            'd' to rgb(84, 90, 102),
            'm' to rgb(146, 154, 168),
            'l' to rgb(202, 210, 224),
            'r' to rgb(172, 18, 18),
            'g' to rgb(255, 68, 46),
            's' to rgb(255, 222, 188)
        )
        val rows = arrayOf(
            "................",
            ".......oo.......",
            "......osso......",
            ".....olgglo.....",
            "....olllrrlo....",
            "...olllmggmlo...",
            "..ollmmrssmmmo..",
            "..ollmmrrmmmdo..",
            ".oollmmggmmmmdo.",
            ".olllmmssmmmddo.",
            ".ommmmddddddmdo.",
            "..oddddddddddo..",
            "...oooooooooo...",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateRepeaterTopTile(p: IntArray, powered: Boolean) {
        // Modern slate-stone diode circuit plate with glowing chevron, side delay notches & corner brass rivets
        val rimOuter = rgb(48, 52, 60)
        val rimInner = rgb(92, 98, 110)
        val stoneLight = rgb(194, 200, 212)
        val stoneMid = rgb(156, 162, 174)
        val stoneDark = rgb(126, 132, 144)
        val groove = rgb(46, 50, 58)
        val rivet = rgb(186, 142, 68)
        val traceRim = if (powered) rgb(184, 18, 16) else rgb(68, 12, 14)
        val signal = if (powered) rgb(252, 42, 24) else rgb(108, 16, 16)
        val signalGlow = if (powered) rgb(255, 214, 172) else rgb(148, 28, 24)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isOuterRim = x == 0 || x == 15 || y == 0 || y == 15
                val isBevelEdge = x == 1 || y == 1
                val isShadowEdge = x == 14 || y == 14
                val isDiodeBody = (y == 2 && x in 7..8) || (y == 3 && x in 6..9) ||
                    (y == 4 && x in 5..10) || (y == 5 && x in 6..9 && (x == 7 || x == 8))
                val isDiodeRim = !isDiodeBody && ((y == 5 && (x == 5 || x == 10)) || (y == 1 && x in 6..9))
                val isChannel = x in 7..8 && y in 6..14
                val isChannelRim = (x == 6 || x == 9) && y in 6..14
                val isTickNotch = (x == 4 || x == 5 || x == 10 || x == 11) && (y == 7 || y == 9 || y == 11 || y == 13)
                val isCornerRivet = (x == 2 || x == 13) && (y == 2 || y == 13)
                p[y * 16 + x] = when {
                    isOuterRim -> rimOuter
                    isCornerRivet -> rivet
                    isDiodeBody -> if (powered) signalGlow else rgb(120, 34, 34)
                    isDiodeRim -> traceRim
                    isChannel -> if ((y + x) % 2 == 0) signalGlow else signal
                    isChannelRim || isTickNotch -> groove
                    isBevelEdge -> stoneLight
                    isShadowEdge -> rimInner
                    coherentNoise(x, y, 6464) < 0.35f -> stoneDark
                    else -> stoneMid
                }
            }
        }
    }

    private fun generateRepeaterSideTile(p: IntArray) {
        val rim = rgb(52, 56, 64)
        val dark = rgb(90, 95, 106)
        val mid = rgb(148, 154, 166)
        val topBevel = rgb(198, 204, 216)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y == 0 || y == 12 -> topBevel
                    y == 15 || x == 0 || x == 15 -> rim
                    y % 4 == 3 -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generateRedstoneLampTile(p: IntArray, lit: Boolean) {
        val outerFrame = rgb(58, 34, 18)
        val bevelFrame = rgb(88, 54, 28)
        val lattice = if (lit) rgb(142, 86, 36) else rgb(86, 52, 24)
        val innerEdge = if (lit) rgb(218, 152, 54) else rgb(104, 68, 36)
        val innerMid = if (lit) rgb(252, 214, 108) else rgb(132, 88, 48)
        val innerHot = if (lit) rgb(255, 250, 206) else rgb(158, 108, 60)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isBorder = x == 0 || x == 15 || y == 0 || y == 15
                val isCornerBlock = (x in 1..2 || x in 13..14) && (y in 1..2 || y in 13..14)
                val isDiag = (x == y) || (x + y == 15)
                val isSubDiag = (x == y + 1 && x in 3..12) || (x + y == 14 && x in 3..12)
                val distCenter = abs(x - 7.5f) + abs(y - 7.5f)
                p[y * 16 + x] = when {
                    isBorder -> outerFrame
                    isCornerBlock || isDiag -> lattice
                    isSubDiag -> bevelFrame
                    distCenter < 3.4f -> innerHot
                    distCenter < 6.4f -> innerMid
                    else -> innerEdge
                }
            }
        }
    }

    private fun generatePistonHeadTile(p: IntArray, sticky: Boolean) {
        val rimDark = rgb(74, 54, 30)
        val woodHighlight = rgb(214, 178, 114)
        val woodLight = rgb(196, 158, 96)
        val woodMid = rgb(172, 134, 78)
        val woodSeam = rgb(132, 98, 52)
        val slimeEdge = rgb(66, 146, 38)
        val slimeDark = rgb(88, 176, 54)
        val slimeMid = rgb(122, 214, 76)
        val slimeBright = rgb(174, 246, 118)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isBorder = x == 0 || x == 15 || y == 0 || y == 15
                val isBevel = x == 1 || y == 1
                val isSeam = y == 4 || y == 8 || y == 12
                // Authentic jagged square slime pad leaving outer oak frame exposed
                val inSlimeCore = sticky && x in 2..13 && y in 2..13 &&
                    !((x <= 2 || x >= 13) && (y <= 2 || y >= 13))
                val isSlimeOutline = sticky && inSlimeCore && (
                    x == 2 || x == 13 || y == 2 || y == 13 ||
                        ((x == 3 || x == 12) && (y == 3 || y == 12))
                    )
                p[y * 16 + x] = when {
                    isBorder -> rimDark
                    isSlimeOutline -> slimeEdge
                    inSlimeCore -> {
                        val n = coherentNoise(x, y, 7070)
                        when {
                            n > 0.72f -> slimeBright
                            n < 0.30f -> slimeDark
                            else -> slimeMid
                        }
                    }
                    isBevel -> woodHighlight
                    isSeam -> woodSeam
                    y % 4 == 1 -> woodLight
                    else -> woodMid
                }
            }
        }
    }

    private fun generatePistonSideTile(p: IntArray) {
        val woodRim = rgb(104, 74, 36)
        val woodHighlight = rgb(208, 170, 108)
        val woodMid = rgb(174, 136, 80)
        val ironTop = rgb(154, 158, 166)
        val ironMid = rgb(92, 95, 102)
        val ironDark = rgb(54, 56, 62)
        val stoneDark = rgb(74, 76, 80)
        val stoneMid = rgb(112, 115, 120)
        val stoneLight = rgb(144, 148, 154)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val n = coherentNoise(x, y, 7175)
                p[y * 16 + x] = when {
                    // Top 4px wooden piston head rim
                    y in 0..3 -> when {
                        x == 0 || x == 15 || y == 0 -> woodRim
                        x % 4 == 0 -> woodRim
                        y == 1 -> woodHighlight
                        else -> woodMid
                    }
                    // Iron mounting collar + piston groove seam
                    y == 4 -> if (x == 0 || x == 15) ironDark else ironTop
                    y == 5 -> if (x in 2..13 && x % 3 == 0) ironDark else ironMid
                    y == 6 -> ironDark
                    // Chiseled cobblestone base body with vertical guide slot
                    x == 0 || x == 15 || y == 15 -> stoneDark
                    x in 6..9 && y in 7..12 -> if (x == 6 || x == 9 || y == 12) ironDark else ironMid
                    n > 0.68f -> stoneLight
                    n < 0.28f -> stoneDark
                    else -> stoneMid
                }
            }
        }
    }

    private fun generatePistonBottomTile(p: IntArray) {
        val rim = rgb(54, 56, 60)
        val dark = rgb(84, 86, 92)
        val mid = rgb(118, 122, 128)
        val light = rgb(150, 154, 160)
        val redSocket = rgb(166, 28, 24)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isRim = x == 0 || x == 15 || y == 0 || y == 15
                val isBolt = (x == 2 || x == 13) && (y == 2 || y == 13)
                val isCenter = x in 6..9 && y in 6..9
                val n = coherentNoise(x, y, 7275)
                p[y * 16 + x] = when {
                    isRim || isBolt -> rim
                    isCenter -> if (x in 7..8 && y in 7..8) redSocket else dark
                    n > 0.68f -> light
                    n < 0.30f -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generatePistonInnerTile(p: IntArray) {
        val rim = rgb(64, 66, 70)
        val iron = rgb(112, 116, 122)
        val recess = rgb(48, 44, 40)
        val woodHub = rgb(142, 108, 60)
        val axle = rgb(28, 26, 26)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    x in 6..9 && y in 6..9 -> if ((x == 7 || x == 8) && (y == 7 || y == 8)) axle else woodHub
                    x in 3..12 && y in 3..12 -> if ((x + y) % 4 == 0) axle else recess
                    x == 0 || x == 15 || y == 0 || y == 15 -> rim
                    else -> iron
                }
            }
        }
    }

    private fun generatePistonHeadRimTile(p: IntArray) {
        val woodRim = rgb(104, 74, 36)
        val woodHighlight = rgb(208, 170, 108)
        val woodMid = rgb(174, 136, 80)
        val woodShade = rgb(146, 110, 60)
        for (y in 0 until TILE_PIXELS) {
            val row = y % 4
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    row == 0 || row == 3 -> woodRim
                    x == 0 || x == 15 || x == 4 || x == 8 || x == 12 -> woodRim
                    row == 1 -> woodHighlight
                    else -> if ((x + y) % 3 == 0) woodShade else woodMid
                }
            }
        }
    }

    private fun generatePistonShaftTile(p: IntArray) {
        val edge = rgb(92, 66, 34)
        val iron = rgb(122, 126, 134)
        val ironDark = rgb(74, 78, 86)
        val wood = rgb(168, 128, 72)
        val light = rgb(202, 162, 100)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y == 4 || y == 11 -> if (x == 6 || x == 9 || x == 0 || x == 15) ironDark else iron
                    x == 6 || x == 9 || x == 0 || x == 15 -> edge
                    x == 7 || (x in 5..10) -> light
                    else -> wood
                }
            }
        }
    }

    private fun generateRedstoneTorchTile(p: IntArray, lit: Boolean) {
        val wood = rgb(124, 82, 40)
        val woodDark = rgb(84, 54, 24)
        val headCore = if (lit) rgb(255, 236, 178) else rgb(96, 20, 20)
        val headMid = if (lit) rgb(255, 62, 42) else rgb(72, 12, 12)
        val headOuter = if (lit) rgb(198, 18, 14) else rgb(52, 8, 8)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y < 4 -> when {
                        x in 7..8 && y in 1..2 -> headCore
                        x in 6..9 && y in 0..3 -> headMid
                        else -> headOuter
                    }
                    x == 6 || x == 9 || x == 0 || x == 15 || (x + y) % 3 == 0 -> woodDark
                    else -> wood
                }
            }
        }
    }

    private fun drawSpriteRows(p: IntArray, rows: Array<String>, palette: Map<Char, Int>) {
        val transparent = argb(0, 0, 0, 0)
        for (y in 0 until TILE_PIXELS) {
            val row = rows[y]
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = palette[row[x]] ?: transparent
            }
        }
    }

    private fun generateTorchItemTile(p: IntArray, redstone: Boolean) {
        val palette = if (redstone) {
            mapOf(
                'g' to rgb(255, 240, 196),
                'f' to rgb(255, 48, 34),
                'd' to rgb(166, 14, 14),
                'w' to rgb(156, 106, 56),
                'b' to rgb(84, 52, 24),
                'o' to rgb(54, 32, 14)
            )
        } else {
            mapOf(
                'g' to rgb(255, 254, 214),
                'f' to rgb(255, 198, 56),
                'd' to rgb(228, 114, 22),
                'w' to rgb(164, 112, 58),
                'b' to rgb(92, 58, 26),
                'o' to rgb(58, 36, 14)
            )
        }
        val rows = arrayOf(
            "................",
            ".......dd.......",
            "......dggd......",
            ".....dggggd.....",
            ".....dgffgd.....",
            "......dffd......",
            "......owbo......",
            "......owbo......",
            "......owbo......",
            "......owbo......",
            "......owbo......",
            "......owbo......",
            "......owbo......",
            "......obbo......",
            ".......oo.......",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateTorch3DTile(p: IntArray) {
        val wood = rgb(152, 104, 54)
        val woodLight = rgb(182, 132, 74)
        val woodDark = rgb(88, 56, 26)
        val flameCore = rgb(255, 252, 206)
        val flameOuter = rgb(255, 178, 38)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y < 4 -> if (x in 7..8 && y in 1..2) flameCore else flameOuter
                    x == 6 || x == 9 -> woodDark
                    x == 7 -> woodLight
                    (x + y) % 3 == 0 -> woodDark
                    else -> wood
                }
            }
        }
    }

    private fun generateLeverItemTile(p: IntArray) {
        val palette = mapOf(
            'c' to rgb(138, 144, 154),
            'l' to rgb(182, 188, 198),
            'd' to rgb(66, 70, 78),
            'w' to rgb(172, 118, 62),
            'b' to rgb(104, 66, 30),
            'r' to rgb(242, 42, 34)
        )
        val rows = arrayOf(
            "................",
            ".........rrr....",
            ".........rwr....",
            "........wbw.....",
            ".......wbw......",
            "......wbw.......",
            ".....wbw........",
            "....wbw.........",
            "....rb..........",
            "..ddlllldd......",
            ".dclllllccd.....",
            ".dcddccddcc.....",
            ".dddddddddd.....",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateLeverStickTile(p: IntArray) {
        val dark = rgb(86, 58, 28)
        val mid = rgb(148, 102, 52)
        val tip = rgb(224, 56, 44)
        val tipRim = rgb(142, 26, 22)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y < 3 -> if (x == 6 || x == 9 || y == 0) tipRim else tip
                    x == 6 || x == 9 || x == 0 || x == 15 -> dark
                    else -> mid
                }
            }
        }
    }

    private fun generateButtonItemTile(p: IntArray) {
        val palette = mapOf(
            'd' to rgb(58, 62, 70),
            'm' to rgb(132, 138, 148),
            'l' to rgb(192, 198, 210),
            's' to rgb(96, 100, 110)
        )
        val rows = arrayOf(
            "................",
            "................",
            "................",
            "................",
            "....dddddddd....",
            "...dlllllllld...",
            "...dlmmmmmmmd...",
            "...dmssssssmd...",
            "...dmssssssmd...",
            "...dssssssssd...",
            "....dddddddd....",
            "................",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generatePressurePlateItemTile(p: IntArray) {
        val palette = mapOf(
            'd' to rgb(76, 52, 24),
            'l' to rgb(206, 162, 98),
            'm' to rgb(172, 130, 74),
            's' to rgb(132, 94, 48)
        )
        val rows = arrayOf(
            "................",
            "................",
            "................",
            "................",
            "................",
            "................",
            "...dddddddddd...",
            "..dlllllllllld..",
            "..dmmmmmmmmmmd..",
            "..dssssssssssd..",
            "...dddddddddd...",
            "................",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateRedstoneBlockTile(p: IntArray) {
        val border = rgb(102, 8, 8)
        val dark = rgb(148, 14, 14)
        val mid = rgb(206, 26, 20)
        val bright = rgb(250, 74, 52)
        val gleam = rgb(255, 162, 138)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isEdge = x == 0 || x == 15 || y == 0 || y == 15
                val isBevel = x == 1 || y == 1
                val isShadow = x == 14 || y == 14
                val isCrystalFacet = (x in 3..6 && y in 3..6) || (x in 9..12 && y in 8..12)
                val isCrevice = (x + y * 2) % 8 == 0 || (x * 2 - y + 16) % 10 == 0
                val n = coherentNoise(x, y, 8286)
                p[y * 16 + x] = when {
                    isEdge -> border
                    isBevel && n > 0.35f -> bright
                    isShadow -> dark
                    isCrystalFacet && n > 0.72f -> gleam
                    isCrystalFacet && n > 0.44f -> bright
                    isCrevice -> dark
                    n > 0.68f -> bright
                    else -> mid
                }
            }
        }
    }

    private fun generateTntTopTile(p: IntArray) {
        val redRim = rgb(180, 36, 26)
        val fuseRing = rgb(218, 218, 220)
        val coreDark = rgb(38, 38, 42)
        val stickLight = rgb(216, 66, 52)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    x in 5..10 && y in 5..10 -> coreDark
                    x == 0 || x == 15 || y == 0 || y == 15 -> redRim
                    x == 4 || x == 11 || y == 4 || y == 11 -> fuseRing
                    (x + y) % 3 == 0 -> stickLight
                    else -> redRim
                }
            }
        }
    }

    private fun generateTntSideTile(p: IntArray) {
        val red = rgb(202, 44, 30)
        val redDark = rgb(156, 28, 18)
        val band = rgb(236, 232, 222)
        val bandShade = rgb(198, 194, 184)
        val letter = rgb(26, 26, 28)
        val tntRows = arrayOf(
            "................",
            "................",
            "................",
            "................",
            "................",
            ".lll..l...l.lll.",
            "..l...ll..l..l..",
            "..l...l.l.l..l..",
            "..l...l..ll..l..",
            "..l...l...l..l..",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................"
        )
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    y in 4..11 -> {
                        if (tntRows[y][x] == 'l') letter
                        else if (y == 4 || y == 11) bandShade else band
                    }
                    x % 4 == 0 -> redDark
                    else -> red
                }
            }
        }
    }

    private fun generateTntBottomTile(p: IntArray) {
        val redDark = rgb(142, 26, 18)
        val red = rgb(190, 40, 28)
        val cap = rgb(218, 200, 176)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                p[y * 16 + x] = when {
                    x in 5..10 && y in 5..10 -> cap
                    x % 3 == 0 -> redDark
                    else -> red
                }
            }
        }
    }

    private fun generateDoorItemTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(74, 48, 22),
            'd' to rgb(112, 76, 38),
            'w' to rgb(184, 140, 84),
            's' to rgb(152, 112, 62),
            'i' to rgb(148, 152, 160),
            'k' to rgb(66, 68, 72)
        )
        val rows = arrayOf(
            "....oooooooo....",
            "....owwwwwwo....",
            "....owddddwo....",
            "....owd..dwo....",
            "....owddddwo....",
            "....owd..dwo....",
            "....iwddddwo....",
            "....owwwwwwo....",
            "....osssskko....",
            "....osssssso....",
            "....osddddso....",
            "....oswwwwso....",
            "....oswwswso....",
            "....osddddso....",
            "....isssssso....",
            "....oooooooo...."
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateDoorTopTile(p: IntArray) {
        val frameDark = rgb(76, 50, 22)
        val frameMid = rgb(118, 80, 38)
        val woodLight = rgb(196, 152, 92)
        val woodMid = rgb(168, 126, 72)
        val woodDark = rgb(138, 98, 52)
        val ironHinge = rgb(136, 140, 148)
        val ironEdge = rgb(74, 76, 82)
        val transparent = argb(0, 0, 0, 0)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isWindowHole = (x in 4..6 || x in 9..11) && (y in 3..6 || y in 9..12)
                val isHinge = x in 0..2 && y in 3..5
                val isGrain = (x == 2 || x == 13) && y % 3 == 0
                p[y * 16 + x] = when {
                    isWindowHole -> transparent
                    isHinge -> if (x == 0 || y == 3) ironEdge else ironHinge
                    x == 0 || x == 15 || y == 0 || y == 15 -> frameDark
                    x == 1 || x == 14 || y == 1 -> frameMid
                    x == 3 || x == 12 || y == 2 || y == 13 -> if (x == 3 || y == 2) woodLight else woodDark
                    x in 7..8 || y in 7..8 -> if (x == 7 || y == 7) woodMid else woodDark
                    isGrain -> woodDark
                    (x + y) % 4 == 0 -> woodLight
                    else -> woodMid
                }
            }
        }
    }

    private fun generateDoorBottomTile(p: IntArray) {
        val frameDark = rgb(76, 50, 22)
        val frameMid = rgb(118, 80, 38)
        val woodLight = rgb(194, 150, 90)
        val woodMid = rgb(166, 124, 70)
        val woodDark = rgb(136, 96, 50)
        val ironHinge = rgb(136, 140, 148)
        val ironEdge = rgb(66, 68, 72)
        val brassHandle = rgb(218, 186, 98)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isHinge = x in 0..2 && y in 10..12
                val isLockPlate = x in 12..14 && y in 0..3
                val isKnob = x in 12..13 && y in 1..2
                val isInnerRecess = x in 4..11 && y in 5..12
                val isRecessTopLeft = isInnerRecess && (x == 4 || y == 5)
                val isRecessBotRight = isInnerRecess && (x == 11 || y == 12)
                p[y * 16 + x] = when {
                    isKnob -> brassHandle
                    isLockPlate -> ironEdge
                    isHinge -> if (x == 0 || y == 10) ironEdge else ironHinge
                    x == 0 || x == 15 || y == 15 -> frameDark
                    x == 1 || x == 14 || y == 14 -> frameMid
                    isRecessTopLeft -> frameMid
                    isRecessBotRight -> woodLight
                    isInnerRecess -> if (x == 7 || x == 8) woodDark else woodMid
                    y % 4 == 2 && x % 3 == 0 -> woodDark
                    else -> woodLight
                }
            }
        }
    }

    private fun generateTrapdoorTile(p: IntArray) {
        val frameDark = rgb(74, 48, 22)
        val frameMid = rgb(118, 80, 38)
        val woodLight = rgb(194, 150, 90)
        val woodMid = rgb(166, 124, 70)
        val woodDark = rgb(136, 96, 50)
        val ironLight = rgb(162, 166, 174)
        val ironDark = rgb(68, 70, 76)
        val transparent = argb(0, 0, 0, 0)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val isHole = (x in 3..6 || x in 9..12) && (y in 3..6 || y in 9..12)
                val isHinge = (x in 3..5 || x in 10..12) && y in 14..15
                val isHandleRing = x in 7..8 && y in 1..2
                val isCornerBolt = (x == 1 || x == 14) && (y == 1 || y == 14)
                p[y * 16 + x] = when {
                    isHole -> transparent
                    isHandleRing -> if (y == 1) ironLight else ironDark
                    isHinge -> if (y == 15) ironDark else ironLight
                    isCornerBolt -> frameDark
                    x == 0 || x == 15 || y == 0 || y == 15 -> frameDark
                    x == 1 || y == 1 -> woodLight
                    x == 14 || y == 14 -> frameMid
                    x in 7..8 || y in 7..8 -> if (x == 7 || y == 7) woodMid else woodDark
                    else -> woodMid
                }
            }
        }
    }

    private fun generateStickTile(p: IntArray) {
        val palette = mapOf(
            'd' to rgb(64, 38, 16),
            'm' to rgb(144, 96, 46),
            'l' to rgb(196, 146, 82),
            's' to rgb(222, 174, 108)
        )
        val rows = arrayOf(
            "................",
            ".............dd.",
            "............dsd.",
            "...........dlmd.",
            "..........dlmd..",
            ".........dsmd...",
            "........dlmd....",
            ".......dlmd.....",
            "......dsmd......",
            ".....dlmd.......",
            "....dlmd........",
            "...dsmd.........",
            "..dlmd..........",
            "..dmd...........",
            "..dd............",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateCoalTile(p: IntArray) {
        val palette = mapOf(
            'k' to rgb(16, 16, 20),
            'd' to rgb(36, 38, 46),
            'm' to rgb(62, 66, 76),
            'l' to rgb(104, 110, 124)
        )
        val rows = arrayOf(
            "................",
            "................",
            "......kkkk......",
            "....kkdmmmk.....",
            "...kdllmmmdk....",
            "...kdlmmmdmk....",
            "..kdlmmmddmmk...",
            "..kdmmddddmmk...",
            "..kdmddddmmmk...",
            "..kdmmmmddmmk...",
            "...kddmmmmmdk...",
            "...kkddmmddk....",
            ".....kkddkk.....",
            ".......kkk......",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateIngotTile(p: IntArray, light: Int, mid: Int, dark: Int, outline: Int) {
        val gleam = shadeColor(light, 1.08f)
        val palette = mapOf('o' to outline, 'g' to gleam, 'l' to light, 'm' to mid, 'd' to dark)
        val rows = arrayOf(
            "................",
            "................",
            "......oooooo....",
            "....oolgggllo...",
            "...olgglllmmmo..",
            "..ollmmmmddmdo..",
            "..ommmmddmmddo..",
            "..ommmdddmdmo...",
            "..odddmdmdmo....",
            "...oddddddo.....",
            "....oooooo......",
            "................",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateDiamondTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(16, 108, 118),
            's' to rgb(228, 255, 255),
            'l' to rgb(168, 252, 252),
            'm' to rgb(58, 232, 230),
            'd' to rgb(24, 172, 182)
        )
        val rows = arrayOf(
            "................",
            ".....oooooo.....",
            "...oollsslloo...",
            "..ollssmmmmmdo..",
            "..olsmmmmmmmmo..",
            "..olmmmmmddmmo..",
            "..ommmmddddmmo..",
            "...oddddddddo...",
            "....oddddddo....",
            ".....oddddo.....",
            "......oddo......",
            ".......oo.......",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generatePickaxeTile(p: IntArray, headLight: Int, headMid: Int, headDark: Int) {
        val headEdge = shadeColor(headLight, 1.06f)
        val palette = mapOf(
            'g' to headEdge,
            'h' to headLight,
            'm' to headMid,
            'd' to headDark,
            'c' to rgb(124, 132, 144),
            'w' to rgb(172, 118, 62),
            'l' to rgb(206, 152, 88),
            'b' to rgb(74, 46, 20)
        )
        // Modern sculpted curved pickaxe with bright cutting edge, metallic ferrule collar & wrapped pommel
        val rows = arrayOf(
            "................",
            "....ddddddddd...",
            "...dggggghhmmd..",
            "...dghmmmmmmhhd.",
            "....dd...dmmghd.",
            ".........dwcmmd.",
            "........dwlb.mmd",
            ".......dwlb..dmd",
            "......dwlb....d.",
            ".....dwlb.......",
            "....dwlb........",
            "...dwlb.........",
            "..dwlb..........",
            ".dwlb...........",
            ".bbb............",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateSwordTile(p: IntArray, bladeLight: Int, bladeMid: Int, bladeDark: Int) {
        val bladeSpec = shadeColor(bladeLight, 1.08f)
        val palette = mapOf(
            's' to bladeSpec,
            'l' to bladeLight,
            'm' to bladeMid,
            'd' to bladeDark,
            'g' to rgb(66, 44, 22),
            'h' to rgb(164, 118, 64),
            'w' to rgb(202, 144, 80),
            'p' to rgb(132, 92, 48)
        )
        // Keep (0,12) and (3,15) alpha 0 and (4,11) opaque per regression test
        val rows = arrayOf(
            "................",
            "............ddd.",
            "...........dlsld",
            "..........dlmsl.",
            ".........dlmmd..",
            "........dlmmd...",
            ".......dlmmd....",
            "..gg..dlmmd.....",
            "..ghgdlmmd......",
            "...ghgmmd.......",
            "....ghhd........",
            "...gwhghg.......",
            "..gwg..ghg......",
            ".gwg....gg......",
            ".gp.............",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateAppleTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(96, 10, 14),
            'd' to rgb(164, 18, 22),
            'r' to rgb(230, 40, 34),
            'l' to rgb(255, 96, 74),
            's' to rgb(255, 224, 206),
            'b' to rgb(104, 64, 28),
            'g' to rgb(76, 184, 52),
            'k' to rgb(42, 124, 28)
        )
        val rows = arrayOf(
            "................",
            "........bb......",
            ".......bbggk....",
            ".....ooob.ggk...",
            "....orllooo.....",
            "...orlssrrro....",
            "..orlsrrrrrdo...",
            "..orrrrrrrrrdo..",
            "..orrrrrrrrrdo..",
            "..orrrrrrrrddo..",
            "..odrrrrrrdddo..",
            "...odrrrrdddo...",
            "....oddddddo....",
            ".....oooooo.....",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateFlintAndSteelTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(38, 42, 48),
            's' to rgb(232, 238, 246),
            'g' to rgb(144, 152, 166),
            'f' to rgb(66, 68, 74),
            'k' to rgb(28, 30, 34),
            'y' to rgb(255, 198, 72)
        )
        val rows = arrayOf(
            "................",
            ".......ooo......",
            "......osssso....",
            ".....ossggsso...",
            "....ossg..gso...",
            "....osg...gso...",
            "....oo..y.gso...",
            "........ygso....",
            "..kkk...gso.....",
            ".kffk..ooo......",
            ".kffkf..........",
            ".kfffk..........",
            "..kkkk..........",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateSlimeballTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(46, 118, 32),
            'd' to rgb(88, 178, 56),
            'm' to rgb(134, 224, 90),
            'l' to rgb(202, 252, 158)
        )
        val rows = arrayOf(
            "................",
            "................",
            "................",
            ".....oooooo.....",
            "....omllllmo....",
            "...omllmmmmdo...",
            "...ommmmmmddo...",
            "...ommmmmmmdo...",
            "...odmmmmdddo...",
            "....oddddddo....",
            ".....oooooo.....",
            "................",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateGunpowderTile(p: IntArray, rng: Random) {
        val palette = mapOf(
            'o' to rgb(44, 46, 52),
            'd' to rgb(82, 86, 94),
            'm' to rgb(126, 130, 140),
            'l' to rgb(178, 182, 192)
        )
        val rows = arrayOf(
            "................",
            "................",
            "................",
            ".......oo.......",
            ".....oommo......",
            "....omlmmmo.....",
            "...omlmmmddo....",
            "...ommmddddo....",
            "..ommdmdddmmo...",
            "..odddmmddddo...",
            "...ooooooooo....",
            "..do..oo...do...",
            "................",
            "................",
            "................",
            "................"
        )
        drawSpriteRows(p, rows, palette)
        for (i in p.indices) {
            if ((p[i] ushr 24) > 0 && rng.nextInt(7) == 0) {
                p[i] = rgb(146, 150, 158)
            }
        }
    }

    private fun generateSunTile(p: IntArray) {
        val core = rgb(255, 252, 212)
        val warm = rgb(255, 232, 132)
        val halo = argb(190, 255, 206, 82)
        val outerGlow = argb(72, 255, 190, 64)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val d = maxOf(abs(x - 7.5f), abs(y - 7.5f))
                p[y * 16 + x] = when {
                    d <= 3.6f -> core
                    d <= 5.2f -> warm
                    d <= 6.5f -> halo
                    else -> outerGlow
                }
            }
        }
    }

    private fun generateMoonTile(p: IntArray) {
        val transparent = argb(0, 0, 0, 0)
        val glow = argb(80, 184, 208, 255)
        val bright = rgb(242, 246, 255)
        val mid = rgb(210, 218, 236)
        val crater = rgb(162, 172, 198)
        for (y in 0 until TILE_PIXELS) {
            for (x in 0 until TILE_PIXELS) {
                val dx = x - 7.5f
                val dy = y - 7.5f
                val dist = maxOf(abs(dx), abs(dy))
                val isCrater = (x in 4..5 && y in 5..6) || (x in 9..11 && y in 8..10) || (x in 6..7 && y == 11)
                p[y * 16 + x] = when {
                    dist > 6.6f -> transparent
                    dist > 5.4f -> glow
                    isCrater -> crater
                    (x + y) % 5 == 0 -> mid
                    else -> bright
                }
            }
        }
    }

    private fun generateFenceItemTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(74, 48, 22),
            'd' to rgb(132, 92, 48),
            'w' to rgb(174, 130, 76),
            'l' to rgb(202, 158, 98)
        )
        val rows = arrayOf(
            "................",
            "..oooo....oooo..",
            ".olwwdo..olwwdo.",
            ".olwwdo..olwwdo.",
            "oolwwdooooolwdoo",
            "ollllllllllllwdo",
            "owwwwwwwwwwwwwdo",
            "ooddddddddddddoo",
            "..owwdo..owwdo..",
            "oolwwdooooolwdoo",
            "ollllllllllllwdo",
            "owwwwwwwwwwwwwdo",
            "ooddddddddddddoo",
            "..owwdo..owwdo..",
            "..odddo..odddo..",
            "..oooo....oooo.."
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateFenceGateItemTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(74, 48, 22),
            'd' to rgb(132, 92, 48),
            'w' to rgb(174, 130, 76),
            'l' to rgb(202, 158, 98)
        )
        val rows = arrayOf(
            "................",
            "................",
            ".ooo........ooo.",
            ".olwooooooooolo.",
            ".ollllllllllllo.",
            ".owwwdooodwwwdo.",
            ".owwwdolldwwwdo.",
            ".owwwdowwdwwwdo.",
            ".owwwdowwdwwwdo.",
            ".owwwddddwwwwdo.",
            ".owwddddddddwdo.",
            ".owwddddddddwdo.",
            ".ooddddddddddoo.",
            ".owdo......owdo.",
            ".oooo......oooo.",
            "................"
        )
        drawSpriteRows(p, rows, palette)
    }

    private fun generateCowSpawnEggTile(p: IntArray) {
        val palette = mapOf(
            'o' to rgb(32, 22, 15),     // Deep dark-brown shell outline
            'd' to rgb(54, 38, 26),     // Shaded chocolate shell
            'b' to rgb(76, 55, 38),     // Mid chestnut cow shell
            'l' to rgb(104, 77, 54),    // Warm shell highlight
            'w' to rgb(236, 232, 222),  // Creamy dairy spot bright
            's' to rgb(202, 196, 184)   // Shaded dairy spot
        )
        val rows = arrayOf(
            "......oooo......",
            "....oobbbboo....",
            "...oblbbbbwwo...",
            "..obllbbwwwsso..",
            "..obbbwwwwsbbo..",
            ".obbbwwwwbbdddo.",
            ".obbbwwbbbbssbo.",
            ".obwwbbbbwwssso.",
            ".owwsbbbbbwssdo.",
            ".owsbbbbbbbbddo.",
            ".obbbbwwwwwbddo.",
            ".odbbwwwwssdddo.",
            "..odbbwwssdddo..",
            "..oddbbbbddddo..",
            "...oddddddddo...",
            ".....oooooo....."
        )
        drawSpriteRows(p, rows, palette)
    }
}
