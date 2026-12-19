package com.example.game.engine

import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class CowAiState {
    IDLE,
    WANDER,
    FLEE
}

class CowEntity(
    val id: Int,
    var posX: Float,
    var posY: Float,
    var posZ: Float,
    var yaw: Float = 0f
) {
    var headPitch: Float = 0f
    var velX: Float = 0f
    var velY: Float = 0f
    var velZ: Float = 0f
    var isOnGround: Boolean = true

    var hp: Float = 10f
    val maxHp: Float = 10f
    var hurtTimer: Float = 0f
    var hurtCooldown: Float = 0f
    var deathTimer: Float = -1f // < 0 means alive; >= 0 means playing death fall animation

    var aiState: CowAiState = CowAiState.IDLE
    var stateTimer: Float = 1.5f
    var targetYaw: Float = yaw
    var walkCycle: Float = 0f
    var walkBlend: Float = 0f
    var grazeTimer: Float = 0f
    var ambientSoundTimer: Float = 3.5f + ((id * 37) % 10) * 1.4f
    var stepAccum: Float = 0f
}

class DroppedItem(
    val id: Int,
    val type: BlockType,
    var posX: Float,
    var posY: Float,
    var posZ: Float,
    var velX: Float = 0f,
    var velY: Float = 0f,
    var velZ: Float = 0f,
    val count: Int = 1
) {
    var age: Float = 0f
    var rotYaw: Float = 0f
    var bobPhase: Float = 0f
}

/**
 * Manages living Cow entities (spawning, wandering/fleeing AI, physics, combat, death)
 * and 3D dropped item entities (block drops with physics, spinning bobbing, and player pickup).
 */
class MobManager {

    companion object {
        private const val COW_HALF_W = 0.45f
        private const val COW_HEIGHT = 1.35f
        private const val HITBOX_HALF_W = 0.56f
        private const val HITBOX_HEIGHT = 1.48f
        private const val TARGET_COW_COUNT = 8
        private const val DEATH_ANIM_DURATION = 0.34f
        private const val PICKUP_RADIUS_SQ = 2.0f * 2.0f
    }

    val cows = CopyOnWriteArrayList<CowEntity>()
    val droppedItems = CopyOnWriteArrayList<DroppedItem>()

    private var nextEntityId = 1
    private val rng = Random()
    private var respawnCheckTimer = 0f

    fun spawnInitialCows(world: VoxelWorld) {
        cows.clear()
        droppedItems.clear()

        val minCoord = -24
        val maxCoord = 38
        var attempts = 0

        while (cows.size < TARGET_COW_COUNT && attempts < 250) {
            attempts++
            val wx = minCoord + rng.nextInt(maxCoord - minCoord + 1)
            val wz = minCoord + rng.nextInt(maxCoord - minCoord + 1)
            // Keep immediate spawn tile (0,0) clear
            if (wx in -4..4 && wz in -4..4) continue

            val candidate = findSafeSpawnSpot(world, wx, wz) ?: continue
            // Ensure minimum spacing from other cows
            val tooClose = cows.any {
                val dx = it.posX - candidate.first
                val dz = it.posZ - candidate.third
                dx * dx + dz * dz < 16f
            }
            if (tooClose) continue

            cows.add(
                CowEntity(
                    id = nextEntityId++,
                    posX = candidate.first,
                    posY = candidate.second,
                    posZ = candidate.third,
                    yaw = rng.nextFloat() * 360f
                ).apply {
                    stateTimer = 0.8f + rng.nextFloat() * 2.5f
                    grazeTimer = rng.nextFloat() * 6f
                }
            )
        }
    }

    private fun findSafeSpawnSpot(world: VoxelWorld, wx: Int, wz: Int): Triple<Float, Float, Float>? {
        val topY = world.getTopSolidBlockY(wx, wz)
        val ground = world.getBlock(wx, topY, wz)
        if (!ground.isSolid || ground.isFluid) return null
        if (!world.worldType.equals("flat", ignoreCase = true) && topY < world.SEA_LEVEL) return null

        val above1 = world.getBlock(wx, topY + 1, wz)
        val above2 = world.getBlock(wx, topY + 2, wz)
        if (above1 != BlockType.AIR || above2 != BlockType.AIR) return null

        return Triple(wx + 0.5f, topY + 1.0f, wz + 0.5f)
    }

    fun spawnCowAt(
        x: Float,
        y: Float,
        z: Float,
        yaw: Float = rng.nextFloat() * 360f,
        world: VoxelWorld
    ): CowEntity? {
        val bx = floor(x.toDouble()).toInt()
        val by = floor(y.toDouble()).toInt()
        val bz = floor(z.toDouble()).toInt()
        if (by !in 1 until Chunk.HEIGHT - 2) return null
        if (world.isBlockSolid(bx, by, bz) || world.isBlockSolid(bx, by + 1, bz)) return null

        synchronized(cows) {
            while (cows.size >= 32) {
                cows.removeAt(0)
            }
        }
        val cow = CowEntity(
            id = nextEntityId++,
            posX = x,
            posY = y,
            posZ = z,
            yaw = ((yaw % 360f) + 360f) % 360f
        ).apply {
            stateTimer = 1.1f + rng.nextFloat() * 1.8f
            grazeTimer = rng.nextFloat() * 4f
            ambientSoundTimer = 1.6f + rng.nextFloat() * 3.5f
        }
        cows.add(cow)
        return cow
    }

    fun update(
        deltaSec: Float,
        world: VoxelWorld,
        player: Player,
        particleSystem: ParticleSystem,
        allowPickup: Boolean,
        onItemCollected: ((ItemStack) -> Unit)?
    ) {
        val dt = deltaSec.coerceIn(0.001f, 0.05f)

        // Periodically replenish cows if population drops low
        respawnCheckTimer += dt
        if (respawnCheckTimer >= 8.0f) {
            respawnCheckTimer = 0f
            if (cows.size < TARGET_COW_COUNT) {
                val px = floor(player.posX.toDouble()).toInt()
                val pz = floor(player.posZ.toDouble()).toInt()
                val wx = (px + (-28..28).random()).coerceIn(-28, 44)
                val wz = (pz + (-28..28).random()).coerceIn(-28, 44)
                val distSq = (wx - player.posX) * (wx - player.posX) + (wz - player.posZ) * (wz - player.posZ)
                val tooCloseToCow = cows.any {
                    val dx = it.posX - wx
                    val dz = it.posZ - wz
                    dx * dx + dz * dz < 16f
                }
                if (distSq > 64f && !tooCloseToCow) {
                    findSafeSpawnSpot(world, wx, wz)?.let { spot ->
                        cows.add(
                            CowEntity(
                                id = nextEntityId++,
                                posX = spot.first,
                                posY = spot.second,
                                posZ = spot.third,
                                yaw = rng.nextFloat() * 360f
                            )
                        )
                    }
                }
            }
        }

        // Update all cows
        val deadToRemove = ArrayList<CowEntity>()
        for (cow in cows) {
            if (cow.hurtTimer > 0f) cow.hurtTimer = (cow.hurtTimer - dt).coerceAtLeast(0f)
            if (cow.hurtCooldown > 0f) cow.hurtCooldown = (cow.hurtCooldown - dt).coerceAtLeast(0f)

            if (cow.posY < -16f) {
                deadToRemove.add(cow)
                continue
            }

            if (cow.deathTimer >= 0f) {
                cow.deathTimer += dt
                if (cow.deathTimer >= DEATH_ANIM_DURATION) {
                    deadToRemove.add(cow)
                    spawnCowDeathDrops(cow, particleSystem)
                }
                continue
            }

            if (allowPickup) {
                cow.ambientSoundTimer -= dt
                val dx = cow.posX - player.posX
                val dy = cow.posY - player.posY
                val dz = cow.posZ - player.posZ
                val distSq = dx * dx + dy * dy + dz * dz

                if (cow.ambientSoundTimer <= 0f) {
                    cow.ambientSoundTimer = 8f + rng.nextFloat() * 14f
                    if (distSq < 22f * 22f) {
                        GameSoundEngine.playAt(
                            GameSound.COW_SAY,
                            cow.posX, cow.posY + 1.1f, cow.posZ,
                            maxDistance = 22f
                        )
                    }
                }

                if (cow.isOnGround && distSq < 12f * 12f) {
                    val cSpdSq = cow.velX * cow.velX + cow.velZ * cow.velZ
                    if (cSpdSq > 0.35f) {
                        cow.stepAccum += sqrt(cSpdSq) * dt
                        if (cow.stepAccum >= 1.15f) {
                            cow.stepAccum = 0f
                            GameSoundEngine.playAt(
                                GameSound.COW_STEP,
                                cow.posX, cow.posY, cow.posZ,
                                maxDistance = 12f
                            )
                        }
                    }
                }
            }

            updateCowAiAndPhysics(cow, dt, world)
        }
        if (deadToRemove.isNotEmpty()) {
            cows.removeAll(deadToRemove.toSet())
        }

        // Update dropped items & handle player pickup
        val collectedOrExpired = ArrayList<DroppedItem>()
        for (item in droppedItems) {
            item.age += dt
            item.rotYaw = (item.rotYaw + dt * 85f) % 360f
            item.bobPhase += dt * 3.4f

            if (item.age > 120f) {
                collectedOrExpired.add(item)
                continue
            }

            // Physics
            item.velY -= 16f * dt
            val friction = (1f - 3.5f * dt).coerceIn(0f, 1f)
            item.velX *= friction
            item.velZ *= friction

            val nx = item.posX + item.velX * dt
            val nz = item.posZ + item.velZ * dt
            if (!world.isBlockSolid(floor(nx).toInt(), floor(item.posY + 0.1f).toInt(), floor(item.posZ).toInt())) {
                item.posX = nx
            } else {
                item.velX = -item.velX * 0.4f
            }
            if (!world.isBlockSolid(floor(item.posX).toInt(), floor(item.posY + 0.1f).toInt(), floor(nz).toInt())) {
                item.posZ = nz
            } else {
                item.velZ = -item.velZ * 0.4f
            }

            val ny = item.posY + item.velY * dt
            val solidAtFeet = world.isBlockSolid(floor(item.posX).toInt(), floor(ny).toInt(), floor(item.posZ).toInt())
            if (solidAtFeet && item.velY <= 0f) {
                item.posY = floor(ny) + 1.0f
                item.velY = if (item.velY < -2.2f) -item.velY * 0.28f else 0f
            } else {
                item.posY = ny
            }

            // Player collection check
            if (allowPickup && item.age > 0.25f) {
                val dx = item.posX - player.posX
                val dy = item.posY - (player.posY + 0.85f)
                val dz = item.posZ - player.posZ
                if (dx * dx + dy * dy + dz * dz <= PICKUP_RADIUS_SQ) {
                    collectedOrExpired.add(item)
                    onItemCollected?.invoke(ItemStack.of(item.type, item.count))
                }
            }
        }
        if (collectedOrExpired.isNotEmpty()) {
            droppedItems.removeAll(collectedOrExpired.toSet())
        }
    }

    private fun updateCowAiAndPhysics(cow: CowEntity, dt: Float, world: VoxelWorld) {
        cow.stateTimer -= dt
        cow.grazeTimer += dt

        when (cow.aiState) {
            CowAiState.IDLE -> {
                cow.headPitch = sin(cow.grazeTimer * 1.4f) * 14f - 8f
                if (cow.stateTimer <= 0f) {
                    cow.aiState = CowAiState.WANDER
                    cow.targetYaw = rng.nextFloat() * 360f
                    cow.stateTimer = 2.0f + rng.nextFloat() * 3.0f
                }
            }
            CowAiState.WANDER -> {
                cow.headPitch += (0f - cow.headPitch) * (dt * 6f).coerceIn(0f, 1f)
                if (cow.stateTimer <= 0f) {
                    cow.aiState = CowAiState.IDLE
                    cow.stateTimer = 1.6f + rng.nextFloat() * 3.0f
                }
            }
            CowAiState.FLEE -> {
                cow.headPitch += (8f - cow.headPitch) * (dt * 8f).coerceIn(0f, 1f)
                if (cow.stateTimer <= 0f) {
                    cow.aiState = CowAiState.IDLE
                    cow.stateTimer = 1.5f + rng.nextFloat() * 2.0f
                }
            }
        }

        // Smooth yaw turning toward targetYaw
        var yawDiff = (cow.targetYaw - cow.yaw) % 360f
        if (yawDiff > 180f) yawDiff -= 360f
        if (yawDiff < -180f) yawDiff += 360f
        val turnRate = if (cow.aiState == CowAiState.FLEE) 320f else 130f
        val maxStep = turnRate * dt
        cow.yaw = (cow.yaw + yawDiff.coerceIn(-maxStep, maxStep) + 360f) % 360f

        val moveSpeed = when (cow.aiState) {
            CowAiState.IDLE -> 0f
            CowAiState.WANDER -> 1.65f
            CowAiState.FLEE -> 3.60f
        }

        val yawRad = Math.toRadians(cow.yaw.toDouble()).toFloat()
        val fwdX = -sin(yawRad)
        val fwdZ = cos(yawRad)

        val desiredX = fwdX * moveSpeed
        val desiredZ = fwdZ * moveSpeed

        // Blend horizontal velocity smoothly (preserving knockback if hurt)
        val accel = if (cow.hurtTimer > 0.1f) 3f else 9f
        cow.velX += (desiredX - cow.velX) * (accel * dt).coerceIn(0f, 1f)
        cow.velZ += (desiredZ - cow.velZ) * (accel * dt).coerceIn(0f, 1f)

        // Gravity
        cow.velY -= 22f * dt

        // Keep cows inside loaded chunk bounds & out of water
        val aheadX = cow.posX + fwdX * 1.1f
        val aheadZ = cow.posZ + fwdZ * 1.1f
        if (aheadX !in -27f..43f || aheadZ !in -27f..43f) {
            cow.targetYaw = (cow.yaw + 145f + rng.nextFloat() * 70f) % 360f
        } else if (moveSpeed > 0f) {
            val footY = floor(cow.posY - 0.5f).toInt()
            val bodyY = floor(cow.posY).toInt()
            val aheadFootBlock = if (footY >= 0) world.getBlock(floor(aheadX).toInt(), footY, floor(aheadZ).toInt()) else BlockType.AIR
            val aheadBodyBlock = if (bodyY >= 0) world.getBlock(floor(aheadX).toInt(), bodyY, floor(aheadZ).toInt()) else BlockType.AIR
            if (aheadFootBlock.isFluid || aheadBodyBlock.isFluid) {
                cow.targetYaw = (cow.yaw + 120f + rng.nextFloat() * 120f) % 360f
            }
        }

        // Move X with 1-block auto-jump
        val nextX = cow.posX + cow.velX * dt
        if (!hasCowCollision(nextX, cow.posY, cow.posZ, world)) {
            cow.posX = nextX
        } else {
            val stepY = cow.posY + 1.15f
            if (cow.isOnGround && !hasCowCollision(cow.posX, stepY, cow.posZ, world) && !hasCowCollision(nextX, stepY, cow.posZ, world)) {
                cow.velY = 7.4f
                cow.isOnGround = false
            } else {
                cow.velX = 0f
                if (cow.aiState == CowAiState.WANDER) {
                    cow.targetYaw = (cow.yaw + 90f + rng.nextFloat() * 160f) % 360f
                }
            }
        }

        // Move Z with 1-block auto-jump
        val nextZ = cow.posZ + cow.velZ * dt
        if (!hasCowCollision(cow.posX, cow.posY, nextZ, world)) {
            cow.posZ = nextZ
        } else {
            val stepY = cow.posY + 1.15f
            if (cow.isOnGround && !hasCowCollision(cow.posX, stepY, cow.posZ, world) && !hasCowCollision(cow.posX, stepY, nextZ, world)) {
                cow.velY = 7.4f
                cow.isOnGround = false
            } else {
                cow.velZ = 0f
                if (cow.aiState == CowAiState.WANDER) {
                    cow.targetYaw = (cow.yaw + 90f + rng.nextFloat() * 160f) % 360f
                }
            }
        }

        // Move Y
        val nextY = cow.posY + cow.velY * dt
        if (!hasCowCollision(cow.posX, nextY, cow.posZ, world)) {
            cow.posY = nextY
            cow.isOnGround = false
        } else {
            if (cow.velY < 0f) {
                cow.isOnGround = true
            }
            cow.velY = 0f
        }

        // Update limb walk animation
        val speedSq = cow.velX * cow.velX + cow.velZ * cow.velZ
        val isMoving = speedSq > 0.04f
        val targetBlend = if (isMoving) 1f else 0f
        cow.walkBlend += (targetBlend - cow.walkBlend) * (dt * 10f).coerceIn(0f, 1f)
        if (cow.walkBlend > 0.01f) {
            val spd = sqrt(speedSq).coerceIn(0.8f, 5.0f)
            cow.walkCycle += dt * spd * 2.8f
        }
    }

    private fun hasCowCollision(px: Float, py: Float, pz: Float, world: VoxelWorld): Boolean {
        return world.collidesWithBox(
            px - COW_HALF_W,
            py,
            pz - COW_HALF_W,
            px + COW_HALF_W,
            py + COW_HEIGHT,
            pz + COW_HALF_W
        )
    }

    /**
     * Ray-AABB intersection test against all living cows. Returns closest hit cow and hit distance.
     */
    fun raycastCow(
        originX: Float, originY: Float, originZ: Float,
        dirX: Float, dirY: Float, dirZ: Float,
        maxDistance: Float,
        hitboxPadding: Float = 0f
    ): Pair<CowEntity, Float>? {
        var closestCow: CowEntity? = null
        var closestDist = maxDistance

        for (cow in cows) {
            if (cow.deathTimer >= 0f) continue

            val halfW = HITBOX_HALF_W + hitboxPadding
            val minX = cow.posX - halfW
            val maxX = cow.posX + halfW
            val minY = cow.posY
            val maxY = cow.posY + HITBOX_HEIGHT + hitboxPadding * 0.5f
            val minZ = cow.posZ - halfW
            val maxZ = cow.posZ + halfW

            val t = intersectRayAabb(
                originX, originY, originZ,
                dirX, dirY, dirZ,
                minX, minY, minZ,
                maxX, maxY, maxZ
            )
            if (t != null && t <= closestDist) {
                closestDist = t
                closestCow = cow
            }
        }
        return closestCow?.let { it to closestDist }
    }

    private fun intersectRayAabb(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Float? {
        var tMin = 0f
        var tMax = Float.MAX_VALUE

        if (kotlin.math.abs(dx) < 1e-6f) {
            if (ox < minX || ox > maxX) return null
        } else {
            val invD = 1f / dx
            var t1 = (minX - ox) * invD
            var t2 = (maxX - ox) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        if (kotlin.math.abs(dy) < 1e-6f) {
            if (oy < minY || oy > maxY) return null
        } else {
            val invD = 1f / dy
            var t1 = (minY - oy) * invD
            var t2 = (maxY - oy) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        if (kotlin.math.abs(dz) < 1e-6f) {
            if (oz < minZ || oz > maxZ) return null
        } else {
            val invD = 1f / dz
            var t1 = (minZ - oz) * invD
            var t2 = (maxZ - oz) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        return tMin
    }

    /**
     * Deals damage to a cow, triggers red hurt flash, knockback, flee panic,
     * and initiates death when HP reaches 0 (cows drop no steak).
     * Returns true if the hit landed.
     */
    fun hitCow(
        cow: CowEntity,
        attackerX: Float,
        attackerZ: Float,
        damage: Float = 3.5f,
        knockbackMultiplier: Float = 1.0f,
        particleSystem: ParticleSystem? = null
    ): Boolean {
        if (cow.deathTimer >= 0f || cow.hurtCooldown > 0f) return false

        cow.hp = (cow.hp - damage).coerceAtLeast(0f)
        cow.hurtTimer = 0.32f
        cow.hurtCooldown = 0.24f

        // Knockback away from player
        val dx = cow.posX - attackerX
        val dz = cow.posZ - attackerZ
        val len = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        val kx = dx / len
        val kz = dz / len
        cow.velX = kx * 4.8f * knockbackMultiplier
        cow.velZ = kz * 4.8f * knockbackMultiplier
        if (cow.isOnGround) {
            cow.velY = 4.2f * knockbackMultiplier.coerceAtMost(1.25f)
            cow.isOnGround = false
        }

        particleSystem?.spawnBlockBreak(
            cow.posX - 0.5f,
            cow.posY + 0.55f,
            cow.posZ - 0.5f,
            BlockType.REDSTONE_BLOCK
        )

        if (cow.hp <= 0f) {
            cow.deathTimer = 0f
        } else {
            // Flee away from player
            cow.aiState = CowAiState.FLEE
            cow.stateTimer = 2.6f
            val fleeYawRad = atan2((-kx).toDouble(), kz.toDouble())
            cow.targetYaw = ((Math.toDegrees(fleeYawRad).toFloat()) + 360f) % 360f
        }
        return true
    }

    private fun spawnCowDeathDrops(cow: CowEntity, particleSystem: ParticleSystem) {
        // Burst dirt/wood brown particles as death poof
        particleSystem.spawnBlockBreak(cow.posX - 0.5f, cow.posY + 0.35f, cow.posZ - 0.5f, BlockType.DIRT)
    }

    fun spawnDroppedItem(type: BlockType, x: Float, y: Float, z: Float, count: Int = 1) {
        if (type == BlockType.AIR || count <= 0) return
        synchronized(droppedItems) {
            while (droppedItems.size >= 80) {
                droppedItems.removeAt(0)
            }
        }
        val angle = rng.nextFloat() * 2f * Math.PI.toFloat()
        val speed = 0.85f + rng.nextFloat() * 1.15f
        droppedItems.add(
            DroppedItem(
                id = nextEntityId++,
                type = type,
                posX = x,
                posY = y,
                posZ = z,
                velX = cos(angle) * speed,
                velY = 3.2f + rng.nextFloat() * 1.1f,
                velZ = sin(angle) * speed,
                count = count
            ).apply {
                bobPhase = rng.nextFloat() * 6.28f
            }
        )
    }
}
