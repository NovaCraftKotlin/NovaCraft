package com.example.game.engine

import com.example.game.engine.GameSoundDsp.Biquad
import com.example.game.engine.GameSoundDsp.OrganicNoise
import com.example.game.engine.GameSoundDsp.SR
import com.example.game.engine.GameSoundDsp.SpacePreset
import com.example.game.engine.GameSoundDsp.TWO_PI
import com.example.game.engine.GameSoundDsp.buildBubbles
import com.example.game.engine.GameSoundDsp.buildImpacts
import com.example.game.engine.GameSoundDsp.glottalPulse
import com.example.game.engine.GameSoundDsp.renderBuffer
import com.example.game.engine.GameSoundDsp.stampBubbles
import com.example.game.engine.GameSoundDsp.stampImpacts
import com.example.game.engine.GameSoundDsp.stampKarplusKnock
import com.example.game.engine.GameSoundDsp.stickSlipWave
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Physical Foley synthesizers for doors, chests, redstone mechanisms, pistons,
 * fire/explosions, cow vocals, eating, items, crafting, smelting, and UI clicks.
 */
internal object GameSoundMechSynth {

    fun synthesize(sound: GameSound, r: Random, p: Float): ShortArray? {
        val noise = OrganicNoise(r)
        val f1 = Biquad()
        val f2 = Biquad()
        val f3 = Biquad()
        val f4 = Biquad()
        val lp = Biquad()
        val hp = Biquad()

        val toneTilt = 0.93f + r.nextFloat() * 0.14f

        return when (sound) {
            GameSound.DOOR_OPEN -> {
                var creakPhase = 0f
                val creakStart = 0.045f
                renderBuffer(0.42f, SpacePreset.WOOD_ROOM, mixOverride = 0.28f, noise = noise, postStamp = {
                    // Iron handle release click + frame hollow resonance
                    stampKarplusKnock(it, 0.0f, 1180f * p, 0.04f, 0.90f, 0.42f, 0.88f, r)
                    stampKarplusKnock(it, 0.025f, 184f * p, 0.11f, 0.945f, 0.40f, 0.48f, r)
                }) { t, _, pink, brown, violet ->
                    val latch = if (t < 0.055f) {
                        (f2.bandpass(violet, 2600f * toneTilt, 3.2f) * 0.65f +
                            sin(TWO_PI * 1080f * p * t) * 0.22f) * exp(-t * 58f)
                    } else 0f
                    // Stick-slip wooden hinge friction creak with organic speed wobble
                    val ct = (t - creakStart).coerceAtLeast(0f)
                    val creak = if (t >= creakStart && ct < 0.28f) {
                        val u = ct / 0.28f
                        val env = sin(PI.toFloat() * u) * exp(-ct * 3.8f)
                        val hz = (62f + u * 82f + sin(TWO_PI * 11f * ct) * 14f) * p
                        creakPhase += hz / SR
                        val raw = stickSlipWave(creakPhase) + noise.nextWhite() * 0.05f
                        (f1.bandpass(raw, 440f * toneTilt, 3.2f) * 1.15f +
                            f3.bandpass(raw, 960f * toneTilt, 4.0f) * 0.55f) * env
                    } else 0f
                    val airPush = lp.lowpass(brown, 220f) * exp(-t * 7.5f) * 0.42f +
                        f4.bandpass(pink, 520f * toneTilt, 1.3f) * exp(-t * 9f) * 0.34f
                    latch + creak + airPush
                }
            }

            GameSound.DOOR_CLOSE -> {
                var creakPhase = 0f
                val slamAt = 0.155f
                renderBuffer(0.40f, SpacePreset.WOOD_ROOM, mixOverride = 0.30f, noise = noise, postStamp = {
                    // Heavy solid oak slam + tiny secondary frame bounce
                    stampKarplusKnock(it, slamAt, 134f * p, 0.18f, 0.962f, 1.05f, 0.46f, r)
                    stampKarplusKnock(it, slamAt + 0.008f, 290f * toneTilt, 0.095f, 0.935f, 0.48f, 0.62f, r)
                    stampKarplusKnock(it, slamAt + 0.048f, 168f * p, 0.08f, 0.93f, 0.30f, 0.52f, r)
                    stampKarplusKnock(it, slamAt + 0.014f, 1320f * p, 0.04f, 0.89f, 0.34f, 0.86f, r)
                }) { t, _, pink, brown, violet ->
                    val swing = if (t < slamAt) {
                        val u = t / slamAt
                        val hz = (128f - u * 44f + sin(TWO_PI * 14f * t) * 10f) * p
                        creakPhase += hz / SR
                        val raw = stickSlipWave(creakPhase)
                        val cEnv = sin(PI.toFloat() * u) * 0.65f
                        f1.bandpass(raw, 410f * toneTilt, 3.0f) * cEnv +
                            f2.bandpass(pink, 620f, 1.4f) * u * 0.34f
                    } else 0f
                    val st = (t - slamAt).coerceAtLeast(0f)
                    val slamBody = if (t >= slamAt) {
                        sin(TWO_PI * (96f * p - st * 150f).coerceAtLeast(40f) * st) * exp(-st * 24f) * 0.68f +
                            lp.lowpass(brown, 220f * p) * exp(-st * 19f) * 1.15f +
                            f3.bandpass(violet, 2200f * toneTilt, 2.2f) * exp(-st * 48f) * 0.42f
                    } else 0f
                    swing + slamBody
                }
            }

            GameSound.CHEST_OPEN -> {
                var creakPhase = 0f
                renderBuffer(0.46f, SpacePreset.WOOD_ROOM, mixOverride = 0.28f, noise = noise, postStamp = {
                    // Brass clasp lift pop + hollow wooden box lid resonance
                    stampKarplusKnock(it, 0.0f, 1360f * p, 0.045f, 0.92f, 0.44f, 0.90f, r)
                    stampKarplusKnock(it, 0.045f, 162f * p, 0.14f, 0.955f, 0.50f, 0.44f, r)
                }) { t, _, pink, brown, violet ->
                    val clasp = if (t < 0.05f) {
                        f2.bandpass(violet, 2900f * p, 4.0f) * exp(-t * 52f) * 0.62f
                    } else 0f
                    val ct = (t - 0.04f).coerceAtLeast(0f)
                    val creak = if (t >= 0.04f && ct < 0.34f) {
                        val u = ct / 0.34f
                        val env = sin(PI.toFloat() * u) * exp(-ct * 3.4f)
                        val hz = (54f + u * 68f + sin(TWO_PI * 8.5f * ct) * 11f) * p
                        creakPhase += hz / SR
                        val raw = stickSlipWave(creakPhase) + noise.nextWhite() * 0.04f
                        (f1.bandpass(raw, 360f * toneTilt, 3.6f) * 1.25f +
                            f3.bandpass(raw, 780f * toneTilt, 3.8f) * 0.52f) * env
                    } else 0f
                    val cavity = lp.lowpass(brown, 195f * p) * exp(-t * 7.5f) * 0.62f +
                        f4.bandpass(pink, 240f * p, 2.2f) * exp(-t * 8.5f) * 0.40f
                    clasp + creak + cavity
                }
            }

            GameSound.CHEST_CLOSE -> {
                var creakPhase = 0f
                val lidHit = 0.15f
                renderBuffer(0.42f, SpacePreset.WOOD_ROOM, mixOverride = 0.30f, noise = noise, postStamp = {
                    // Heavy wooden lid thud + brass latch clack + double rim bounce
                    stampKarplusKnock(it, lidHit, 128f * p, 0.17f, 0.962f, 1.05f, 0.44f, r)
                    stampKarplusKnock(it, lidHit + 0.009f, 268f * toneTilt, 0.09f, 0.935f, 0.46f, 0.58f, r)
                    stampKarplusKnock(it, lidHit + 0.068f, 158f * p, 0.085f, 0.935f, 0.34f, 0.48f, r)
                    stampKarplusKnock(it, lidHit + 0.018f, 1480f * p, 0.04f, 0.90f, 0.32f, 0.88f, r)
                }) { t, _, pink, brown, violet ->
                    val dropCreak = if (t < lidHit) {
                        val u = t / lidHit
                        val hz = (118f - u * 46f + sin(TWO_PI * 13f * t) * 8f) * p
                        creakPhase += hz / SR
                        f1.bandpass(stickSlipWave(creakPhase), 390f * toneTilt, 3.2f) * sin(PI.toFloat() * u) * 0.62f +
                            f2.bandpass(pink, 480f, 1.4f) * u * 0.30f
                    } else 0f
                    val st = (t - lidHit).coerceAtLeast(0f)
                    val thud = if (t >= lidHit) {
                        sin(TWO_PI * (106f * p - st * 140f).coerceAtLeast(42f) * st) * exp(-st * 24f) * 0.64f +
                            lp.lowpass(brown, 210f * p) * exp(-st * 18f) * 1.18f +
                            f3.bandpass(violet, 2400f * toneTilt, 2.8f) * exp(-st * 55f) * 0.36f
                    } else 0f
                    dropCreak + thud
                }
            }

            GameSound.CLICK_LEVER -> {
                // Iron-and-wood mechanical toggle ratchet clunk
                renderBuffer(0.14f, SpacePreset.WOOD_ROOM, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 340f * p, 0.055f, 0.92f, 0.72f, 0.76f, r)
                    stampKarplusKnock(it, 0.028f, 520f * toneTilt, 0.045f, 0.90f, 0.56f, 0.84f, r)
                }) { t, _, pink, brown, violet ->
                    val s1 = (f1.bandpass(pink, 920f * p, 2.8f) * 1.05f +
                        f2.bandpass(violet, 2450f * toneTilt, 3.4f) * 0.62f) * exp(-t * 54f)
                    val dt2 = (t - 0.028f).coerceAtLeast(0f)
                    val s2 = if (t >= 0.028f) {
                        (lp.lowpass(brown, 280f * p) * 0.85f +
                            f3.bandpass(pink, 1420f * p, 2.6f) * 0.78f) * exp(-dt2 * 60f)
                    } else 0f
                    s1 + s2
                }
            }

            GameSound.CLICK_BUTTON -> {
                // Crisp dry stone button spring detent tick
                renderBuffer(0.105f, SpacePreset.STONE_CHAMBER, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 760f * p, 0.032f, 0.88f, 0.58f, 0.88f, r)
                    stampKarplusKnock(it, 0.022f, 620f * p, 0.028f, 0.88f, 0.36f, 0.85f, r)
                }) { t, _, pink, _, violet ->
                    val click = (f1.bandpass(pink, 1950f * p, 3.6f) * 1.05f +
                        f2.bandpass(violet, 4200f * toneTilt, 3.2f) * 0.68f) * exp(-t * 72f)
                    val dt2 = (t - 0.022f).coerceAtLeast(0f)
                    val release = if (t >= 0.022f) {
                        f3.bandpass(violet, 2800f * p, 3.0f) * exp(-dt2 * 82f) * 0.56f
                    } else 0f
                    click + release
                }
            }

            GameSound.PISTON_EXTEND -> {
                val stopAt = 0.175f
                renderBuffer(0.34f, SpacePreset.STONE_CHAMBER, mixOverride = 0.24f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 205f * p, 0.075f, 0.92f, 0.74f, 0.72f, r)
                    stampKarplusKnock(it, stopAt, 275f * p, 0.085f, 0.935f, 0.82f, 0.68f, r)
                }) { t, _, pink, brown, violet ->
                    val latch = f1.bandpass(pink, 1520f * p, 2.8f) * exp(-t * 44f) * 0.88f
                    val motorEnv = (1f - exp(-t * 60f)) * exp(-t * 7.2f)
                    val gearHz = (88f + t * 230f) * p
                    val gear = f2.bandpass(stickSlipWave(t * gearHz * 0.5f) * 0.48f, 360f * p, 2.2f) * motorEnv
                    val airHiss = (f3.bandpass(pink, 1280f + t * 1400f, 1.25f) * 0.82f +
                        f4.bandpass(violet, 4200f, 1.2f) * 0.48f) * exp(-t * 8.5f)
                    val rumble = lp.lowpass(brown, 210f * p) * motorEnv * 0.95f
                    val st = (t - stopAt).coerceAtLeast(0f)
                    val stop = if (t >= stopAt) {
                        sin(TWO_PI * 112f * p * st) * exp(-st * 36f) * 0.45f
                    } else 0f
                    latch + gear + airHiss + rumble + stop
                }
            }

            GameSound.PISTON_RETRACT -> {
                val lockAt = 0.165f
                renderBuffer(0.32f, SpacePreset.STONE_CHAMBER, mixOverride = 0.24f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 240f * p, 0.065f, 0.91f, 0.68f, 0.78f, r)
                    stampKarplusKnock(it, lockAt, 192f * p, 0.09f, 0.935f, 0.84f, 0.64f, r)
                }) { t, _, pink, brown, violet ->
                    val release = f1.bandpass(violet, 2200f * p, 2.6f) * exp(-t * 46f) * 0.72f
                    val suctionEnv = (1f - exp(-t * 50f)) * exp(-t * 8.0f)
                    val gearHz = (165f - t * 220f).coerceAtLeast(52f) * p
                    val gear = f2.bandpass(stickSlipWave(t * gearHz * 0.5f) * 0.44f, 310f * p, 2.3f) * suctionEnv
                    val suction = (f3.bandpass(pink, 1450f - t * 1200f, 1.4f) * 0.80f +
                        f4.bandpass(violet, 3200f - t * 1800f, 1.4f) * 0.38f) * exp(-t * 8.8f)
                    val body = lp.lowpass(brown, 195f * p) * suctionEnv * 0.92f
                    val lt = (t - lockAt).coerceAtLeast(0f)
                    val lock = if (t >= lockAt) {
                        sin(TWO_PI * 128f * p * lt) * exp(-lt * 38f) * 0.42f
                    } else 0f
                    release + gear + suction + body + lock
                }
            }

            GameSound.FLINT_SPARK -> {
                val sparks = buildImpacts(r, 12, 0.01f, 0.17f, 2600f, 8200f, 65f, 150f, 0.08f, 0.22f, 4.0f, 9.0f, noiseMix = 0.78f)
                renderBuffer(0.26f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.16f, noise = noise, postStamp = {
                    stampImpacts(it, sparks, r, inharmonicRatio = 2.71f)
                    stampKarplusKnock(it, 0.0f, 1680f * p, 0.045f, 0.91f, 0.34f, 0.94f, r)
                }) { t, _, pink, _, violet ->
                    val scrape = (f1.bandpass(violet, 4400f * toneTilt, 1.6f) * 1.15f +
                        f2.bandpass(pink, 2900f * toneTilt, 1.8f) * 0.85f) * exp(-t * 17f)
                    val ring = sin(TWO_PI * 2980f * p * t) * exp(-t * 28f) * 0.20f +
                        sin(TWO_PI * 4420f * p * t) * exp(-t * 38f) * 0.14f
                    val ignite = if (t > 0.06f) {
                        hp.highpass(pink, 800f) * exp(-(t - 0.06f) * 14f) * 0.28f
                    } else 0f
                    scrape + ring + ignite
                }
            }

            GameSound.TNT_FUSE -> {
                val spits = buildImpacts(r, 24, 0.0f, 0.68f, 1800f, 7600f, 52f, 125f, 0.07f, 0.20f, 2.0f, 4.8f, noiseMix = 0.92f, frontWeighted = false)
                renderBuffer(0.74f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.14f, noise = noise, postStamp = {
                    stampImpacts(it, spits, r, inharmonicRatio = 2.12f)
                }) { t, _, pink, brown, violet ->
                    val u = (t / 0.74f).coerceIn(0f, 1f)
                    val env = (0.45f + 0.55f * u) * exp(-t * 1.15f)
                    val sputter = 0.76f + 0.24f * sin(TWO_PI * 19f * t + noise.nextPink() * 2.5f)
                    val sizzle = f1.bandpass(violet, 3800f + u * 1600f, 1.15f) * 1.05f +
                        f2.bandpass(pink, 2400f + u * 900f, 1.25f) * 0.78f +
                        f3.bandpass(brown, 420f, 1.2f) * 0.30f
                    sizzle * env * sputter
                }
            }

            GameSound.TNT_EXPLODE -> {
                val debris = buildImpacts(r, 28, 0.08f, 1.15f, 240f, 2400f, 16f, 58f, 0.09f, 0.28f, 2.0f, 5.2f, noiseMix = 0.85f, pitchDrop = -180f, frontWeighted = true)
                renderBuffer(1.48f, SpacePreset.CANYON_OPEN, mixOverride = 0.42f, targetPeak = 0.95f, saturationDrive = 1.22f, noise = noise, postStamp = {
                    stampImpacts(it, debris, r, inharmonicRatio = 2.48f)
                }) { t, _, pink, brown, violet ->
                    // 1) Supersonic shockwave crack
                    val crack = (hp.highpass(violet, 1400f) * 1.25f + noise.nextWhite() * 0.35f) * exp(-t * 28f)
                    // 2) Chest-thumping sub pressure wave
                    val sub = sin(TWO_PI * (62f * p - t * 28f).coerceAtLeast(24f) * t) * exp(-t * 2.6f) * 0.92f
                    // 3) Evolving fireball roar with air-absorption lowpass sweep
                    val cutHz = (4200f * exp(-t * 3.4f)).coerceIn(135f, 4200f)
                    val blast = lp.lowpass(brown * 1.25f + pink * 0.85f, cutHz) * exp(-t * 2.15f) * 1.45f
                    // 4) Rolling canyon body rumble
                    val roar = f1.bandpass(pink, 260f * p, 0.85f) * exp(-t * 3.2f) * 0.95f +
                        f2.bandpass(pink, 840f * toneTilt, 1.0f) * exp(-t * 5.8f) * 0.62f
                    crack + sub + blast + roar
                }
            }

            GameSound.FURNACE_CRACKLE -> {
                val pops = buildImpacts(r, 8, 0.02f, 0.56f, 1500f, 5200f, 46f, 105f, 0.14f, 0.34f, 2.6f, 6.0f, noiseMix = 0.80f, frontWeighted = false)
                renderBuffer(0.64f, SpacePreset.STONE_CHAMBER, mixOverride = 0.22f, noise = noise, postStamp = {
                    stampImpacts(it, pops, r, inharmonicRatio = 2.32f)
                }) { t, _, pink, brown, violet ->
                    val warmDraft = lp.lowpass(brown, 185f) * 0.88f * exp(-t * 1.3f)
                    val emberHiss = (f1.bandpass(pink, 520f * toneTilt, 1.1f) * 0.45f +
                        f2.bandpass(violet, 3200f, 1.3f) * 0.22f) * (0.65f + 0.35f * sin(TWO_PI * 7.5f * t)) * exp(-t * 1.6f)
                    warmDraft + emberHiss
                }
            }

            GameSound.ITEM_PICKUP -> {
                // Crisp tactile soft pop (wooden marimba bubble, not a harsh synth blip)
                val b = buildBubbles(r, 1, 0.0f, 0.005f, 540f * p, 620f * p, 24f, 28f, 0.45f, 0.52f)
                renderBuffer(0.15f, SpacePreset.WOOD_ROOM, mixOverride = 0.14f, noise = noise, postStamp = {
                    stampBubbles(it, b)
                    stampKarplusKnock(it, 0.0f, 680f * p, 0.045f, 0.91f, 0.28f, 0.72f, r)
                }) { t, _, pink, _, _ ->
                    f1.bandpass(pink, 1850f * p, 1.8f) * exp(-t * 36f) * 0.38f
                }
            }

            GameSound.SPAWN_EGG -> {
                val drops = buildBubbles(r, 3, 0.0f, 0.08f, 380f * p, 720f * p, 18f, 28f, 0.24f, 0.34f)
                renderBuffer(0.32f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.22f, noise = noise, postStamp = {
                    stampBubbles(it, drops)
                    stampKarplusKnock(it, 0.0f, 410f * p, 0.07f, 0.93f, 0.34f, 0.78f, r)
                }) { t, _, pink, _, violet ->
                    val puff = (f1.bandpass(pink, 1650f * toneTilt, 1.3f) * 0.75f +
                        f2.bandpass(violet, 4200f * toneTilt, 1.4f) * 0.48f) * exp(-t * 20f)
                    val shimmer = sin(TWO_PI * 784f * p * t) * exp(-t * 14f) * 0.20f +
                        sin(TWO_PI * 1175f * p * (t - 0.045f).coerceAtLeast(0f)) *
                        (if (t >= 0.045f) exp(-(t - 0.045f) * 12f) * 0.22f else 0f)
                    puff + shimmer
                }
            }

            GameSound.EAT_NOM -> {
                // 3 crisp, juicy apple-like bites with wet crunch micro-grains
                val bites = buildImpacts(r, 20, 0.0f, 0.30f, 980f, 4200f, 42f, 102f, 0.09f, 0.25f, 1.8f, 4.2f, noiseMix = 0.90f, frontWeighted = false)
                renderBuffer(0.34f, SpacePreset.DRY_CLOSE, noise = noise, postStamp = {
                    stampImpacts(it, bites, r, inharmonicRatio = 1.88f)
                }) { t, _, pink, brown, violet ->
                    val b1 = exp(-t * 24f)
                    val t2 = (t - 0.105f).coerceAtLeast(0f)
                    val b2 = if (t >= 0.105f) exp(-t2 * 26f) * 0.90f else 0f
                    val t3 = (t - 0.21f).coerceAtLeast(0f)
                    val b3 = if (t >= 0.21f) exp(-t3 * 28f) * 0.75f else 0f
                    val env = b1 + b2 + b3
                    val crunch = f1.bandpass(pink, 1480f * toneTilt, 1.25f) * 1.15f +
                        f2.bandpass(violet, 3450f * toneTilt, 1.4f) * 0.72f
                    val jaw = lp.lowpass(brown, 240f * p) * 0.65f
                    (crunch + jaw) * env
                }
            }

            GameSound.COW_HURT -> {
                // Distressed bovine grunt using Rosenberg glottal pulse + 4-formant vocal tract + impact thud
                var phase = 0f
                renderBuffer(0.42f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.20f, noise = noise) { t, _, pink, brown, _ ->
                    val env = (1f - exp(-t * 48f)) * exp(-t * 6.5f)
                    val f0 = (228f * p - t * 215f + sin(TWO_PI * 6.2f * t) * 7f).coerceAtLeast(88f)
                    phase += f0 / SR
                    val glottis = glottalPulse(phase) + noise.nextPink() * 0.14f
                    val tract = f1.bandpass(glottis, 380f * p, 2.8f) * 1.15f +
                        f2.bandpass(glottis, 780f * p, 3.2f) * 0.85f +
                        f3.bandpass(glottis, 1480f * p, 3.8f) * 0.36f +
                        f4.bandpass(glottis, 2320f * p, 4.2f) * 0.16f
                    val impact = lp.lowpass(brown, 220f) * exp(-t * 22f) * 0.78f +
                        hp.highpass(pink, 650f) * exp(-t * 32f) * 0.38f
                    tract * env * 0.92f + impact
                }
            }

            GameSound.COW_SAY -> {
                // Authentic organic bovine "MOOO" — slow onset, warm chest glottal pulse, opening/closing 4-formant tract, breathy exhale
                var phase = 0f
                val dur = 0.98f + r.nextFloat() * 0.18f
                val vibHz = 2.9f + r.nextFloat() * 0.6f
                renderBuffer(dur, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.26f, noise = noise) { t, _, pink, brown, _ ->
                    val env = when {
                        t < 0.11f -> sin((t / 0.11f) * (PI.toFloat() * 0.5f))
                        t < dur * 0.62f -> 1.0f - (t - 0.11f) * 0.22f
                        else -> 0.88f * exp(-(t - dur * 0.62f) * 5.8f)
                    }
                    val u = (t / dur).coerceIn(0f, 1f)
                    val vib = sin(TWO_PI * vibHz * t) * (3.8f + u * 7.5f)
                    val f0 = (118f * p + sin(PI.toFloat() * u) * 18f - u * 24f + vib).coerceAtLeast(68f)
                    phase += f0 / SR
                    val breathAmt = 0.10f + (1f - env) * 0.12f
                    val glottis = glottalPulse(phase) + pink * breathAmt
                    val jaw = sin(PI.toFloat() * (u / 0.78f).coerceIn(0f, 1f))
                    val tract = f1.bandpass(glottis, (265f + jaw * 115f) * p, 3.0f) * 1.25f +
                        f2.bandpass(glottis, (560f + jaw * 210f) * p, 3.3f) * 0.88f +
                        f3.bandpass(glottis, (1190f + jaw * 90f) * p, 3.8f) * 0.42f +
                        f4.bandpass(glottis, 2150f * p, 4.4f) * 0.16f
                    val chest = lp.lowpass(glottis * 0.55f + brown * 0.16f, 240f)
                    (tract + chest) * env * 0.88f
                }
            }

            GameSound.COW_STEP -> {
                val turf = buildImpacts(r, 5, 0.008f, 0.10f, 480f, 1900f, 52f, 100f, 0.07f, 0.18f, 2.0f, 4.2f, noiseMix = 0.88f)
                renderBuffer(0.17f, SpacePreset.OUTDOOR_SOFT, mixOverride = 0.11f, noise = noise, postStamp = {
                    stampImpacts(it, turf, r)
                    stampKarplusKnock(it, 0.0f, 148f * p, 0.06f, 0.91f, 0.44f, 0.48f, r)
                }) { t, _, pink, brown, _ ->
                    val env = exp(-t * 26f)
                    val hoof = lp.lowpass(brown, 185f * p) * 0.95f * env
                    val grass = f1.bandpass(pink, 860f * toneTilt, 1.4f) * 0.65f * env
                    hoof + grass
                }
            }

            GameSound.UI_CLICK -> {
                // Crisp, refined wooden-tactile click (warm Karplus body + tiny transient)
                renderBuffer(0.085f, SpacePreset.WOOD_ROOM, mixOverride = 0.08f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 660f * p, 0.035f, 0.89f, 0.68f, 0.78f, r)
                }) { t, _, pink, _, violet ->
                    (f1.bandpass(pink, 1450f * p, 2.4f) * 0.68f +
                        f2.bandpass(violet, 3600f * p, 2.8f) * 0.34f) * exp(-t * 68f)
                }
            }

            GameSound.CRAFT_SUCCESS -> {
                // Satisfying workbench mallet knock + tight wooden peg fit + gentle warm chime
                renderBuffer(0.28f, SpacePreset.WOOD_ROOM, mixOverride = 0.22f, noise = noise, postStamp = {
                    stampKarplusKnock(it, 0.0f, 248f * p, 0.09f, 0.945f, 0.62f, 0.64f, r)
                    stampKarplusKnock(it, 0.068f, 587f * p, 0.14f, 0.968f, 0.45f, 0.72f, r)
                }) { t, _, pink, _, _ ->
                    val mallet = f1.bandpass(pink, 1180f * toneTilt, 2.2f) * exp(-t * 36f) * 0.48f
                    val t2 = (t - 0.068f).coerceAtLeast(0f)
                    val chime = if (t >= 0.068f) {
                        (sin(TWO_PI * 880f * p * t2) * 0.28f + sin(TWO_PI * 1318f * p * t2) * 0.14f) * exp(-t2 * 14f)
                    } else 0f
                    mallet + chime
                }
            }

            GameSound.SMELT_DONE -> {
                // Warm brass oven bell + gentle steam hiss exhale
                renderBuffer(0.42f, SpacePreset.STONE_CHAMBER, mixOverride = 0.26f, noise = noise) { t, _, pink, _, violet ->
                    val steam = (f1.bandpass(violet, 3400f * toneTilt, 1.25f) * 0.68f +
                        f2.bandpass(pink, 1850f * toneTilt, 1.3f) * 0.55f) * exp(-t * 9.5f)
                    val bell = (sin(TWO_PI * 1046f * p * t) * 0.34f +
                        sin(TWO_PI * 2092f * p * t) * exp(-t * 14f) * 0.16f +
                        sin(TWO_PI * 3140f * p * t) * exp(-t * 22f) * 0.08f) * exp(-t * 7.8f)
                    steam + bell
                }
            }

            else -> null
        }
    }
}
