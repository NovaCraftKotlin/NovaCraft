package com.example.game.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

enum class GameSound(
    val minIntervalMs: Long,
    val baseGain: Float,
    val defaultPitchJitter: Float,
    val variantCount: Int = 1
) {
    // Footsteps (3 organic acoustic variants each)
    STEP_GRASS(185L, 0.36f, 0.08f, 3),
    STEP_DIRT(185L, 0.38f, 0.08f, 3),
    STEP_STONE(185L, 0.40f, 0.08f, 3),
    STEP_WOOD(185L, 0.40f, 0.08f, 3),
    STEP_SAND(185L, 0.36f, 0.09f, 3),
    STEP_GLASS(185L, 0.36f, 0.07f, 2),
    WADE_WATER(250L, 0.46f, 0.11f, 3),
    WATER_SPLASH(240L, 0.72f, 0.10f, 2),

    // Movement, Mining & Combat
    MINE_HIT(165L, 0.34f, 0.10f, 3),
    AIR_SWING(160L, 0.30f, 0.10f, 2),
    JUMP(170L, 0.42f, 0.06f, 1),
    LAND(150L, 0.56f, 0.08f, 2),

    // Block Break (multi-variant crack + debris tail)
    BREAK_GRASS(60L, 0.68f, 0.09f, 3),
    BREAK_DIRT(60L, 0.70f, 0.09f, 3),
    BREAK_STONE(60L, 0.75f, 0.09f, 3),
    BREAK_WOOD(60L, 0.72f, 0.09f, 3),
    BREAK_SAND(60L, 0.66f, 0.09f, 3),
    BREAK_GLASS(60L, 0.78f, 0.07f, 2),
    BREAK_LEAVES(60L, 0.60f, 0.11f, 3),

    // Block Place
    PLACE_GRASS(50L, 0.60f, 0.09f, 3),
    PLACE_STONE(50L, 0.64f, 0.09f, 3),
    PLACE_WOOD(50L, 0.62f, 0.09f, 3),
    PLACE_SAND(50L, 0.58f, 0.09f, 3),
    PLACE_DEFAULT(50L, 0.60f, 0.09f, 2),

    // Doors, Chests, Redstone, Furnace & Explosions
    DOOR_OPEN(90L, 0.72f, 0.05f, 1),
    DOOR_CLOSE(90L, 0.72f, 0.05f, 1),
    CHEST_OPEN(120L, 0.72f, 0.04f, 1),
    CHEST_CLOSE(120L, 0.72f, 0.04f, 1),
    CLICK_LEVER(60L, 0.58f, 0.05f, 1),
    CLICK_BUTTON(60L, 0.58f, 0.05f, 1),
    PISTON_EXTEND(80L, 0.70f, 0.05f, 1),
    PISTON_RETRACT(80L, 0.70f, 0.05f, 1),
    FLINT_SPARK(100L, 0.70f, 0.08f, 1),
    TNT_FUSE(200L, 0.74f, 0.04f, 1),
    TNT_EXPLODE(100L, 0.96f, 0.06f, 2),
    FURNACE_CRACKLE(950L, 0.34f, 0.14f, 2),

    // Entities, Spawn Egg, Food & UI
    ITEM_PICKUP(45L, 0.60f, 0.12f, 1),
    SPAWN_EGG(80L, 0.72f, 0.07f, 2),
    EAT_NOM(135L, 0.66f, 0.09f, 3),
    COW_HURT(160L, 0.74f, 0.09f, 2),
    COW_SAY(1800L, 0.58f, 0.09f, 3),
    COW_STEP(220L, 0.28f, 0.11f, 2),
    UI_CLICK(40L, 0.48f, 0.03f, 1),
    CRAFT_SUCCESS(70L, 0.64f, 0.04f, 1),
    SMELT_DONE(180L, 0.58f, 0.04f, 1)
}

/**
 * Advanced Zero-Permission Procedural Foley & Acoustic Sound Engine (NovaCraft 1.1.5 Part 3):
 * - Multi-variant 22.05 kHz PCM audio synthesis with 2-pole resonant formant filtering & warm saturation
 * - Non-repeating random variant rotation so walking, mining, building, and cow vocals sound organic
 * - Pure-Kotlin synthesis works deterministically under JVM unit tests; streams cached WAVs via SoundPool on Android
 */
object GameSoundEngine {

    const val SAMPLE_RATE = 22050

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var masterVolume: Float = 0.85f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    @Volatile
    private var initialized = false

    @Volatile
    private var initializing = false

    private var soundPool: SoundPool? = null
    private val sampleIdMatrix = Array(GameSound.values().size) { IntArray(0) }
    private val sampleReadyMatrix = Array(GameSound.values().size) { BooleanArray(0) }
    private val lastVariantPlayed = IntArray(GameSound.values().size) { -1 }
    private val lastPlayedMs = LongArray(GameSound.values().size)
    private val playRng = Random(20261153L)

    fun init(context: Context) {
        if (initialized || initializing) return
        synchronized(this) {
            if (initialized || initializing) return
            initializing = true
        }
        val appContext = context.applicationContext
        Thread({
            try {
                // Clean old v2 cache silently so cache directory stays small
                File(appContext.cacheDir, "novacraft_sfx_v2").takeIf { it.exists() }?.deleteRecursively()

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val pool = SoundPool.Builder()
                    .setMaxStreams(20)
                    .setAudioAttributes(attrs)
                    .build()

                val idMap = HashMap<Int, Pair<Int, Int>>(96)
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        idMap[sampleId]?.let { (ord, vIdx) ->
                            if (ord in sampleReadyMatrix.indices && vIdx in sampleReadyMatrix[ord].indices) {
                                sampleReadyMatrix[ord][vIdx] = true
                            }
                        }
                    }
                }

                val cacheDir = File(appContext.cacheDir, "novacraft_sfx_v3").apply { mkdirs() }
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

        val vol = (masterVolume * sound.baseGain * volumeScale).coerceIn(0f, 1f)
        if (vol <= 0.005f) return

        lastPlayedMs[ord] = now
        lastVariantPlayed[ord] = vIdx

        val rate = if (pitchJitter > 0.001f) {
            val offset = (playRng.nextFloat() * 2f - 1f) * pitchJitter
            (1.0f + offset).coerceIn(0.6f, 1.8f)
        } else {
            1.0f
        }
        try {
            pool.play(sid, vol, vol, 1, 0, rate)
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
        BlockType.BRICK, BlockType.BEDROCK, BlockType.FURNACE,
        BlockType.COAL_ORE, BlockType.IRON_ORE, BlockType.GOLD_ORE, BlockType.DIAMOND_ORE,
        BlockType.IRON_BLOCK, BlockType.GOLD_BLOCK, BlockType.DIAMOND_BLOCK,
        BlockType.PISTON, BlockType.STICKY_PISTON, BlockType.REPEATER,
        BlockType.STONE_BUTTON, BlockType.LEVER, BlockType.REDSTONE_LAMP -> GameSound.PLACE_STONE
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
        writeShortLE(20, 1)
        writeShortLE(22, 1)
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

    private class Resonator {
        private var z1 = 0f
        private var z2 = 0f

        fun process(input: Float, freqHz: Float, q: Float): Float {
            val w0 = (2.0 * PI * freqHz / SAMPLE_RATE).toFloat()
            val alpha = sin(w0) / (2f * q.coerceAtLeast(0.4f))
            val cosW0 = cos(w0)
            val a0 = 1f + alpha
            val b0 = alpha / a0
            val a1 = (-2f * cosW0) / a0
            val a2 = (1f - alpha) / a0
            // Direct Form II Transposed bandpass
            val y = b0 * input + z1
            z1 = -a1 * y + z2
            z2 = -b0 * input - a2 * y
            return y
        }
    }

    fun synthesizeSamples(sound: GameSound, variant: Int = 0): ShortArray {
        val sr = SAMPLE_RATE.toFloat()
        val r = Random(sound.ordinal * 7919L + variant * 104729L + 1337L)
        val pitchOffset = when (variant % 3) {
            1 -> 1.07f
            2 -> 0.93f
            else -> 1.0f
        }

        fun makeBuffer(durationSec: Float, gen: (t: Float, idx: Int, white: Float) -> Float): ShortArray {
            val count = (sr * durationSec).toInt().coerceAtLeast(120)
            val out = ShortArray(count)
            val fadeInSamples = (sr * 0.0025f).toInt().coerceAtLeast(1)
            val fadeOutSamples = (sr * 0.014f).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val t = i / sr
                val white = r.nextFloat() * 2f - 1f
                var v = tanh(gen(t, i, white).toDouble()).toFloat()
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
        fun lowpass(x: Float, alpha: Float): Float {
            lp += alpha * (x - lp)
            return lp
        }

        fun bandpass(x: Float, lowAlpha: Float, highAlpha: Float): Float {
            lp += lowAlpha * (x - lp)
            lp2 += highAlpha * (x - lp2)
            return lp - lp2
        }

        return when (sound) {
            GameSound.STEP_GRASS, GameSound.BREAK_LEAVES -> {
                val dur = if (sound == GameSound.BREAK_LEAVES) 0.25f else 0.15f
                makeBuffer(dur) { t, _, w ->
                    val env = exp(-t * if (sound == GameSound.BREAK_LEAVES) 15f else 22f)
                    val rustle = res1.process(w, 1650f * pitchOffset, 1.4f) * 1.1f +
                        bandpass(w, 0.42f, 0.09f) * 0.6f
                    val thump = sin(2f * PI.toFloat() * 140f * pitchOffset * t) * exp(-t * 36f) * 0.30f
                    (rustle + thump) * env
                }
            }
            GameSound.STEP_DIRT, GameSound.PLACE_GRASS -> {
                makeBuffer(0.15f) { t, _, w ->
                    val env = exp(-t * 23f)
                    val grit = res1.process(w, 680f * pitchOffset, 1.2f) * 0.95f
                    val thud = sin(2f * PI.toFloat() * (128f * pitchOffset - 45f * t * 4f) * t) * 0.55f
                    (grit + thud) * env
                }
            }
            GameSound.STEP_STONE, GameSound.PLACE_STONE -> {
                makeBuffer(0.13f) { t, _, w ->
                    val env = exp(-t * 28f)
                    val clack = sin(2f * PI.toFloat() * 320f * pitchOffset * t) * 0.44f +
                        sin(2f * PI.toFloat() * 720f * pitchOffset * t) * exp(-t * 48f) * 0.38f
                    val mineral = res1.process(w, 1450f * pitchOffset, 2.2f) * 0.65f
                    (clack + mineral) * env
                }
            }
            GameSound.STEP_WOOD, GameSound.PLACE_WOOD -> {
                makeBuffer(0.15f) { t, _, w ->
                    val env = exp(-t * 25f)
                    val knock = sin(2f * PI.toFloat() * 212f * pitchOffset * t) * 0.65f +
                        sin(2f * PI.toFloat() * 445f * pitchOffset * t) * exp(-t * 40f) * 0.34f
                    val woodBody = res1.process(w, 420f * pitchOffset, 3.0f) * 0.55f
                    (knock + woodBody) * env
                }
            }
            GameSound.STEP_SAND, GameSound.PLACE_SAND -> {
                makeBuffer(0.17f) { t, _, w ->
                    val env = exp(-t * 19f)
                    (res1.process(w, 2600f * pitchOffset, 1.2f) * 0.85f +
                        bandpass(w, 0.65f, 0.22f) * 0.55f) * env
                }
            }
            GameSound.STEP_GLASS -> {
                makeBuffer(0.14f) { t, _, w ->
                    val env = exp(-t * 28f)
                    val ping = sin(2f * PI.toFloat() * 1950f * pitchOffset * t) * 0.42f +
                        sin(2f * PI.toFloat() * 2890f * pitchOffset * t) * 0.26f
                    (ping + res1.process(w, 3400f, 3.2f) * 0.35f) * env
                }
            }
            GameSound.WADE_WATER -> {
                makeBuffer(0.29f) { t, _, w ->
                    val env = exp(-t * 9.0f)
                    val splash = res1.process(w, 950f * pitchOffset, 1.1f) * 0.90f
                    val bubbleFreq = 300f * pitchOffset + sin(2f * PI.toFloat() * 14f * t) * 155f
                    val bubble = sin(2f * PI.toFloat() * bubbleFreq * t) * 0.34f
                    (splash + bubble) * env
                }
            }
            GameSound.WATER_SPLASH -> {
                makeBuffer(0.46f) { t, _, w ->
                    val burst = exp(-t * 7.5f)
                    val deepPlunge = sin(2f * PI.toFloat() * (140f - t * 180f).coerceAtLeast(52f) * t) * exp(-t * 14f) * 0.68f
                    val spray = (res1.process(w, 1200f * pitchOffset, 0.9f) + res2.process(w, 2600f, 1.3f) * 0.6f) * burst * 0.85f
                    val bubbles = sin(2f * PI.toFloat() * (420f + sin(t * 58f) * 190f) * t) * exp(-t * 5.2f) * 0.24f
                    deepPlunge + spray + bubbles
                }
            }
            GameSound.MINE_HIT -> {
                makeBuffer(0.095f) { t, _, w ->
                    val env = exp(-t * 38f)
                    val tap = sin(2f * PI.toFloat() * 275f * pitchOffset * t) * 0.56f
                    (tap + res1.process(w, 1150f * pitchOffset, 1.8f) * 0.65f) * env
                }
            }
            GameSound.AIR_SWING -> {
                makeBuffer(0.14f) { t, _, w ->
                    val bellEnv = sin(PI.toFloat() * (t / 0.14f)).coerceIn(0f, 1f)
                    val whooshFreq = 520f * pitchOffset + t * 1600f
                    res1.process(w, whooshFreq, 1.8f) * 1.15f * bellEnv
                }
            }
            GameSound.JUMP -> {
                makeBuffer(0.14f) { t, _, w ->
                    val env = exp(-t * 18f)
                    val sweep = 180f + t * 900f
                    sin(2f * PI.toFloat() * sweep * t) * 0.45f * env + lowpass(w, 0.15f) * 0.22f * env
                }
            }
            GameSound.LAND -> {
                makeBuffer(0.19f) { t, _, w ->
                    val env = exp(-t * 21f)
                    val thud = sin(2f * PI.toFloat() * (115f * pitchOffset - t * 320f).coerceAtLeast(45f) * t) * 0.74f
                    (thud + lowpass(w, 0.18f) * 0.46f) * env
                }
            }
            GameSound.BREAK_GRASS, GameSound.BREAK_DIRT -> {
                makeBuffer(0.23f) { t, _, w ->
                    val env = exp(-t * 15.5f)
                    val crunch = res1.process(w, 880f * pitchOffset, 1.1f) * 0.95f +
                        bandpass(w, 0.38f, 0.07f) * 0.55f
                    val body = sin(2f * PI.toFloat() * (150f * pitchOffset - t * 300f).coerceAtLeast(58f) * t) * 0.46f
                    (crunch + body) * env
                }
            }
            GameSound.BREAK_STONE -> {
                makeBuffer(0.24f) { t, _, w ->
                    val env = exp(-t * 17f)
                    val crack = sin(2f * PI.toFloat() * 440f * pitchOffset * t) * exp(-t * 38f) * 0.55f +
                        sin(2f * PI.toFloat() * 205f * pitchOffset * t) * 0.46f
                    val rubble = res1.process(w, 1380f * pitchOffset, 1.8f) * 0.75f +
                        res2.process(w, 540f, 1.4f) * 0.55f
                    (crack + rubble) * env
                }
            }
            GameSound.BREAK_WOOD -> {
                makeBuffer(0.23f) { t, _, w ->
                    val env = exp(-t * 16f)
                    val snap = sin(2f * PI.toFloat() * 248f * pitchOffset * t) * 0.56f +
                        sin(2f * PI.toFloat() * 525f * pitchOffset * t) * exp(-t * 34f) * 0.38f
                    val splinter = res1.process(w, 960f * pitchOffset, 2.1f) * 0.70f
                    (snap + splinter) * env
                }
            }
            GameSound.BREAK_SAND -> {
                makeBuffer(0.24f) { t, _, w ->
                    val env = exp(-t * 13.5f)
                    (res1.process(w, 2400f * pitchOffset, 1.1f) + bandpass(w, 0.72f, 0.20f) * 0.6f) * 0.85f * env
                }
            }
            GameSound.BREAK_GLASS -> {
                makeBuffer(0.36f) { t, _, w ->
                    val shard1 = sin(2f * PI.toFloat() * 2400f * pitchOffset * t) * exp(-t * 14f) * 0.38f
                    val shard2 = sin(2f * PI.toFloat() * 3650f * pitchOffset * t) * exp(-t * 18f) * 0.32f
                    val shard3 = sin(2f * PI.toFloat() * 1720f * pitchOffset * t) * exp(-(t - 0.04f).coerceAtLeast(0f) * 16f) * 0.28f
                    val tinkle = res1.process(w, 4200f, 2.6f) * exp(-t * 12f) * 0.55f
                    shard1 + shard2 + shard3 + tinkle
                }
            }
            GameSound.PLACE_DEFAULT -> {
                makeBuffer(0.14f) { t, _, w ->
                    val env = exp(-t * 24f)
                    (sin(2f * PI.toFloat() * 190f * pitchOffset * t) * 0.55f + lowpass(w, 0.25f) * 0.44f) * env
                }
            }
            GameSound.DOOR_OPEN, GameSound.DOOR_CLOSE -> {
                val rising = (sound == GameSound.DOOR_OPEN)
                makeBuffer(0.23f) { t, _, w ->
                    val f = if (rising) 175f + t * 280f else 245f - t * 320f
                    val creak = sin(2f * PI.toFloat() * f * t) * exp(-t * 13f) * 0.58f
                    val latch = sin(2f * PI.toFloat() * 540f * (t - 0.09f).coerceAtLeast(0f)) *
                        (if (t > 0.09f) exp(-(t - 0.09f) * 34f) else 0f) * 0.48f
                    val thud = res1.process(w, 420f, 1.8f) * exp(-t * 18f) * 0.42f
                    creak + latch + thud
                }
            }
            GameSound.CHEST_OPEN, GameSound.CHEST_CLOSE -> {
                val opening = (sound == GameSound.CHEST_OPEN)
                makeBuffer(0.29f) { t, _, w ->
                    val sweep = if (opening) 190f + t * 230f else 285f - t * 380f
                    val woodCreak = sin(2f * PI.toFloat() * sweep * t) * exp(-t * 9f) * 0.52f
                    val harmonic = sin(2f * PI.toFloat() * sweep * 1.52f * t) * exp(-t * 11f) * 0.25f
                    val clasp = if (opening && t < 0.08f) {
                        sin(2f * PI.toFloat() * 1180f * t) * exp(-t * 42f) * 0.35f
                    } else 0f
                    val slam = if (!opening && t > 0.14f) {
                        lowpass(w, 0.26f) * exp(-(t - 0.14f) * 28f) * 0.72f
                    } else {
                        bandpass(w, 0.30f, 0.08f) * exp(-t * 12f) * 0.22f
                    }
                    woodCreak + harmonic + clasp + slam
                }
            }
            GameSound.CLICK_LEVER, GameSound.CLICK_BUTTON -> {
                val freq = if (sound == GameSound.CLICK_LEVER) 820f else 990f
                makeBuffer(0.08f) { t, _, w ->
                    val env = exp(-t * 48f)
                    (sin(2f * PI.toFloat() * freq * t) * 0.58f +
                        sin(2f * PI.toFloat() * (freq * 1.45f) * t) * 0.26f +
                        res1.process(w, freq * 1.8f, 2.4f) * 0.35f) * env
                }
            }
            GameSound.PISTON_EXTEND, GameSound.PISTON_RETRACT -> {
                val extending = (sound == GameSound.PISTON_EXTEND)
                makeBuffer(0.25f) { t, _, w ->
                    val f = if (extending) 110f + t * 260f else 185f - t * 240f
                    val servo = sin(2f * PI.toFloat() * f * t) * exp(-t * 10f) * 0.55f
                    val clunk = if (t < 0.07f) {
                        sin(2f * PI.toFloat() * 340f * t) * exp(-t * 32f) * 0.45f
                    } else 0f
                    val hiss = res1.process(w, if (extending) 980f else 760f, 1.5f) * exp(-t * 12f) * 0.58f
                    servo + clunk + hiss
                }
            }
            GameSound.FLINT_SPARK -> {
                makeBuffer(0.18f) { t, _, w ->
                    val strike = res1.process(w, 3100f, 1.6f) * exp(-t * 18f) * 0.95f
                    val ring = sin(2f * PI.toFloat() * 2900f * t) * exp(-t * 24f) * 0.34f
                    strike + ring
                }
            }
            GameSound.TNT_FUSE -> {
                makeBuffer(0.55f) { t, _, w ->
                    val envelope = (0.35f + 0.65f * (t / 0.55f)) * exp(-t * 2.1f)
                    val sizzle = res1.process(w, 2900f, 1.3f) * 0.95f
                    val crackle = if (sin(2f * PI.toFloat() * 48f * t) > 0.7f) w * 0.25f else 0f
                    (sizzle + crackle) * envelope
                }
            }
            GameSound.TNT_EXPLODE -> {
                makeBuffer(0.90f) { t, _, w ->
                    val punchEnv = exp(-t * 18f)
                    val boomEnv = exp(-t * 3.8f)
                    val sub = sin(2f * PI.toFloat() * (66f * pitchOffset - t * 34f).coerceAtLeast(28f) * t) * boomEnv * 0.88f
                    val blast = lowpass(w, (0.65f * exp(-t * 4.8f)).coerceIn(0.06f, 0.65f)) * boomEnv * 0.95f
                    val debris = res1.process(w, 420f, 1.2f) * exp(-t * 6.5f) * 0.52f
                    val crack = w * punchEnv * 0.45f
                    sub + blast + debris + crack
                }
            }
            GameSound.FURNACE_CRACKLE -> {
                makeBuffer(0.42f) { t, _, w ->
                    val warmBed = lowpass(w, 0.14f) * 0.45f * exp(-t * 2.4f)
                    val pop1 = if (t in 0.06f..0.11f) res1.process(w, 2600f * pitchOffset, 2.5f) * exp(-(t - 0.06f) * 52f) * 0.90f else 0f
                    val pop2 = if (t in 0.21f..0.28f) res2.process(w, 3300f / pitchOffset, 2.2f) * exp(-(t - 0.21f) * 44f) * 0.80f else 0f
                    warmBed + pop1 + pop2
                }
            }
            GameSound.ITEM_PICKUP -> {
                makeBuffer(0.11f) { t, _, _ ->
                    val env = exp(-t * 24f)
                    val f = 740f + t * 4200f
                    sin(2f * PI.toFloat() * f * t) * 0.68f * env
                }
            }
            GameSound.SPAWN_EGG -> {
                makeBuffer(0.24f) { t, _, w ->
                    val shellPop = sin(2f * PI.toFloat() * (360f + t * 1400f) * t) * exp(-t * 36f) * 0.60f
                    val shimmer = sin(2f * PI.toFloat() * 784f * pitchOffset * t) * exp(-t * 14f) * 0.35f +
                        sin(2f * PI.toFloat() * 1175f * pitchOffset * t) * exp(-(t - 0.04f).coerceAtLeast(0f) * 12f) * 0.32f
                    val puff = res1.process(w, 1800f, 1.4f) * exp(-t * 28f) * 0.42f
                    shellPop + shimmer + puff
                }
            }
            GameSound.EAT_NOM -> {
                makeBuffer(0.25f) { t, _, w ->
                    val pulse1 = exp(-t * 25f)
                    val t2 = (t - 0.11f).coerceAtLeast(0f)
                    val pulse2 = if (t >= 0.11f) exp(-t2 * 27f) else 0f
                    val env = pulse1 + pulse2 * 0.85f
                    val crunch = res1.process(w, 1350f * pitchOffset, 1.4f) * 0.90f
                    val chew = sin(2f * PI.toFloat() * 210f * pitchOffset * t) * 0.34f
                    (crunch + chew) * env
                }
            }
            GameSound.COW_HURT -> {
                makeBuffer(0.34f) { t, _, w ->
                    val env = exp(-t * 8.5f)
                    val f0 = (255f * pitchOffset) - t * 270f
                    val rawVoice = sin(2f * PI.toFloat() * f0 * t) * 0.55f +
                        sin(2f * PI.toFloat() * f0 * 2f * t) * 0.30f +
                        sin(2f * PI.toFloat() * f0 * 3f * t) * 0.16f
                    val shaped = (rawVoice * 0.6f + res1.process(rawVoice, 460f, 2.2f) * 0.8f) * env
                    val slap = bandpass(w, 0.55f, 0.15f) * exp(-t * 32f) * 0.44f
                    shaped + slap
                }
            }
            GameSound.COW_SAY -> {
                makeBuffer(0.76f) { t, _, w ->
                    val env = if (t < 0.08f) t / 0.08f else exp(-(t - 0.08f) * 2.4f)
                    val basePitch = 128f * pitchOffset + sin(2f * PI.toFloat() * 2.6f * t) * 12f - t * 24f
                    val glottal = (sin(2f * PI.toFloat() * basePitch * t) * 0.52f +
                        sin(2f * PI.toFloat() * basePitch * 2f * t) * 0.34f +
                        sin(2f * PI.toFloat() * basePitch * 3f * t) * 0.22f +
                        sin(2f * PI.toFloat() * basePitch * 4f * t) * 0.14f)
                    // Dual nasal bovine formants (~300 Hz & ~640 Hz) + gentle breath
                    val formant1 = res1.process(glottal, 310f * pitchOffset, 2.6f)
                    val formant2 = res2.process(glottal, 650f * pitchOffset, 3.0f) * 0.72f
                    val breath = lowpass(w, 0.08f) * 0.10f
                    (glottal * 0.35f + formant1 + formant2 + breath) * env * 0.90f
                }
            }
            GameSound.COW_STEP -> {
                makeBuffer(0.11f) { t, _, w ->
                    val env = exp(-t * 34f)
                    val hoof = sin(2f * PI.toFloat() * 165f * pitchOffset * t) * 0.55f
                    val turf = res1.process(w, 720f * pitchOffset, 1.5f) * 0.50f
                    (hoof + turf) * env
                }
            }
            GameSound.UI_CLICK -> {
                makeBuffer(0.065f) { t, _, w ->
                    val env = exp(-t * 55f)
                    val tick = sin(2f * PI.toFloat() * 880f * t) * 0.48f +
                        sin(2f * PI.toFloat() * 1560f * t) * exp(-t * 90f) * 0.30f
                    val body = res1.process(w, 1250f, 2.2f) * 0.32f
                    (tick + body) * env
                }
            }
            GameSound.CRAFT_SUCCESS -> {
                makeBuffer(0.18f) { t, _, _ ->
                    val note1 = sin(2f * PI.toFloat() * 587f * t) * exp(-t * 20f) * 0.45f
                    val t2 = (t - 0.06f).coerceAtLeast(0f)
                    val note2 = if (t >= 0.06f) {
                        sin(2f * PI.toFloat() * 880f * t2) * exp(-t2 * 18f) * 0.55f
                    } else 0f
                    note1 + note2
                }
            }
            GameSound.SMELT_DONE -> {
                makeBuffer(0.24f) { t, _, w ->
                    val sizzle = res1.process(w, 2300f, 1.5f) * exp(-t * 14f) * 0.48f
                    val chime = sin(2f * PI.toFloat() * 1046f * t) * exp(-t * 11f) * 0.50f
                    sizzle + chime
                }
            }
        }
    }
}
