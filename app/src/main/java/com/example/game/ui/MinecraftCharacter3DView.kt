package com.example.game.ui

import android.graphics.Bitmap
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private data class SkinPartBitmaps(
    val headFront: Bitmap,
    val headBack: Bitmap,
    val headLeft: Bitmap,
    val headRight: Bitmap,
    val headTop: Bitmap,
    val headBottom: Bitmap,
    val hatOverlay: HatFaceBitmaps?,
    val torsoFront: Bitmap,
    val torsoBack: Bitmap,
    val torsoLeft: Bitmap,
    val torsoRight: Bitmap,
    val torsoTop: Bitmap,
    val torsoBottom: Bitmap,
    val jacketOverlay: TorsoOverlayBitmaps?,
    val rightArmFront: Bitmap,
    val rightArmBack: Bitmap,
    val rightArmInner: Bitmap,
    val rightArmOuter: Bitmap,
    val rightArmTop: Bitmap,
    val rightArmBottom: Bitmap,
    val leftArmFront: Bitmap,
    val leftArmBack: Bitmap,
    val leftArmInner: Bitmap,
    val leftArmOuter: Bitmap,
    val leftArmTop: Bitmap,
    val leftArmBottom: Bitmap,
    val rightLegFront: Bitmap,
    val rightLegBack: Bitmap,
    val rightLegInner: Bitmap,
    val rightLegOuter: Bitmap,
    val rightLegTop: Bitmap,
    val rightLegBottom: Bitmap,
    val leftLegFront: Bitmap,
    val leftLegBack: Bitmap,
    val leftLegInner: Bitmap,
    val leftLegOuter: Bitmap,
    val leftLegTop: Bitmap,
    val leftLegBottom: Bitmap
)

private data class HatFaceBitmaps(
    val front: Bitmap,
    val back: Bitmap,
    val left: Bitmap,
    val right: Bitmap,
    val top: Bitmap,
    val bottom: Bitmap
)

private data class TorsoOverlayBitmaps(
    val front: Bitmap,
    val back: Bitmap,
    val left: Bitmap,
    val right: Bitmap,
    val top: Bitmap,
    val bottom: Bitmap
)

private data class ProjectedFace(
    val bitmap: Bitmap,
    val dstPts: FloatArray,
    val depth: Float,
    val shade: Float,
    val layerBias: Float
)

/**
 * Interactive pure-Compose 3D textured Minecraft Character model viewer.
 * - Uses full 64x64 Steve/custom skin textures mapped onto depth-sorted 3D cuboids
 * - Supports smooth 360-degree horizontal & tilt touch-drag rotation
 * - Zero extra GLSurfaceView (prevents SurfaceSyncGroup overhead)
 */
@Composable
fun MinecraftCharacter3DView(
    skinBitmap: Bitmap,
    skinRevision: Int,
    modifier: Modifier = Modifier,
    width: Dp = 110.dp,
    height: Dp = 170.dp,
    initialYawDeg: Float = -26f,
    initialPitchDeg: Float = 8f,
    animateIdle: Boolean = true,
    viewTag: String = "inventory_character_3d_view"
) {
    var yawDeg by remember { mutableFloatStateOf(initialYawDeg) }
    var pitchDeg by remember { mutableFloatStateOf(initialPitchDeg) }

    val partBitmaps = remember(skinRevision, skinBitmap) {
        sliceSkinBitmaps(skinBitmap)
    }
    val paint = remember {
        Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
        }
    }
    val shadeFilters = remember {
        IntArray(16) { idx ->
            val factor = (0.55f + (idx / 15f) * 0.45f).coerceIn(0.55f, 1.0f)
            val c = (factor * 255f).toInt().coerceIn(0, 255)
            (c shl 16) or (c shl 8) or c
        }.map { rgb -> LightingColorFilter(rgb, 0) }
    }
    val polyMatrix = remember { Matrix() }
    val faceBuffer = remember { ArrayList<ProjectedFace>(64) }

    val idlePhase = if (animateIdle) {
        val transition = rememberInfiniteTransition(label = "char3d_idle")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "char3d_breath"
        )
        phase
    } else {
        0f
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    yawDeg = (yawDeg + dragAmount.x * 0.85f) % 360f
                    pitchDeg = (pitchDeg - dragAmount.y * 0.45f).coerceIn(-34f, 34f)
                }
            }
            .testTag(viewTag)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val scalePx = minOf(size.width / 19.5f, size.height / 35.5f)
            val cx = size.width * 0.5f
            val cy = size.height * 0.515f
            val bobPx = if (animateIdle) sin(idlePhase) * 0.25f * scalePx else 0f

            // Ground elliptical shadow beneath character feet
            val shadowY = cy + 16.0f * scalePx
            drawOval(
                color = Color(0x68000000),
                topLeft = Offset(cx - 5.8f * scalePx, shadowY - 1.15f * scalePx),
                size = Size(11.6f * scalePx, 2.3f * scalePx)
            )

            val yawRad = Math.toRadians(yawDeg.toDouble())
            val pitchRad = Math.toRadians(pitchDeg.toDouble())
            val cosY = cos(yawRad).toFloat()
            val sinY = sin(yawRad).toFloat()
            val cosP = cos(pitchRad).toFloat()
            val sinP = sin(pitchRad).toFloat()

            val armSwingRad = if (animateIdle) sin(idlePhase) * 0.085f else 0.04f
            val headYawExtra = if (animateIdle) sin(idlePhase * 0.5f) * 0.055f else 0f

            faceBuffer.clear()

            fun addCuboid(
                cxLocal: Float, cyLocal: Float, czLocal: Float,
                hx: Float, hy: Float, hz: Float,
                pivotX: Float = cxLocal, pivotY: Float = cyLocal, pivotZ: Float = czLocal,
                rotX: Float = 0f, rotY: Float = 0f,
                front: Bitmap, back: Bitmap, left: Bitmap, right: Bitmap, top: Bitmap, bottom: Bitmap,
                layerBias: Float = 0f
            ) {
                val cRx = cos(rotX.toDouble()).toFloat()
                val sRx = sin(rotX.toDouble()).toFloat()
                val cRy = cos(rotY.toDouble()).toFloat()
                val sRy = sin(rotY.toDouble()).toFloat()

                // Local 8 corners relative to character origin (Y down in Minecraft pixel units: head top = -16, feet = +16)
                fun transformPoint(lx: Float, ly: Float, lz: Float, out: FloatArray) {
                    var px = lx - pivotX
                    var py = ly - pivotY
                    var pz = lz - pivotZ

                    if (rotX != 0f) {
                        val ny = py * cRx - pz * sRx
                        val nz = py * sRx + pz * cRx
                        py = ny
                        pz = nz
                    }
                    if (rotY != 0f) {
                        val nx = px * cRy + pz * sRy
                        val nz = -px * sRy + pz * cRy
                        px = nx
                        pz = nz
                    }

                    px += pivotX
                    py += pivotY
                    pz += pivotZ

                    // Global model Yaw -> Pitch
                    val wx = px * cosY + pz * sinY
                    val wz1 = -px * sinY + pz * cosY
                    val wy = py * cosP - wz1 * sinP
                    val wz = py * sinP + wz1 * cosP

                    // Subtle perspective foreshortening
                    val persp = 1.0f / (1.0f - wz * 0.011f).coerceIn(0.68f, 1.45f)
                    out[0] = cx + wx * scalePx * persp
                    out[1] = cy + bobPx + wy * scalePx * persp
                    out[2] = wz
                }

                val x0 = cxLocal - hx; val x1 = cxLocal + hx
                val y0 = cyLocal - hy; val y1 = cyLocal + hy
                val z0 = czLocal - hz; val z1 = czLocal + hz

                // 8 corners: (-X/+X, -Y/+Y, -Z/+Z) where +Z faces viewer (front), +X is character's left (viewer right)
                val p000 = FloatArray(3); transformPoint(x0, y0, z0, p000)
                val p100 = FloatArray(3); transformPoint(x1, y0, z0, p100)
                val p010 = FloatArray(3); transformPoint(x0, y1, z0, p010)
                val p110 = FloatArray(3); transformPoint(x1, y1, z0, p110)
                val p001 = FloatArray(3); transformPoint(x0, y0, z1, p001)
                val p101 = FloatArray(3); transformPoint(x1, y0, z1, p101)
                val p011 = FloatArray(3); transformPoint(x0, y1, z1, p011)
                val p111 = FloatArray(3); transformPoint(x1, y1, z1, p111)

                fun emitFace(
                    tl: FloatArray, tr: FloatArray, br: FloatArray, bl: FloatArray,
                    bmp: Bitmap, shade: Float
                ) {
                    // Screen-space cross product (2D clockwise winding check in Y-down coordinates)
                    val cross = (tr[0] - tl[0]) * (bl[1] - tl[1]) - (tr[1] - tl[1]) * (bl[0] - tl[0])
                    if (cross <= 0.1f) return
                    val avgZ = (tl[2] + tr[2] + br[2] + bl[2]) * 0.25f
                    faceBuffer.add(
                        ProjectedFace(
                            bitmap = bmp,
                            dstPts = floatArrayOf(tl[0], tl[1], tr[0], tr[1], br[0], br[1], bl[0], bl[1]),
                            depth = avgZ,
                            shade = shade,
                            layerBias = layerBias
                        )
                    )
                }

                // Front (+Z): tl=(x0,y0,z1), tr=(x1,y0,z1), br=(x1,y1,z1), bl=(x0,y1,z1)
                emitFace(p001, p101, p111, p011, front, 1.00f)
                // Back (-Z): tl=(x1,y0,z0), tr=(x0,y0,z0), br=(x0,y1,z0), bl=(x1,y1,z0)
                emitFace(p100, p000, p010, p110, back, 0.78f)
                // Right side of viewer (+X, character left): tl=(x1,y0,z1), tr=(x1,y0,z0), br=(x1,y1,z0), bl=(x1,y1,z1)
                emitFace(p101, p100, p110, p111, left, 0.88f)
                // Left side of viewer (-X, character right): tl=(x0,y0,z0), tr=(x0,y0,z1), br=(x0,y1,z1), bl=(x0,y1,z0)
                emitFace(p000, p001, p011, p010, right, 0.86f)
                // Top (-Y): tl=(x0,y0,z0), tr=(x1,y0,z0), br=(x1,y0,z1), bl=(x0,y0,z1)
                emitFace(p000, p100, p101, p001, top, 1.00f)
                // Bottom (+Y): tl=(x0,y1,z1), tr=(x1,y1,z1), br=(x1,y1,z0), bl=(x0,y1,z0)
                emitFace(p011, p111, p110, p010, bottom, 0.64f)
            }

            // 1. Legs (y = +4 .. +16 -> center +10)
            addCuboid(
                cxLocal = -2f, cyLocal = 10f, czLocal = 0f,
                hx = 2f, hy = 6f, hz = 2f,
                pivotX = -2f, pivotY = 4f, pivotZ = 0f,
                rotX = -armSwingRad * 0.65f,
                front = partBitmaps.rightLegFront, back = partBitmaps.rightLegBack,
                left = partBitmaps.rightLegInner, right = partBitmaps.rightLegOuter,
                top = partBitmaps.rightLegTop, bottom = partBitmaps.rightLegBottom
            )
            addCuboid(
                cxLocal = 2f, cyLocal = 10f, czLocal = 0f,
                hx = 2f, hy = 6f, hz = 2f,
                pivotX = 2f, pivotY = 4f, pivotZ = 0f,
                rotX = armSwingRad * 0.65f,
                front = partBitmaps.leftLegFront, back = partBitmaps.leftLegBack,
                left = partBitmaps.leftLegOuter, right = partBitmaps.leftLegInner,
                top = partBitmaps.leftLegTop, bottom = partBitmaps.leftLegBottom
            )

            // 2. Torso (y = -8 .. +4 -> center -2)
            addCuboid(
                cxLocal = 0f, cyLocal = -2f, czLocal = 0f,
                hx = 4f, hy = 6f, hz = 2f,
                front = partBitmaps.torsoFront, back = partBitmaps.torsoBack,
                left = partBitmaps.torsoLeft, right = partBitmaps.torsoRight,
                top = partBitmaps.torsoTop, bottom = partBitmaps.torsoBottom
            )
            partBitmaps.jacketOverlay?.let { jacket ->
                addCuboid(
                    cxLocal = 0f, cyLocal = -2f, czLocal = 0f,
                    hx = 4.25f, hy = 6.25f, hz = 2.25f,
                    front = jacket.front, back = jacket.back,
                    left = jacket.left, right = jacket.right,
                    top = jacket.top, bottom = jacket.bottom,
                    layerBias = 0.08f
                )
            }

            // 3. Arms (x = +/-6, y = -8 .. +4 -> center -2, shoulder pivot at y = -6)
            addCuboid(
                cxLocal = -6f, cyLocal = -2f, czLocal = 0f,
                hx = 2f, hy = 6f, hz = 2f,
                pivotX = -6f, pivotY = -6f, pivotZ = 0f,
                rotX = armSwingRad,
                front = partBitmaps.rightArmFront, back = partBitmaps.rightArmBack,
                left = partBitmaps.rightArmInner, right = partBitmaps.rightArmOuter,
                top = partBitmaps.rightArmTop, bottom = partBitmaps.rightArmBottom
            )
            addCuboid(
                cxLocal = 6f, cyLocal = -2f, czLocal = 0f,
                hx = 2f, hy = 6f, hz = 2f,
                pivotX = 6f, pivotY = -6f, pivotZ = 0f,
                rotX = -armSwingRad,
                front = partBitmaps.leftArmFront, back = partBitmaps.leftArmBack,
                left = partBitmaps.leftArmOuter, right = partBitmaps.leftArmInner,
                top = partBitmaps.leftArmTop, bottom = partBitmaps.leftArmBottom
            )

            // 4. Head (y = -16 .. -8 -> center -12) + Optional Hat Overlay
            addCuboid(
                cxLocal = 0f, cyLocal = -12f, czLocal = 0f,
                hx = 4f, hy = 4f, hz = 4f,
                pivotX = 0f, pivotY = -8f, pivotZ = 0f,
                rotY = headYawExtra,
                front = partBitmaps.headFront, back = partBitmaps.headBack,
                left = partBitmaps.headLeft, right = partBitmaps.headRight,
                top = partBitmaps.headTop, bottom = partBitmaps.headBottom
            )
            partBitmaps.hatOverlay?.let { hat ->
                addCuboid(
                    cxLocal = 0f, cyLocal = -12f, czLocal = 0f,
                    hx = 4.42f, hy = 4.42f, hz = 4.42f,
                    pivotX = 0f, pivotY = -8f, pivotZ = 0f,
                    rotY = headYawExtra,
                    front = hat.front, back = hat.back,
                    left = hat.left, right = hat.right,
                    top = hat.top, bottom = hat.bottom,
                    layerBias = 0.12f
                )
            }

            // Sort back-to-front by view-space depth (+Z closer to viewer -> draw smaller Z first)
            faceBuffer.sortWith { a, b ->
                val cmp = (a.depth + a.layerBias).compareTo(b.depth + b.layerBias)
                cmp
            }

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                for (face in faceBuffer) {
                    val bw = face.bitmap.width.toFloat()
                    val bh = face.bitmap.height.toFloat()
                    val srcPts = floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh)
                    polyMatrix.reset()
                    if (polyMatrix.setPolyToPoly(srcPts, 0, face.dstPts, 0, 4)) {
                        val shadeIdx = (((face.shade - 0.55f) / 0.45f) * 15f).toInt().coerceIn(0, 15)
                        paint.colorFilter = shadeFilters[shadeIdx]
                        nc.drawBitmap(face.bitmap, polyMatrix, paint)
                    }
                }
            }
        }
    }
}

private fun cropSkinRect(src: Bitmap, sx: Int, sy: Int, sw: Int, sh: Int): Bitmap {
    val safeW = sw.coerceAtMost((src.width - sx).coerceAtLeast(1))
    val safeH = sh.coerceAtMost((src.height - sy).coerceAtLeast(1))
    return Bitmap.createBitmap(src, sx.coerceIn(0, src.width - 1), sy.coerceIn(0, src.height - 1), safeW, safeH)
}

private fun regionHasAlpha(bmp: Bitmap, sx: Int, sy: Int, sw: Int, sh: Int): Boolean {
    val maxX = (sx + sw).coerceAtMost(bmp.width)
    val maxY = (sy + sh).coerceAtMost(bmp.height)
    for (y in sy until maxY) {
        for (x in sx until maxX) {
            if (((bmp.getPixel(x, y) ushr 24) and 0xFF) > 20) return true
        }
    }
    return false
}

private fun sliceSkinBitmaps(bmp: Bitmap): SkinPartBitmaps {
    val hasLeftArm = bmp.height >= 64 && regionHasAlpha(bmp, 36, 52, 4, 12)
    val hasLeftLeg = bmp.height >= 64 && regionHasAlpha(bmp, 20, 52, 4, 12)
    val hasHat = regionHasAlpha(bmp, 32, 0, 32, 16)
    val hasJacket = bmp.height >= 48 && regionHasAlpha(bmp, 16, 32, 24, 16)

    val hatOverlay = if (hasHat) {
        HatFaceBitmaps(
            front = cropSkinRect(bmp, 40, 8, 8, 8),
            back = cropSkinRect(bmp, 56, 8, 8, 8),
            left = cropSkinRect(bmp, 48, 8, 8, 8),
            right = cropSkinRect(bmp, 32, 8, 8, 8),
            top = cropSkinRect(bmp, 40, 0, 8, 8),
            bottom = cropSkinRect(bmp, 48, 0, 8, 8)
        )
    } else null

    val jacketOverlay = if (hasJacket) {
        TorsoOverlayBitmaps(
            front = cropSkinRect(bmp, 20, 36, 8, 12),
            back = cropSkinRect(bmp, 32, 36, 8, 12),
            left = cropSkinRect(bmp, 28, 36, 4, 12),
            right = cropSkinRect(bmp, 16, 36, 4, 12),
            top = cropSkinRect(bmp, 20, 32, 8, 4),
            bottom = cropSkinRect(bmp, 28, 32, 8, 4)
        )
    } else null

    val raFront = cropSkinRect(bmp, 44, 20, 4, 12)
    val raBack = cropSkinRect(bmp, 52, 20, 4, 12)
    val raInner = cropSkinRect(bmp, 48, 20, 4, 12)
    val raOuter = cropSkinRect(bmp, 40, 20, 4, 12)
    val raTop = cropSkinRect(bmp, 44, 16, 4, 4)
    val raBottom = cropSkinRect(bmp, 48, 16, 4, 4)

    val rlFront = cropSkinRect(bmp, 4, 20, 4, 12)
    val rlBack = cropSkinRect(bmp, 12, 20, 4, 12)
    val rlInner = cropSkinRect(bmp, 8, 20, 4, 12)
    val rlOuter = cropSkinRect(bmp, 0, 20, 4, 12)
    val rlTop = cropSkinRect(bmp, 4, 16, 4, 4)
    val rlBottom = cropSkinRect(bmp, 8, 16, 4, 4)

    return SkinPartBitmaps(
        headFront = cropSkinRect(bmp, 8, 8, 8, 8),
        headBack = cropSkinRect(bmp, 24, 8, 8, 8),
        headLeft = cropSkinRect(bmp, 16, 8, 8, 8),
        headRight = cropSkinRect(bmp, 0, 8, 8, 8),
        headTop = cropSkinRect(bmp, 8, 0, 8, 8),
        headBottom = cropSkinRect(bmp, 16, 0, 8, 8),
        hatOverlay = hatOverlay,
        torsoFront = cropSkinRect(bmp, 20, 20, 8, 12),
        torsoBack = cropSkinRect(bmp, 32, 20, 8, 12),
        torsoLeft = cropSkinRect(bmp, 28, 20, 4, 12),
        torsoRight = cropSkinRect(bmp, 16, 20, 4, 12),
        torsoTop = cropSkinRect(bmp, 20, 16, 8, 4),
        torsoBottom = cropSkinRect(bmp, 28, 16, 8, 4),
        jacketOverlay = jacketOverlay,
        rightArmFront = raFront,
        rightArmBack = raBack,
        rightArmInner = raInner,
        rightArmOuter = raOuter,
        rightArmTop = raTop,
        rightArmBottom = raBottom,
        leftArmFront = if (hasLeftArm) cropSkinRect(bmp, 36, 52, 4, 12) else raFront,
        leftArmBack = if (hasLeftArm) cropSkinRect(bmp, 44, 52, 4, 12) else raBack,
        leftArmInner = if (hasLeftArm) cropSkinRect(bmp, 32, 52, 4, 12) else raInner,
        leftArmOuter = if (hasLeftArm) cropSkinRect(bmp, 40, 52, 4, 12) else raOuter,
        leftArmTop = if (hasLeftArm) cropSkinRect(bmp, 36, 48, 4, 4) else raTop,
        leftArmBottom = if (hasLeftArm) cropSkinRect(bmp, 40, 48, 4, 4) else raBottom,
        rightLegFront = rlFront,
        rightLegBack = rlBack,
        rightLegInner = rlInner,
        rightLegOuter = rlOuter,
        rightLegTop = rlTop,
        rightLegBottom = rlBottom,
        leftLegFront = if (hasLeftLeg) cropSkinRect(bmp, 20, 52, 4, 12) else rlFront,
        leftLegBack = if (hasLeftLeg) cropSkinRect(bmp, 28, 52, 4, 12) else rlBack,
        leftLegInner = if (hasLeftLeg) cropSkinRect(bmp, 16, 52, 4, 12) else rlInner,
        leftLegOuter = if (hasLeftLeg) cropSkinRect(bmp, 24, 52, 4, 12) else rlOuter,
        leftLegTop = if (hasLeftLeg) cropSkinRect(bmp, 20, 48, 4, 4) else rlTop,
        leftLegBottom = if (hasLeftLeg) cropSkinRect(bmp, 24, 48, 4, 4) else rlBottom
    )
}
