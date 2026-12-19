package com.example.game.engine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

enum class BlockFacing(val dx: Int, val dy: Int, val dz: Int) {
    NORTH(0, 0, 1),   // +Z
    SOUTH(0, 0, -1),  // -Z
    EAST(1, 0, 0),    // +X
    WEST(-1, 0, 0),   // -X
    UP(0, 1, 0),      // +Y
    DOWN(0, -1, 0);   // -Y

    val opposite: BlockFacing
        get() = when (this) {
            NORTH -> SOUTH
            SOUTH -> NORTH
            EAST -> WEST
            WEST -> EAST
            UP -> DOWN
            DOWN -> UP
        }

    companion object {
        fun horizontalFromYaw(yawDeg: Float): BlockFacing {
            // Player yaw=0 faces +Z (NORTH); yaw=90 faces -X (WEST)
            val rad = Math.toRadians(yawDeg.toDouble())
            val fx = -kotlin.math.sin(rad)
            val fz = kotlin.math.cos(rad)
            return if (abs(fx) > abs(fz)) {
                if (fx >= 0) EAST else WEST
            } else {
                if (fz >= 0) NORTH else SOUTH
            }
        }

        fun facingTowardPlayer(lookX: Float, lookY: Float, lookZ: Float): BlockFacing {
            val tx = -lookX
            val ty = -lookY
            val tz = -lookZ
            val ax = abs(tx)
            val ay = abs(ty)
            val az = abs(tz)
            return when {
                ay >= ax && ay >= az && ay > 0.55f -> if (ty >= 0f) UP else DOWN
                ax >= az -> if (tx >= 0f) EAST else WEST
                else -> if (tz >= 0f) NORTH else SOUTH
            }
        }

        fun fromOffset(dx: Int, dy: Int, dz: Int): BlockFacing? = when {
            dx == 0 && dy == 0 && dz == 1 -> NORTH
            dx == 0 && dy == 0 && dz == -1 -> SOUTH
            dx == 1 && dy == 0 && dz == 0 -> EAST
            dx == -1 && dy == 0 && dz == 0 -> WEST
            dx == 0 && dy == 1 && dz == 0 -> UP
            dx == 0 && dy == -1 && dz == 0 -> DOWN
            else -> null
        }
    }
}

data class RepeaterState(
    val facing: BlockFacing = BlockFacing.NORTH,
    val delayTicks: Int = 1, // 1..4
    val isPowered: Boolean = false,
    val pendingTarget: Boolean = false,
    val countdownSec: Float = 0f,
    val isLocked: Boolean = false
)

data class PistonState(
    val facing: BlockFacing = BlockFacing.NORTH,
    val isExtended: Boolean = false
)

data class RedstoneTorchState(
    val attachedDir: BlockFacing = BlockFacing.DOWN, // Direction toward supporting block
    val isLit: Boolean = true,
    val pendingLit: Boolean = true,
    val countdownSec: Float = 0f
)

data class LeverState(
    val attachedDir: BlockFacing = BlockFacing.DOWN,
    val handleAxis: BlockFacing = BlockFacing.NORTH,
    val isOn: Boolean = false
)

data class ButtonState(
    val attachedDir: BlockFacing = BlockFacing.SOUTH,
    val isPressed: Boolean = false,
    val timerSec: Float = 0f
)

data class PressurePlateState(
    val isPressed: Boolean = false,
    val releaseTimer: Float = 0f
)

data class DoorState(
    val facing: BlockFacing = BlockFacing.NORTH,
    val isOpen: Boolean = false,
    val lastRedstonePowered: Boolean = false
)

data class TrapdoorState(
    val facing: BlockFacing = BlockFacing.NORTH,
    val isOpen: Boolean = false,
    val lastRedstonePowered: Boolean = false
)

data class FenceGateState(
    val facing: BlockFacing = BlockFacing.NORTH,
    val isOpen: Boolean = false,
    val lastRedstonePowered: Boolean = false
)

data class PistonPushEvent(
    val minX: Float, val minY: Float, val minZ: Float,
    val maxX: Float, val maxY: Float, val maxZ: Float,
    val facing: BlockFacing
)

data class MovingBlockSnapshot(
    val targetX: Int,
    val targetY: Int,
    val targetZ: Int,
    val block: BlockType,
    val facing: BlockFacing = BlockFacing.NORTH
)

data class PistonAnimation(
    val px: Int,
    val py: Int,
    val pz: Int,
    val facing: BlockFacing,
    val isSticky: Boolean,
    val extending: Boolean,
    val progress: Float = 0f,
    val movedBlocks: List<MovingBlockSnapshot> = emptyList()
)

class PrimedTntEntity(
    val id: Int,
    var posX: Float,
    var posY: Float,
    var posZ: Float,
    var velX: Float = 0f,
    var velY: Float = 3.2f,
    var velZ: Float = 0f,
    var fuseSec: Float = 3.2f
)

/**
 * Authentic Minecraft Redstone & Mechanism simulation engine:
 * - Redstone Dust wire connectivity & 0..15 signal propagation with step-up/step-down
 * - Strong & Weak solid block powering
 * - Redstone Torches (wall/floor mounted, 1-tick inverter / NOT gate logic)
 * - Levers (wall/floor/ceiling toggle), Stone Buttons (1.0s pulse), Pressure Plates (player/mob/drop trigger)
 * - Redstone Repeaters (1-4 tick delay, directional diode, locking)
 * - Redstone Lamps, Pistons & Sticky Pistons (push/pull up to 12 blocks including Redstone Blocks)
 * - Oak Doors & Trapdoors (tap OR redstone open/close, dynamic collision)
 * - TNT (ignites from Redstone or Flint & Steel, blinks, explodes & chain-ignites)
 */
class RedstoneEngine {

    companion object {
        const val MAX_SIGNAL_STRENGTH = 15

        fun isMetalConductor(block: BlockType): Boolean {
            return block == BlockType.IRON_BLOCK ||
                block == BlockType.GOLD_BLOCK ||
                block == BlockType.DIAMOND_BLOCK ||
                block == BlockType.IRON_ORE ||
                block == BlockType.GOLD_ORE ||
                block == BlockType.DIAMOND_ORE
        }
    }

    private val redstonePower = ConcurrentHashMap<Long, Int>()
    private val metalPower = ConcurrentHashMap<Long, Int>()
    private val repeaters = ConcurrentHashMap<Long, RepeaterState>()
    private val pistons = ConcurrentHashMap<Long, PistonState>()
    private val pistonHeads = ConcurrentHashMap<Long, BlockFacing>()
    private val redstoneTorches = ConcurrentHashMap<Long, RedstoneTorchState>()
    private val torches = ConcurrentHashMap<Long, BlockFacing>()
    private val levers = ConcurrentHashMap<Long, LeverState>()
    private val buttons = ConcurrentHashMap<Long, ButtonState>()
    private val pressurePlates = ConcurrentHashMap<Long, PressurePlateState>()
    private val doors = ConcurrentHashMap<Long, DoorState>()
    private val trapdoors = ConcurrentHashMap<Long, TrapdoorState>()
    private val fenceGates = ConcurrentHashMap<Long, FenceGateState>()
    private val blockFacings = ConcurrentHashMap<Long, BlockFacing>()
    private val redstoneBlocks = ConcurrentHashMap.newKeySet<Long>()
    private val redstoneLamps = ConcurrentHashMap.newKeySet<Long>()
    private val tntBlocks = ConcurrentHashMap.newKeySet<Long>()

    val primedTnts = CopyOnWriteArrayList<PrimedTntEntity>()
    private val pendingEntityPushes = CopyOnWriteArrayList<PistonPushEvent>()
    private val pistonAnimations = ConcurrentHashMap<Long, PistonAnimation>()
    private val hiddenAnimationBlocks = ConcurrentHashMap.newKeySet<Long>()
    private var nextTntId = 1

    private val lock = Any()
    @Volatile
    private var needsEvaluate = false
    @Volatile
    private var suppressBlockCallback = false

    fun pack(x: Int, y: Int, z: Int): Long {
        return ((x.toLong() and 0xFFFFFFFL) shl 36) or
            ((z.toLong() and 0xFFFFFFFL) shl 8) or
            (y.toLong() and 0xFFL)
    }

    private fun unpackX(key: Long): Int = (key shr 36).toInt()
    private fun unpackZ(key: Long): Int = ((key shl 28) shr 36).toInt()
    private fun unpackY(key: Long): Int = (key and 0xFFL).toInt()

    fun isRedstoneLit(x: Int, y: Int, z: Int): Boolean = (redstonePower[pack(x, y, z)] ?: 0) > 0
    fun getRedstonePowerLevel(x: Int, y: Int, z: Int): Int = redstonePower[pack(x, y, z)] ?: 0
    fun getConductorPowerLevel(x: Int, y: Int, z: Int): Int = metalPower[pack(x, y, z)] ?: 0
    fun isMetalConducting(x: Int, y: Int, z: Int): Boolean = (metalPower[pack(x, y, z)] ?: 0) > 0
    fun getRepeaterState(x: Int, y: Int, z: Int): RepeaterState? = repeaters[pack(x, y, z)]
    fun getPistonState(x: Int, y: Int, z: Int): PistonState? = pistons[pack(x, y, z)]
    fun isPistonExtended(x: Int, y: Int, z: Int): Boolean = pistons[pack(x, y, z)]?.isExtended == true
    fun isPistonBodyRetracting(x: Int, y: Int, z: Int): Boolean {
        val anim = pistonAnimations[pack(x, y, z)] ?: return false
        return !anim.extending
    }
    fun isBlockHiddenByPistonAnim(x: Int, y: Int, z: Int): Boolean = hiddenAnimationBlocks.contains(pack(x, y, z))
    fun hasActivePistonAnimations(): Boolean = pistonAnimations.isNotEmpty()
    fun getActivePistonAnimations(): List<PistonAnimation> {
        if (pistonAnimations.isEmpty()) return emptyList()
        return pistonAnimations.values.toList()
    }
    fun getPistonHeadFacing(x: Int, y: Int, z: Int): BlockFacing? = pistonHeads[pack(x, y, z)]
    fun getRedstoneTorchState(x: Int, y: Int, z: Int): RedstoneTorchState? = redstoneTorches[pack(x, y, z)]
    fun getTorchAttachedDir(x: Int, y: Int, z: Int): BlockFacing = torches[pack(x, y, z)] ?: BlockFacing.DOWN
    fun getLeverState(x: Int, y: Int, z: Int): LeverState? = levers[pack(x, y, z)]
    fun getButtonState(x: Int, y: Int, z: Int): ButtonState? = buttons[pack(x, y, z)]
    fun getPressurePlateState(x: Int, y: Int, z: Int): PressurePlateState? = pressurePlates[pack(x, y, z)]
    fun getDoorState(x: Int, y: Int, z: Int): DoorState? = doors[pack(x, y, z)]
    fun getTrapdoorState(x: Int, y: Int, z: Int): TrapdoorState? = trapdoors[pack(x, y, z)]
    fun getFenceGateState(x: Int, y: Int, z: Int): FenceGateState? = fenceGates[pack(x, y, z)]
    fun getBlockFacing(x: Int, y: Int, z: Int): BlockFacing = blockFacings[pack(x, y, z)] ?: BlockFacing.NORTH

    fun isDoorOpenAt(x: Int, y: Int, z: Int, world: VoxelWorld): Boolean {
        val block = world.getBlock(x, y, z)
        return when (block) {
            BlockType.OAK_DOOR -> doors[pack(x, y, z)]?.isOpen == true
            BlockType.OAK_DOOR_TOP -> doors[pack(x, y - 1, z)]?.isOpen == true
            else -> false
        }
    }

    fun isTrapdoorOpenAt(x: Int, y: Int, z: Int): Boolean = trapdoors[pack(x, y, z)]?.isOpen == true
    fun isFenceGateOpenAt(x: Int, y: Int, z: Int): Boolean = fenceGates[pack(x, y, z)]?.isOpen == true

    fun clear() {
        synchronized(lock) {
            redstonePower.clear()
            metalPower.clear()
            repeaters.clear()
            pistons.clear()
            pistonHeads.clear()
            redstoneTorches.clear()
            torches.clear()
            levers.clear()
            buttons.clear()
            pressurePlates.clear()
            doors.clear()
            trapdoors.clear()
            fenceGates.clear()
            blockFacings.clear()
            redstoneBlocks.clear()
            redstoneLamps.clear()
            tntBlocks.clear()
            primedTnts.clear()
            pendingEntityPushes.clear()
            pistonAnimations.clear()
            hiddenAnimationBlocks.clear()
            needsEvaluate = false
        }
    }

    fun rebuildFromWorld(world: VoxelWorld) {
        synchronized(lock) {
            clear()
            for (chunk in world.getAllChunks()) {
                val baseX = chunk.chunkX * Chunk.SIZE_X
                val baseZ = chunk.chunkZ * Chunk.SIZE_Z
                for (y in 0 until Chunk.HEIGHT) {
                    for (lz in 0 until Chunk.SIZE_Z) {
                        for (lx in 0 until Chunk.SIZE_X) {
                            val block = chunk.getBlock(lx, y, lz)
                            if (block == BlockType.AIR) continue
                            val wx = baseX + lx
                            val wz = baseZ + lz
                            val key = pack(wx, y, wz)
                            when (block) {
                                BlockType.REPEATER -> repeaters[key] = RepeaterState(BlockFacing.NORTH, 1, false)
                                BlockType.REDSTONE_TORCH -> {
                                    val dir = inferAttachedDir(world, wx, y, wz, allowUp = false)
                                    redstoneTorches[key] = RedstoneTorchState(attachedDir = dir, isLit = true, pendingLit = true)
                                }
                                BlockType.TORCH -> {
                                    torches[key] = inferAttachedDir(world, wx, y, wz, allowUp = false)
                                }
                                BlockType.LEVER -> {
                                    val dir = inferAttachedDir(world, wx, y, wz, allowUp = true)
                                    levers[key] = LeverState(attachedDir = dir, handleAxis = BlockFacing.NORTH, isOn = false)
                                }
                                BlockType.STONE_BUTTON -> {
                                    val dir = inferAttachedDir(world, wx, y, wz, allowUp = true)
                                    buttons[key] = ButtonState(attachedDir = dir, isPressed = false)
                                }
                                BlockType.PRESSURE_PLATE -> {
                                    pressurePlates[key] = PressurePlateState()
                                }
                                BlockType.OAK_DOOR -> {
                                    doors[key] = DoorState(facing = BlockFacing.NORTH, isOpen = false)
                                }
                                BlockType.OAK_TRAPDOOR -> {
                                    trapdoors[key] = TrapdoorState(facing = BlockFacing.NORTH, isOpen = false)
                                }
                                BlockType.OAK_FENCE_GATE -> {
                                    fenceGates[key] = FenceGateState(facing = BlockFacing.NORTH, isOpen = false)
                                }
                                BlockType.PISTON, BlockType.STICKY_PISTON -> {
                                    var foundFacing: BlockFacing? = null
                                    var extended = false
                                    for (f in BlockFacing.values()) {
                                        val nb = world.getBlock(wx + f.dx, y + f.dy, wz + f.dz)
                                        if (nb == BlockType.PISTON_HEAD || nb == BlockType.STICKY_PISTON_HEAD) {
                                            foundFacing = f
                                            extended = true
                                            break
                                        }
                                    }
                                    pistons[key] = PistonState(foundFacing ?: BlockFacing.UP, extended)
                                }
                                BlockType.PISTON_HEAD, BlockType.STICKY_PISTON_HEAD -> {
                                    for (f in BlockFacing.values()) {
                                        val back = world.getBlock(wx - f.dx, y - f.dy, wz - f.dz)
                                        if (back == BlockType.PISTON || back == BlockType.STICKY_PISTON) {
                                            pistonHeads[key] = f
                                            break
                                        }
                                    }
                                }
                                BlockType.REDSTONE_BLOCK -> redstoneBlocks.add(key)
                                BlockType.REDSTONE_LAMP, BlockType.REDSTONE_LAMP_ON -> redstoneLamps.add(key)
                                BlockType.TNT -> tntBlocks.add(key)
                                else -> Unit
                            }
                        }
                    }
                }
            }
            needsEvaluate = true
        }
        evaluateNetwork(world)
    }

    private fun inferAttachedDir(world: VoxelWorld, x: Int, y: Int, z: Int, allowUp: Boolean): BlockFacing {
        if (world.getBlock(x, y - 1, z).isSolid) return BlockFacing.DOWN
        val horiz = listOf(BlockFacing.NORTH, BlockFacing.SOUTH, BlockFacing.EAST, BlockFacing.WEST)
        for (f in horiz) {
            if (world.getBlock(x + f.dx, y, z + f.dz).isSolid) return f
        }
        if (allowUp && world.getBlock(x, y + 1, z).isSolid) return BlockFacing.UP
        return BlockFacing.DOWN
    }

    fun onPlayerPlacedBlock(
        x: Int,
        y: Int,
        z: Int,
        block: BlockType,
        normalX: Int,
        normalY: Int,
        normalZ: Int,
        playerYaw: Float,
        lookVec: FloatArray,
        world: VoxelWorld
    ) {
        val key = pack(x, y, z)
        val attached = BlockFacing.fromOffset(-normalX, -normalY, -normalZ) ?: BlockFacing.DOWN
        val facingToward = BlockFacing.horizontalFromYaw(playerYaw).opposite
        val needsEval = isRedstoneOrMechanismBlock(block)

        synchronized(lock) {
            when (block) {
                BlockType.REPEATER -> {
                    val facing = BlockFacing.horizontalFromYaw(playerYaw)
                    repeaters[key] = RepeaterState(facing = facing, delayTicks = 1, isPowered = false)
                }
                BlockType.PISTON, BlockType.STICKY_PISTON -> {
                    val facing = BlockFacing.facingTowardPlayer(lookVec[0], lookVec[1], lookVec[2])
                    pistons[key] = PistonState(facing = facing, isExtended = false)
                }
                BlockType.REDSTONE_TORCH -> {
                    val dir = if (attached == BlockFacing.UP) BlockFacing.DOWN else attached
                    // Check immediately if support is powered so torches placed on powered blocks start OFF
                    redstoneTorches[key] = RedstoneTorchState(attachedDir = dir, isLit = true, pendingLit = true)
                }
                BlockType.TORCH -> {
                    val dir = if (attached == BlockFacing.UP) BlockFacing.DOWN else attached
                    torches[key] = dir
                }
                BlockType.LEVER -> {
                    levers[key] = LeverState(
                        attachedDir = attached,
                        handleAxis = BlockFacing.horizontalFromYaw(playerYaw),
                        isOn = false
                    )
                }
                BlockType.STONE_BUTTON -> {
                    buttons[key] = ButtonState(attachedDir = attached, isPressed = false, timerSec = 0f)
                }
                BlockType.PRESSURE_PLATE -> {
                    pressurePlates[key] = PressurePlateState()
                }
                BlockType.OAK_DOOR -> {
                    doors[key] = DoorState(facing = BlockFacing.horizontalFromYaw(playerYaw), isOpen = false)
                    if (y + 1 < Chunk.HEIGHT && world.getBlock(x, y + 1, z) == BlockType.AIR) {
                        setWorldBlockInternal(world, x, y + 1, z, BlockType.OAK_DOOR_TOP)
                    }
                }
                BlockType.OAK_TRAPDOOR -> {
                    trapdoors[key] = TrapdoorState(facing = facingToward, isOpen = false)
                }
                BlockType.OAK_FENCE_GATE -> {
                    fenceGates[key] = FenceGateState(facing = BlockFacing.horizontalFromYaw(playerYaw), isOpen = false)
                }
                BlockType.CHEST, BlockType.FURNACE, BlockType.CRAFTING_TABLE -> {
                    blockFacings[key] = facingToward
                }
                else -> Unit
            }
            if (needsEval) {
                needsEvaluate = true
            }
        }
        markChunkDirtyAt(world, x, z)
        if (needsEval) {
            evaluateNetwork(world)
        }
    }

    fun onBlockChanged(x: Int, y: Int, z: Int, oldBlock: BlockType, newBlock: BlockType, world: VoxelWorld) {
        if (suppressBlockCallback) return
        val key = pack(x, y, z)
        synchronized(lock) {
            if (oldBlock != newBlock) {
                updateTrackedBlockSets(key, oldBlock, newBlock)
                if (oldBlock == BlockType.REDSTONE) redstonePower.remove(key)
                if (isMetalConductor(oldBlock) && !isMetalConductor(newBlock)) metalPower.remove(key)
                if (oldBlock == BlockType.REPEATER) repeaters.remove(key)
                if (oldBlock == BlockType.REDSTONE_TORCH) redstoneTorches.remove(key)
                if (oldBlock == BlockType.TORCH) torches.remove(key)
                if (oldBlock == BlockType.LEVER) levers.remove(key)
                if (oldBlock == BlockType.STONE_BUTTON) buttons.remove(key)
                if (oldBlock == BlockType.PRESSURE_PLATE) pressurePlates.remove(key)
                if (oldBlock == BlockType.OAK_TRAPDOOR) trapdoors.remove(key)
                if (oldBlock == BlockType.OAK_FENCE_GATE) fenceGates.remove(key)
                if (oldBlock == BlockType.CHEST || oldBlock == BlockType.FURNACE ||
                    oldBlock == BlockType.FURNACE_LIT || oldBlock == BlockType.CRAFTING_TABLE
                ) {
                    if (newBlock != BlockType.FURNACE && newBlock != BlockType.FURNACE_LIT) {
                        blockFacings.remove(key)
                    }
                }
                if (oldBlock == BlockType.OAK_DOOR) {
                    doors.remove(key)
                    if (y + 1 < Chunk.HEIGHT && world.getBlock(x, y + 1, z) == BlockType.OAK_DOOR_TOP) {
                        setWorldBlockInternal(world, x, y + 1, z, BlockType.AIR)
                    }
                }
                if (oldBlock == BlockType.OAK_DOOR_TOP) {
                    if (y - 1 >= 0 && world.getBlock(x, y - 1, z) == BlockType.OAK_DOOR) {
                        doors.remove(pack(x, y - 1, z))
                        setWorldBlockInternal(world, x, y - 1, z, BlockType.AIR)
                    }
                }
                if (oldBlock == BlockType.PISTON || oldBlock == BlockType.STICKY_PISTON) {
                    val oldPiston = pistons.remove(key)
                    if (oldPiston != null && oldPiston.isExtended) {
                        val hx = x + oldPiston.facing.dx
                        val hy = y + oldPiston.facing.dy
                        val hz = z + oldPiston.facing.dz
                        val hb = world.getBlock(hx, hy, hz)
                        if (hb == BlockType.PISTON_HEAD || hb == BlockType.STICKY_PISTON_HEAD) {
                            pistonHeads.remove(pack(hx, hy, hz))
                            setWorldBlockInternal(world, hx, hy, hz, BlockType.AIR)
                        }
                    }
                }
                if (oldBlock == BlockType.PISTON_HEAD || oldBlock == BlockType.STICKY_PISTON_HEAD) {
                    val headFacing = pistonHeads.remove(key)
                    if (headFacing != null && newBlock == BlockType.AIR) {
                        val bx = x - headFacing.dx
                        val by = y - headFacing.dy
                        val bz = z - headFacing.dz
                        val baseBlock = world.getBlock(bx, by, bz)
                        if (baseBlock == BlockType.PISTON || baseBlock == BlockType.STICKY_PISTON) {
                            pistons.remove(pack(bx, by, bz))
                            setWorldBlockInternal(world, bx, by, bz, BlockType.AIR)
                        }
                    }
                }

                // Pop off wall/floor-attached components if their support block was broken
                if (newBlock == BlockType.AIR) {
                    popUnsupportedNeighbors(x, y, z, world)
                }
            }
            if (oldBlock != newBlock) {
                needsEvaluate = true
            }
        }
        if (shouldEvaluateForEdit(oldBlock, newBlock)) {
            evaluateNetwork(world)
        }
    }

    private fun shouldEvaluateForEdit(oldBlock: BlockType, newBlock: BlockType): Boolean {
        if (isRedstoneOrMechanismBlock(oldBlock) || isRedstoneOrMechanismBlock(newBlock)) return true
        return synchronized(lock) {
            redstonePower.isNotEmpty() ||
                metalPower.isNotEmpty() ||
                repeaters.isNotEmpty() ||
                redstoneTorches.isNotEmpty() ||
                levers.isNotEmpty() ||
                buttons.isNotEmpty() ||
                pressurePlates.isNotEmpty() ||
                redstoneBlocks.isNotEmpty() ||
                pistons.isNotEmpty() ||
                doors.isNotEmpty() ||
                trapdoors.isNotEmpty() ||
                fenceGates.isNotEmpty() ||
                tntBlocks.isNotEmpty()
        }
    }

    private fun isRedstoneOrMechanismBlock(b: BlockType): Boolean {
        return when (b) {
            BlockType.REDSTONE,
            BlockType.REPEATER,
            BlockType.REDSTONE_TORCH,
            BlockType.REDSTONE_BLOCK,
            BlockType.REDSTONE_LAMP,
            BlockType.REDSTONE_LAMP_ON,
            BlockType.LEVER,
            BlockType.STONE_BUTTON,
            BlockType.PRESSURE_PLATE,
            BlockType.PISTON,
            BlockType.STICKY_PISTON,
            BlockType.PISTON_HEAD,
            BlockType.STICKY_PISTON_HEAD,
            BlockType.OAK_DOOR,
            BlockType.OAK_DOOR_TOP,
            BlockType.OAK_TRAPDOOR,
            BlockType.OAK_FENCE_GATE,
            BlockType.TNT -> true
            else -> isMetalConductor(b)
        }
    }

    private fun popUnsupportedNeighbors(sx: Int, sy: Int, sz: Int, world: VoxelWorld) {
        // Above support (floor-mounted wire, repeaters, plates, doors)
        if (sy + 1 < Chunk.HEIGHT) {
            val above = world.getBlock(sx, sy + 1, sz)
            if (above == BlockType.REDSTONE || above == BlockType.REPEATER ||
                above == BlockType.PRESSURE_PLATE || above == BlockType.OAK_DOOR
            ) {
                setWorldBlockInternal(world, sx, sy + 1, sz, BlockType.AIR)
                if (above == BlockType.OAK_DOOR && sy + 2 < Chunk.HEIGHT &&
                    world.getBlock(sx, sy + 2, sz) == BlockType.OAK_DOOR_TOP
                ) {
                    doors.remove(pack(sx, sy + 1, sz))
                    setWorldBlockInternal(world, sx, sy + 2, sz, BlockType.AIR)
                }
                redstonePower.remove(pack(sx, sy + 1, sz))
                repeaters.remove(pack(sx, sy + 1, sz))
                pressurePlates.remove(pack(sx, sy + 1, sz))
            }
        }

        for (f in BlockFacing.values()) {
            val nx = sx + f.dx
            val ny = sy + f.dy
            val nz = sz + f.dz
            if (ny !in 0 until Chunk.HEIGHT) continue
            val nk = pack(nx, ny, nz)
            val nb = world.getBlock(nx, ny, nz)
            val neededDir = f.opposite
            when (nb) {
                BlockType.TORCH -> if (torches[nk] == neededDir) {
                    torches.remove(nk)
                    setWorldBlockInternal(world, nx, ny, nz, BlockType.AIR)
                }
                BlockType.REDSTONE_TORCH -> if (redstoneTorches[nk]?.attachedDir == neededDir) {
                    redstoneTorches.remove(nk)
                    setWorldBlockInternal(world, nx, ny, nz, BlockType.AIR)
                }
                BlockType.LEVER -> if (levers[nk]?.attachedDir == neededDir) {
                    levers.remove(nk)
                    setWorldBlockInternal(world, nx, ny, nz, BlockType.AIR)
                }
                BlockType.STONE_BUTTON -> if (buttons[nk]?.attachedDir == neededDir) {
                    buttons.remove(nk)
                    setWorldBlockInternal(world, nx, ny, nz, BlockType.AIR)
                }
                else -> Unit
            }
        }
    }

    /**
     * Handles tapping interactive Redstone/Mechanism blocks (Lever, Button, Repeater, Door, Trapdoor)
     * as well as Flint & Steel on TNT.
     */
    fun onInteractBlock(
        x: Int,
        y: Int,
        z: Int,
        heldBlock: BlockType,
        world: VoxelWorld
    ): Boolean {
        val block = world.getBlock(x, y, z)
        val key = pack(x, y, z)
        if (heldBlock == BlockType.FLINT_AND_STEEL && block == BlockType.TNT) {
            GameSoundEngine.playAt(GameSound.FLINT_SPARK, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 16f)
            igniteTnt(x, y, z, world, shortFuse = false)
            return true
        }
        return when (block) {
            BlockType.LEVER -> {
                synchronized(lock) {
                    val cur = levers[key] ?: LeverState()
                    levers[key] = cur.copy(isOn = !cur.isOn)
                    needsEvaluate = true
                }
                GameSoundEngine.playAt(GameSound.CLICK_LEVER, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 16f)
                markChunkDirtyAt(world, x, z)
                evaluateNetwork(world)
                true
            }
            BlockType.STONE_BUTTON -> {
                synchronized(lock) {
                    val cur = buttons[key] ?: ButtonState()
                    buttons[key] = cur.copy(isPressed = true, timerSec = 1.0f)
                    needsEvaluate = true
                }
                GameSoundEngine.playAt(GameSound.CLICK_BUTTON, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 16f)
                markChunkDirtyAt(world, x, z)
                evaluateNetwork(world)
                true
            }
            BlockType.REPEATER -> {
                var newDelay = 1
                synchronized(lock) {
                    val cur = repeaters[key] ?: RepeaterState()
                    newDelay = if (cur.delayTicks >= 4) 1 else cur.delayTicks + 1
                    repeaters[key] = cur.copy(delayTicks = newDelay)
                }
                GameSoundEngine.playAt(
                    GameSound.CLICK_LEVER,
                    x + 0.5f, y + 0.5f, z + 0.5f,
                    volumeScale = 0.78f + newDelay * 0.05f,
                    maxDistance = 14f,
                    pitchJitter = 0.03f
                )
                markChunkDirtyAt(world, x, z)
                true
            }
            BlockType.OAK_DOOR -> {
                var nextOpen = false
                synchronized(lock) {
                    val cur = doors[key] ?: DoorState()
                    nextOpen = !cur.isOpen
                    doors[key] = cur.copy(isOpen = nextOpen)
                }
                GameSoundEngine.playAt(if (nextOpen) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, x + 0.5f, y + 1.0f, z + 0.5f, maxDistance = 18f)
                markChunkDirtyAt(world, x, z)
                true
            }
            BlockType.OAK_DOOR_TOP -> {
                val baseKey = pack(x, y - 1, z)
                var nextOpen = false
                synchronized(lock) {
                    val cur = doors[baseKey] ?: DoorState()
                    nextOpen = !cur.isOpen
                    doors[baseKey] = cur.copy(isOpen = nextOpen)
                }
                GameSoundEngine.playAt(if (nextOpen) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, x + 0.5f, y + 0.0f, z + 0.5f, maxDistance = 18f)
                markChunkDirtyAt(world, x, z)
                true
            }
            BlockType.OAK_TRAPDOOR -> {
                var nextOpen = false
                synchronized(lock) {
                    val cur = trapdoors[key] ?: TrapdoorState()
                    nextOpen = !cur.isOpen
                    trapdoors[key] = cur.copy(isOpen = nextOpen)
                }
                GameSoundEngine.playAt(if (nextOpen) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 18f)
                markChunkDirtyAt(world, x, z)
                true
            }
            BlockType.OAK_FENCE_GATE -> {
                var nextOpen = false
                synchronized(lock) {
                    val cur = fenceGates[key] ?: FenceGateState()
                    nextOpen = !cur.isOpen
                    fenceGates[key] = cur.copy(isOpen = nextOpen)
                }
                GameSoundEngine.playAt(if (nextOpen) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 18f)
                markChunkDirtyAt(world, x, z)
                true
            }
            else -> false
        }
    }

    fun tick(
        deltaSec: Float,
        world: VoxelWorld,
        player: Player,
        mobManager: MobManager,
        particleSystem: ParticleSystem
    ) {
        val dt = deltaSec.coerceIn(0.001f, 0.05f)
        var stateChanged = false

        synchronized(lock) {
            // 1. Stone Buttons auto-release timer (prune stale entries if replaced externally)
            val buttonKeys = buttons.keys.toList()
            for (key in buttonKeys) {
                val state = buttons[key] ?: continue
                val bx = unpackX(key)
                val by = unpackY(key)
                val bz = unpackZ(key)
                if (world.getBlock(bx, by, bz) != BlockType.STONE_BUTTON) {
                    buttons.remove(key)
                    stateChanged = true
                    continue
                }
                if (state.isPressed) {
                    val next = state.timerSec - dt
                    if (next <= 0f) {
                        buttons[key] = state.copy(isPressed = false, timerSec = 0f)
                        markChunkDirtyAt(world, bx, bz)
                        stateChanged = true
                    } else {
                        buttons[key] = state.copy(timerSec = next)
                    }
                }
            }

            // 2. Pressure Plates check player, cows & dropped items
            val plateKeys = pressurePlates.keys.toList()
            for (key in plateKeys) {
                val state = pressurePlates[key] ?: continue
                val px = unpackX(key)
                val py = unpackY(key)
                val pz = unpackZ(key)
                if (world.getBlock(px, py, pz) != BlockType.PRESSURE_PLATE) {
                    pressurePlates.remove(key)
                    stateChanged = true
                    continue
                }

                val hasEntity = isEntityOnPlate(px, py, pz, player, mobManager)
                if (hasEntity) {
                    if (!state.isPressed) {
                        pressurePlates[key] = PressurePlateState(isPressed = true, releaseTimer = 0.30f)
                        GameSoundEngine.playAt(
                            GameSound.CLICK_BUTTON,
                            px + 0.5f, py + 0.1f, pz + 0.5f,
                            volumeScale = 0.7f,
                            maxDistance = 16f
                        )
                        markChunkDirtyAt(world, px, pz)
                        stateChanged = true
                    } else if (state.releaseTimer < 0.30f) {
                        pressurePlates[key] = state.copy(releaseTimer = 0.30f)
                    }
                } else if (state.isPressed) {
                    val nextTimer = state.releaseTimer - dt
                    if (nextTimer <= 0f) {
                        pressurePlates[key] = PressurePlateState(isPressed = false, releaseTimer = 0f)
                        markChunkDirtyAt(world, px, pz)
                        stateChanged = true
                    } else {
                        pressurePlates[key] = state.copy(releaseTimer = nextTimer)
                    }
                }
            }

            // 3. Redstone Torches 1-tick inverter update
            for ((key, state) in redstoneTorches) {
                if (state.isLit != state.pendingLit) {
                    val nextTimer = state.countdownSec - dt
                    if (nextTimer <= 0f) {
                        redstoneTorches[key] = state.copy(isLit = state.pendingLit, countdownSec = 0f)
                        markChunkDirtyAt(world, unpackX(key), unpackZ(key), lightChanged = true, y = unpackY(key))
                        stateChanged = true
                    } else {
                        redstoneTorches[key] = state.copy(countdownSec = nextTimer)
                    }
                }
            }

            // 4. Repeaters delay tick
            for ((key, state) in repeaters) {
                if (!state.isLocked && state.isPowered != state.pendingTarget) {
                    val nextTimer = state.countdownSec - dt
                    if (nextTimer <= 0f) {
                        repeaters[key] = state.copy(isPowered = state.pendingTarget, countdownSec = 0f)
                        markChunkDirtyAt(world, unpackX(key), unpackZ(key), lightChanged = true, y = unpackY(key))
                        stateChanged = true
                    } else {
                        repeaters[key] = state.copy(countdownSec = nextTimer)
                    }
                }
            }
        }

        // 5. Update Primed TNT physics & detonations
        if (primedTnts.isNotEmpty()) {
            val exploded = ArrayList<PrimedTntEntity>()
            for (tnt in primedTnts) {
                tnt.fuseSec -= dt
                if (tnt.fuseSec <= 0f) {
                    exploded.add(tnt)
                    continue
                }
                tnt.velY -= 20f * dt
                val friction = (1f - 3f * dt).coerceIn(0f, 1f)
                tnt.velX *= friction
                tnt.velZ *= friction

                val nx = tnt.posX + tnt.velX * dt
                val nz = tnt.posZ + tnt.velZ * dt
                if (!world.isBlockSolid(floor(nx).toInt(), floor(tnt.posY + 0.1f).toInt(), floor(tnt.posZ).toInt())) {
                    tnt.posX = nx
                } else {
                    tnt.velX = 0f
                }
                if (!world.isBlockSolid(floor(tnt.posX).toInt(), floor(tnt.posY + 0.1f).toInt(), floor(nz).toInt())) {
                    tnt.posZ = nz
                } else {
                    tnt.velZ = 0f
                }
                val ny = tnt.posY + tnt.velY * dt
                if (ny < 0f) {
                    exploded.add(tnt)
                } else if (world.isBlockSolid(floor(tnt.posX).toInt(), floor(ny).toInt(), floor(tnt.posZ).toInt()) && tnt.velY <= 0f) {
                    tnt.posY = floor(ny) + 1.0f
                    tnt.velY = 0f
                } else {
                    tnt.posY = ny
                }
            }
            if (exploded.isNotEmpty()) {
                primedTnts.removeAll(exploded.toSet())
                for (tnt in exploded) {
                    explodeTnt(tnt, world, mobManager, particleSystem)
                }
                stateChanged = true
            }
        }

        // 6. Apply Piston Entity Pushes to Player & Cows
        if (pendingEntityPushes.isNotEmpty()) {
            val pushes = ArrayList(pendingEntityPushes)
            pendingEntityPushes.clear()
            for (push in pushes) {
                val f = push.facing
                if (player.posX + player.HALF_WIDTH > push.minX && player.posX - player.HALF_WIDTH < push.maxX &&
                    player.posZ + player.HALF_WIDTH > push.minZ && player.posZ - player.HALF_WIDTH < push.maxZ &&
                    player.posY + player.currentHeight > push.minY && player.posY < push.maxY
                ) {
                    val destX = player.posX + f.dx * 0.96f
                    val destY = player.posY + f.dy * 0.96f
                    val destZ = player.posZ + f.dz * 0.96f
                    val collidesAtDest = world.collidesWithBox(
                        destX - player.HALF_WIDTH,
                        destY,
                        destZ - player.HALF_WIDTH,
                        destX + player.HALF_WIDTH,
                        destY + player.currentHeight,
                        destZ + player.HALF_WIDTH
                    )
                    if (!collidesAtDest) {
                        player.posX = destX
                        player.posY = destY
                        player.posZ = destZ
                    }
                    if (f == BlockFacing.UP) {
                        player.velY = maxOf(player.velY, 7.6f)
                        player.isOnGround = false
                    }
                }
                for (cow in mobManager.cows) {
                    if (cow.deathTimer >= 0f) continue
                    if (cow.posX + 0.45f > push.minX && cow.posX - 0.45f < push.maxX &&
                        cow.posZ + 0.45f > push.minZ && cow.posZ - 0.45f < push.maxZ &&
                        cow.posY + 1.35f > push.minY && cow.posY < push.maxY
                    ) {
                        cow.posX += f.dx * 0.96f
                        cow.posY += f.dy * 0.96f
                        cow.posZ += f.dz * 0.96f
                        if (f == BlockFacing.UP) {
                            cow.velY = maxOf(cow.velY, 7.2f)
                            cow.isOnGround = false
                        }
                    }
                }
            }
        }

        if (stateChanged || needsEvaluate) {
            evaluateNetwork(world)
        }
        tickPistonAnimations(dt, world)
    }

    fun tickPistonAnimations(deltaSec: Float, world: VoxelWorld) {
        if (pistonAnimations.isEmpty()) return
        val dt = deltaSec.coerceIn(0.001f, 0.08f)
        val step = dt / 0.14f
        val finishedCoords = ArrayList<Pair<Int, Int>>()

        synchronized(lock) {
            val iter = pistonAnimations.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                val anim = entry.value
                val nextProgress = anim.progress + step
                if (nextProgress >= 1.0f) {
                    iter.remove()
                    finishedCoords.add(anim.px to anim.pz)
                    finishedCoords.add((anim.px + anim.facing.dx) to (anim.pz + anim.facing.dz))
                    for (m in anim.movedBlocks) {
                        finishedCoords.add(m.targetX to m.targetZ)
                    }
                } else {
                    entry.setValue(anim.copy(progress = nextProgress))
                }
            }
            if (finishedCoords.isNotEmpty()) {
                rebuildHiddenAnimationBlocksLocked()
            }
        }

        for ((cx, cz) in finishedCoords.distinct()) {
            markChunkDirtyAt(world, cx, cz)
        }
    }

    private fun rebuildHiddenAnimationBlocksLocked() {
        hiddenAnimationBlocks.clear()
        for (anim in pistonAnimations.values) {
            if (anim.extending) {
                hiddenAnimationBlocks.add(
                    pack(anim.px + anim.facing.dx, anim.py + anim.facing.dy, anim.pz + anim.facing.dz)
                )
            }
            for (m in anim.movedBlocks) {
                hiddenAnimationBlocks.add(pack(m.targetX, m.targetY, m.targetZ))
            }
        }
    }

    private fun isEntityOnPlate(
        px: Int,
        py: Int,
        pz: Int,
        player: Player,
        mobManager: MobManager
    ): Boolean {
        val minX = px.toFloat()
        val maxX = px + 1.0f
        val minZ = pz.toFloat()
        val maxZ = pz + 1.0f
        val minY = py.toFloat() - 0.1f
        val maxY = py + 0.45f

        if (player.posX + player.HALF_WIDTH > minX && player.posX - player.HALF_WIDTH < maxX &&
            player.posZ + player.HALF_WIDTH > minZ && player.posZ - player.HALF_WIDTH < maxZ &&
            player.posY in minY..maxY
        ) {
            return true
        }
        for (cow in mobManager.cows) {
            if (cow.deathTimer >= 0f) continue
            if (cow.posX + 0.45f > minX && cow.posX - 0.45f < maxX &&
                cow.posZ + 0.45f > minZ && cow.posZ - 0.45f < maxZ &&
                cow.posY in minY..maxY
            ) {
                return true
            }
        }
        for (item in mobManager.droppedItems) {
            if (item.posX in minX..maxX && item.posZ in minZ..maxZ && item.posY in minY..(py + 0.7f)) {
                return true
            }
        }
        return false
    }

    private fun isOpaqueConductor(block: BlockType): Boolean {
        return block.isSolid &&
            !block.isTransparent &&
            block != BlockType.REDSTONE_LAMP &&
            block != BlockType.REDSTONE_LAMP_ON &&
            block != BlockType.PISTON &&
            block != BlockType.STICKY_PISTON &&
            block != BlockType.REDSTONE_BLOCK &&
            block != BlockType.TNT &&
            block != BlockType.GLASS
    }

    private fun isWireConnectable(block: BlockType): Boolean {
        return block == BlockType.REDSTONE ||
            block == BlockType.REPEATER ||
            block == BlockType.REDSTONE_LAMP ||
            block == BlockType.REDSTONE_LAMP_ON ||
            block == BlockType.PISTON ||
            block == BlockType.STICKY_PISTON ||
            block == BlockType.REDSTONE_TORCH ||
            block == BlockType.LEVER ||
            block == BlockType.STONE_BUTTON ||
            block == BlockType.PRESSURE_PLATE ||
            block == BlockType.REDSTONE_BLOCK ||
            block == BlockType.TNT ||
            block == BlockType.OAK_DOOR ||
            block == BlockType.OAK_DOOR_TOP ||
            block == BlockType.OAK_TRAPDOOR ||
            block == BlockType.OAK_FENCE_GATE ||
            isMetalConductor(block)
    }

    private fun isOpaqueCutoff(block: BlockType): Boolean = block.isSolid && !block.isTransparent

    fun igniteTnt(x: Int, y: Int, z: Int, world: VoxelWorld, shortFuse: Boolean) {
        if (world.getBlock(x, y, z) != BlockType.TNT) return
        setWorldBlockInternal(world, x, y, z, BlockType.AIR)
        if (!shortFuse) {
            GameSoundEngine.playAt(GameSound.TNT_FUSE, x + 0.5f, y + 0.5f, z + 0.5f, maxDistance = 26f)
        }
        val angle = (Math.random() * 2.0 * Math.PI).toFloat()
        primedTnts.add(
            PrimedTntEntity(
                id = nextTntId++,
                posX = x + 0.5f,
                posY = y + 0.05f,
                posZ = z + 0.5f,
                velX = kotlin.math.cos(angle) * 0.85f,
                velY = 3.1f,
                velZ = kotlin.math.sin(angle) * 0.85f,
                fuseSec = if (shortFuse) 0.45f else 3.2f
            )
        )
    }

    private fun explodeTnt(
        tnt: PrimedTntEntity,
        world: VoxelWorld,
        mobManager: MobManager,
        particleSystem: ParticleSystem
    ) {
        val cx = floor(tnt.posX).toInt()
        val cy = floor(tnt.posY + 0.4f).toInt()
        val cz = floor(tnt.posZ).toInt()
        val radius = 3.3f
        val rInt = 3

        GameSoundEngine.playAt(GameSound.TNT_EXPLODE, tnt.posX, tnt.posY + 0.4f, tnt.posZ, maxDistance = 42f)
        particleSystem.spawnBlockBreak(tnt.posX - 0.5f, tnt.posY, tnt.posZ - 0.5f, BlockType.TNT)

        for (dy in -rInt..rInt) {
            val wy = cy + dy
            if (wy !in 1 until Chunk.HEIGHT - 1) continue
            for (dz in -rInt..rInt) {
                for (dx in -rInt..rInt) {
                    val dist = sqrt((dx * dx + dy * dy + dz * dz).toFloat())
                    if (dist > radius) continue
                    val wx = cx + dx
                    val wz = cz + dz
                    val b = world.getBlock(wx, wy, wz)
                    if (b == BlockType.AIR || b == BlockType.BEDROCK || b.isFluid) continue
                    if (b == BlockType.TNT) {
                        igniteTnt(wx, wy, wz, world, shortFuse = true)
                        continue
                    }
                    setWorldBlockInternal(world, wx, wy, wz, BlockType.AIR)
                    if (dist <= 2.3f && Math.random() < 0.35) {
                        particleSystem.spawnBlockBreak(wx.toFloat(), wy.toFloat(), wz.toFloat(), b)
                    }
                    val drop = b.harvestDrop
                    if (drop != BlockType.AIR && Math.random() < 0.30) {
                        mobManager.spawnDroppedItem(drop, wx + 0.5f, wy + 0.5f, wz + 0.5f)
                    }
                }
            }
        }

        // Knockback & damage cows in blast radius
        for (cow in mobManager.cows) {
            if (cow.deathTimer >= 0f) continue
            val dx = cow.posX - tnt.posX
            val dy = cow.posY - tnt.posY
            val dz = cow.posZ - tnt.posZ
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            if (dist < 5.5f) {
                val damage = ((5.5f - dist) * 3.5f).coerceAtLeast(2f)
                mobManager.hitCow(cow, tnt.posX, tnt.posZ, damage)
            }
        }
    }

    private fun evaluateNetwork(world: VoxelWorld) {
        synchronized(lock) {
            needsEvaluate = false

            val strongBlocks = HashSet<Long>()
            val weakBlocks = HashSet<Long>()
            val strongOutputs = HashSet<Long>() // Cells directly fed by powered Repeaters
            val directPowerCells = HashSet<Long>() // Cells adjacent to active power sources (dust starts at 15 here)
            val torchPoweredCells = HashSet<Long>() // Cells fed by lit Redstone Torches (all 6 except attachedDir)

            // 1. Collect strong blocks & direct power emissions from Torches, Levers, Buttons, Plates, Repeaters, Redstone Blocks
            val rbIter = redstoneBlocks.iterator()
            while (rbIter.hasNext()) {
                val rbKey = rbIter.next()
                val wx = unpackX(rbKey)
                val wy = unpackY(rbKey)
                val wz = unpackZ(rbKey)
                if (world.getBlock(wx, wy, wz) != BlockType.REDSTONE_BLOCK) {
                    rbIter.remove()
                    continue
                }
                for (f in BlockFacing.values()) {
                    directPowerCells.add(pack(wx + f.dx, wy + f.dy, wz + f.dz))
                }
            }

            for ((tKey, torch) in redstoneTorches) {
                if (!torch.isLit) continue
                val tx = unpackX(tKey)
                val ty = unpackY(tKey)
                val tz = unpackZ(tKey)
                if (world.getBlock(tx, ty, tz) != BlockType.REDSTONE_TORCH) continue
                // Strongly power block directly above
                if (ty + 1 < Chunk.HEIGHT && isOpaqueConductor(world.getBlock(tx, ty + 1, tz))) {
                    strongBlocks.add(pack(tx, ty + 1, tz))
                }
                // Power all 6 neighbors except attached block
                for (f in BlockFacing.values()) {
                    if (f == torch.attachedDir) continue
                    val nk = pack(tx + f.dx, ty + f.dy, tz + f.dz)
                    directPowerCells.add(nk)
                    torchPoweredCells.add(nk)
                }
            }

            for ((lKey, lever) in levers) {
                if (!lever.isOn) continue
                val lx = unpackX(lKey)
                val ly = unpackY(lKey)
                val lz = unpackZ(lKey)
                if (world.getBlock(lx, ly, lz) != BlockType.LEVER) continue
                val sx = lx + lever.attachedDir.dx
                val sy = ly + lever.attachedDir.dy
                val sz = lz + lever.attachedDir.dz
                if (isOpaqueConductor(world.getBlock(sx, sy, sz))) {
                    strongBlocks.add(pack(sx, sy, sz))
                }
                for (f in BlockFacing.values()) {
                    directPowerCells.add(pack(lx + f.dx, ly + f.dy, lz + f.dz))
                }
            }

            for ((bKey, btn) in buttons) {
                if (!btn.isPressed) continue
                val bx = unpackX(bKey)
                val by = unpackY(bKey)
                val bz = unpackZ(bKey)
                if (world.getBlock(bx, by, bz) != BlockType.STONE_BUTTON) continue
                val sx = bx + btn.attachedDir.dx
                val sy = by + btn.attachedDir.dy
                val sz = bz + btn.attachedDir.dz
                if (isOpaqueConductor(world.getBlock(sx, sy, sz))) {
                    strongBlocks.add(pack(sx, sy, sz))
                }
                for (f in BlockFacing.values()) {
                    directPowerCells.add(pack(bx + f.dx, by + f.dy, bz + f.dz))
                }
            }

            for ((pKey, plate) in pressurePlates) {
                if (!plate.isPressed) continue
                val px = unpackX(pKey)
                val py = unpackY(pKey)
                val pz = unpackZ(pKey)
                if (world.getBlock(px, py, pz) != BlockType.PRESSURE_PLATE) continue
                if (py - 1 >= 0 && isOpaqueConductor(world.getBlock(px, py - 1, pz))) {
                    strongBlocks.add(pack(px, py - 1, pz))
                }
                for (f in BlockFacing.values()) {
                    directPowerCells.add(pack(px + f.dx, py + f.dy, pz + f.dz))
                }
            }

            for ((rKey, rep) in repeaters) {
                if (!rep.isPowered) continue
                val rx = unpackX(rKey)
                val ry = unpackY(rKey)
                val rz = unpackZ(rKey)
                if (world.getBlock(rx, ry, rz) != BlockType.REPEATER) continue
                val outX = rx + rep.facing.dx
                val outY = ry + rep.facing.dy
                val outZ = rz + rep.facing.dz
                val outKey = pack(outX, outY, outZ)
                if (isOpaqueConductor(world.getBlock(outX, outY, outZ))) {
                    strongBlocks.add(outKey)
                } else {
                    strongOutputs.add(outKey)
                    directPowerCells.add(outKey)
                }
            }

            // Strongly powered blocks also emit power level 15 into adjacent wire/repeaters
            for (sbKey in strongBlocks) {
                val sx = unpackX(sbKey)
                val sy = unpackY(sbKey)
                val sz = unpackZ(sbKey)
                for (f in BlockFacing.values()) {
                    directPowerCells.add(pack(sx + f.dx, sy + f.dy, sz + f.dz))
                }
            }

            // 2. Redstone Dust & Metal Conductor BFS (strictly 0..15 signal strength; stops after 15 blocks)
            val newPowerMap = HashMap<Long, Int>()
            val newMetalPowerMap = HashMap<Long, Int>()
            val queue = ArrayDeque<Triple<Long, Int, Boolean>>() // (key, power, isMetal)

            for (cellKey in directPowerCells) {
                val wx = unpackX(cellKey)
                val wy = unpackY(cellKey)
                val wz = unpackZ(cellKey)
                if (wy !in 0 until Chunk.HEIGHT) continue
                val cellBlock = world.getBlock(wx, wy, wz)
                if (cellBlock == BlockType.REDSTONE) {
                    if ((newPowerMap[cellKey] ?: 0) < MAX_SIGNAL_STRENGTH) {
                        newPowerMap[cellKey] = MAX_SIGNAL_STRENGTH
                        queue.addLast(Triple(cellKey, MAX_SIGNAL_STRENGTH, false))
                    }
                } else if (isMetalConductor(cellBlock)) {
                    if ((newMetalPowerMap[cellKey] ?: 0) < MAX_SIGNAL_STRENGTH) {
                        newMetalPowerMap[cellKey] = MAX_SIGNAL_STRENGTH
                        queue.addLast(Triple(cellKey, MAX_SIGNAL_STRENGTH, true))
                    }
                }
            }

            val horizOffsets = arrayOf(
                intArrayOf(1, 0), intArrayOf(-1, 0),
                intArrayOf(0, 1), intArrayOf(0, -1)
            )

            while (queue.isNotEmpty()) {
                val (curKey, curPower, isMetal) = queue.removeFirst()
                if (curPower <= 1) continue
                val cx = unpackX(curKey)
                val cy = unpackY(curKey)
                val cz = unpackZ(curKey)
                val nextPower = curPower - 1

                if (isMetal) {
                    // Metal blocks conduct redstone straight through in all 6 directions (losing 1 strength per block)
                    for (f in BlockFacing.values()) {
                        val nx = cx + f.dx
                        val ny = cy + f.dy
                        val nz = cz + f.dz
                        if (ny !in 0 until Chunk.HEIGHT) continue
                        val nb = world.getBlock(nx, ny, nz)
                        val nk = pack(nx, ny, nz)
                        if (nb == BlockType.REDSTONE) {
                            if ((newPowerMap[nk] ?: 0) < nextPower) {
                                newPowerMap[nk] = nextPower
                                queue.addLast(Triple(nk, nextPower, false))
                            }
                        } else if (isMetalConductor(nb)) {
                            if ((newMetalPowerMap[nk] ?: 0) < nextPower) {
                                newMetalPowerMap[nk] = nextPower
                                queue.addLast(Triple(nk, nextPower, true))
                            }
                        }
                    }
                } else {
                    // Dust conducts horizontally, steps up/down 1 block (glass never cuts), and feeds into adjacent metal blocks
                    for (h in horizOffsets) {
                        val nx = cx + h[0]
                        val nz = cz + h[1]
                        val sideBlock = world.getBlock(nx, cy, nz)
                        val sideKey = pack(nx, cy, nz)

                        if (sideBlock == BlockType.REDSTONE) {
                            if ((newPowerMap[sideKey] ?: 0) < nextPower) {
                                newPowerMap[sideKey] = nextPower
                                queue.addLast(Triple(sideKey, nextPower, false))
                            }
                        } else if (isMetalConductor(sideBlock)) {
                            if ((newMetalPowerMap[sideKey] ?: 0) < nextPower) {
                                newMetalPowerMap[sideKey] = nextPower
                                queue.addLast(Triple(sideKey, nextPower, true))
                            }
                        }

                        if (cy + 1 < Chunk.HEIGHT &&
                            !isOpaqueCutoff(world.getBlock(cx, cy + 1, cz)) &&
                            world.getBlock(nx, cy + 1, nz) == BlockType.REDSTONE
                        ) {
                            val nk = pack(nx, cy + 1, nz)
                            if ((newPowerMap[nk] ?: 0) < nextPower) {
                                newPowerMap[nk] = nextPower
                                queue.addLast(Triple(nk, nextPower, false))
                            }
                        }
                        if (cy - 1 >= 0 &&
                            !isOpaqueCutoff(sideBlock) &&
                            world.getBlock(nx, cy - 1, nz) == BlockType.REDSTONE
                        ) {
                            val nk = pack(nx, cy - 1, nz)
                            if ((newPowerMap[nk] ?: 0) < nextPower) {
                                newPowerMap[nk] = nextPower
                                queue.addLast(Triple(nk, nextPower, false))
                            }
                        }
                    }

                    // Dust resting on top of a metal block energizes it so signal passes straight down/through
                    if (cy - 1 >= 0 && isMetalConductor(world.getBlock(cx, cy - 1, cz))) {
                        val belowKey = pack(cx, cy - 1, cz)
                        if ((newMetalPowerMap[belowKey] ?: 0) < nextPower) {
                            newMetalPowerMap[belowKey] = nextPower
                            queue.addLast(Triple(belowKey, nextPower, true))
                        }
                    }
                }
            }

            // Compute weakly powered solid blocks underneath or pointed-to by lit Redstone dust
            fun wireConnectsAt(wx: Int, wy: Int, wz: Int, dx: Int, dz: Int): Boolean {
                if (isWireConnectable(world.getBlock(wx + dx, wy, wz + dz))) return true
                if (wy + 1 < Chunk.HEIGHT &&
                    !isOpaqueCutoff(world.getBlock(wx, wy + 1, wz)) &&
                    world.getBlock(wx + dx, wy + 1, wz + dz) == BlockType.REDSTONE
                ) return true
                if (wy - 1 >= 0 &&
                    !isOpaqueCutoff(world.getBlock(wx + dx, wy, wz + dz)) &&
                    world.getBlock(wx + dx, wy - 1, wz + dz) == BlockType.REDSTONE
                ) return true
                return false
            }

            for ((wKey, pwr) in newPowerMap) {
                if (pwr <= 0) continue
                val wx = unpackX(wKey)
                val wy = unpackY(wKey)
                val wz = unpackZ(wKey)
                if (wy - 1 >= 0 && isOpaqueConductor(world.getBlock(wx, wy - 1, wz))) {
                    weakBlocks.add(pack(wx, wy - 1, wz))
                }
                val cN = wireConnectsAt(wx, wy, wz, 0, 1)
                val cS = wireConnectsAt(wx, wy, wz, 0, -1)
                val cE = wireConnectsAt(wx, wy, wz, 1, 0)
                val cW = wireConnectsAt(wx, wy, wz, -1, 0)
                val isolated = !cN && !cS && !cE && !cW
                // A wire points into an adjacent opaque block if isolated or continuing from opposite side without perpendicular branches
                if ((isolated || (cN && !cE && !cW)) && isOpaqueConductor(world.getBlock(wx, wy, wz - 1))) {
                    weakBlocks.add(pack(wx, wy, wz - 1))
                }
                if ((isolated || (cS && !cE && !cW)) && isOpaqueConductor(world.getBlock(wx, wy, wz + 1))) {
                    weakBlocks.add(pack(wx, wy, wz + 1))
                }
                if ((isolated || (cE && !cN && !cS)) && isOpaqueConductor(world.getBlock(wx - 1, wy, wz))) {
                    weakBlocks.add(pack(wx - 1, wy, wz))
                }
                if ((isolated || (cW && !cN && !cS)) && isOpaqueConductor(world.getBlock(wx + 1, wy, wz))) {
                    weakBlocks.add(pack(wx + 1, wy, wz))
                }
            }

            // Mark chunks dirty for any Redstone wires or metal conductors whose power level changed
            for ((k, oldPwr) in redstonePower) {
                val newPwr = newPowerMap[k] ?: 0
                if (newPwr != oldPwr) {
                    val litChanged = (oldPwr > 0) != (newPwr > 0)
                    markChunkDirtyAt(world, unpackX(k), unpackZ(k), lightChanged = litChanged, y = unpackY(k))
                }
            }
            for ((k, newPwr) in newPowerMap) {
                if (newPwr > 0 && !redstonePower.containsKey(k)) {
                    markChunkDirtyAt(world, unpackX(k), unpackZ(k), lightChanged = true, y = unpackY(k))
                }
            }
            for ((k, oldPwr) in metalPower) {
                if ((newMetalPowerMap[k] ?: 0) != oldPwr) {
                    markChunkDirtyAt(world, unpackX(k), unpackZ(k))
                }
            }
            for ((k, newPwr) in newMetalPowerMap) {
                if (newPwr > 0 && !metalPower.containsKey(k)) {
                    markChunkDirtyAt(world, unpackX(k), unpackZ(k))
                }
            }
            redstonePower.clear()
            redstonePower.putAll(newPowerMap)
            metalPower.clear()
            metalPower.putAll(newMetalPowerMap)

            // 3. Schedule Redstone Torch inverter transitions (1 tick = 0.10s)
            for ((tKey, torch) in redstoneTorches) {
                val tx = unpackX(tKey)
                val ty = unpackY(tKey)
                val tz = unpackZ(tKey)
                if (world.getBlock(tx, ty, tz) != BlockType.REDSTONE_TORCH) continue
                val sx = tx + torch.attachedDir.dx
                val sy = ty + torch.attachedDir.dy
                val sz = tz + torch.attachedDir.dz
                val sKey = pack(sx, sy, sz)
                val supportPowered = strongBlocks.contains(sKey) ||
                    weakBlocks.contains(sKey) ||
                    (newMetalPowerMap[sKey] ?: 0) > 0
                val desiredLit = !supportPowered
                if (desiredLit != torch.pendingLit) {
                    redstoneTorches[tKey] = torch.copy(pendingLit = desiredLit, countdownSec = 0.10f)
                }
            }

            // 4. Schedule Repeater input updates & locking
            for ((rKey, rep) in repeaters) {
                val rx = unpackX(rKey)
                val ry = unpackY(rKey)
                val rz = unpackZ(rKey)
                if (world.getBlock(rx, ry, rz) != BlockType.REPEATER) continue

                // Check side locking from perpendicular powered repeaters
                val perp1 = if (rep.facing == BlockFacing.NORTH || rep.facing == BlockFacing.SOUTH) BlockFacing.EAST else BlockFacing.NORTH
                val perp2 = perp1.opposite
                val side1 = repeaters[pack(rx + perp1.dx, ry, rz + perp1.dz)]
                val side2 = repeaters[pack(rx + perp2.dx, ry, rz + perp2.dz)]
                val locked = (side1 != null && side1.isPowered && side1.facing == perp1.opposite) ||
                    (side2 != null && side2.isPowered && side2.facing == perp2.opposite)

                val bx = rx - rep.facing.dx
                val by = ry - rep.facing.dy
                val bz = rz - rep.facing.dz
                val backKey = pack(bx, by, bz)
                val backRep = repeaters[backKey]
                val backTorch = redstoneTorches[backKey]
                val backLever = levers[backKey]
                val backBtn = buttons[backKey]
                val backPlate = pressurePlates[backKey]
                val backBlock = world.getBlock(bx, by, bz)

                val backInputPowered = (newPowerMap[backKey] ?: 0) > 0 ||
                    (newMetalPowerMap[backKey] ?: 0) > 0 ||
                    strongBlocks.contains(backKey) ||
                    weakBlocks.contains(backKey) ||
                    backBlock == BlockType.REDSTONE_BLOCK ||
                    (backTorch != null && backTorch.isLit) ||
                    (backLever != null && backLever.isOn) ||
                    (backBtn != null && backBtn.isPressed) ||
                    (backPlate != null && backPlate.isPressed) ||
                    (backRep != null && backRep.isPowered && backRep.facing == rep.facing)

                if (!locked && backInputPowered != rep.pendingTarget) {
                    repeaters[rKey] = rep.copy(
                        pendingTarget = backInputPowered,
                        countdownSec = rep.delayTicks * 0.10f,
                        isLocked = false
                    )
                } else if (locked != rep.isLocked) {
                    repeaters[rKey] = rep.copy(isLocked = locked)
                    markChunkDirtyAt(world, rx, rz)
                }
            }

            fun isBlockExternallyPowered(x: Int, y: Int, z: Int, excludeFacing: BlockFacing? = null): Boolean {
                val selfKey = pack(x, y, z)
                if (strongOutputs.contains(selfKey) ||
                    strongBlocks.contains(selfKey) ||
                    weakBlocks.contains(selfKey) ||
                    (newMetalPowerMap[selfKey] ?: 0) > 0
                ) {
                    return true
                }
                for (f in BlockFacing.values()) {
                    if (excludeFacing != null && f == excludeFacing) continue
                    val nx = x + f.dx
                    val ny = y + f.dy
                    val nz = z + f.dz
                    if (ny !in 0 until Chunk.HEIGHT) continue
                    val nk = pack(nx, ny, nz)
                    if ((newPowerMap[nk] ?: 0) > 0) return true
                    if ((newMetalPowerMap[nk] ?: 0) > 0) return true
                    if (strongBlocks.contains(nk) || weakBlocks.contains(nk)) return true
                    if (world.getBlock(nx, ny, nz) == BlockType.REDSTONE_BLOCK) return true
                    val adjTorch = redstoneTorches[nk]
                    if (adjTorch != null && adjTorch.isLit && adjTorch.attachedDir != f.opposite) return true
                    val adjLever = levers[nk]
                    if (adjLever != null && adjLever.isOn) return true
                    val adjBtn = buttons[nk]
                    if (adjBtn != null && adjBtn.isPressed) return true
                    val adjPlate = pressurePlates[nk]
                    if (adjPlate != null && adjPlate.isPressed) return true
                    val adjRep = repeaters[nk]
                    if (adjRep != null && adjRep.isPowered && adjRep.facing == f.opposite) return true
                }
                return false
            }

            // 5. Update tracked Redstone Lamps & TNT blocks
            if (redstoneLamps.isNotEmpty()) {
                val lampSnapshot = redstoneLamps.toList()
                for (lKey in lampSnapshot) {
                    val wx = unpackX(lKey)
                    val wy = unpackY(lKey)
                    val wz = unpackZ(lKey)
                    val b = world.getBlock(wx, wy, wz)
                    if (b != BlockType.REDSTONE_LAMP && b != BlockType.REDSTONE_LAMP_ON) {
                        redstoneLamps.remove(lKey)
                        continue
                    }
                    val powered = isBlockExternallyPowered(wx, wy, wz)
                    if (powered && b == BlockType.REDSTONE_LAMP) {
                        setWorldBlockInternal(world, wx, wy, wz, BlockType.REDSTONE_LAMP_ON)
                    } else if (!powered && b == BlockType.REDSTONE_LAMP_ON) {
                        setWorldBlockInternal(world, wx, wy, wz, BlockType.REDSTONE_LAMP)
                    }
                }
            }

            if (tntBlocks.isNotEmpty()) {
                val tntSnapshot = tntBlocks.toList()
                for (tKey in tntSnapshot) {
                    val wx = unpackX(tKey)
                    val wy = unpackY(tKey)
                    val wz = unpackZ(tKey)
                    if (world.getBlock(wx, wy, wz) != BlockType.TNT) {
                        tntBlocks.remove(tKey)
                        continue
                    }
                    if (isBlockExternallyPowered(wx, wy, wz)) {
                        igniteTnt(wx, wy, wz, world, shortFuse = false)
                    }
                }
            }

            // 6. Update Doors & Trapdoors on Redstone signal changes
            for ((dKey, dState) in doors) {
                val dx = unpackX(dKey)
                val dy = unpackY(dKey)
                val dz = unpackZ(dKey)
                if (world.getBlock(dx, dy, dz) != BlockType.OAK_DOOR) continue
                val powered = isBlockExternallyPowered(dx, dy, dz) || isBlockExternallyPowered(dx, dy + 1, dz)
                if (powered != dState.lastRedstonePowered) {
                    doors[dKey] = dState.copy(isOpen = powered, lastRedstonePowered = powered)
                    GameSoundEngine.playAt(if (powered) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, dx + 0.5f, dy + 1.0f, dz + 0.5f, maxDistance = 18f)
                    markChunkDirtyAt(world, dx, dz)
                }
            }

            for ((tdKey, tdState) in trapdoors) {
                val tx = unpackX(tdKey)
                val ty = unpackY(tdKey)
                val tz = unpackZ(tdKey)
                if (world.getBlock(tx, ty, tz) != BlockType.OAK_TRAPDOOR) continue
                val powered = isBlockExternallyPowered(tx, ty, tz)
                if (powered != tdState.lastRedstonePowered) {
                    trapdoors[tdKey] = tdState.copy(isOpen = powered, lastRedstonePowered = powered)
                    GameSoundEngine.playAt(if (powered) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, tx + 0.5f, ty + 0.5f, tz + 0.5f, maxDistance = 18f)
                    markChunkDirtyAt(world, tx, tz)
                }
            }

            for ((fgKey, fgState) in fenceGates) {
                val fx = unpackX(fgKey)
                val fy = unpackY(fgKey)
                val fz = unpackZ(fgKey)
                if (world.getBlock(fx, fy, fz) != BlockType.OAK_FENCE_GATE) continue
                val powered = isBlockExternallyPowered(fx, fy, fz)
                if (powered != fgState.lastRedstonePowered) {
                    fenceGates[fgKey] = fgState.copy(isOpen = powered, lastRedstonePowered = powered)
                    GameSoundEngine.playAt(if (powered) GameSound.DOOR_OPEN else GameSound.DOOR_CLOSE, fx + 0.5f, fy + 0.5f, fz + 0.5f, maxDistance = 18f)
                    markChunkDirtyAt(world, fx, fz)
                }
            }

            // 7. Update Pistons & Sticky Pistons
            val pistonSnapshot = pistons.entries.toList()
            for ((pKey, pState) in pistonSnapshot) {
                val px = unpackX(pKey)
                val py = unpackY(pKey)
                val pz = unpackZ(pKey)
                val block = world.getBlock(px, py, pz)
                if (block != BlockType.PISTON && block != BlockType.STICKY_PISTON) continue
                val isSticky = (block == BlockType.STICKY_PISTON)

                val powered = isBlockExternallyPowered(px, py, pz, excludeFacing = pState.facing)

                if (powered && !pState.isExtended) {
                    if (tryExtendPiston(px, py, pz, pState.facing, isSticky, world)) {
                        pistons[pKey] = pState.copy(isExtended = true)
                        GameSoundEngine.playAt(GameSound.PISTON_EXTEND, px + 0.5f, py + 0.5f, pz + 0.5f, maxDistance = 20f)
                        markChunkDirtyAt(world, px, pz)
                    }
                } else if (!powered && pState.isExtended) {
                    retractPiston(px, py, pz, pState.facing, isSticky, world)
                    pistons[pKey] = pState.copy(isExtended = false)
                    GameSoundEngine.playAt(GameSound.PISTON_RETRACT, px + 0.5f, py + 0.5f, pz + 0.5f, maxDistance = 20f)
                    markChunkDirtyAt(world, px, pz)
                }
            }
        }
    }

    private fun isPistonBreakableAttachment(block: BlockType): Boolean {
        return block == BlockType.REDSTONE ||
            block == BlockType.REPEATER ||
            block == BlockType.REDSTONE_TORCH ||
            block == BlockType.TORCH ||
            block == BlockType.LEVER ||
            block == BlockType.STONE_BUTTON ||
            block == BlockType.PRESSURE_PLATE
    }

    private fun removeBlockMetadata(x: Int, y: Int, z: Int) {
        val k = pack(x, y, z)
        redstonePower.remove(k)
        repeaters.remove(k)
        redstoneTorches.remove(k)
        torches.remove(k)
        levers.remove(k)
        buttons.remove(k)
        pressurePlates.remove(k)
    }

    private fun canPushBlock(block: BlockType, wx: Int, wy: Int, wz: Int): Boolean {
        if (wy !in 1 until Chunk.HEIGHT - 1) return false
        if (block == BlockType.BEDROCK ||
            block == BlockType.CHEST ||
            block == BlockType.FURNACE ||
            block == BlockType.FURNACE_LIT ||
            block == BlockType.OAK_DOOR ||
            block == BlockType.OAK_DOOR_TOP ||
            block == BlockType.PISTON_HEAD ||
            block == BlockType.STICKY_PISTON_HEAD
        ) return false
        if (block == BlockType.PISTON || block == BlockType.STICKY_PISTON) {
            if (isPistonExtended(wx, wy, wz)) return false
        }
        return true
    }

    private fun tryExtendPiston(
        px: Int, py: Int, pz: Int,
        facing: BlockFacing,
        isSticky: Boolean,
        world: VoxelWorld
    ): Boolean {
        val chain = ArrayList<Triple<Int, Int, Int>>()
        var cx = px + facing.dx
        var cy = py + facing.dy
        var cz = pz + facing.dz

        while (chain.size <= 12) {
            if (cy !in 0 until Chunk.HEIGHT) return false
            val b = world.getBlock(cx, cy, cz)
            if (b == BlockType.AIR || b.isFluid) {
                break
            }
            if (isPistonBreakableAttachment(b)) {
                // Pistons crush/pop surface-mounted redstone attachments cleanly like Minecraft
                removeBlockMetadata(cx, cy, cz)
                setWorldBlockInternal(world, cx, cy, cz, BlockType.AIR)
                break
            }
            if (!canPushBlock(b, cx, cy, cz) || chain.size == 12) {
                return false
            }
            chain.add(Triple(cx, cy, cz))
            cx += facing.dx
            cy += facing.dy
            cz += facing.dz
        }

        // Record AABB volume for entity pushing (player & cows)
        val pushMinX = minOf(px + facing.dx, px + facing.dx * (chain.size + 1)).toFloat()
        val pushMinY = minOf(py + facing.dy, py + facing.dy * (chain.size + 1)).toFloat()
        val pushMinZ = minOf(pz + facing.dz, pz + facing.dz * (chain.size + 1)).toFloat()
        val pushMaxX = maxOf(px + facing.dx, px + facing.dx * (chain.size + 1)) + 1f
        val pushMaxY = maxOf(py + facing.dy, py + facing.dy * (chain.size + 1)) + 1f
        val pushMaxZ = maxOf(pz + facing.dz, pz + facing.dz * (chain.size + 1)) + 1f
        pendingEntityPushes.add(PistonPushEvent(pushMinX, pushMinY, pushMinZ, pushMaxX, pushMaxY, pushMaxZ, facing))

        val movedSnapshots = ArrayList<MovingBlockSnapshot>(chain.size)
        for (i in chain.indices.reversed()) {
            val (sx, sy, sz) = chain[i]
            val tx = sx + facing.dx
            val ty = sy + facing.dy
            val tz = sz + facing.dz
            val movedBlock = world.getBlock(sx, sy, sz)
            val movedFacing = blockFacings[pack(sx, sy, sz)] ?: BlockFacing.NORTH
            movedSnapshots.add(MovingBlockSnapshot(tx, ty, tz, movedBlock, movedFacing))
            popUnsupportedNeighbors(sx, sy, sz, world)
            moveBlockMetadata(sx, sy, sz, tx, ty, tz)
            setWorldBlockInternal(world, tx, ty, tz, movedBlock)
            needsEvaluate = true
        }

        val hx = px + facing.dx
        val hy = py + facing.dy
        val hz = pz + facing.dz
        val headType = if (isSticky) BlockType.STICKY_PISTON_HEAD else BlockType.PISTON_HEAD
        pistonHeads[pack(hx, hy, hz)] = facing
        setWorldBlockInternal(world, hx, hy, hz, headType)
        pistonAnimations[pack(px, py, pz)] = PistonAnimation(
            px = px,
            py = py,
            pz = pz,
            facing = facing,
            isSticky = isSticky,
            extending = true,
            progress = 0f,
            movedBlocks = movedSnapshots
        )
        rebuildHiddenAnimationBlocksLocked()
        needsEvaluate = true
        return true
    }

    private fun retractPiston(
        px: Int, py: Int, pz: Int,
        facing: BlockFacing,
        isSticky: Boolean,
        world: VoxelWorld
    ) {
        val hx = px + facing.dx
        val hy = py + facing.dy
        val hz = pz + facing.dz
        val headKey = pack(hx, hy, hz)
        val hb = world.getBlock(hx, hy, hz)
        if (hb == BlockType.PISTON_HEAD || hb == BlockType.STICKY_PISTON_HEAD) {
            pistonHeads.remove(headKey)
            setWorldBlockInternal(world, hx, hy, hz, BlockType.AIR)
        }

        val pulledSnapshots = ArrayList<MovingBlockSnapshot>(1)
        if (isSticky) {
            val gx = hx + facing.dx
            val gy = hy + facing.dy
            val gz = hz + facing.dz
            if (gy in 0 until Chunk.HEIGHT) {
                val targetBlock = world.getBlock(gx, gy, gz)
                if (targetBlock != BlockType.AIR &&
                    !targetBlock.isFluid &&
                    !isPistonBreakableAttachment(targetBlock) &&
                    canPushBlock(targetBlock, gx, gy, gz)
                ) {
                    val movedFacing = blockFacings[pack(gx, gy, gz)] ?: BlockFacing.NORTH
                    pulledSnapshots.add(MovingBlockSnapshot(hx, hy, hz, targetBlock, movedFacing))
                    popUnsupportedNeighbors(gx, gy, gz, world)
                    moveBlockMetadata(gx, gy, gz, hx, hy, hz)
                    setWorldBlockInternal(world, hx, hy, hz, targetBlock)
                    setWorldBlockInternal(world, gx, gy, gz, BlockType.AIR)
                    needsEvaluate = true
                }
            }
        }
        pistonAnimations[pack(px, py, pz)] = PistonAnimation(
            px = px,
            py = py,
            pz = pz,
            facing = facing,
            isSticky = isSticky,
            extending = false,
            progress = 0f,
            movedBlocks = pulledSnapshots
        )
        rebuildHiddenAnimationBlocksLocked()
    }

    private fun moveBlockMetadata(fx: Int, fy: Int, fz: Int, tx: Int, ty: Int, tz: Int) {
        val fromKey = pack(fx, fy, fz)
        val toKey = pack(tx, ty, tz)

        redstonePower.remove(fromKey)?.let { redstonePower[toKey] = it }
        metalPower.remove(fromKey)?.let { metalPower[toKey] = it }
        repeaters.remove(fromKey)?.let { repeaters[toKey] = it }
        pistons.remove(fromKey)?.let { pistons[toKey] = it }
        redstoneTorches.remove(fromKey)?.let { redstoneTorches[toKey] = it }
        torches.remove(fromKey)?.let { torches[toKey] = it }
        levers.remove(fromKey)?.let { levers[toKey] = it }
        buttons.remove(fromKey)?.let { buttons[toKey] = it }
        pressurePlates.remove(fromKey)?.let { pressurePlates[toKey] = it }
        trapdoors.remove(fromKey)?.let { trapdoors[toKey] = it }
        fenceGates.remove(fromKey)?.let { fenceGates[toKey] = it }
        blockFacings.remove(fromKey)?.let { blockFacings[toKey] = it }
    }

    private fun updateTrackedBlockSets(key: Long, oldBlock: BlockType, newBlock: BlockType) {
        if (oldBlock == BlockType.REDSTONE_BLOCK && newBlock != BlockType.REDSTONE_BLOCK) {
            redstoneBlocks.remove(key)
        } else if (newBlock == BlockType.REDSTONE_BLOCK) {
            redstoneBlocks.add(key)
        }

        val wasLamp = oldBlock == BlockType.REDSTONE_LAMP || oldBlock == BlockType.REDSTONE_LAMP_ON
        val isLamp = newBlock == BlockType.REDSTONE_LAMP || newBlock == BlockType.REDSTONE_LAMP_ON
        if (wasLamp && !isLamp) {
            redstoneLamps.remove(key)
        } else if (isLamp) {
            redstoneLamps.add(key)
        }

        if (oldBlock == BlockType.TNT && newBlock != BlockType.TNT) {
            tntBlocks.remove(key)
        } else if (newBlock == BlockType.TNT) {
            tntBlocks.add(key)
        }
    }

    private fun setWorldBlockInternal(world: VoxelWorld, x: Int, y: Int, z: Int, block: BlockType) {
        val old = world.getBlock(x, y, z)
        updateTrackedBlockSets(pack(x, y, z), old, block)
        suppressBlockCallback = true
        try {
            world.setBlock(x, y, z, block)
        } finally {
            suppressBlockCallback = false
        }
    }

    private fun markChunkDirtyAt(world: VoxelWorld, x: Int, z: Int, lightChanged: Boolean = false, y: Int = -1) {
        if (lightChanged) {
            if (y in 0 until Chunk.HEIGHT) {
                world.markBlockLightDirtyAt(x, y, z)
            } else {
                world.markBlockLightingDirty()
            }
        }
        val cx = floor(x / 16.0).toInt()
        val cz = floor(z / 16.0).toInt()
        world.getChunk(cx, cz)?.isDirty = true
        val lx = (x % 16 + 16) % 16
        val lz = (z % 16 + 16) % 16
        if (lx == 0) world.getChunk(cx - 1, cz)?.isDirty = true
        if (lx == 15) world.getChunk(cx + 1, cz)?.isDirty = true
        if (lz == 0) world.getChunk(cx, cz - 1)?.isDirty = true
        if (lz == 15) world.getChunk(cx, cz + 1)?.isDirty = true
    }
}
