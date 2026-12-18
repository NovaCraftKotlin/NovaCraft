package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.game.engine.BlockType
import com.example.game.engine.TextureAtlas
import kotlin.math.roundToInt

/**
 * Renders an authentic Minecraft 3D isometric block/mechanism icon or crisp 2D pixel-art item icon
 * onto a 32x32 ARGB bitmap.
 * - Full blocks render as isometric 3D cubes using TextureAtlas faces.
 * - 3D architectural & mechanism items (Lever, Doors, Trapdoor, Fence, Fence Gate, Torches, Button, Pressure Plate)
 *   render as true depth-buffered 3D isometric shapes.
 * - 2D items (Tools, Swords, Redstone Dust, Repeater, Ingots, Gems, Food) render as crisp 2D pixel art sprites.
 */
@Composable
fun IsometricBlockIcon(
    block: BlockType,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp
) {
    if (block == BlockType.AIR) return

    val bitmap = remember(block) {
        renderIsometricBlockBitmap(block)
    }

    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = block.displayName,
        modifier = modifier.size(size)
    )
}

private val isometricBitmapCache = HashMap<BlockType, Bitmap>()

private fun isCustom3dIconBlock(block: BlockType): Boolean {
    return when (block) {
        BlockType.LEVER,
        BlockType.OAK_DOOR,
        BlockType.OAK_TRAPDOOR,
        BlockType.OAK_FENCE,
        BlockType.OAK_FENCE_GATE,
        BlockType.TORCH,
        BlockType.REDSTONE_TORCH,
        BlockType.STONE_BUTTON,
        BlockType.PRESSURE_PLATE,
        BlockType.REPEATER,
        BlockType.CHEST -> true
        else -> false
    }
}

private fun renderIsometricBlockBitmap(block: BlockType): Bitmap {
    isometricBitmapCache[block]?.let { return it }

    val iconSize = 32
    val bmp = Bitmap.createBitmap(iconSize, iconSize, Bitmap.Config.ARGB_8888)
    val pixels = renderIsometricBlockPixels(block, iconSize)
    bmp.setPixels(pixels, 0, iconSize, 0, 0, iconSize, iconSize)
    isometricBitmapCache[block] = bmp
    return bmp
}

internal fun renderIsometricBlockPixels(block: BlockType, iconSize: Int = 32): IntArray {
    if (isCustom3dIconBlock(block)) {
        val pixels = renderCustom3dIconPixels(block, iconSize)
        centerPixelsInCanvas(pixels, iconSize, reserveBorder = 1)
        applySilhouetteOutline(pixels, iconSize)
        return pixels
    }

    if (block.isFlatItemIcon) {
        val src = TextureAtlas.getTilePixels(block.sideTex)
        val pixels = IntArray(iconSize * iconSize) { 0 }
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val c = src[y * 16 + x]
                if ((c ushr 24) < 10) continue
                val ox = x * 2
                val oy = y * 2
                pixels[oy * iconSize + ox] = c
                pixels[oy * iconSize + ox + 1] = c
                pixels[(oy + 1) * iconSize + ox] = c
                pixels[(oy + 1) * iconSize + ox + 1] = c
            }
        }
        centerPixelsInCanvas(pixels, iconSize, reserveBorder = 0)
        return pixels
    }

    val topPixels = TextureAtlas.getTilePixels(block.topTex)
    val sidePixels = TextureAtlas.getTilePixels(block.sideTex)
    val frontPixels = TextureAtlas.getTilePixels(block.frontTex)

    val pixels = IntArray(iconSize * iconSize) { 0 }
    val originX = 15.5f
    val originY = 14.0f

    // 1. TOP FACE (100% brightness)
    for (v in 0 until 16) {
        for (u in 0 until 16) {
            val color = topPixels[v * 16 + u]
            if ((color ushr 24) == 0) continue

            val px = (originX + (u - v) * 0.78f).roundToInt()
            val py = (originY - 7.0f + (u + v) * 0.39f).roundToInt()

            setPixelSafe(pixels, iconSize, px, py, color, 1.0f)
            setPixelSafe(pixels, iconSize, px + 1, py, color, 1.0f)
        }
    }

    // 2. LEFT FACE (62% brightness)
    for (y in 0 until 16) {
        for (u in 0 until 16) {
            val color = sidePixels[y * 16 + u]
            if ((color ushr 24) == 0) continue

            val px = (originX - 12.1f + u * 0.78f).roundToInt()
            val py = (originY - 0.9f + u * 0.39f + y * 0.76f).roundToInt()

            setPixelSafe(pixels, iconSize, px, py, color, 0.62f)
            setPixelSafe(pixels, iconSize, px, py + 1, color, 0.62f)
        }
    }

    // 3. RIGHT FACE (82% brightness)
    for (y in 0 until 16) {
        for (u in 0 until 16) {
            val color = frontPixels[y * 16 + u]
            if ((color ushr 24) == 0) continue

            val px = (originX + u * 0.78f).roundToInt()
            val py = (originY + 5.2f - u * 0.39f + y * 0.76f).roundToInt()

            setPixelSafe(pixels, iconSize, px, py, color, 0.82f)
            setPixelSafe(pixels, iconSize, px, py + 1, color, 0.82f)
        }
    }

    centerPixelsInCanvas(pixels, iconSize, reserveBorder = 1)
    applySilhouetteOutline(pixels, iconSize)
    return pixels
}

private fun centerPixelsInCanvas(pixels: IntArray, size: Int, reserveBorder: Int) {
    var minX = size
    var maxX = -1
    var minY = size
    var maxY = -1
    for (y in 0 until size) {
        val rowOffset = y * size
        for (x in 0 until size) {
            if ((pixels[rowOffset + x] ushr 24) >= 10) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
    }
    if (maxX < minX || maxY < minY) return

    val targetCenter = (size - 1) * 0.5f
    val rawDx = (targetCenter - (minX + maxX) * 0.5f).roundToInt()
    val rawDy = (targetCenter - (minY + maxY) * 0.5f).roundToInt()

    val minAllowedDx = reserveBorder - minX
    val maxAllowedDx = (size - 1 - reserveBorder) - maxX
    val dx = if (minAllowedDx <= maxAllowedDx) rawDx.coerceIn(minAllowedDx, maxAllowedDx) else 0

    val minAllowedDy = reserveBorder - minY
    val maxAllowedDy = (size - 1 - reserveBorder) - maxY
    val dy = if (minAllowedDy <= maxAllowedDy) rawDy.coerceIn(minAllowedDy, maxAllowedDy) else 0

    if (dx == 0 && dy == 0) return

    val shifted = IntArray(size * size)
    for (y in 0 until size) {
        val ny = y + dy
        if (ny !in 0 until size) continue
        val srcRow = y * size
        val dstRow = ny * size
        for (x in 0 until size) {
            val c = pixels[srcRow + x]
            if ((c ushr 24) == 0) continue
            val nx = x + dx
            if (nx in 0 until size) {
                shifted[dstRow + nx] = c
            }
        }
    }
    shifted.copyInto(pixels)
}

private fun renderCustom3dIconPixels(block: BlockType, size: Int): IntArray {
    val pixels = IntArray(size * size)
    val depth = FloatArray(size * size) { -9999f }

    fun plotIsoPoint(wx: Float, wy: Float, wz: Float, color: Int, light: Float, bias: Float = 0f) {
        val a = (color ushr 24) and 0xFF
        if (a < 20) return
        val sx = (15.5f + (wx - wz) * 11.6f).roundToInt()
        val sy = (18.8f + (wx + wz - 1.0f) * 5.8f - wy * 11.6f).roundToInt()
        val zDepth = wx + wz + wy * 0.92f + bias
        val shaded = shadeArgb(color, light)

        for (oy in 0..1) {
            val py = sy + oy
            if (py !in 0 until size) continue
            for (ox in 0..1) {
                val px = sx + ox
                if (px !in 0 until size) continue
                val idx = py * size + px
                if (zDepth >= depth[idx]) {
                    depth[idx] = zDepth
                    pixels[idx] = shaded
                }
            }
        }
    }

    fun drawIsoBox(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        topTex: IntArray,
        leftTex: IntArray,
        rightTex: IntArray,
        samples: Int = 20,
        brightBoost: Float = 1.0f
    ) {
        // Top (+Y)
        for (iz in 0 until samples) {
            val tz = iz / (samples - 1f)
            val wz = z0 + (z1 - z0) * tz
            val tv = (tz * 15.99f).toInt().coerceIn(0, 15)
            for (ix in 0 until samples) {
                val tx = ix / (samples - 1f)
                val wx = x0 + (x1 - x0) * tx
                val tu = (tx * 15.99f).toInt().coerceIn(0, 15)
                plotIsoPoint(wx, y1, wz, topTex[tv * 16 + tu], 1.0f * brightBoost, bias = 0.01f)
            }
        }
        // Left visible (+Z face at z = z1, u along X, v downward along Y)
        for (iy in 0 until samples) {
            val ty = iy / (samples - 1f)
            val wy = y0 + (y1 - y0) * ty
            val tv = ((1f - ty) * 15.99f).toInt().coerceIn(0, 15)
            for (ix in 0 until samples) {
                val tx = ix / (samples - 1f)
                val wx = x0 + (x1 - x0) * tx
                val tu = (tx * 15.99f).toInt().coerceIn(0, 15)
                plotIsoPoint(wx, wy, z1, leftTex[tv * 16 + tu], 0.68f * brightBoost)
            }
        }
        // Right visible (+X face at x = x1, u along Z, v downward along Y)
        for (iy in 0 until samples) {
            val ty = iy / (samples - 1f)
            val wy = y0 + (y1 - y0) * ty
            val tv = ((1f - ty) * 15.99f).toInt().coerceIn(0, 15)
            for (iz in 0 until samples) {
                val tz = iz / (samples - 1f)
                val wz = z0 + (z1 - z0) * tz
                val tu = ((1f - tz) * 15.99f).toInt().coerceIn(0, 15)
                plotIsoPoint(x1, wy, wz, rightTex[tv * 16 + tu], 0.86f * brightBoost)
            }
        }
    }

    val planks = TextureAtlas.getTilePixels(BlockType.WOOD_PLANKS.topTex)
    val oakLog = TextureAtlas.getTilePixels(BlockType.OAK_WOOD.sideTex)
    val cobble = TextureAtlas.getTilePixels(BlockType.COBBLESTONE.topTex)
    val stone = TextureAtlas.getTilePixels(BlockType.STONE.topTex)

    when (block) {
        BlockType.LEVER -> {
            // Cobblestone base
            drawIsoBox(0.24f, 0.06f, 0.16f, 0.76f, 0.28f, 0.84f, cobble, cobble, cobble, samples = 18)
            // Slanted wooden lever shaft with red tip
            val stick = TextureAtlas.getTilePixels(TextureAtlas.TILE_LEVER_STICK)
            val steps = 22
            for (s in 0..steps) {
                val t = s / steps.toFloat()
                val cy = 0.24f + t * 0.66f
                val cz = 0.50f - t * 0.28f
                val cx = 0.50f + t * 0.12f
                val half = 0.075f
                val col = if (t > 0.78f) {
                    (0xFF shl 24) or (208 shl 16) or (46 shl 8) or 38
                } else {
                    stick[8 * 16 + 8]
                }
                for (dx in -1..1) {
                    for (dz in -1..1) {
                        plotIsoPoint(cx + dx * half, cy, cz + dz * half, col, 1.0f, bias = 0.08f)
                    }
                }
            }
        }
        BlockType.OAK_DOOR -> {
            val topDoor = TextureAtlas.getTilePixels(TextureAtlas.TILE_DOOR_TOP)
            val botDoor = TextureAtlas.getTilePixels(TextureAtlas.TILE_DOOR_BOTTOM)
            drawIsoBox(0.36f, 0.0f, 0.08f, 0.64f, 0.50f, 0.92f, planks, planks, botDoor, samples = 24)
            drawIsoBox(0.36f, 0.50f, 0.08f, 0.64f, 1.0f, 0.92f, planks, planks, topDoor, samples = 24)
        }
        BlockType.OAK_TRAPDOOR -> {
            val trap = TextureAtlas.getTilePixels(TextureAtlas.TILE_TRAPDOOR)
            drawIsoBox(0.06f, 0.34f, 0.06f, 0.94f, 0.58f, 0.94f, trap, planks, planks, samples = 24)
        }
        BlockType.OAK_FENCE -> {
            drawIsoBox(0.12f, 0.06f, 0.36f, 0.36f, 0.96f, 0.64f, planks, oakLog, oakLog, samples = 18)
            drawIsoBox(0.64f, 0.06f, 0.36f, 0.88f, 0.96f, 0.64f, planks, oakLog, oakLog, samples = 18)
            drawIsoBox(0.02f, 0.32f, 0.43f, 0.98f, 0.50f, 0.57f, planks, planks, planks, samples = 18)
            drawIsoBox(0.02f, 0.70f, 0.43f, 0.98f, 0.88f, 0.57f, planks, planks, planks, samples = 18)
        }
        BlockType.OAK_FENCE_GATE -> {
            drawIsoBox(0.06f, 0.14f, 0.36f, 0.24f, 0.92f, 0.64f, oakLog, oakLog, oakLog, samples = 16)
            drawIsoBox(0.76f, 0.14f, 0.36f, 0.94f, 0.92f, 0.64f, oakLog, oakLog, oakLog, samples = 16)
            drawIsoBox(0.24f, 0.26f, 0.42f, 0.76f, 0.44f, 0.58f, planks, planks, planks, samples = 16)
            drawIsoBox(0.24f, 0.62f, 0.42f, 0.76f, 0.80f, 0.58f, planks, planks, planks, samples = 16)
            drawIsoBox(0.41f, 0.26f, 0.40f, 0.59f, 0.82f, 0.60f, planks, planks, planks, samples = 16, brightBoost = 1.08f)
        }
        BlockType.TORCH, BlockType.REDSTONE_TORCH -> {
            val isRedstone = block == BlockType.REDSTONE_TORCH
            val shaftTex = if (isRedstone) {
                TextureAtlas.getTilePixels(TextureAtlas.TILE_TORCH_REDSTONE_ON)
            } else {
                TextureAtlas.getTilePixels(TextureAtlas.TILE_TORCH_3D)
            }
            val headColor = if (isRedstone) {
                (0xFF shl 24) or (255 shl 16) or (56 shl 8) or 42
            } else {
                (0xFF shl 24) or (255 shl 16) or (214 shl 8) or 76
            }
            val headSolid = IntArray(256) { headColor }
            drawIsoBox(0.40f, 0.08f, 0.40f, 0.60f, 0.72f, 0.60f, shaftTex, planks, planks, samples = 18)
            drawIsoBox(0.38f, 0.72f, 0.38f, 0.62f, 0.92f, 0.62f, headSolid, headSolid, headSolid, samples = 16, brightBoost = 1.15f)
        }
        BlockType.STONE_BUTTON -> {
            drawIsoBox(0.22f, 0.28f, 0.30f, 0.78f, 0.56f, 0.70f, stone, stone, stone, samples = 20)
        }
        BlockType.PRESSURE_PLATE -> {
            drawIsoBox(0.08f, 0.30f, 0.08f, 0.92f, 0.46f, 0.92f, planks, planks, planks, samples = 24)
        }
        BlockType.REPEATER -> {
            val repTop = TextureAtlas.getTilePixels(TextureAtlas.TILE_REPEATER_TOP_ON)
            val repSide = TextureAtlas.getTilePixels(TextureAtlas.TILE_REPEATER_SIDE)
            val torchTex = TextureAtlas.getTilePixels(TextureAtlas.TILE_TORCH_REDSTONE_ON)
            val torchHead = (0xFF shl 24) or (255 shl 16) or (54 shl 8) or 36
            val headSolid = IntArray(256) { torchHead }
            // 3D Base Slab
            drawIsoBox(0.06f, 0.14f, 0.06f, 0.94f, 0.32f, 0.94f, repTop, repSide, repSide, samples = 24)
            // Front 3D Redstone Torch
            drawIsoBox(0.42f, 0.32f, 0.68f, 0.58f, 0.58f, 0.84f, torchTex, planks, planks, samples = 12)
            drawIsoBox(0.40f, 0.58f, 0.66f, 0.60f, 0.72f, 0.86f, headSolid, headSolid, headSolid, samples = 12, brightBoost = 1.18f)
            // Rear 3D Redstone Torch
            drawIsoBox(0.42f, 0.32f, 0.22f, 0.58f, 0.58f, 0.38f, torchTex, planks, planks, samples = 12)
            drawIsoBox(0.40f, 0.58f, 0.20f, 0.60f, 0.72f, 0.40f, headSolid, headSolid, headSolid, samples = 12, brightBoost = 1.18f)
        }
        BlockType.CHEST -> {
            val chestTop = TextureAtlas.getTilePixels(BlockType.CHEST.topTex)
            val chestSide = TextureAtlas.getTilePixels(BlockType.CHEST.sideTex)
            val chestFront = TextureAtlas.getTilePixels(BlockType.CHEST.frontTex)
            val latchColor = (0xFF shl 24) or (226 shl 16) or (232 shl 8) or 240
            val latchSolid = IntArray(256) { latchColor }
            // 14x14x14 inset chest box + 3D silver clasp
            drawIsoBox(0.08f, 0.06f, 0.08f, 0.92f, 0.88f, 0.92f, chestTop, chestSide, chestFront, samples = 24)
            drawIsoBox(0.89f, 0.46f, 0.42f, 0.98f, 0.66f, 0.58f, latchSolid, latchSolid, latchSolid, samples = 10, brightBoost = 1.12f)
        }
        else -> Unit
    }
    return pixels
}

private fun shadeArgb(color: Int, lightFactor: Float): Int {
    val a = (color ushr 24) and 0xFF
    val r = (((color ushr 16) and 0xFF) * lightFactor).toInt().coerceIn(0, 255)
    val g = (((color ushr 8) and 0xFF) * lightFactor).toInt().coerceIn(0, 255)
    val b = ((color and 0xFF) * lightFactor).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun setPixelSafe(pixels: IntArray, size: Int, x: Int, y: Int, color: Int, lightFactor: Float) {
    if (x !in 0 until size || y !in 0 until size) return
    val a = (color ushr 24) and 0xFF
    if (a < 10) return

    val r = (((color ushr 16) and 0xFF) * lightFactor).toInt().coerceIn(0, 255)
    val g = (((color ushr 8) and 0xFF) * lightFactor).toInt().coerceIn(0, 255)
    val b = ((color and 0xFF) * lightFactor).toInt().coerceIn(0, 255)

    pixels[y * size + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun applySilhouetteOutline(pixels: IntArray, size: Int) {
    val outlineColor = (0xD0 shl 24) or (0x10 shl 16) or (0x10 shl 8) or 0x10
    val toOutline = ArrayList<Int>()

    for (y in 0 until size) {
        for (x in 0 until size) {
            val idx = y * size + x
            if ((pixels[idx] ushr 24) == 0) {
                val hasSolidNeighbor = (x > 0 && (pixels[idx - 1] ushr 24) > 100) ||
                    (x < size - 1 && (pixels[idx + 1] ushr 24) > 100) ||
                    (y > 0 && (pixels[idx - size] ushr 24) > 100) ||
                    (y < size - 1 && (pixels[idx + size] ushr 24) > 100)
                if (hasSolidNeighbor) {
                    toOutline.add(idx)
                }
            }
        }
    }

    for (idx in toOutline) {
        pixels[idx] = outlineColor
    }
}
