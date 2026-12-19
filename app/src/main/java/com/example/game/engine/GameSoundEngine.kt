package com.example.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class GameSound(
    val minIntervalMs: Long,
    val baseGain: Float,
    val defaultPitchJitter: Float,
    val variantCount: Int = 1
) {
    // Footsteps (4-variant heel-toe physical Foley)
    STEP_GRASS(185L, 0.36f, 0.08f, 4),
    STEP_DIRT(185L, 0.38f, 0.08f, 4),
    STEP_STONE(185L, 0.40f, 0.07f, 4),
    STEP_WOOD(185L, 0.40f, 0.07f, 4),
    STEP_SAND(185L, 0.36f, 0.09f, 4),
    STEP_GLASS(185L, 0.36f, 0.06f, 3),
    WADE_WATER(240L, 0.48f, 0.10f, 3),
    WATER_SPLASH(240L, 0.74f, 0.09f, 3),

    // Movement, Mining & Combat
    MINE_HIT(160L, 0.35f, 0.10f, 3),
    AIR_SWING(160L, 0.30f, 0.09f, 2),
    JUMP(170L, 0.40f, 0.06f, 2),
    LAND(150L, 0.58f, 0.07f, 3),

    // Block Break (distinct physical fracture + debris scatter per material)
    BREAK_GRASS(60L, 0.70f, 0.08f, 3),
    BREAK_DIRT(60L, 0.72f, 0.08f, 3),
    BREAK_STONE(60L, 0.76f, 0.08f, 3),
    BREAK_WOOD(60L, 0.74f, 0.08f, 3),
    BREAK_SAND(60L, 0.68f, 0.09f, 3),
    BREAK_GLASS(60L, 0.80f, 0.06f, 3),
    BREAK_LEAVES(60L, 0.62f, 0.10f, 3),

    // Block Place (distinct weighted seating thud + micro-settle per material)
    PLACE_GRASS(50L, 0.62f, 0.08f, 3),
    PLACE_STONE(50L, 0.66f, 0.08f, 3),
    PLACE_WOOD(50L, 0.64f, 0.08f, 3),
    PLACE_SAND(50L, 0.60f, 0.09f, 3),
    PLACE_DEFAULT(50L, 0.62f, 0.08f, 2),

    // Doors, Chests, Redstone, Furnace & Explosions
    DOOR_OPEN(90L, 0.74f, 0.05f, 3),
    DOOR_CLOSE(90L, 0.76f, 0.05f, 3),
    CHEST_OPEN(120L, 0.74f, 0.04f, 2),
    CHEST_CLOSE(120L, 0.76f, 0.04f, 2),
    CLICK_LEVER(60L, 0.60f, 0.05f, 2),
    CLICK_BUTTON(60L, 0.60f, 0.05f, 2),
    PISTON_EXTEND(80L, 0.72f, 0.05f, 2),
    PISTON_RETRACT(80L, 0.72f, 0.05f, 2),
    FLINT_SPARK(100L, 0.72f, 0.08f, 2),
    TNT_FUSE(200L, 0.76f, 0.04f, 2),
    TNT_EXPLODE(100L, 0.98f, 0.05f, 3),
    FURNACE_CRACKLE(900L, 0.36f, 0.12f, 3),

    // Entities, Spawn Egg, Food & UI
    ITEM_PICKUP(45L, 0.58f, 0.10f, 2),
    SPAWN_EGG(80L, 0.72f, 0.06f, 2),
    EAT_NOM(135L, 0.68f, 0.08f, 3),
    COW_HURT(160L, 0.76f, 0.08f, 2),
    COW_SAY(1800L, 0.60f, 0.08f, 3),
    COW_STEP(220L, 0.30f, 0.10f, 3),
    UI_CLICK(40L, 0.46f, 0.03f, 2),
    CRAFT_SUCCESS(70L, 0.64f, 0.04f, 2),
    SMELT_DONE(180L, 0.60f, 0.04f, 2)
}

/**
 * NovaCraft 1.2.1 Part 1 — Ultra-Realistic Physical Foley & Spatial Stereo Sound Engine:
 * - 44.1 kHz pure-Kotlin physical synthesis (Karplus-Strong wood knocks, noise-excited modal debris,
 *   coupled crystalline glass shards, stick-slip friction hinges, Minnaert rising bubbles,
 *   4-formant glottal bovine vocals, and multi-tap Schroeder acoustic spaces)
 * - Every single GameSound has its own dedicated physical synthesis recipe & multi-variant jitter
 * - DC-blocked, RMS/peak-balanced mastering with soft-knee limiting and raised-cosine fades
 * - 3D spatial stereo panning & inverse-distance rolloff matched to Player.getRightVector()
 */
object GameSoundEngine {

    const val SAMPLE_RATE = GameSoundDsp.SAMPLE_RATE

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var masterVolume: Float = 0.85f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    // Current listener world pose for spatial stereo playback
    @Volatile private var listenerX: Float = 0f
    @Volatile private var listenerY: Float = 32f
    @Volatile private var listenerZ: Float = 0f
    @Volatile private var listenerYawDeg: Float = 0f

    @Volatile
    private var initialized = false

    @Volatile
    private var initializing = false

    private var soundPool: SoundPool? = null
    private val sampleIdMatrix = Array(GameSound.values().size) { IntArray(0) }
    private val sampleReadyMatrix = Array(GameSound.values().size) { BooleanArray(0) }
    private val lastVariantPlayed = IntArray(GameSound.values().size) { -1 }
    private val lastPlayedMs = LongArray(GameSound.values().size)
    private val playRng = Random(20261210L)

    fun updateListener(x: Float, y: Float, z: Float, yawDeg: Float) {
        listenerX = x
        listenerY = y
        listenerZ = z
        listenerYawDeg = yawDeg
    }

    /**
     * Computes stereo [leftGain, rightGain] in [0, 1] using smooth inverse-distance rolloff
     * and constant-power horizontal panning with natural head-shadow floor.
     * Matches Player.getRightVector(): (-cos(yaw), 0, -sin(yaw)).
     */
    fun computeSpatialMix(
        sourceX: Float,
        sourceY: Float,
        sourceZ: Float,
        listenX: Float,
        listenY: Float,
        listenZ: Float,
        yawDeg: Float,
        maxDistance: Float = 24f
    ): FloatArray {
        val dx = sourceX - listenX
        val dy = sourceY - listenY
        val dz = sourceZ - listenZ
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        if (dist >= maxDistance) return floatArrayOf(0f, 0f)
        if (dist <= 0.85f) return floatArrayOf(1f, 1f)

        val normDist = (1f - dist / maxDistance).coerceIn(0f, 1f)
        val atten = normDist.toDouble().pow(1.65).toFloat()

        val horizDist = sqrt(dx * dx + dz * dz)
        val pan = if (horizDist > 0.25f) {
            val yawRad = Math.toRadians(yawDeg.toDouble())
            val rightX = -cos(yawRad).toFloat()
            val rightZ = -sin(yawRad).toFloat()
            val dot = (dx * rightX + dz * rightZ) / horizDist
            val nearBlend = ((dist - 0.85f) / 2.2f).coerceIn(0f, 1f)
            (dot * nearBlend).coerceIn(-1f, 1f)
        } else {
            0f
        }

        // Equal-power stereo curve with acoustic head-shadow floor (0.20) so far ear stays natural
        val angle = (pan + 1f) * 0.25f * PI.toFloat()
        val rawLeft = cos(angle)
        val rawRight = sin(angle)
        val leftWeight = 0.20f + 0.80f * rawLeft
        val rightWeight = 0.20f + 0.80f * rawRight
        val peak = maxOf(leftWeight, rightWeight, 1e-4f)
        return floatArrayOf(
            (atten * (leftWeight / peak)).coerceIn(0f, 1f),
            (atten * (rightWeight / peak)).coerceIn(0f, 1f)
        )
    }

    fun init(context: Context) {
        if (initialized || initializing) return
        synchronized(this) {
            if (initialized || initializing) return
            initializing = true
        }
        val appContext = context.applicationContext
        Thread({
            try {
                // Clean older audio cache generations so storage remains compact
                listOf("novacraft_sfx_v2", "novacraft_sfx_v3", "novacraft_sfx_v4").forEach { old ->
                    File(appContext.cacheDir, old).takeIf { it.exists() }?.deleteRecursively()
                }

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val pool = SoundPool.Builder()
                    .setMaxStreams(24)
                    .setAudioAttributes(attrs)
                    .build()

                val idMap = HashMap<Int, Pair<Int, Int>>(180)
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        idMap[sampleId]?.let { (ord, vIdx) ->
                            if (ord in sampleReadyMatrix.indices && vIdx in sampleReadyMatrix[ord].indices) {
                                sampleReadyMatrix[ord][vIdx] = true
                            }
                        }
                    }
                }

                val cacheDir = File(appContext.cacheDir, "novacraft_sfx_v5").apply { mkdirs() }
                for (sound in GameSound.values()) {
                    val count = sound.variantCount.coerceAtLeast(1)
                    val ids = IntArray(count)
                    sampleReadyMatrix[sound.ordinal] = BooleanArray(count)
                    for (v in 0 until count) {
                        val outFile = File(cacheDir, "${sound.name.lowercase()}_v$v.wav")
                        if (!outFile.exists() || outFile.length() < 48L) {
                            val pcm = synthesizeSamples(sound, variant = v)
                            outFile.writeBytes(buildWavBytes(pcm, SAMPLE_RATE))
                        }
                        val sid = pool.load(outFile.absolutePath, 1)
                        ids[v] = sid
                        idMap[sid] = sound.ordinal to v
                    }
                    sampleIdMatrix[sound.ordinal] = ids
                }

                soundPool = pool
                initialized = true
            } catch (_: Throwable) {
                // Silent fallback if audio subsystem is unavailable
            } finally {
                initializing = false
            }
        }, "NovaCraft-SoundInit").apply {
            isDaemon = true
            start()
        }
    }

    fun play(
        sound: GameSound,
        volumeScale: Float = 1.0f,
        pitchJitter: Float = sound.defaultPitchJitter
    ) {
        playInternal(sound, volumeScale, volumeScale, pitchJitter)
    }

    fun playAt(
        sound: GameSound,
        sourceX: Float,
        sourceY: Float,
        sourceZ: Float,
        volumeScale: Float = 1.0f,
        maxDistance: Float = 24f,
        pitchJitter: Float = sound.defaultPitchJitter
    ) {
        val mix = computeSpatialMix(
            sourceX, sourceY, sourceZ,
            listenerX, listenerY, listenerZ,
            listenerYawDeg,
            maxDistance
        )
        val left = mix[0] * volumeScale
        val right = mix[1] * volumeScale
        if (left <= 0.008f && right <= 0.008f) return
        playInternal(sound, left, right, pitchJitter)
    }

    private fun playInternal(
        sound: GameSound,
        leftScale: Float,
        rightScale: Float,
        pitchJitter: Float
    ) {
        if (!soundEnabled || !initialized) return
        val pool = soundPool ?: return
        val ord = sound.ordinal
        val ids = sampleIdMatrix[ord]
        val ready = sampleReadyMatrix[ord]
        if (ids.isEmpty() || ready.isEmpty()) return

        val now = System.currentTimeMillis()
        val prev = lastPlayedMs[ord]
        if (now - prev < sound.minIntervalMs) return

        val count = ids.size
        var vIdx = if (count == 1) 0 else playRng.nextInt(count)
        if (count > 1 && vIdx == lastVariantPlayed[ord]) {
            vIdx = (vIdx + 1 + playRng.nextInt(count - 1)) % count
        }
        if (!ready[vIdx]) {
            vIdx = ready.indexOfFirst { it }
            if (vIdx < 0) return
        }
        val sid = ids[vIdx]
        if (sid <= 0) return

        val lVol = (masterVolume * sound.baseGain * leftScale).coerceIn(0f, 1f)
        val rVol = (masterVolume * sound.baseGain * rightScale).coerceIn(0f, 1f)
        if (lVol <= 0.005f && rVol <= 0.005f) return

        lastPlayedMs[ord] = now
        lastVariantPlayed[ord] = vIdx

        val rate = if (pitchJitter > 0.001f) {
            val offset = (playRng.nextFloat() * 2f - 1f) * pitchJitter
            (1.0f + offset).coerceIn(0.62f, 1.72f)
        } else {
            1.0f
        }
        try {
            pool.play(sid, lVol, rVol, 1, 0, rate)
        } catch (_: Throwable) {
        }
    }

    fun stepSoundFor(block: BlockType): GameSound = when (block) {
        BlockType.GRASS, BlockType.OAK_LEAVES, BlockType.BIRCH_LEAVES,
        BlockType.SPRUCE_LEAVES, BlockType.DARK_OAK_LEAVES -> GameSound.STEP_GRASS
        BlockType.DIRT -> GameSound.STEP_DIRT
        BlockType.SAND -> GameSound.STEP_SAND
        BlockType.GLASS -> GameSound.STEP_GLASS
        BlockType.WATER -> GameSound.WADE_WATER
        BlockType.OAK_WOOD, BlockType.WOOD_PLANKS,
        BlockType.BIRCH_LOG, BlockType.BIRCH_PLANKS,
        BlockType.SPRUCE_LOG, BlockType.SPRUCE_PLANKS,
        BlockType.DARK_OAK_LOG, BlockType.DARK_OAK_PLANKS,
        BlockType.CRAFTING_TABLE, BlockType.BOOKSHELF, BlockType.CHEST,
        BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP, BlockType.OAK_TRAPDOOR,
        BlockType.OAK_FENCE, BlockType.OAK_FENCE_GATE, BlockType.PRESSURE_PLATE -> GameSound.STEP_WOOD
        else -> GameSound.STEP_STONE
    }

    fun breakSoundFor(block: BlockType): GameSound = when (block) {
        BlockType.OAK_LEAVES, BlockType.BIRCH_LEAVES,
        BlockType.SPRUCE_LEAVES, BlockType.DARK_OAK_LEAVES -> GameSound.BREAK_LEAVES
        BlockType.GRASS -> GameSound.BREAK_GRASS
        BlockType.DIRT -> GameSound.BREAK_DIRT
        BlockType.SAND -> GameSound.BREAK_SAND
        BlockType.GLASS -> GameSound.BREAK_GLASS
        BlockType.OAK_WOOD, BlockType.WOOD_PLANKS,
        BlockType.BIRCH_LOG, BlockType.BIRCH_PLANKS,
        BlockType.SPRUCE_LOG, BlockType.SPRUCE_PLANKS,
        BlockType.DARK_OAK_LOG, BlockType.DARK_OAK_PLANKS,
        BlockType.CRAFTING_TABLE, BlockType.BOOKSHELF, BlockType.CHEST,
        BlockType.OAK_DOOR, BlockType.OAK_DOOR_TOP, BlockType.OAK_TRAPDOOR,
        BlockType.OAK_FENCE, BlockType.OAK_FENCE_GATE, BlockType.PRESSURE_PLATE,
        BlockType.TORCH -> GameSound.BREAK_WOOD
        else -> GameSound.BREAK_STONE
    }

    fun placeSoundFor(block: BlockType): GameSound = when (block) {
        BlockType.GRASS, BlockType.DIRT,
        BlockType.OAK_LEAVES, BlockType.BIRCH_LEAVES,
        BlockType.SPRUCE_LEAVES, BlockType.DARK_OAK_LEAVES -> GameSound.PLACE_GRASS
        BlockType.SAND -> GameSound.PLACE_SAND
        BlockType.OAK_WOOD, BlockType.WOOD_PLANKS,
        BlockType.BIRCH_LOG, BlockType.BIRCH_PLANKS,
        BlockType.SPRUCE_LOG, BlockType.SPRUCE_PLANKS,
        BlockType.DARK_OAK_LOG, BlockType.DARK_OAK_PLANKS,
        BlockType.CRAFTING_TABLE, BlockType.BOOKSHELF, BlockType.CHEST,
        BlockType.OAK_DOOR, BlockType.OAK_TRAPDOOR, BlockType.OAK_FENCE,
        BlockType.OAK_FENCE_GATE, BlockType.TORCH, BlockType.PRESSURE_PLATE -> GameSound.PLACE_WOOD
        BlockType.STONE, BlockType.COBBLESTONE, BlockType.STONE_BRICKS,
        BlockType.BRICK, BlockType.BEDROCK, BlockType.FURNACE, BlockType.FURNACE_LIT,
        BlockType.COAL_ORE, BlockType.IRON_ORE, BlockType.GOLD_ORE, BlockType.DIAMOND_ORE,
        BlockType.IRON_BLOCK, BlockType.GOLD_BLOCK, BlockType.DIAMOND_BLOCK,
        BlockType.PISTON, BlockType.STICKY_PISTON, BlockType.REPEATER,
        BlockType.STONE_BUTTON, BlockType.LEVER, BlockType.REDSTONE_LAMP,
        BlockType.REDSTONE_LAMP_ON -> GameSound.PLACE_STONE
        else -> GameSound.PLACE_DEFAULT
    }

    fun buildWavBytes(samples: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray =
        GameSoundDsp.buildWavBytes(samples, sampleRate)

    fun synthesizeSamples(sound: GameSound, variant: Int = 0): ShortArray {
        val rng = Random(sound.ordinal * 10939L + variant * 194807L + 12101L)
        val pitchOffset = when (variant % 4) {
            1 -> 1.072f
            2 -> 0.928f
            3 -> 1.035f
            else -> 0.985f
        }
        return GameSoundWorldSynth.synthesize(sound, rng, pitchOffset)
            ?: GameSoundMechSynth.synthesize(sound, rng, pitchOffset)
            ?: ShortArray(0)
    }
}
