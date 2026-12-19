package com.example.game.engine

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Handles player physics, camera orientation, smooth 1-block auto-stepping,
 * crouch/sneak (lowered eye height, slower stealth speed, ledge protection,
 * flying descent), and strafe movement with correct right-vector orientation.
 */
class Player(
    var posX: Float = 0f,
    var posY: Float = 32f,
    var posZ: Float = 0f
) {
    val EYE_HEIGHT = 1.62f
    val CROUCH_EYE_HEIGHT = 1.27f
    val PLAYER_WIDTH = 0.6f
    val PLAYER_HEIGHT = 1.8f
    val CROUCH_PLAYER_HEIGHT = 1.50f
    val HALF_WIDTH = PLAYER_WIDTH / 2f

    var yaw = 0f    // horizontal angle in degrees (0 = +Z)
    var pitch = 0f  // vertical angle in degrees (-89..89), positive = looking up, negative = looking down

    var velX = 0f
    var velY = 0f
    var velZ = 0f

    var isFlying = false // Walking mode by default
    var isOnGround = true
    var autoJumpEnabled = true
    var isCrouching = false
    var crouchBlend = 0f // Smooth 0..1 animation factor for eye height & 3D avatar

    // Input axes (-1f..1f)
    var inputForward = 0f
    var inputRight = 0f
    var inputJump = false

    val currentEyeHeight: Float
        get() = EYE_HEIGHT + (CROUCH_EYE_HEIGHT - EYE_HEIGHT) * crouchBlend

    val currentHeight: Float
        get() = if (isCrouching) CROUCH_PLAYER_HEIGHT else PLAYER_HEIGHT

    val eyeX: Float get() = posX
    val eyeY: Float get() = posY + currentEyeHeight
    val eyeZ: Float get() = posZ

    fun toggleCrouch(world: VoxelWorld? = null): Boolean {
        if (isCrouching && world != null && !isFlying && !canStandUp(world)) {
            return isCrouching
        }
        isCrouching = !isCrouching
        return isCrouching
    }

    private fun canStandUp(world: VoxelWorld): Boolean {
        return !world.collidesWithBox(
            posX - HALF_WIDTH,
            posY,
            posZ - HALF_WIDTH,
            posX + HALF_WIDTH,
            posY + PLAYER_HEIGHT,
            posZ + HALF_WIDTH
        )
    }

    /**
     * Normalized forward look vector.
     */
    fun getForwardVector(): FloatArray {
        val yawRad = Math.toRadians(yaw.toDouble()).toFloat()
        val pitchRad = Math.toRadians(pitch.toDouble()).toFloat()

        val x = -sin(yawRad) * cos(pitchRad)
        val y = sin(pitchRad)
        val z = cos(yawRad) * cos(pitchRad)

        return floatArrayOf(x, y, z)
    }

    /**
     * Normalized right vector matching OpenGL camera view space.
     * Moving right on screen moves player towards this vector.
     */
    fun getRightVector(): FloatArray {
        val yawRad = Math.toRadians(yaw.toDouble()).toFloat()
        return floatArrayOf(-cos(yawRad), 0f, -sin(yawRad))
    }

    fun update(world: VoxelWorld, deltaSeconds: Float) {
        val dt = deltaSeconds.coerceIn(0.001f, 0.05f)
        val targetCrouch = if (isCrouching) 1f else 0f
        crouchBlend += (targetCrouch - crouchBlend) * (14f * dt).coerceIn(0f, 1f)

        val yawRad = Math.toRadians(yaw.toDouble()).toFloat()

        // Forward and right vectors in horizontal XZ plane
        val fwdX = -sin(yawRad)
        val fwdZ = cos(yawRad)
        // Camera right vector: cross(forward, up) = (-cos(yaw), 0, -sin(yaw))
        val rgtX = -cos(yawRad)
        val rgtZ = -sin(yawRad)

        val speed = when {
            isFlying && isCrouching -> 6.5f
            isFlying -> 10.0f
            isCrouching -> 2.4f
            else -> 6.0f
        }

        val desiredMoveX = (fwdX * inputForward + rgtX * inputRight) * speed
        val desiredMoveZ = (fwdZ * inputForward + rgtZ * inputRight) * speed

        val accelFactor = (12f * dt).coerceIn(0f, 1f)
        val hasMoveInput = (inputForward * inputForward + inputRight * inputRight) > 0.01f

        if (isFlying) {
            velX += (desiredMoveX - velX) * accelFactor
            velZ += (desiredMoveZ - velZ) * accelFactor
            val verticalInput = (if (inputJump) 1f else 0f) + (if (isCrouching) -1f else 0f)
            val desiredMoveY = verticalInput * speed
            velY += (desiredMoveY - velY) * accelFactor

            posX += velX * dt
            posY = (posY + velY * dt).coerceIn(1.0f, (Chunk.HEIGHT - 2).toFloat())
            posZ += velZ * dt
        } else {
            // Walking / Crouching physics
            velX += (desiredMoveX - velX) * accelFactor
            velZ += (desiredMoveZ - velZ) * accelFactor

            // Gravity
            velY -= 22f * dt

            // Jump (consumed on press so mid-air taps never stick as phantom jumps on landing)
            if (inputJump && isOnGround) {
                velY = if (isCrouching) 7.4f else 8.2f
                isOnGround = false
                inputJump = false
            }

            // Move X with smooth auto-jump (disabled while crouching) and sneak ledge protection
            val newX = posX + velX * dt
            val blockOnLedgeX = isCrouching && isOnGround &&
                hasGroundSupport(posX, posY, posZ, world) &&
                !hasGroundSupport(newX, posY, posZ, world)
            if (blockOnLedgeX) {
                velX = 0f
            } else if (!hasCollision(newX, posY, posZ, world)) {
                posX = newX
            } else {
                val stepY = posY + 1.15f
                if (autoJumpEnabled && !isCrouching && isOnGround && hasMoveInput &&
                    !hasCollision(posX, stepY, posZ, world) &&
                    !hasCollision(newX, stepY, posZ, world)
                ) {
                    velY = 7.4f
                    isOnGround = false
                } else {
                    velX = 0f
                }
            }

            // Move Z with smooth auto-jump (disabled while crouching) and sneak ledge protection
            val newZ = posZ + velZ * dt
            val blockOnLedgeZ = isCrouching && isOnGround &&
                hasGroundSupport(posX, posY, posZ, world) &&
                !hasGroundSupport(posX, posY, newZ, world)
            if (blockOnLedgeZ) {
                velZ = 0f
            } else if (!hasCollision(posX, posY, newZ, world)) {
                posZ = newZ
            } else {
                val stepY = posY + 1.15f
                if (autoJumpEnabled && !isCrouching && isOnGround && hasMoveInput &&
                    !hasCollision(posX, stepY, posZ, world) &&
                    !hasCollision(posX, stepY, newZ, world)
                ) {
                    velY = 7.4f
                    isOnGround = false
                } else {
                    velZ = 0f
                }
            }

            // Move Y with vertical collision
            val newY = posY + velY * dt
            if (!hasCollision(posX, newY, posZ, world)) {
                posY = newY
                isOnGround = false
            } else {
                if (velY < 0f) {
                    isOnGround = true
                }
                velY = 0f
            }

            // Void-fall safety rescue so the player can never fall forever below bedrock
            if (posY < -20f) {
                val bx = floor(posX.toDouble()).toInt()
                val bz = floor(posZ.toDouble()).toInt()
                val safeY = world.getTopSolidBlockY(bx, bz)
                posY = (if (safeY > 0) safeY + 2 else 36).toFloat()
                velY = 0f
            }
        }
    }

    private fun hasGroundSupport(px: Float, py: Float, pz: Float, world: VoxelWorld): Boolean {
        return world.collidesWithBox(
            px - HALF_WIDTH,
            py - 0.55f,
            pz - HALF_WIDTH,
            px + HALF_WIDTH,
            py - 0.01f,
            pz + HALF_WIDTH
        )
    }

    private fun hasCollision(px: Float, py: Float, pz: Float, world: VoxelWorld): Boolean {
        return world.collidesWithBox(
            px - HALF_WIDTH,
            py,
            pz - HALF_WIDTH,
            px + HALF_WIDTH,
            py + currentHeight,
            pz + HALF_WIDTH
        )
    }

    /**
     * Rotates camera orientation.
     */
    fun rotate(deltaYaw: Float, deltaPitch: Float) {
        yaw = (yaw + deltaYaw) % 360f
        if (yaw < 0f) yaw += 360f
        pitch = (pitch + deltaPitch).coerceIn(-89f, 89f)
    }
}
