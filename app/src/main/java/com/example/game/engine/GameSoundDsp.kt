package com.example.game.engine

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin physical-modeling DSP primitives for NovaCraft 1.2.1 realistic Foley audio.
 * Zero Android dependencies so every sound can be synthesized and tested on the JVM.
 */
internal object GameSoundDsp {

    const val SAMPLE_RATE = 44100
    const val SR = 44100f
    const val TWO_PI = (2.0 * PI).toFloat()

    enum class SpacePreset(
        val mix: Float,
        val tapMs: FloatArray,
        val tapGains: FloatArray,
        val damping: Float,
        val combMs: Float,
        val combFeedback: Float
    ) {
        DRY_CLOSE(
            mix = 0.0f,
            tapMs = floatArrayOf(11f, 19f),
            tapGains = floatArrayOf(0.5f, 0.3f),
            damping = 0.45f,
            combMs = 0f,
            combFeedback = 0f
        ),
        OUTDOOR_SOFT(
            mix = 0.14f,
            tapMs = floatArrayOf(14.3f, 29.7f, 47.1f, 71.9f),
            tapGains = floatArrayOf(0.46f, 0.32f, 0.21f, 0.14f),
            damping = 0.36f,
            combMs = 53.7f,
            combFeedback = 0.18f
        ),
        WOOD_ROOM(
            mix = 0.22f,
            tapMs = floatArrayOf(7.1f, 13.7f, 21.3f, 31.9f, 43.1f),
            tapGains = floatArrayOf(0.54f, 0.40f, 0.30f, 0.22f, 0.15f),
            damping = 0.38f,
            combMs = 37.3f,
            combFeedback = 0.28f
        ),
        STONE_CHAMBER(
            mix = 0.30f,
            tapMs = floatArrayOf(9.7f, 19.3f, 31.1f, 46.7f, 67.3f, 91.9f),
            tapGains = floatArrayOf(0.56f, 0.45f, 0.35f, 0.27f, 0.20f, 0.14f),
            damping = 0.24f,
            combMs = 61.3f,
            combFeedback = 0.38f
        ),
        CANYON_OPEN(
            mix = 0.40f,
            tapMs = floatArrayOf(23.7f, 54.1f, 97.3f, 151.7f, 223.9f, 311.3f),
            tapGains = floatArrayOf(0.50f, 0.42f, 0.34f, 0.27f, 0.20f, 0.14f),
            damping = 0.28f,
            combMs = 179.3f,
            combFeedback = 0.34f
        )
    }

    /** Multi-color organic noise generator (white, pink, brown, violet, sparse impulse). */
    class OrganicNoise(private val rng: Random) {
        private var b0 = 0f
        private var b1 = 0f
        private var b2 = 0f
        private var b3 = 0f
        private var b4 = 0f
        private var b5 = 0f
        private var b6 = 0f
        private var brown = 0f
        private var prevWhite = 0f

        fun nextFloat(): Float = rng.nextFloat()

        fun nextWhite(): Float {
            val w = rng.nextFloat() * 2f - 1f
            prevWhite = w
            return w
        }

        fun nextPink(): Float {
            val w = rng.nextFloat() * 2f - 1f
            b0 = 0.99886f * b0 + w * 0.0555179f
            b1 = 0.99332f * b1 + w * 0.0750759f
            b2 = 0.96900f * b2 + w * 0.1538520f
            b3 = 0.86650f * b3 + w * 0.3104856f
            b4 = 0.55000f * b4 + w * 0.5329522f
            b5 = -0.7616f * b5 - w * 0.0168980f
            val pink = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f) * 0.135f
            b6 = w * 0.115926f
            return pink
        }

        fun nextBrown(): Float {
            val w = rng.nextFloat() * 2f - 1f
            brown = (brown + w * 0.055f).coerceIn(-1f, 1f)
            brown *= 0.996f
            return brown * 2.25f
        }

        /** High-emphasis noise for realistic glass dust, quartz sand, steam, and water spray. */
        fun nextViolet(): Float {
            val w = rng.nextFloat() * 2f - 1f
            val v = (w - prevWhite) * 0.55f
            prevWhite = w
            return v
        }

        fun nextImpulse(probability: Float): Float {
            return if (rng.nextFloat() < probability) (rng.nextFloat() * 2f - 1f) else 0f
        }
    }

    /** 2-pole Direct Form II Transposed biquad filter (bandpass, lowpass, highpass). */
    class Biquad {
        private var z1 = 0f
        private var z2 = 0f

        fun bandpass(input: Float, freqHz: Float, q: Float): Float {
            val fc = freqHz.coerceIn(28f, SR * 0.46f)
            val w0 = TWO_PI * fc / SR
            val alpha = sin(w0) / (2f * q.coerceAtLeast(0.35f))
            val cosW0 = cos(w0)
            val invA0 = 1f / (1f + alpha)
            val b0 = alpha * invA0
            val a1 = -2f * cosW0 * invA0
            val a2 = (1f - alpha) * invA0
            val y = b0 * input + z1
            z1 = -a1 * y + z2
            z2 = -b0 * input - a2 * y
            return y
        }

        fun lowpass(input: Float, freqHz: Float, q: Float = 0.707f): Float {
            val fc = freqHz.coerceIn(28f, SR * 0.46f)
            val w0 = TWO_PI * fc / SR
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2f * q.coerceAtLeast(0.35f))
            val invA0 = 1f / (1f + alpha)
            val b1 = (1f - cosW0) * invA0
            val b0 = b1 * 0.5f
            val a1 = -2f * cosW0 * invA0
            val a2 = (1f - alpha) * invA0
            val y = b0 * input + z1
            z1 = b1 * input - a1 * y + z2
            z2 = b0 * input - a2 * y
            return y
        }

        fun highpass(input: Float, freqHz: Float, q: Float = 0.707f): Float {
            val fc = freqHz.coerceIn(24f, SR * 0.46f)
            val w0 = TWO_PI * fc / SR
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2f * q.coerceAtLeast(0.35f))
            val invA0 = 1f / (1f + alpha)
            val b0 = (1f + cosW0) * 0.5f * invA0
            val b1 = -(1f + cosW0) * invA0
            val a1 = -2f * cosW0 * invA0
            val a2 = (1f - alpha) * invA0
            val y = b0 * input + z1
            z1 = b1 * input - a1 * y + z2
            z2 = b0 * input - a2 * y
            return y
        }
    }

    /** Physical micro-impact event (noise-excited damped modal burst, not a bare sine beep). */
    data class ImpactGrain(
        val timeSec: Float,
        val freqHz: Float,
        val decay: Float,
        val gain: Float,
        val q: Float,
        val noiseMix: Float,
        val pitchDrop: Float = 0f,
        val phase: Float = 0f
    )

    /** Staggered Minnaert bubble droplet for realistic sloshing and plunging water. */
    data class BubbleEvent(
        val timeSec: Float,
        val startHz: Float,
        val glideHzPerSec: Float,
        val decay: Float,
        val gain: Float
    )

    fun buildImpacts(
        rng: Random,
        count: Int,
        startSec: Float,
        spanSec: Float,
        minHz: Float,
        maxHz: Float,
        minDecay: Float,
        maxDecay: Float,
        minGain: Float,
        maxGain: Float,
        minQ: Float = 2.2f,
        maxQ: Float = 6.5f,
        noiseMix: Float = 0.65f,
        pitchDrop: Float = 0f,
        frontWeighted: Boolean = true
    ): Array<ImpactGrain> {
        return Array(count) {
            val u = if (frontWeighted) {
                val r = rng.nextFloat()
                r * r
            } else {
                rng.nextFloat()
            }
            ImpactGrain(
                timeSec = startSec + u * spanSec,
                freqHz = minHz + rng.nextFloat() * (maxHz - minHz),
                decay = minDecay + rng.nextFloat() * (maxDecay - minDecay),
                gain = minGain + rng.nextFloat() * (maxGain - minGain),
                q = minQ + rng.nextFloat() * (maxQ - minQ),
                noiseMix = noiseMix,
                pitchDrop = pitchDrop,
                phase = rng.nextFloat() * TWO_PI
            )
        }
    }

    fun buildBubbles(
        rng: Random,
        count: Int,
        startSec: Float,
        spanSec: Float,
        minHz: Float,
        maxHz: Float,
        minDecay: Float,
        maxDecay: Float,
        minGain: Float,
        maxGain: Float
    ): Array<BubbleEvent> {
        return Array(count) {
            val start = minHz + rng.nextFloat() * (maxHz - minHz)
            BubbleEvent(
                timeSec = startSec + rng.nextFloat() * spanSec,
                startHz = start,
                glideHzPerSec = start * (3.2f + rng.nextFloat() * 3.8f),
                decay = minDecay + rng.nextFloat() * (maxDecay - minDecay),
                gain = minGain + rng.nextFloat() * (maxGain - minGain)
            )
        }
    }

    /**
     * Stamps physical impact grains directly into a float buffer using short noise-excited
     * damped modal bursts + subtle inharmonic overtone. Much more realistic than sine pings.
     */
    fun stampImpacts(
        buf: FloatArray,
        grains: Array<ImpactGrain>,
        rng: Random,
        inharmonicRatio: Float = 2.41f
    ) {
        val len = buf.size
        for (g in grains) {
            val startIdx = (g.timeSec * SR).toInt()
            if (startIdx >= len) continue
            val maxDurSec = (5.2f / g.decay.coerceAtLeast(8f)).coerceAtMost(0.18f)
            val endIdx = minOf(len, startIdx + (maxDurSec * SR).toInt().coerceAtLeast(16))
            val res = Biquad()
            val attackSamples = (SR * 0.0011f).toInt().coerceAtLeast(2)
            for (i in max(0, startIdx) until endIdx) {
                val n = i - startIdx
                val dt = n / SR
                val env = exp(-dt * g.decay) * if (n < attackSamples) n.toFloat() / attackSamples else 1f
                val freq = (g.freqHz + g.pitchDrop * dt).coerceAtLeast(45f)
                val excite = if (n < attackSamples * 3) (rng.nextFloat() * 2f - 1f) * 2.2f else (rng.nextFloat() * 2f - 1f) * 0.25f
                val modal = res.bandpass(excite, freq, g.q) * 2.4f
                val tone = sin(TWO_PI * freq * dt + g.phase) * 0.42f +
                    sin(TWO_PI * freq * inharmonicRatio * dt + g.phase * 1.3f) * exp(-dt * g.decay * 1.6f) * 0.20f
                val snap = if (n < 18) (rng.nextFloat() * 2f - 1f) * (1f - n / 18f) * 0.35f else 0f
                val sample = (modal * g.noiseMix + tone * (1f - g.noiseMix * 0.72f) + snap) * env * g.gain
                buf[i] += sample
            }
        }
    }

    /** Stamps crisp crystalline glass shard impacts (coupled high-Q inharmonic rings + transient click). */
    fun stampGlassShards(buf: FloatArray, shards: Array<ImpactGrain>, rng: Random) {
        val len = buf.size
        for (s in shards) {
            val startIdx = (s.timeSec * SR).toInt()
            if (startIdx >= len) continue
            val maxDur = (5.5f / s.decay.coerceAtLeast(10f)).coerceAtMost(0.24f)
            val endIdx = minOf(len, startIdx + (maxDur * SR).toInt().coerceAtLeast(24))
            val r2 = 1.49f + rng.nextFloat() * 0.19f
            val r3 = 2.24f + rng.nextFloat() * 0.31f
            val p1 = rng.nextFloat() * TWO_PI
            val p2 = rng.nextFloat() * TWO_PI
            val p3 = rng.nextFloat() * TWO_PI
            for (i in max(0, startIdx) until endIdx) {
                val n = i - startIdx
                val dt = n / SR
                val click = if (n < 14) (rng.nextFloat() * 2f - 1f) * exp(-n * 0.28f) * 0.85f else 0f
                val m1 = sin(TWO_PI * s.freqHz * dt + p1) * exp(-dt * s.decay) * 0.45f
                val m2 = sin(TWO_PI * s.freqHz * r2 * dt + p2) * exp(-dt * s.decay * 1.28f) * 0.30f
                val m3 = sin(TWO_PI * s.freqHz * r3 * dt + p3) * exp(-dt * s.decay * 1.65f) * 0.18f
                buf[i] += (click + m1 + m2 + m3) * s.gain
            }
        }
    }

    /** Stamps physically rising Minnaert water bubbles (phase-integrated frequency chirp). */
    fun stampBubbles(buf: FloatArray, bubbles: Array<BubbleEvent>) {
        val len = buf.size
        for (b in bubbles) {
            val startIdx = (b.timeSec * SR).toInt()
            if (startIdx >= len) continue
            val maxDur = (5.0f / b.decay.coerceAtLeast(12f)).coerceAtMost(0.11f)
            val endIdx = minOf(len, startIdx + (maxDur * SR).toInt().coerceAtLeast(24))
            val attack = (SR * 0.0025f).toInt().coerceAtLeast(2)
            var phase = 0f
            for (i in max(0, startIdx) until endIdx) {
                val n = i - startIdx
                val dt = n / SR
                val f = (b.startHz + b.glideHzPerSec * dt).coerceAtMost(4800f)
                phase += TWO_PI * f / SR
                val env = exp(-dt * b.decay) * if (n < attack) n.toFloat() / attack else 1f
                val body = sin(phase) + 0.16f * sin(phase * 2.02f)
                buf[i] += body * env * b.gain
            }
        }
    }

    /**
     * Generates a physically damped Karplus-Strong wooden/structural strike burst.
     * Ideal for hollow oak planks, door knocks, chest lids, wooden UI taps, and workbench thumps.
     */
    fun stampKarplusKnock(
        buf: FloatArray,
        startSec: Float,
        freqHz: Float,
        durationSec: Float,
        damping: Float,
        gain: Float,
        brightness: Float,
        rng: Random
    ) {
        val startIdx = (startSec * SR).toInt()
        val endIdx = minOf(buf.size, startIdx + (durationSec * SR).toInt())
        if (startIdx >= buf.size || endIdx <= startIdx) return
        val period = (SR / freqHz.coerceIn(55f, 1800f)).toInt().coerceIn(8, 1024)
        val line = FloatArray(period)
        var prevExc = 0f
        val smooth = brightness.coerceIn(0.1f, 0.98f)
        for (k in 0 until period) {
            val raw = rng.nextFloat() * 2f - 1f
            prevExc += smooth * (raw - prevExc)
            line[k] = prevExc
        }
        var idx = 0
        var prev = 0f
        val fb = damping.coerceIn(0.86f, 0.995f)
        for (i in max(0, startIdx) until endIdx) {
            val cur = line[idx]
            val filtered = (cur + prev) * 0.5f * fb
            prev = cur
            line[idx] = filtered
            idx++
            if (idx >= period) idx = 0
            buf[i] += cur * gain
        }
    }

    /**
     * Applies multi-tap early reflections plus a gently damped comb tail for believable acoustic space.
     */
    fun applyAcousticSpace(buf: FloatArray, preset: SpacePreset, mixOverride: Float = preset.mix) {
        if (mixOverride <= 0.002f || buf.isEmpty()) return
        val len = buf.size
        val early = FloatArray(len)
        val delays = IntArray(preset.tapMs.size) { (SR * preset.tapMs[it] / 1000f).toInt().coerceAtLeast(1) }
        val gains = preset.tapGains
        var lp = 0f
        for (i in 0 until len) {
            var sum = 0f
            for (t in delays.indices) {
                val idx = i - delays[t]
                if (idx >= 0) sum += buf[idx] * gains[t]
            }
            lp += preset.damping * (sum - lp)
            early[i] = lp
        }

        if (preset.combMs > 1f && preset.combFeedback > 0.01f) {
            val combLen = (SR * preset.combMs / 1000f).toInt().coerceAtLeast(16)
            val comb = FloatArray(combLen)
            var cIdx = 0
            var cLp = 0f
            val fb = preset.combFeedback
            for (i in 0 until len) {
                val delayed = comb[cIdx]
                cLp += (preset.damping * 0.85f) * (delayed - cLp)
                comb[cIdx] = early[i] * 0.55f + cLp * fb
                cIdx++
                if (cIdx >= combLen) cIdx = 0
                buf[i] += (early[i] * 0.72f + cLp * 0.45f) * mixOverride
            }
        } else {
            for (i in 0 until len) {
                buf[i] += early[i] * mixOverride
            }
        }
    }

    /**
     * Studio mastering stage:
     * 1) DC-blocking high-pass filter (~22 Hz) so triggers never pop
     * 2) Peak-and-RMS-aware dynamic headroom scaling (preserves natural transient punch)
     * 3) Gentle transparent soft-knee limiter
     * 4) Smooth raised-cosine edge fades
     */
    fun masterToPcm16(
        raw: FloatArray,
        targetPeak: Float = 0.88f,
        fadeInMs: Float = 1.6f,
        fadeOutMs: Float = 14f,
        saturationDrive: Float = 1.08f
    ): ShortArray {
        val len = raw.size
        if (len == 0) return ShortArray(0)

        // 1. DC blocker (y[n] = x[n] - x[n-1] + R * y[n-1])
        val dcR = 0.9968f
        var xPrev = 0f
        var yPrev = 0f
        var peak = 0f
        var sumSq = 0.0
        for (i in 0 until len) {
            val x = raw[i]
            val y = if (x.isFinite()) (x - xPrev + dcR * yPrev) else 0f
            xPrev = if (x.isFinite()) x else 0f
            yPrev = y
            raw[i] = y
            val a = abs(y)
            if (a > peak) peak = a
            sumSq += (y * y).toDouble()
        }

        if (peak < 1e-5f) return ShortArray(len)

        // 2. Balance peak headroom with subtle RMS lift so quiet textures stay rich
        val rms = sqrt(sumSq / len.toDouble()).toFloat()
        val desiredGain = minOf(
            targetPeak * 1.18f / peak,
            if (rms > 1e-4f) 0.28f / rms else 1.5f
        ).coerceIn(0.18f, 3.2f)

        val normDrive = saturationDrive.coerceIn(0.8f, 1.8f)
        val tanhNorm = tanh(normDrive.toDouble()).toFloat().coerceAtLeast(0.5f)
        val fadeIn = (SR * fadeInMs / 1000f).toInt().coerceIn(1, len / 4 + 1)
        val fadeOut = (SR * fadeOutMs / 1000f).toInt().coerceIn(1, len / 2 + 1)

        val out = ShortArray(len)
        for (i in 0 until len) {
            val driven = raw[i] * desiredGain * normDrive
            var s = tanh(driven.toDouble()).toFloat() / tanhNorm
            if (i < fadeIn) {
                val u = i.toFloat() / fadeIn
                s *= 0.5f - 0.5f * cos(PI.toFloat() * u)
            }
            if (i >= len - fadeOut) {
                val u = (len - 1 - i).toFloat() / fadeOut
                s *= 0.5f - 0.5f * cos(PI.toFloat() * u.coerceIn(0f, 1f))
            }
            out[i] = (s.coerceIn(-0.985f, 0.985f) * 32400f).toInt().toShort()
        }
        return out
    }

    /** Encodes mono 16-bit PCM samples as a canonical RIFF/WAVE byte array. */
    fun buildWavBytes(samples: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataSize = samples.size * 2
        val bytes = ByteArray(44 + dataSize)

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
        writeShortLE(20, 1) // Linear PCM
        writeShortLE(22, 1) // Mono (3D stereo panning handled per voice by SoundPool)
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

    /** Utility: allocate a float buffer, populate sample-by-sample, apply space & master. */
    inline fun renderBuffer(
        durationSec: Float,
        space: SpacePreset,
        mixOverride: Float = space.mix,
        targetPeak: Float = 0.88f,
        saturationDrive: Float = 1.08f,
        noise: OrganicNoise,
        postStamp: (FloatArray) -> Unit = {},
        gen: (t: Float, idx: Int, pink: Float, brown: Float, violet: Float) -> Float
    ): ShortArray {
        val count = (SR * durationSec).toInt().coerceAtLeast(220)
        val buf = FloatArray(count)
        for (i in 0 until count) {
            val t = i / SR
            buf[i] = gen(t, i, noise.nextPink(), noise.nextBrown(), noise.nextViolet())
        }
        postStamp(buf)
        applyAcousticSpace(buf, space, mixOverride)
        return masterToPcm16(buf, targetPeak = targetPeak, saturationDrive = saturationDrive)
    }

    /** Utility: phase-safe smooth triangle/sawtooth glottal waveform for organic vocals & creaks. */
    fun glottalPulse(phase01: Float): Float {
        val p = phase01 - kotlin.math.floor(phase01)
        return when {
            p < 0.42f -> {
                val u = p / 0.42f
                0.5f * (1f - cos(PI.toFloat() * u)) * 2f - 0.6f
            }
            p < 0.58f -> {
                val u = (p - 0.42f) / 0.16f
                1.4f * cos(PI.toFloat() * 0.5f * u) - 0.6f
            }
            else -> -0.6f + 0.12f * ((p - 0.58f) / 0.42f)
        }
    }

    /** Utility: stick-slip friction impulse curve for realistic wood/iron hinge creaks. */
    fun stickSlipWave(phase01: Float): Float {
        val p = phase01 - kotlin.math.floor(phase01)
        return if (p < 0.18f) {
            (p / 0.18f) * 1.4f - 0.3f
        } else {
            val u = (p - 0.18f) / 0.82f
            (1.1f * exp(-u * 5.2f) - 0.3f)
        }
    }
}
