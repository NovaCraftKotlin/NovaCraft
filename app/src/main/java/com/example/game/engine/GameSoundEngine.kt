package com.example.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class GameSound(
    val minIntervalMs: Long,
    val baseGain: Float,
    val defaultPitchJitter: Float,
    val variantCount: Int = 1
) {
    // Footsteps (multi-variant heel-toe physical Foley)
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

    // Block Break (transient snap + multi-modal body + granular debris scatter)
    BREAK_GRASS(60L, 0.70f, 0.08f, 3),
    BREAK_DIRT(60L, 0.72f, 0.08f, 3),
    BREAK_STONE(60L, 0.76f, 0.08f, 3),
    BREAK_WOOD(60L, 0.74f, 0.08f, 3),
    BREAK_SAND(60L, 0.68f, 0.09f, 3),
    BREAK_GLASS(60L, 0.80f, 0.06f, 3),
    BREAK_LEAVES(60L, 0.62f, 0.10f, 3),

    // Block Place (weighted contact thud + material micro-settle)
    PLACE_GRASS(50L, 0.62f, 0.08f, 3),
    PLACE_STONE(50L, 0.66f, 0.08f, 3),
    PLACE_WOOD(50L, 0.64f, 0.08f, 3),
    PLACE_SAND(50L, 0.60f, 0.09f, 3),
    PLACE_DEFAULT(50L, 0.62f, 0.08f, 2),

    // Doors, Chests, Redstone, Furnace & Explosions
    DOOR_OPEN(90L, 0.74f, 0.05f, 2),
    DOOR_CLOSE(90L, 0.76f, 0.05f, 2),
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
    SMELT_DONE(180L, 0.60f, 0.04f, 1)
}

/**
 * NovaCraft 1.1.7 Realistic Layered Foley & Spatial Stereo Sound Engine:
 * - 32 kHz physical-modeling PCM synthesis with Paul Kellet pink noise, brown noise, micro-grain debris scatter,
 *   multi-modal body resonators, formant vocal-tract shaping, chirped water bubbles, and early-reflection air tails
 * - 3D spatial stereo panning & inverse-distance rolloff matched to the player's camera heading
 * - Deterministic pure-Kotlin synthesis for JVM unit tests; streams cached WAVs via SoundPool on Android
 */
object GameSoundEngine {

    const val SAMPLE_RATE = 32000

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
    private val playRng = Random(20261170L)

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
                File(appContext.cacheDir, "novacraft_sfx_v2").takeIf { it.exists() }?.deleteRecursively()
                File(appContext.cacheDir, "novacraft_sfx_v3").takeIf { it.exists() }?.deleteRecursively()

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val pool = SoundPool.Builder()
                    .setMaxStreams(24)
                    .setAudioAttributes(attrs)
                    .build()

                val idMap = HashMap<Int, Pair<Int, Int>>(160)
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        idMap[sampleId]?.let { (ord, vIdx) ->
                            if (ord in sampleReadyMatrix.indices && vIdx in sampleReadyMatrix[ord].indices) {
                                sampleReadyMatrix[ord][vIdx] = true
                            }
                        }
                    }
                }

                val cacheDir = File(appContext.cacheDir, "novacraft_sfx_v4").apply { mkdirs() }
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

    fun buildWavBytes(samples: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataSize = samples.size * 2
        val totalSize = 44 + dataSize
        val bytes = ByteArray(totalSize)

        fun writeAscii(offset: Int, text: String) {
            for (i in text.indices) bytes[offset + i] = text[i].code.toByte()
        }

        fun writeIntLE(offset: Int, v: Int) {
            bytes[offset] = (v and 0xFF).toByte()
            bytes[offset + 1] = ((v ushr 8) and 0xFF).toByte()
            bytes[offset + 2] = ((v ushr 16) and 0xFF).toByte()
            bytes[offset + 3] = ((v ushr 24) and 0xFF).toByte()
        }

        fun writeShortLE(offset: Int, v: Int) {
            bytes[offset] = (v and 0xFF).toByte()
            bytes[offset + 1] = ((v ushr 8) and 0xFF).toByte()
        }

        writeAscii(0, "RIFF")
        writeIntLE(4, 36 + dataSize)
        writeAscii(8, "WAVE")
        writeAscii(12, "fmt ")
        writeIntLE(16, 16)
        writeShortLE(20, 1) // PCM
        writeShortLE(22, 1) // Mono (spatial stereo panning applied per voice by SoundPool)
        writeIntLE(24, sampleRate)
        writeIntLE(28, sampleRate * 2)
        writeShortLE(32, 2)
        writeShortLE(34, 16)
        writeAscii(36, "data")
        writeIntLE(40, dataSize)

        var idx = 44
        for (s in samples) {
            val v = s.toInt()
            bytes[idx++] = (v and 0xFF).toByte()
            bytes[idx++] = ((v ushr 8) and 0xFF).toByte()
        }
        return bytes
    }

    /** 2-pole Direct Form II Transposed resonant bandpass filter for physical material modeling. */
    private class Resonator {
        private var z1 = 0f
        private var z2 = 0f

        fun process(input: Float, freqHz: Float, q: Float): Float {
            val clampedHz = freqHz.coerceIn(28f, SAMPLE_RATE * 0.45f)
            val w0 = (2.0 * PI * clampedHz / SAMPLE_RATE).toFloat()
            val alpha = sin(w0) / (2f * q.coerceAtLeast(0.45f))
            val cosW0 = cos(w0)
            val a0 = 1f + alpha
            val b0 = alpha / a0
            val a1 = (-2f * cosW0) / a0
            val a2 = (1f - alpha) / a0
            val y = b0 * input + z1
            z1 = -a1 * y + z2
            z2 = -b0 * input - a2 * y
            return y
        }
    }

    /** Paul Kellet 7-tap pink noise + brownian low-end drift for natural acoustic textures. */
    private class OrganicNoise(private val rng: Random) {
        private var b0 = 0f
        private var b1 = 0f
        private var b2 = 0f
        private var b3 = 0f
        private var b4 = 0f
        private var b5 = 0f
        private var b6 = 0f
        private var brown = 0f

        var lastWhite = 0f
            private set

        fun nextWhite(): Float {
            lastWhite = rng.nextFloat() * 2f - 1f
            return lastWhite
        }

        fun nextPink(): Float {
            val w = nextWhite()
            b0 = 0.99886f * b0 + w * 0.0555179f
            b1 = 0.99332f * b1 + w * 0.0750759f
            b2 = 0.96900f * b2 + w * 0.1538520f
            b3 = 0.86650f * b3 + w * 0.3104856f
            b4 = 0.55000f * b4 + w * 0.5329522f
            b5 = -0.7616f * b5 - w * 0.0168980f
            val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f) * 0.14f
            b6 = w * 0.115926f
            return pink
        }

        fun nextBrown(): Float {
            val w = nextWhite()
            brown = (brown + w * 0.06f).coerceIn(-1f, 1f)
            brown *= 0.994f
            return brown * 2.1f
        }
    }

    private data class MicroGrain(
        val timeSec: Float,
        val freqHz: Float,
        val decay: Float,
        val gain: Float
    )

    private fun buildGrains(rng: Random, count: Int, startSec: Float, spanSec: Float, minHz: Float, maxHz: Float, minDecay: Float, maxDecay: Float, minGain: Float, maxGain: Float): Array<MicroGrain> {
        return Array(count) {
            MicroGrain(
                timeSec = startSec + rng.nextFloat() * spanSec,
                freqHz = minHz + rng.nextFloat() * (maxHz - minHz),
                decay = minDecay + rng.nextFloat() * (maxDecay - minDecay),
                gain = minGain + rng.nextFloat() * (maxGain - minGain)
            )
        }
    }

    private fun applyMicroReverb(buf: FloatArray, mix: Float, tap1Ms: Float = 19f, tap2Ms: Float = 37f, damping: Float = 0.42f) {
        if (mix <= 0.001f) return
        val d1 = (SAMPLE_RATE * tap1Ms / 1000f).toInt().coerceAtLeast(1)
        val d2 = (SAMPLE_RATE * tap2Ms / 1000f).toInt().coerceAtLeast(1)
        val wet = FloatArray(buf.size)
        var lp = 0f
        for (i in buf.indices) {
            val s1 = if (i >= d1) buf[i - d1] else 0f
            val s2 = if (i >= d2) buf[i - d2] * 0.65f else 0f
            val raw = s1 * 0.62f + s2 * 0.48f
            lp += damping * (raw - lp)
            wet[i] = lp
        }
        for (i in buf.indices) {
            buf[i] += wet[i] * mix
        }
    }

    fun synthesizeSamples(sound: GameSound, variant: Int = 0): ShortArray {
        val sr = SAMPLE_RATE.toFloat()
        val r = Random(sound.ordinal * 9157L + variant * 130027L + 4242L)
        val noise = OrganicNoise(r)
        val pitchOffset = when (variant % 4) {
            1 -> 1.075f
            2 -> 0.925f
            3 -> 1.032f
            else -> 0.98f
        }
        val twoPi = (2.0 * PI).toFloat()

        fun makeBuffer(
            durationSec: Float,
            reverbMix: Float = 0.0f,
            gen: (t: Float, idx: Int, pink: Float, brown: Float) -> Float
        ): ShortArray {
            val count = (sr * durationSec).toInt().coerceAtLeast(160)
            val fBuf = FloatArray(count)
            for (i in 0 until count) {
                val t = i / sr
                val pink = noise.nextPink()
                val brown = noise.nextBrown()
                fBuf[i] = gen(t, i, pink, brown)
            }
            if (reverbMix > 0f) {
                applyMicroReverb(fBuf, reverbMix)
            }
            // Peak-normalize lightly so subtle layered Foley remains punchy without clipping
            var peak = 0f
            for (v in fBuf) {
                val av = if (v < 0f) -v else v
                if (av > peak) peak = av
            }
            val drive = if (peak > 1.35f) 1.35f / peak else 1.0f

            val out = ShortArray(count)
            val fadeInSamples = (sr * 0.002f).toInt().coerceAtLeast(1)
            val fadeOutSamples = (sr * 0.016f).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                var v = tanh((fBuf[i] * drive).toDouble()).toFloat()
                if (i < fadeInSamples) v *= i / fadeInSamples.toFloat()
                if (i > count - fadeOutSamples) {
                    v *= ((count - i) / fadeOutSamples.toFloat()).coerceIn(0f, 1f)
                }
                out[i] = (v.coerceIn(-0.98f, 0.98f) * 32000f).toInt().toShort()
            }
            return out
        }

        var lp = 0f
        var lp2 = 0f
        val res1 = Resonator()
        val res2 = Resonator()
        val res3 = Resonator()
        val res4 = Resonator()

        fun lowpass(x: Float, alpha: Float): Float {
            lp += alpha * (x - lp)
            return lp
        }

        fun highpass(x: Float, alpha: Float): Float {
            lp2 += alpha * (x - lp2)
            return x - lp2
        }

        fun evalGrains(grains: Array<MicroGrain>, t: Float): Float {
            var acc = 0f
            for (g in grains) {
                val dt = t - g.timeSec
                if (dt >= 0f && dt < 0.09f) {
                    acc += sin(twoPi * g.freqHz * dt) * exp(-dt * g.decay) * g.gain
                }
            }
            return acc
        }

        return when (sound) {
            GameSound.STEP_GRASS -> {
                val leafGrains = buildGrains(r, 7, 0.01f, 0.14f, 1900f, 4400f, 65f, 110f, 0.08f, 0.20f)
                makeBuffer(0.20f, reverbMix = 0.08f) { t, _, pink, brown ->
                    // Two-phase heel-toe compression on turf + crisp blade brush
                    val heel = exp(-t * 30f)
                    val toeDt = (t - 0.068f).coerceAtLeast(0f)
                    val toe = if (t >= 0.068f) exp(-toeDt * 26f) * 0.72f else 0f
                    val turfBody = sin(twoPi * (98f * pitchOffset - t * 180f).coerceAtLeast(48f) * t) * heel * 0.42f +
                        lowpass(brown, 0.14f) * (heel + toe) * 0.35f
                    val blades = (res1.process(pink, 1780f * pitchOffset, 1.3f) * 1.15f +
                        res2.process(pink, 3450f * pitchOffset, 1.6f) * 0.85f) * (heel * 0.8f + toe)
                    turfBody + blades + evalGrains(leafGrains, t)
                }
            }

            GameSound.BREAK_LEAVES -> {
                val twigSnaps = buildGrains(r, 11, 0.0f, 0.22f, 1400f, 5200f, 48f, 95f, 0.10f, 0.26f)
                makeBuffer(0.30f, reverbMix = 0.14f) { t, _, pink, _ ->
                    val env = exp(-t * 11f) * (0.75f + 0.25f * sin(twoPi * 26f * t))
                    val rustle = res1.process(pink, 1950f * pitchOffset, 1.15f) * 1.25f +
                        res2.process(pink, 4100f * pitchOffset, 1.4f) * 0.90f
                    val branch = sin(twoPi * 360f * pitchOffset * t) * exp(-t * 58f) * 0.28f
                    rustle * env + branch + evalGrains(twigSnaps, t)
                }
            }

            GameSound.STEP_DIRT, GameSound.PLACE_GRASS -> {
                val clods = buildGrains(r, 6, 0.015f, 0.13f, 420f, 1450f, 45f, 88f, 0.09f, 0.22f)
                makeBuffer(0.19f, reverbMix = 0.10f) { t, _, pink, brown ->
                    val heel = exp(-t * 28f)
                    val toeDt = (t - 0.06f).coerceAtLeast(0f)
                    val toe = if (t >= 0.06f) exp(-toeDt * 30f) * 0.58f else 0f
                    val earth = sin(twoPi * (112f * pitchOffset - 220f * t).coerceAtLeast(46f) * t) * heel * 0.62f +
                        lowpass(brown, 0.18f) * (heel + toe) * 0.40f
                    val grit = res1.process(pink, 720f * pitchOffset, 1.3f) * 1.15f +
                        res2.process(pink, 1650f * pitchOffset, 1.8f) * 0.55f
                    earth + grit * (heel + toe * 0.7f) + evalGrains(clods, t)
                }
            }

            GameSound.STEP_STONE, GameSound.PLACE_STONE -> {
                val grit = buildGrains(r, 6, 0.01f, 0.10f, 1800f, 4800f, 75f, 130f, 0.08f, 0.20f)
                makeBuffer(0.18f, reverbMix = 0.18f) { t, _, pink, _ ->
                    // Real mineral boot-heel tap: tight stiff modes + subtle pebble scuff
                    val env = exp(-t * 32f)
                    val heelTap = sin(twoPi * 292f * pitchOffset * t) * 0.44f +
                        sin(twoPi * 684f * pitchOffset * t) * exp(-t * 52f) * 0.36f +
                        sin(twoPi * 1245f * pitchOffset * t) * exp(-t * 70f) * 0.22f
                    val scuffDt = (t - 0.052f).coerceAtLeast(0f)
                    val toe = if (t >= 0.052f) {
                        res2.process(pink, 1950f * pitchOffset, 2.0f) * exp(-scuffDt * 42f) * 0.68f
                    } else 0f
                    val mineral = res1.process(pink, 1480f * pitchOffset, 2.6f) * env * 0.85f
                    heelTap * env + mineral + toe + evalGrains(grit, t)
                }
            }

            GameSound.STEP_WOOD, GameSound.PLACE_WOOD -> {
                makeBuffer(0.20f, reverbMix = 0.20f) { t, _, pink, brown ->
                    // Hollow plank resonant modes (classic oak board tone)
                    val env = exp(-t * 24f)
                    val knock = sin(twoPi * 188f * pitchOffset * t) * 0.64f +
                        sin(twoPi * 392f * pitchOffset * t) * exp(-t * 38f) * 0.36f +
                        sin(twoPi * 678f * pitchOffset * t) * exp(-t * 54f) * 0.20f
                    val body = res1.process(pink, 410f * pitchOffset, 3.4f) * 0.88f +
                        res2.process(brown, 165f * pitchOffset, 2.2f) * 0.45f
                    val toeDt = (t - 0.062f).coerceAtLeast(0f)
                    val toe = if (t >= 0.062f) {
                        sin(twoPi * 246f * pitchOffset * toeDt) * exp(-toeDt * 38f) * 0.28f
                    } else 0f
                    (knock + body) * env + toe
                }
            }

            GameSound.STEP_SAND, GameSound.PLACE_SAND -> {
                val grains = buildGrains(r, 14, 0.0f, 0.17f, 2200f, 6400f, 75f, 145f, 0.06f, 0.16f)
                makeBuffer(0.23f, reverbMix = 0.07f) { t, _, pink, brown ->
                    val env = sin((t / 0.23f).coerceIn(0f, 1f) * PI.toFloat()) * exp(-t * 10f)
                    val crunch = res1.process(pink, 2850f * pitchOffset, 1.15f) * 1.10f +
                        res2.process(pink, 5100f * pitchOffset, 1.4f) * 0.72f
                    val cushion = lowpass(brown, 0.12f) * exp(-t * 22f) * 0.45f
                    crunch * env + cushion + evalGrains(grains, t)
                }
            }

            GameSound.STEP_GLASS -> {
                makeBuffer(0.18f, reverbMix = 0.24f) { t, _, pink, _ ->
                    val env = exp(-t * 26f)
                    val ping = sin(twoPi * 1920f * pitchOffset * t) * 0.34f +
                        sin(twoPi * 2910f * pitchOffset * t) * exp(-t * 36f) * 0.28f +
                        sin(twoPi * 4420f * pitchOffset * t) * exp(-t * 48f) * 0.18f
                    val click = res1.process(pink, 3600f * pitchOffset, 3.8f) * exp(-t * 42f) * 0.55f
                    ping * env + click
                }
            }

            GameSound.WADE_WATER -> {
                val bubbles = buildGrains(r, 6, 0.02f, 0.22f, 380f, 920f, 24f, 44f, 0.10f, 0.22f)
                makeBuffer(0.34f, reverbMix = 0.22f) { t, _, pink, brown ->
                    val env = exp(-t * 7.8f)
                    val sloshFreq = 720f * pitchOffset + sin(twoPi * 5.2f * t) * 280f
                    val slosh = res1.process(pink, sloshFreq, 1.1f) * 1.05f +
                        res2.process(pink, 2100f, 1.3f) * 0.48f
                    val swirl = lowpass(brown, 0.14f) * 0.38f
                    // Rising chirped bubble droplets
                    var chirp = 0f
                    for (b in bubbles) {
                        val dt = t - b.timeSec
                        if (dt >= 0f && dt < 0.09f) {
                            val bf = b.freqHz + dt * 4200f
                            chirp += sin(twoPi * bf * dt) * exp(-dt * b.decay) * b.gain
                        }
                    }
                    (slosh + swirl) * env + chirp
                }
            }

            GameSound.WATER_SPLASH -> {
                val droplets = buildGrains(r, 12, 0.04f, 0.42f, 340f, 1180f, 18f, 42f, 0.09f, 0.22f)
                makeBuffer(0.56f, reverbMix = 0.28f) { t, _, pink, brown ->
                    val plungeEnv = exp(-t * 11f)
                    val plunge = sin(twoPi * (148f * pitchOffset - t * 210f).coerceAtLeast(46f) * t) * plungeEnv * 0.72f +
                        lowpass(brown, 0.16f) * exp(-t * 6.5f) * 0.52f
                    val spray = (res1.process(pink, 1150f * pitchOffset, 0.9f) +
                        res2.process(pink, 2950f * pitchOffset, 1.25f) * 0.75f) * exp(-t * 6.2f) * 0.95f
                    var bubbleSum = 0f
                    for (d in droplets) {
                        val dt = t - d.timeSec
                        if (dt >= 0f && dt < 0.11f) {
                            val bf = d.freqHz + dt * 5200f
                            bubbleSum += sin(twoPi * bf * dt) * exp(-dt * d.decay) * d.gain
                        }
                    }
                    plunge + spray + bubbleSum
                }
            }

            GameSound.MINE_HIT -> {
                val chips = buildGrains(r, 3, 0.008f, 0.055f, 1300f, 3600f, 75f, 120f, 0.10f, 0.22f)
                makeBuffer(0.11f, reverbMix = 0.14f) { t, _, pink, _ ->
                    val env = exp(-t * 36f)
                    val tap = sin(twoPi * 265f * pitchOffset * t) * 0.50f +
                        sin(twoPi * 590f * pitchOffset * t) * exp(-t * 58f) * 0.30f
                    val crack = res1.process(pink, 1280f * pitchOffset, 2.0f) * 0.85f
                    (tap + crack) * env + evalGrains(chips, t)
                }
            }

            GameSound.AIR_SWING -> {
                makeBuffer(0.17f, reverbMix = 0.10f) { t, _, pink, _ ->
                    val u = (t / 0.17f).coerceIn(0f, 1f)
                    val env = sin(PI.toFloat() * u).toDouble().pow(1.4).toFloat()
                    val whooshFreq = 360f * pitchOffset + sin(u * PI.toFloat()) * 1150f
                    res1.process(pink, whooshFreq, 1.75f) * 1.35f * env
                }
            }

            GameSound.JUMP -> {
                makeBuffer(0.16f, reverbMix = 0.08f) { t, _, pink, _ ->
                    val env = exp(-t * 17f)
                    val spring = sin(twoPi * (145f * pitchOffset + t * 540f) * t) * 0.36f
                    val cloth = res1.process(pink, 680f * pitchOffset, 1.4f) * 0.55f
                    (spring + cloth) * env
                }
            }

            GameSound.LAND -> {
                val debris = buildGrains(r, 5, 0.015f, 0.12f, 520f, 1900f, 52f, 95f, 0.09f, 0.22f)
                makeBuffer(0.24f, reverbMix = 0.18f) { t, _, pink, brown ->
                    val env = exp(-t * 19f)
                    val sub = sin(twoPi * (108f * pitchOffset - t * 290f).coerceAtLeast(38f) * t) * 0.78f
                    val body = lowpass(brown, 0.20f) * 0.55f + res1.process(pink, 520f * pitchOffset, 1.6f) * 0.55f
                    (sub + body) * env + evalGrains(debris, t)
                }
            }

            GameSound.BREAK_GRASS, GameSound.BREAK_DIRT -> {
                val clods = buildGrains(r, 10, 0.02f, 0.22f, 340f, 1750f, 38f, 82f, 0.11f, 0.24f)
                makeBuffer(0.30f, reverbMix = 0.14f) { t, _, pink, brown ->
                    val env = exp(-t * 13.5f)
                    val snap = sin(twoPi * (155f * pitchOffset - t * 280f).coerceAtLeast(52f) * t) * 0.52f
                    val tear = res1.process(pink, 920f * pitchOffset, 1.1f) * 1.15f +
                        res2.process(pink, 2250f * pitchOffset, 1.5f) * 0.65f +
                        lowpass(brown, 0.18f) * 0.42f
                    (snap + tear) * env + evalGrains(clods, t)
                }
            }

            GameSound.BREAK_STONE -> {
                // Sharp rock fracture + tumbling gravel scatter across ground
                val pebbles = buildGrains(r, 12, 0.025f, 0.28f, 850f, 3400f, 45f, 98f, 0.09f, 0.26f)
                makeBuffer(0.36f, reverbMix = 0.26f) { t, _, pink, brown ->
                    val env = exp(-t * 15f)
                    val fracture = sin(twoPi * 428f * pitchOffset * t) * exp(-t * 36f) * 0.55f +
                        sin(twoPi * 196f * pitchOffset * t) * 0.48f +
                        sin(twoPi * 912f * pitchOffset * t) * exp(-t * 58f) * 0.30f
                    val rubble = res1.process(pink, 1420f * pitchOffset, 2.1f) * 0.92f +
                        res2.process(pink, 560f * pitchOffset, 1.6f) * 0.62f +
                        lowpass(brown, 0.16f) * 0.40f
                    (fracture + rubble) * env + evalGrains(pebbles, t)
                }
            }

            GameSound.BREAK_WOOD -> {
                val splinters = buildGrains(r, 9, 0.018f, 0.20f, 620f, 2600f, 46f, 88f, 0.10f, 0.24f)
                makeBuffer(0.31f, reverbMix = 0.22f) { t, _, pink, brown ->
                    val env = exp(-t * 14f)
                    val snap = sin(twoPi * 238f * pitchOffset * t) * 0.62f +
                        sin(twoPi * 510f * pitchOffset * t) * exp(-t * 32f) * 0.42f +
                        sin(twoPi * 945f * pitchOffset * t) * exp(-t * 52f) * 0.24f
                    val fibers = res1.process(pink, 1020f * pitchOffset, 2.4f) * 0.95f +
                        res2.process(brown, 220f * pitchOffset, 1.8f) * 0.40f
                    (snap + fibers) * env + evalGrains(splinters, t)
                }
            }

            GameSound.BREAK_SAND -> {
                val sift = buildGrains(r, 18, 0.0f, 0.26f, 2100f, 6800f, 55f, 125f, 0.07f, 0.19f)
                makeBuffer(0.32f, reverbMix = 0.10f) { t, _, pink, _ ->
                    val env = exp(-t * 10.5f)
                    val hiss = res1.process(pink, 2700f * pitchOffset, 1.1f) * 1.15f +
                        res2.process(pink, 4900f * pitchOffset, 1.3f) * 0.72f
                    hiss * env + evalGrains(sift, t)
                }
            }

            GameSound.BREAK_GLASS -> {
                // Realistic crystalline shatter + staggered bouncing glass shards
                val shards = buildGrains(r, 14, 0.0f, 0.36f, 1650f, 6400f, 18f, 44f, 0.12f, 0.28f)
                makeBuffer(0.52f, reverbMix = 0.30f) { t, _, pink, _ ->
                    val crash = highpass(pink, 0.55f) * exp(-t * 14f) * 0.65f +
                        res1.process(pink, 4200f * pitchOffset, 2.8f) * exp(-t * 11f) * 0.75f
                    val ring = sin(twoPi * 2410f * pitchOffset * t) * exp(-t * 15f) * 0.30f +
                        sin(twoPi * 3690f * pitchOffset * t) * exp(-t * 19f) * 0.24f +
                        sin(twoPi * 5240f * pitchOffset * t) * exp(-t * 25f) * 0.18f
                    crash + ring + evalGrains(shards, t)
                }
            }

            GameSound.PLACE_DEFAULT -> {
                makeBuffer(0.16f, reverbMix = 0.14f) { t, _, pink, brown ->
                    val env = exp(-t * 23f)
                    (sin(twoPi * 185f * pitchOffset * t) * 0.55f +
                        lowpass(brown, 0.22f) * 0.42f +
                        res1.process(pink, 680f * pitchOffset, 1.6f) * 0.45f) * env
                }
            }

            GameSound.DOOR_OPEN, GameSound.DOOR_CLOSE -> {
                val opening = (sound == GameSound.DOOR_OPEN)
                makeBuffer(0.38f, reverbMix = 0.26f) { t, _, pink, brown ->
                    // 1. Iron latch click/unlatch
                    val latchT = if (opening) t else (t - 0.14f).coerceAtLeast(0f)
                    val latchOn = opening || t >= 0.14f
                    val latch = if (latchOn) {
                        (sin(twoPi * 1120f * pitchOffset * latchT) * 0.38f +
                            sin(twoPi * 1890f * pitchOffset * latchT) * 0.24f +
                            res2.process(pink, 2400f, 3.0f) * 0.32f) * exp(-latchT * 52f)
                    } else 0f

                    // 2. Wooden hinge friction creak (FM-textured bowed formant)
                    val creakEnv = sin((t / 0.26f).coerceIn(0f, 1f) * PI.toFloat()) * exp(-t * 4.8f)
                    val creakF = (if (opening) 168f + t * 260f else 238f - t * 280f) * pitchOffset
                    val mod = sin(twoPi * 39f * t) * 18f
                    val creakRaw = sin(twoPi * (creakF + mod) * t) + 0.5f * sin(twoPi * 2f * (creakF + mod) * t)
                    val creak = res1.process(creakRaw, if (opening) 480f else 390f, 3.2f) * creakEnv * 0.65f

                    // 3. Heavy solid oak frame thud on close (or air whoosh on open)
                    val slam = if (!opening && t >= 0.15f) {
                        val st = t - 0.15f
                        (sin(twoPi * (112f - st * 180f).coerceAtLeast(45f) * st) * 0.78f +
                            lowpass(brown, 0.22f) * 0.65f +
                            res3.process(pink, 410f, 2.2f) * 0.55f) * exp(-st * 24f)
                    } else {
                        res3.process(pink, 460f, 1.4f) * exp(-t * 14f) * 0.34f
                    }
                    latch + creak + slam
                }
            }

            GameSound.CHEST_OPEN, GameSound.CHEST_CLOSE -> {
                val opening = (sound == GameSound.CHEST_OPEN)
                makeBuffer(0.42f, reverbMix = 0.28f) { t, _, pink, brown ->
                    val clasp = if (opening && t < 0.08f) {
                        (sin(twoPi * 1240f * pitchOffset * t) * 0.36f +
                            sin(twoPi * 2180f * pitchOffset * t) * 0.22f) * exp(-t * 46f)
                    } else 0f
                    val sweep = (if (opening) 172f + t * 210f else 270f - t * 340f) * pitchOffset
                    val wob = sin(twoPi * 31f * t) * 14f
                    val woodCreak = res1.process(
                        sin(twoPi * (sweep + wob) * t) + 0.55f * sin(twoPi * 1.9f * sweep * t),
                        420f * pitchOffset, 3.4f
                    ) * exp(-t * 6.5f) * 0.62f
                    val hollowBody = res2.process(brown, 185f * pitchOffset, 2.5f) * exp(-t * 9f) * 0.48f
                    val slam = if (!opening && t >= 0.16f) {
                        val st = t - 0.16f
                        (sin(twoPi * 128f * st) * 0.72f + lowpass(brown, 0.24f) * 0.70f +
                            res3.process(pink, 360f, 2.6f) * 0.58f) * exp(-st * 26f)
                    } else 0f
                    val bounce = if (!opening && t >= 0.25f) {
                        val bt = t - 0.25f
                        sin(twoPi * 148f * bt) * exp(-bt * 42f) * 0.28f
                    } else 0f
                    clasp + woodCreak + hollowBody + slam + bounce
                }
            }

            GameSound.CLICK_LEVER, GameSound.CLICK_BUTTON -> {
                val baseF = if (sound == GameSound.CLICK_LEVER) 760f else 980f
                makeBuffer(0.11f, reverbMix = 0.14f) { t, _, pink, _ ->
                    // Dual-stage spring detent click
                    val snap1 = (sin(twoPi * baseF * pitchOffset * t) * 0.48f +
                        sin(twoPi * baseF * 1.72f * t) * 0.26f +
                        res1.process(pink, baseF * 2.2f, 3.0f) * 0.52f) * exp(-t * 58f)
                    val dt2 = (t - 0.024f).coerceAtLeast(0f)
                    val snap2 = if (t >= 0.024f) {
                        (sin(twoPi * baseF * 0.82f * dt2) * 0.36f +
                            res2.process(pink, baseF * 1.4f, 2.8f) * 0.32f) * exp(-dt2 * 64f)
                    } else 0f
                    snap1 + snap2
                }
            }

            GameSound.PISTON_EXTEND, GameSound.PISTON_RETRACT -> {
                val extending = (sound == GameSound.PISTON_EXTEND)
                makeBuffer(0.32f, reverbMix = 0.24f) { t, _, pink, brown ->
                    val clunk = (sin(twoPi * 195f * pitchOffset * t) * 0.52f +
                        sin(twoPi * 448f * pitchOffset * t) * 0.34f +
                        res2.process(pink, 1650f, 2.6f) * 0.40f) * exp(-t * 34f)
                    val f = (if (extending) 98f + t * 240f else 172f - t * 210f) * pitchOffset
                    val gear = sin(twoPi * f * t) * exp(-t * 9.5f) * 0.44f +
                        lowpass(brown, 0.20f) * exp(-t * 10f) * 0.42f
                    val hissF = if (extending) 1180f + t * 900f else 980f - t * 500f
                    val airHiss = res1.process(pink, hissF, 1.4f) * exp(-t * 9.5f) * 0.72f
                    val stop = if (t >= 0.16f) {
                        val st = t - 0.16f
                        (sin(twoPi * 290f * st) * 0.38f + res3.process(pink, 920f, 2.4f) * 0.28f) * exp(-st * 44f)
                    } else 0f
                    clunk + gear + airHiss + stop
                }
            }

            GameSound.FLINT_SPARK -> {
                val sparks = buildGrains(r, 8, 0.01f, 0.14f, 2600f, 7200f, 68f, 130f, 0.09f, 0.22f)
                makeBuffer(0.24f, reverbMix = 0.18f) { t, _, pink, _ ->
                    val strike = res1.process(pink, 3400f * pitchOffset, 1.6f) * exp(-t * 18f) * 1.15f
                    val ring = sin(twoPi * 2840f * pitchOffset * t) * exp(-t * 26f) * 0.30f +
                        sin(twoPi * 4120f * pitchOffset * t) * exp(-t * 34f) * 0.22f
                    strike + ring + evalGrains(sparks, t)
                }
            }

            GameSound.TNT_FUSE -> {
                val sparks = buildGrains(r, 16, 0.0f, 0.62f, 1900f, 6400f, 55f, 115f, 0.08f, 0.20f)
                makeBuffer(0.68f, reverbMix = 0.12f) { t, _, pink, _ ->
                    val env = (0.38f + 0.62f * (t / 0.68f)) * exp(-t * 1.5f)
                    val sizzle = res1.process(pink, 3100f * pitchOffset, 1.25f) * 1.10f +
                        res2.process(pink, 5400f * pitchOffset, 1.5f) * 0.55f
                    sizzle * env + evalGrains(sparks, t)
                }
            }

            GameSound.TNT_EXPLODE -> {
                val debris = buildGrains(r, 18, 0.08f, 0.85f, 260f, 1950f, 20f, 55f, 0.10f, 0.26f)
                makeBuffer(1.18f, reverbMix = 0.36f) { t, _, pink, brown ->
                    // Sub-bass pressure wave + supersonic crack + rolling canyon rumble + debris rain
                    val crack = highpass(pink, 0.45f) * exp(-t * 22f) * 0.82f
                    val sub = sin(twoPi * (64f * pitchOffset - t * 32f).coerceAtLeast(24f) * t) * exp(-t * 2.9f) * 0.96f
                    val blast = lowpass(brown, (0.72f * exp(-t * 4.2f)).coerceIn(0.05f, 0.72f)) * exp(-t * 2.4f) * 1.25f
                    val roar = res1.process(pink, 320f * pitchOffset, 0.9f) * exp(-t * 4.4f) * 0.85f +
                        res2.process(pink, 920f * pitchOffset, 1.1f) * exp(-t * 7.0f) * 0.55f
                    crack + sub + blast + roar + evalGrains(debris, t)
                }
            }

            GameSound.FURNACE_CRACKLE -> {
                val pops = buildGrains(r, 5, 0.03f, 0.45f, 1700f, 4400f, 48f, 92f, 0.16f, 0.34f)
                makeBuffer(0.55f, reverbMix = 0.20f) { t, _, pink, brown ->
                    val warmHearth = lowpass(brown, 0.11f) * 0.55f * exp(-t * 1.8f) +
                        res1.process(pink, 460f, 1.2f) * 0.30f * exp(-t * 2.2f)
                    warmHearth + evalGrains(pops, t)
                }
            }

            GameSound.ITEM_PICKUP -> {
                makeBuffer(0.13f, reverbMix = 0.14f) { t, _, _, _ ->
                    val env = exp(-t * 22f)
                    val f = (620f + t * 3600f) * pitchOffset
                    sin(twoPi * f * t) * 0.56f * env +
                        sin(twoPi * f * 1.5f * t) * exp(-t * 32f) * 0.22f
                }
            }

            GameSound.SPAWN_EGG -> {
                makeBuffer(0.28f, reverbMix = 0.22f) { t, _, pink, _ ->
                    val pop = sin(twoPi * (330f + t * 1350f) * t) * exp(-t * 34f) * 0.58f
                    val shimmer = sin(twoPi * 784f * pitchOffset * t) * exp(-t * 13f) * 0.30f +
                        sin(twoPi * 1175f * pitchOffset * t) * exp(-(t - 0.045f).coerceAtLeast(0f) * 11f) * 0.28f
                    val puff = res1.process(pink, 1850f, 1.3f) * exp(-t * 26f) * 0.52f
                    pop + shimmer + puff
                }
            }

            GameSound.EAT_NOM -> {
                val crunchGrains = buildGrains(r, 14, 0.0f, 0.28f, 1100f, 3900f, 45f, 95f, 0.10f, 0.24f)
                makeBuffer(0.32f, reverbMix = 0.08f) { t, _, pink, _ ->
                    // 3 staggered crisp bites (like biting a real apple)
                    val b1 = exp(-t * 24f)
                    val t2 = (t - 0.10f).coerceAtLeast(0f)
                    val b2 = if (t >= 0.10f) exp(-t2 * 26f) * 0.88f else 0f
                    val t3 = (t - 0.20f).coerceAtLeast(0f)
                    val b3 = if (t >= 0.20f) exp(-t3 * 28f) * 0.72f else 0f
                    val env = b1 + b2 + b3
                    val crunch = res1.process(pink, 1420f * pitchOffset, 1.3f) * 1.15f +
                        res2.process(pink, 2850f * pitchOffset, 1.5f) * 0.55f
                    val chew = sin(twoPi * 195f * pitchOffset * t) * 0.28f
                    (crunch + chew) * env + evalGrains(crunchGrains, t)
                }
            }

            GameSound.COW_HURT -> {
                makeBuffer(0.38f, reverbMix = 0.20f) { t, _, pink, brown ->
                    val env = exp(-t * 7.8f)
                    val f0 = (242f * pitchOffset) - t * 235f
                    val vib = sin(twoPi * 5.8f * t) * 6f
                    val glottal = sin(twoPi * (f0 + vib) * t) * 0.50f +
                        sin(twoPi * (f0 + vib) * 2f * t) * 0.30f +
                        sin(twoPi * (f0 + vib) * 3f * t) * 0.18f +
                        sin(twoPi * (f0 + vib) * 4f * t) * 0.10f
                    val voice = (res1.process(glottal, 360f * pitchOffset, 2.4f) +
                        res2.process(glottal, 720f * pitchOffset, 2.8f) * 0.68f) * env
                    val slap = res3.process(pink, 960f, 1.6f) * exp(-t * 30f) * 0.52f +
                        lowpass(brown, 0.16f) * exp(-t * 24f) * 0.36f
                    voice + slap
                }
            }

            GameSound.COW_SAY -> {
                makeBuffer(0.92f, reverbMix = 0.28f) { t, _, pink, brown ->
                    // Organic bovine "moo": natural attack, slow vibrato, opening/closing 3-formant vocal tract + exhale
                    val env = when {
                        t < 0.09f -> sin((t / 0.09f) * (PI.toFloat() * 0.5f))
                        t < 0.58f -> 1.0f - (t - 0.09f) * 0.32f
                        else -> (1.0f - 0.16f) * exp(-(t - 0.58f) * 6.5f)
                    }
                    val vib = sin(twoPi * 3.1f * t) * (5f + t * 9f)
                    val f0 = (122f * pitchOffset) + sin(t * 2.2f) * 14f - t * 22f + vib
                    val glottal = (sin(twoPi * f0 * t) * 0.48f +
                        sin(twoPi * f0 * 2f * t) * 0.34f +
                        sin(twoPi * f0 * 3f * t) * 0.24f +
                        sin(twoPi * f0 * 4f * t) * 0.16f +
                        sin(twoPi * f0 * 5f * t) * 0.09f)
                    // Dynamic nasal-to-open-mouth formant sweep
                    val jawOpen = sin((t / 0.72f).coerceIn(0f, 1f) * PI.toFloat())
                    val f1 = res1.process(glottal, (275f + jawOpen * 95f) * pitchOffset, 2.7f)
                    val f2 = res2.process(glottal, (580f + jawOpen * 180f) * pitchOffset, 3.1f) * 0.76f
                    val f3 = res3.process(glottal, 1180f * pitchOffset, 3.6f) * 0.32f
                    val breath = (lowpass(brown, 0.09f) * 0.16f + res4.process(pink, 620f, 1.4f) * 0.10f)
                    (glottal * 0.28f + f1 + f2 + f3 + breath) * env * 0.92f
                }
            }

            GameSound.COW_STEP -> {
                val turf = buildGrains(r, 4, 0.01f, 0.09f, 520f, 1650f, 55f, 95f, 0.08f, 0.18f)
                makeBuffer(0.15f, reverbMix = 0.12f) { t, _, pink, brown ->
                    val env = exp(-t * 28f)
                    val hoof = sin(twoPi * 158f * pitchOffset * t) * 0.56f +
                        lowpass(brown, 0.18f) * 0.38f
                    val grass = res1.process(pink, 740f * pitchOffset, 1.5f) * 0.55f
                    (hoof + grass) * env + evalGrains(turf, t)
                }
            }

            GameSound.UI_CLICK -> {
                makeBuffer(0.075f, reverbMix = 0.06f) { t, _, pink, _ ->
                    val env = exp(-t * 58f)
                    val woodTap = sin(twoPi * 720f * pitchOffset * t) * 0.44f +
                        sin(twoPi * 1380f * pitchOffset * t) * exp(-t * 95f) * 0.28f
                    val body = res1.process(pink, 1150f, 2.4f) * 0.40f
                    (woodTap + body) * env
                }
            }

            GameSound.CRAFT_SUCCESS -> {
                makeBuffer(0.24f, reverbMix = 0.22f) { t, _, pink, _ ->
                    val n1 = (sin(twoPi * 587f * t) * 0.42f + res1.process(pink, 1400f, 2.5f) * 0.18f) * exp(-t * 18f)
                    val t2 = (t - 0.065f).coerceAtLeast(0f)
                    val n2 = if (t >= 0.065f) {
                        (sin(twoPi * 880f * t2) * 0.46f + sin(twoPi * 1320f * t2) * 0.18f) * exp(-t2 * 16f)
                    } else 0f
                    n1 + n2
                }
            }

            GameSound.SMELT_DONE -> {
                makeBuffer(0.32f, reverbMix = 0.24f) { t, _, pink, _ ->
                    val sizzle = res1.process(pink, 2400f, 1.4f) * exp(-t * 13f) * 0.56f
                    val bell = sin(twoPi * 1046f * t) * exp(-t * 10f) * 0.46f +
                        sin(twoPi * 2092f * t) * exp(-t * 18f) * 0.20f
                    sizzle + bell
                }
            }
        }
    }
}
