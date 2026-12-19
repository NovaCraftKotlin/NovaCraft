package com.example.game.engine

import com.example.game.engine.GameSoundDsp.Biquad
import com.example.game.engine.GameSoundDsp.OrganicNoise
import com.example.game.engine.GameSoundDsp.SR
import com.example.game.engine.GameSoundDsp.SpacePreset
import com.example.game.engine.GameSoundDsp.TWO_PI
import com.example.game.engine.GameSoundDsp.buildBubbles
import com.example.game.engine.GameSoundDsp.buildImpacts
import com.example.game.engine.GameSoundDsp.renderBuffer
import com.example.game.engine.GameSoundDsp.stampBubbles
import com.example.game.engine.GameSoundDsp.stampGlassShards
import com.example.game.engine.GameSoundDsp.stampImpacts
import com.example.game.engine.GameSoundDsp.stampKarplusKnock
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Physical Foley synthesizers for terrain footsteps, water, player movement,
 * mining impacts, block breaking, and block placement (every sound has its own unique recipe).
 */
internal object GameSoundWorldSynth {

    fun synthesize(sound: GameSound, r: Random, p: Float): ShortArray? {
        val noise = OrganicNoise(r)
        val f1 = Biquad()
        val f2 = Biquad()
        val f3 = Biquad()
        val lp = Biquad()
        val hp = Biquad()

        // Per-variant timing micro-jitter so footsteps and breaks never sound copy-pasted
        val heelToeGap = 0.058f + r.nextFloat() * 0.022f
        val toneTilt = 0.92f + r.nextFloat() * 0.16f

        return when (sound) {
            GameSound.STEP_GRASS -> {
                val blades = buildImpacts(r, 12, 0.004f, 0.18f, 1900f, 5400f, 55f, 120f, 0.06f, 0.16f, 1.8f, 3.6f, noiseMix = 0.92f, frontWeighted = false)
                renderBuffer(0.24f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.10f, noise = noise, postStamp = {
                    stampImpacts(it, blades, r, inharmonicRatio = 1.93f)
                }) { t, _, pink, brown, violet ->
                    val heel = exp(-t * 28f)
                    val td = (t - heelToeGap).coerceAtLeast(0f)
                    val toe = if (t >= heelToeGap) exp(-td * 24f) * 0.80f else 0f
                    val turfComp = lp.lowpass(brown, 190f * p) * (heel * 1.15f + toe * 0.72f)
                    val phase = (TWO_PI * 76f * p * t)
                    val weight = sin(phase) * exp(-t * 36f) * 0.30f
                    val bladeBrush = f1.bandpass(pink, 1750f * toneTilt, 1.15f) * 1.30f +
                        f2.bandpass(violet, 4200f * toneTilt, 1.35f) * 0.72f
                    val scuff = f3.bandpass(pink, 2900f * toneTilt, 1.5f) * toe * 0.65f
                    turfComp + weight + bladeBrush * (heel * 0.78f + toe) + scuff
                }
            }

            GameSound.STEP_DIRT -> {
                val clods = buildImpacts(r, 9, 0.008f, 0.15f, 380f, 1750f, 44f, 92f, 0.08f, 0.22f, 2.0f, 4.4f, noiseMix = 0.85f)
                renderBuffer(0.22f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.11f, noise = noise, postStamp = {
                    stampImpacts(it, clods, r, inharmonicRatio = 2.18f)
                }) { t, _, pink, brown, violet ->
                    val heel = exp(-t * 30f)
                    val td = (t - heelToeGap * 0.94f).coerceAtLeast(0f)
                    val toe = if (t >= heelToeGap * 0.94f) exp(-td * 28f) * 0.66f else 0f
                    val soil = lp.lowpass(brown, 250f * p) * (heel * 1.25f + toe * 0.68f)
                    val thud = sin(TWO_PI * (96f * p - t * 140f).coerceAtLeast(42f) * t) * heel * 0.36f
                    val grit = f1.bandpass(pink, 680f * toneTilt, 1.25f) * 1.20f +
                        f2.bandpass(pink, 1580f * toneTilt, 1.5f) * 0.68f +
                        f3.bandpass(violet, 3400f * toneTilt, 1.4f) * 0.32f
                    soil + thud + grit * (heel + toe * 0.85f)
                }
            }

            GameSound.STEP_STONE -> {
                val grit = buildImpacts(r, 9, 0.006f, 0.12f, 1600f, 5400f, 70f, 155f, 0.08f, 0.21f, 3.2f, 6.8f, noiseMix = 0.88f)
                renderBuffer(0.21f, SpacePreset.STONE_CHAMBER, mixOverride = 0.19f, noise = noise, postStamp = {
                    stampImpacts(it, grit, r, inharmonicRatio = 2.63f)
                    stampKarplusKnock(it, 0.0f, 310f * p, 0.055f, 0.90f, 0.42f, 0.78f, r)
                }) { t, _, pink, brown, violet ->
                    val heel = exp(-t * 38f)
                    val heelTap = f1.bandpass(pink, 1180f * p, 2.2f) * 1.35f * heel +
                        f2.bandpass(violet, 3100f * p, 2.4f) * 0.78f * exp(-t * 52f) +
                        lp.lowpass(brown, 260f) * exp(-t * 32f) * 0.62f
                    val td = (t - heelToeGap * 0.88f).coerceAtLeast(0f)
                    val toeSlide = if (t >= heelToeGap * 0.88f) {
                        (f3.bandpass(pink, 2100f * toneTilt, 1.8f) * 0.78f +
                            violet * 0.16f) * exp(-td * 44f)
                    } else 0f
                    val bootClick = if (t < 0.004f) noise.nextWhite() * (1f - t / 0.004f) * 0.42f else 0f
                    heelTap + toeSlide + bootClick
                }
            }

            GameSound.STEP_WOOD -> {
                val creakFreq = (135f + r.nextFloat() * 45f) * p
                val hasCreak = r.nextFloat() < 0.65f
                val plankGap = heelToeGap * 0.96f
                renderBuffer(0.24f, SpacePreset.WOOD_ROOM, mixOverride = 0.22f, noise = noise, postStamp = {
                    // Authentic hollow oak board heel-knock + lighter toe settle
                    stampKarplusKnock(it, 0.0f, 168f * p, 0.11f, 0.955f, 0.82f, 0.48f, r)
                    stampKarplusKnock(it, 0.004f, 348f * toneTilt, 0.075f, 0.93f, 0.38f, 0.64f, r)
                    stampKarplusKnock(it, plankGap, 206f * p, 0.085f, 0.945f, 0.46f, 0.52f, r)
                }) { t, _, pink, brown, _ ->
                    val heel = exp(-t * 26f)
                    val body = f1.bandpass(pink, 420f * toneTilt, 2.8f) * 0.92f * heel +
                        lp.lowpass(brown, 210f * p) * exp(-t * 20f) * 0.80f
                    val scuff = f2.bandpass(pink, 1750f * toneTilt, 1.6f) * exp(-t * 48f) * 0.36f
                    val flex = if (hasCreak && t > 0.015f) {
                        val cEnv = sin(((t - 0.015f) / 0.15f).coerceIn(0f, 1f) * PI.toFloat()) * exp(-t * 14f)
                        f3.bandpass(GameSoundDsp.stickSlipWave(t * creakFreq) * 0.14f, 680f * toneTilt, 3.0f) * cEnv
                    } else 0f
                    body + scuff + flex
                }
            }

            GameSound.STEP_SAND -> {
                val silica = buildImpacts(r, 26, 0.0f, 0.21f, 2400f, 7600f, 65f, 160f, 0.04f, 0.12f, 1.4f, 3.0f, noiseMix = 0.96f, frontWeighted = false)
                renderBuffer(0.27f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.08f, noise = noise, postStamp = {
                    stampImpacts(it, silica, r, inharmonicRatio = 1.77f)
                }) { t, _, pink, brown, violet ->
                    val u = (t / 0.25f).coerceIn(0f, 1f)
                    val swell = sin(PI.toFloat() * u).toDouble().pow(1.15).toFloat() * exp(-t * 6.5f)
                    val td = (t - heelToeGap).coerceAtLeast(0f)
                    val toeShift = if (t >= heelToeGap) exp(-td * 16f) * 0.72f else 0f
                    val hiss = f1.bandpass(violet, 4100f * toneTilt, 1.0f) * 0.95f +
                        f2.bandpass(pink, 2350f * toneTilt, 1.1f) * 1.10f +
                        f3.bandpass(violet, 6800f * toneTilt, 1.3f) * 0.42f
                    val softSink = lp.lowpass(brown, 165f * p) * exp(-t * 18f) * 0.75f
                    hiss * (swell * 0.95f + toeShift * 0.65f) + softSink
                }
            }

            GameSound.STEP_GLASS -> {
                val microTaps = buildImpacts(r, 4, 0.0f, 0.09f, 2100f, 5200f, 45f, 95f, 0.05f, 0.14f, 6.0f, 10f, noiseMix = 0.35f)
                renderBuffer(0.22f, SpacePreset.STONE_CHAMBER, mixOverride = 0.26f, noise = noise, postStamp = {
                    stampGlassShards(it, microTaps, r)
                    stampKarplusKnock(it, 0.0f, 1480f * p, 0.04f, 0.91f, 0.26f, 0.92f, r)
                }) { t, _, pink, _, violet ->
                    val env = exp(-t * 28f)
                    val tap = f1.bandpass(pink, 2600f * p, 3.6f) * 0.90f * env +
                        f2.bandpass(violet, 5400f * p, 3.8f) * 0.62f * exp(-t * 42f)
                    val td = (t - heelToeGap * 0.85f).coerceAtLeast(0f)
                    val toe = if (t >= heelToeGap * 0.85f) f3.bandpass(violet, 3800f * toneTilt, 4.2f) * exp(-td * 48f) * 0.42f else 0f
                    tap + toe
                }
            }

            GameSound.WADE_WATER -> {
                val bubbles = buildBubbles(r, 10, 0.015f, 0.28f, 340f, 1080f, 22f, 46f, 0.09f, 0.22f)
                val sloshPhase = r.nextFloat() * TWO_PI
                renderBuffer(0.38f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.20f, noise = noise, postStamp = {
                    stampBubbles(it, bubbles)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 6.8f) * (1f - exp(-t * 55f))
                    val sweep = 660f * p + sin(TWO_PI * 4.4f * t + sloshPhase) * 290f
                    val slosh = f1.bandpass(pink, sweep, 0.95f) * 1.15f +
                        f2.bandpass(violet, 2600f * toneTilt, 1.1f) * 0.52f
                    val wake = lp.lowpass(brown, 240f) * 0.72f
                    (slosh + wake) * env
                }
            }

            GameSound.WATER_SPLASH -> {
                val bubbles = buildBubbles(r, 20, 0.03f, 0.52f, 280f, 1380f, 16f, 44f, 0.08f, 0.22f)
                renderBuffer(0.68f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.28f, noise = noise, postStamp = {
                    stampBubbles(it, bubbles)
                }) { t, _, pink, brown, violet ->
                    // 1) Initial cavity plunge thump
                    val plunge = sin(TWO_PI * (142f * p - t * 190f).coerceAtLeast(44f) * t) * exp(-t * 10.5f) * 0.58f +
                        lp.lowpass(brown, 260f) * exp(-t * 5.2f) * 1.05f
                    // 2) Rising splash curtain & airy spray mist
                    val sprayAttack = 1f - exp(-t * 85f)
                    val spray = (f1.bandpass(pink, 1080f * toneTilt, 0.85f) * 1.12f +
                        f2.bandpass(violet, 3200f * toneTilt, 1.05f) * 0.88f +
                        f3.bandpass(violet, 6200f * toneTilt, 1.2f) * 0.44f) * exp(-t * 4.8f) * sprayAttack
                    // 3) Secondary crown fall-back
                    val dt2 = (t - 0.14f).coerceAtLeast(0f)
                    val fallback = if (t >= 0.14f) {
                        hp.highpass(pink, 900f) * exp(-dt2 * 7.5f) * 0.34f
                    } else 0f
                    plunge + spray + fallback
                }
            }

            GameSound.MINE_HIT -> {
                val chips = buildImpacts(r, 5, 0.005f, 0.075f, 1350f, 4200f, 65f, 135f, 0.10f, 0.24f, 2.8f, 6.2f, noiseMix = 0.82f)
                renderBuffer(0.14f, SpacePreset.STONE_CHAMBER, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampImpacts(it, chips, r, inharmonicRatio = 2.57f)
                    stampKarplusKnock(it, 0.0f, 420f * p, 0.045f, 0.90f, 0.56f, 0.82f, r)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 36f)
                    val pickImpact = if (t < 0.003f) noise.nextWhite() * (1f - t / 0.003f) * 0.85f else 0f
                    val crack = f1.bandpass(pink, 1450f * toneTilt, 2.2f) * 1.15f +
                        f2.bandpass(violet, 3600f * toneTilt, 2.8f) * 0.58f +
                        lp.lowpass(brown, 260f) * 0.65f
                    pickImpact + crack * env
                }
            }

            GameSound.AIR_SWING -> {
                val dur = 0.19f + r.nextFloat() * 0.03f
                renderBuffer(dur, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.10f, noise = noise) { t, _, pink, _, violet ->
                    val u = (t / dur).coerceIn(0f, 1f)
                    val env = sin(PI.toFloat() * u).toDouble().pow(1.65).toFloat()
                    val freq = 310f * p + sin(PI.toFloat() * u) * 1380f
                    val armAir = f1.bandpass(pink, freq, 1.55f) * 1.55f
                    val tipWhistle = f2.bandpass(violet, freq * 2.15f, 2.1f) * 0.42f * env
                    (armAir + tipWhistle) * env
                }
            }

            GameSound.JUMP -> {
                renderBuffer(0.18f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.08f, noise = noise) { t, _, pink, brown, violet ->
                    val pushEnv = exp(-t * 20f)
                    val push = lp.lowpass(brown, 210f * p) * pushEnv * 0.90f
                    val cloth = (f1.bandpass(pink, 780f * toneTilt, 1.3f) * 0.82f +
                        f2.bandpass(violet, 2650f * toneTilt, 1.4f) * 0.36f) * sin((t / 0.16f).coerceIn(0f, 1f) * PI.toFloat()) * exp(-t * 9f)
                    val lift = f3.bandpass(pink, 280f * p + t * 900f, 2.0f) * exp(-t * 22f) * 0.55f
                    push + cloth + lift
                }
            }

            GameSound.LAND -> {
                val grit = buildImpacts(r, 8, 0.01f, 0.16f, 480f, 2400f, 46f, 105f, 0.09f, 0.24f, 2.0f, 4.8f, noiseMix = 0.86f)
                renderBuffer(0.28f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.18f, noise = noise, postStamp = {
                    stampImpacts(it, grit, r, inharmonicRatio = 2.31f)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 17f)
                    // Heavy knee-compression sub thud + double-foot slap + dust scatter
                    val sub = sin(TWO_PI * (92f * p - t * 240f).coerceAtLeast(36f) * t) * exp(-t * 18f) * 0.72f +
                        lp.lowpass(brown, 185f) * env * 1.25f
                    val slap = f1.bandpass(pink, 560f * toneTilt, 1.4f) * 0.92f * exp(-t * 26f)
                    val dust = f2.bandpass(violet, 2800f * toneTilt, 1.2f) * 0.36f * exp(-t * 11f)
                    sub + slap + dust
                }
            }

            GameSound.BREAK_GRASS -> {
                val stems = buildImpacts(r, 15, 0.005f, 0.24f, 1300f, 4800f, 42f, 98f, 0.09f, 0.22f, 1.8f, 3.8f, noiseMix = 0.92f)
                renderBuffer(0.32f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.14f, noise = noise, postStamp = {
                    stampImpacts(it, stems, r, inharmonicRatio = 1.98f)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 12.5f)
                    val rip = (f1.bandpass(pink, 1450f * toneTilt, 1.05f) * 1.25f +
                        f2.bandpass(violet, 3850f * toneTilt, 1.25f) * 0.92f) * (0.72f + 0.28f * sin(TWO_PI * 31f * t))
                    val turfTear = lp.lowpass(brown, 230f * p) * exp(-t * 19f) * 0.85f
                    val rootPop = sin(TWO_PI * (145f * p - t * 240f).coerceAtLeast(48f) * t) * exp(-t * 30f) * 0.42f
                    rip * env + turfTear + rootPop
                }
            }

            GameSound.BREAK_DIRT -> {
                val clods = buildImpacts(r, 14, 0.012f, 0.27f, 290f, 1850f, 34f, 82f, 0.11f, 0.26f, 2.0f, 4.6f, noiseMix = 0.86f, pitchDrop = -240f)
                renderBuffer(0.35f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.15f, noise = noise, postStamp = {
                    stampImpacts(it, clods, r, inharmonicRatio = 2.15f)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 13f)
                    val crumble = f1.bandpass(pink, 620f * toneTilt, 1.15f) * 1.32f +
                        f2.bandpass(pink, 1520f * toneTilt, 1.45f) * 0.72f +
                        f3.bandpass(violet, 3100f * toneTilt, 1.4f) * 0.30f
                    val earthDrop = lp.lowpass(brown, 210f * p) * exp(-t * 11f) * 1.15f
                    val hollowPop = sin(TWO_PI * (118f * p - t * 210f).coerceAtLeast(44f) * t) * exp(-t * 24f) * 0.46f
                    crumble * env + earthDrop + hollowPop
                }
            }

            GameSound.BREAK_STONE -> {
                val pebbles = buildImpacts(r, 18, 0.015f, 0.34f, 760f, 4200f, 38f, 108f, 0.08f, 0.26f, 3.0f, 7.2f, noiseMix = 0.84f)
                renderBuffer(0.42f, SpacePreset.STONE_CHAMBER, mixOverride = 0.28f, noise = noise, postStamp = {
                    stampImpacts(it, pebbles, r, inharmonicRatio = 2.68f)
                    stampKarplusKnock(it, 0.0f, 388f * p, 0.08f, 0.91f, 0.65f, 0.80f, r)
                    stampKarplusKnock(it, 0.018f, 642f * toneTilt, 0.06f, 0.89f, 0.42f, 0.85f, r)
                }) { t, _, pink, brown, violet ->
                    val snap = if (t < 0.005f) noise.nextWhite() * (1f - t / 0.005f) * 1.0f else 0f
                    val env = exp(-t * 14f)
                    val crack = f1.bandpass(pink, 1480f * toneTilt, 2.0f) * 1.25f +
                        f2.bandpass(violet, 3800f * toneTilt, 2.1f) * 0.86f
                    val rubble = lp.lowpass(brown, 290f * p) * exp(-t * 12f) * 1.10f +
                        f3.bandpass(pink, 580f * p, 1.5f) * env * 0.78f
                    snap + crack * env + rubble
                }
            }

            GameSound.BREAK_WOOD -> {
                val splinters = buildImpacts(r, 13, 0.010f, 0.26f, 520f, 2900f, 40f, 92f, 0.10f, 0.25f, 2.6f, 5.8f, noiseMix = 0.78f)
                renderBuffer(0.36f, SpacePreset.WOOD_ROOM, mixOverride = 0.24f, noise = noise, postStamp = {
                    stampImpacts(it, splinters, r, inharmonicRatio = 2.38f)
                    stampKarplusKnock(it, 0.0f, 212f * p, 0.14f, 0.955f, 0.88f, 0.54f, r)
                    stampKarplusKnock(it, 0.022f, 468f * toneTilt, 0.09f, 0.93f, 0.48f, 0.68f, r)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 13f)
                    // Sharp fibrous wood tear + dry snap
                    val tear = (f1.bandpass(pink, 980f * toneTilt, 2.0f) * 1.25f +
                        f2.bandpass(violet, 2650f * toneTilt, 2.2f) * 0.65f) * env
                    val crack = if (t < 0.006f) noise.nextWhite() * (1f - t / 0.006f) * 0.78f else 0f
                    val body = lp.lowpass(brown, 260f * p) * exp(-t * 14f) * 0.88f
                    tear + crack + body
                }
            }

            GameSound.BREAK_SAND -> {
                val cascade = buildImpacts(r, 32, 0.0f, 0.32f, 2100f, 7800f, 48f, 130f, 0.05f, 0.15f, 1.3f, 2.9f, noiseMix = 0.96f, frontWeighted = false)
                renderBuffer(0.38f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.10f, noise = noise, postStamp = {
                    stampImpacts(it, cascade, r, inharmonicRatio = 1.72f)
                }) { t, _, pink, brown, violet ->
                    val env = exp(-t * 8.5f) * (1f - exp(-t * 95f))
                    val pour = f1.bandpass(violet, 4200f * toneTilt, 0.95f) * 1.05f +
                        f2.bandpass(pink, 2500f * toneTilt, 1.1f) * 1.15f +
                        f3.bandpass(violet, 7000f * toneTilt, 1.2f) * 0.45f
                    val drop = lp.lowpass(brown, 180f) * exp(-t * 16f) * 0.52f
                    pour * env + drop
                }
            }

            GameSound.BREAK_GLASS -> {
                val shards = buildImpacts(r, 20, 0.004f, 0.48f, 1800f, 7600f, 14f, 42f, 0.09f, 0.28f, 7f, 14f, noiseMix = 0.2f, frontWeighted = true)
                renderBuffer(0.62f, SpacePreset.STONE_CHAMBER, mixOverride = 0.32f, noise = noise, postStamp = {
                    stampGlassShards(it, shards, r)
                }) { t, _, pink, _, violet ->
                    // Initial high-energy pane rupture + glittering crystal spray
                    val burst = hp.highpass(violet, 1800f) * exp(-t * 18f) * 1.15f
                    val crash = f1.bandpass(pink, 4600f * toneTilt, 2.2f) * exp(-t * 9.5f) * 0.90f +
                        f2.bandpass(violet, 8200f * toneTilt, 1.8f) * exp(-t * 14f) * 0.65f
                    val impactThump = if (t < 0.012f) sin(TWO_PI * 190f * t) * exp(-t * 180f) * 0.35f else 0f
                    burst + crash + impactThump
                }
            }

            GameSound.BREAK_LEAVES -> {
                val twigs = buildImpacts(r, 16, 0.0f, 0.27f, 1250f, 5600f, 44f, 105f, 0.08f, 0.24f, 1.6f, 3.8f, noiseMix = 0.90f, frontWeighted = false)
                val flutterHz = 20f + r.nextFloat() * 8f
                renderBuffer(0.36f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampImpacts(it, twigs, r, inharmonicRatio = 2.08f)
                    stampKarplusKnock(it, 0.012f, 390f * p, 0.045f, 0.89f, 0.30f, 0.72f, r)
                }) { t, _, pink, _, violet ->
                    val flutter = 0.72f + 0.28f * sin(TWO_PI * flutterHz * t)
                    val env = exp(-t * 9.5f) * flutter
                    val foliage = f1.bandpass(pink, 2100f * toneTilt, 1.05f) * 1.32f +
                        f2.bandpass(violet, 4800f * toneTilt, 1.25f) * 0.95f
                    foliage * env
                }
            }

            GameSound.PLACE_GRASS -> {
                // Distinct heavy damp turf seating thud (no heel-toe roll like STEP_DIRT)
                val turfSettle = buildImpacts(r, 6, 0.008f, 0.11f, 550f, 2400f, 58f, 110f, 0.07f, 0.18f, 1.8f, 3.5f, noiseMix = 0.90f)
                renderBuffer(0.19f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.12f, noise = noise, postStamp = {
                    stampImpacts(it, turfSettle, r)
                }) { t, _, pink, brown, violet ->
                    val seat = exp(-t * 24f)
                    val sub = sin(TWO_PI * (126f * p - t * 280f).coerceAtLeast(48f) * t) * seat * 0.68f +
                        lp.lowpass(brown, 240f * p) * seat * 1.10f
                    val turf = f1.bandpass(pink, 1180f * toneTilt, 1.2f) * 0.95f * exp(-t * 30f) +
                        f2.bandpass(violet, 3200f * toneTilt, 1.3f) * 0.48f * exp(-t * 38f)
                    sub + turf
                }
            }

            GameSound.PLACE_STONE -> {
                // Heavy dense masonry drop-and-seat knock (distinct from crisp boot step)
                val mortar = buildImpacts(r, 6, 0.01f, 0.10f, 1100f, 3600f, 65f, 130f, 0.08f, 0.22f, 3.2f, 6.4f, noiseMix = 0.85f)
                renderBuffer(0.20f, SpacePreset.STONE_CHAMBER, mixOverride = 0.22f, noise = noise, postStamp = {
                    stampImpacts(it, mortar, r, inharmonicRatio = 2.61f)
                    stampKarplusKnock(it, 0.0f, 224f * p, 0.075f, 0.91f, 0.78f, 0.72f, r)
                    stampKarplusKnock(it, 0.028f, 340f * toneTilt, 0.045f, 0.89f, 0.28f, 0.78f, r)
                }) { t, _, pink, brown, _ ->
                    val seat = sin(TWO_PI * (132f * p - t * 210f).coerceAtLeast(52f) * t) * exp(-t * 26f) * 0.52f +
                        lp.lowpass(brown, 280f * p) * exp(-t * 24f) * 1.05f
                    val mineral = f1.bandpass(pink, 1080f * toneTilt, 2.2f) * exp(-t * 36f) * 0.95f
                    seat + mineral
                }
            }

            GameSound.PLACE_WOOD -> {
                // Dense timber drop + hollow settle bounce (distinct from STEP_WOOD heel-toe roll)
                renderBuffer(0.21f, SpacePreset.WOOD_ROOM, mixOverride = 0.24f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 152f * p, 0.13f, 0.96f, 0.95f, 0.56f, r)
                    stampKarplusKnock(it, 0.005f, 312f * toneTilt, 0.08f, 0.935f, 0.50f, 0.68f, r)
                    stampKarplusKnock(it, 0.036f, 198f * p, 0.06f, 0.92f, 0.30f, 0.50f, r)
                }) { t, _, pink, brown, _ ->
                    val thud = lp.lowpass(brown, 220f * p) * exp(-t * 20f) * 1.08f
                    val knock = f1.bandpass(pink, 520f * toneTilt, 2.4f) * exp(-t * 30f) * 0.78f
                    thud + knock
                }
            }

            GameSound.PLACE_SAND -> {
                // Compacting soft dump of dry sand (distinct from sliding footstep)
                val grains = buildImpacts(r, 18, 0.0f, 0.16f, 2200f, 6800f, 65f, 140f, 0.05f, 0.15f, 1.4f, 3.0f, noiseMix = 0.96f)
                renderBuffer(0.21f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.08f, noise = noise, postStamp = {
                    stampImpacts(it, grains, r, inharmonicRatio = 1.74f)
                }) { t, _, pink, brown, violet ->
                    val thump = lp.lowpass(brown, 170f * p) * exp(-t * 20f) * 0.95f
                    val hush = (f1.bandpass(pink, 2250f * toneTilt, 1.1f) * 0.95f +
                        f2.bandpass(violet, 4600f * toneTilt, 1.15f) * 0.72f) * exp(-t * 14f)
                    thump + hush
                }
            }

            GameSound.PLACE_DEFAULT -> {
                renderBuffer(0.18f, SpacePreset.WOOD_ROOM, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 192f * p, 0.085f, 0.935f, 0.68f, 0.62f, r)
                }) { t, _, pink, brown, _ ->
                    val env = exp(-t * 24f)
                    (lp.lowpass(brown, 230f * p) * 0.85f +
                        f1.bandpass(pink, 740f * toneTilt, 1.8f) * 0.72f) * env
                }
            }

            else -> null
        }
    }
}
