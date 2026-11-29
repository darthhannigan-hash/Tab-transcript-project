package com.example.audio

import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.NoteTechnique
import com.example.domain.TabNoteEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

enum class GuitarToneMode(val label: String, val shortLabel: String) {
    ACOUSTIC_CLEAN("Acoustic Clean", "Acoustic"),
    ELECTRIC_DISTORTION("Electric Distortion", "Distortion")
}

data class BuiltInStemPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val expectedTuning: GuitarTuning,
    val bpm: Int,
    val durationSeconds: Float
)

/**
 * Physical Plucked-String Guitar Synthesizer + Amp/Body DSP Chain:
 * - Fractional-delay Karplus-Strong waveguide with pick-position comb excitation
 * - Technique articulation (bends, 5.5Hz vibrato, palm-mute damping, slides)
 * - Tone Modes:
 *   1. Acoustic Clean (dreadnought body resonances + early room reflections)
 *   2. Electric Distortion (humbucker mid-push -> asymmetric dual-stage tube overdrive -> 4x12 cab filter)
 */
object GuitarStemSynthesizer {

    val PRESETS: List<BuiltInStemPreset> = listOf(
        BuiltInStemPreset(
            id = "stem_drop_d",
            title = "Ironwood Drop-D Riff",
            subtitle = "Syncopated D2 pedal + fifth power chords",
            expectedTuning = GuitarTunings.DROP_D,
            bpm = 112,
            durationSeconds = 7.0f
        ),
        BuiltInStemPreset(
            id = "stem_standard_e",
            title = "Midnight Arpeggio (Std E)",
            subtitle = "Em–C–G–D fingerstyle progression",
            expectedTuning = GuitarTunings.STANDARD_E,
            bpm = 96,
            durationSeconds = 8.0f
        ),
        BuiltInStemPreset(
            id = "stem_dadgad",
            title = "Highland Drone (DADGAD)",
            subtitle = "Open modal Dsus4 picking with low D2",
            expectedTuning = GuitarTunings.DADGAD,
            bpm = 104,
            durationSeconds = 7.5f
        ),
        BuiltInStemPreset(
            id = "stem_open_g",
            title = "Red Clay Blues (Open G)",
            subtitle = "Open G resonant blues riff with D2 & G2",
            expectedTuning = GuitarTunings.OPEN_G,
            bpm = 92,
            durationSeconds = 8.0f
        ),
        BuiltInStemPreset(
            id = "stem_dual_guitar",
            title = "Twin Axe Lead + Rhythm",
            subtitle = "2 Guitars: E5/C5/D5 rhythm + bent pentatonic lead solo",
            expectedTuning = GuitarTunings.STANDARD_E,
            bpm = 118,
            durationSeconds = 8.0f
        )
    )

    fun synthesizePreset(presetId: String): DecodedAudio {
        val preset = PRESETS.firstOrNull { it.id == presetId } ?: PRESETS.first()
        val sr = AudioDecoder.TARGET_SAMPLE_RATE
        val totalSamples = (preset.durationSeconds * sr).toInt()
        val buffer = FloatArray(totalSamples)
        val beatMs = (60_000.0 / preset.bpm).toLong()

        val notes: List<Triple<Long, Int, Long>> = when (preset.id) {
            "stem_drop_d" -> {
                val eighth = beatMs / 2
                listOf(
                    Triple(0L, 38, eighth), Triple(0L, 45, eighth),
                    Triple(eighth, 38, eighth),
                    Triple(eighth * 2, 41, eighth), Triple(eighth * 2, 48, eighth),
                    Triple(eighth * 3, 38, eighth),
                    Triple(eighth * 4, 43, eighth * 2), Triple(eighth * 4, 50, eighth * 2),
                    Triple(eighth * 6, 40, eighth), Triple(eighth * 6, 47, eighth),
                    Triple(eighth * 7, 38, eighth),
                    Triple(eighth * 8, 38, eighth), Triple(eighth * 8, 45, eighth),
                    Triple(eighth * 9, 45, eighth),
                    Triple(eighth * 10, 50, eighth),
                    Triple(eighth * 11, 53, eighth),
                    Triple(eighth * 12, 38, beatMs * 2), Triple(eighth * 12, 45, beatMs * 2), Triple(eighth * 12, 50, beatMs * 2)
                )
            }
            "stem_dadgad" -> {
                val eighth = beatMs / 2
                listOf(
                    Triple(0L, 38, beatMs * 2),
                    Triple(eighth, 50, beatMs),
                    Triple(eighth * 2, 55, beatMs),
                    Triple(eighth * 3, 57, beatMs),
                    Triple(eighth * 4, 62, beatMs),
                    Triple(eighth * 5, 57, eighth),
                    Triple(eighth * 6, 55, eighth),
                    Triple(eighth * 7, 50, eighth),
                    Triple(eighth * 8, 45, beatMs * 2),
                    Triple(eighth * 9, 50, beatMs),
                    Triple(eighth * 10, 54, beatMs),
                    Triple(eighth * 11, 57, beatMs),
                    Triple(eighth * 12, 62, beatMs * 2),
                    Triple(eighth * 13, 38, beatMs * 2)
                )
            }
            "stem_open_g" -> {
                val eighth = beatMs / 2
                listOf(
                    Triple(0L, 43, beatMs * 2), Triple(0L, 50, beatMs), Triple(0L, 55, beatMs),
                    Triple(eighth * 2, 59, beatMs),
                    Triple(eighth * 3, 62, eighth),
                    Triple(eighth * 4, 38, beatMs),
                    Triple(eighth * 5, 43, beatMs),
                    Triple(eighth * 6, 55, beatMs),
                    Triple(eighth * 7, 58, eighth),
                    Triple(eighth * 8, 59, beatMs),
                    Triple(eighth * 10, 43, beatMs * 2), Triple(eighth * 10, 50, beatMs * 2), Triple(eighth * 10, 59, beatMs * 2)
                )
            }
            "stem_dual_guitar" -> {
                val eighth = beatMs / 2
                listOf(
                    Triple(0L, 40, beatMs * 2), Triple(0L, 47, beatMs * 2), Triple(0L, 52, beatMs * 2),
                    Triple(beatMs * 2, 40, beatMs), Triple(beatMs * 2 + eighth, 40, eighth),
                    Triple(beatMs * 4, 48, beatMs * 2), Triple(beatMs * 4, 55, beatMs * 2),
                    Triple(beatMs * 6, 50, beatMs * 2), Triple(beatMs * 6, 57, beatMs * 2),
                    Triple(beatMs * 8, 40, beatMs * 2), Triple(beatMs * 8, 47, beatMs * 2), Triple(beatMs * 8, 52, beatMs * 2),
                    Triple(beatMs * 10, 48, beatMs * 2), Triple(beatMs * 10, 55, beatMs * 2),
                    Triple(beatMs * 12, 50, beatMs * 2), Triple(beatMs * 12, 57, beatMs * 2),
                    Triple(beatMs * 14, 40, beatMs * 2), Triple(beatMs * 14, 47, beatMs * 2),
                    Triple(eighth, 67, eighth),
                    Triple(beatMs, 71, beatMs),
                    Triple(beatMs * 2 + eighth, 74, beatMs),
                    Triple(beatMs * 3 + eighth, 76, beatMs),
                    Triple(beatMs * 4 + eighth, 74, eighth),
                    Triple(beatMs * 5, 71, beatMs),
                    Triple(beatMs * 6 + eighth, 69, beatMs),
                    Triple(beatMs * 7 + eighth, 67, eighth),
                    Triple(beatMs * 8 + eighth, 76, beatMs),
                    Triple(beatMs * 10 + eighth, 74, eighth),
                    Triple(beatMs * 11, 71, beatMs),
                    Triple(beatMs * 12 + eighth, 69, beatMs),
                    Triple(beatMs * 13 + eighth, 71, beatMs),
                    Triple(beatMs * 14 + eighth, 76, beatMs * 2)
                )
            }
            else -> {
                val eighth = beatMs / 2
                listOf(
                    Triple(0L, 40, beatMs * 2), Triple(eighth, 47, beatMs), Triple(eighth * 2, 52, beatMs), Triple(eighth * 3, 55, beatMs),
                    Triple(eighth * 4, 59, beatMs), Triple(eighth * 5, 64, beatMs),
                    Triple(eighth * 6, 48, beatMs * 2), Triple(eighth * 7, 52, beatMs), Triple(eighth * 8, 55, beatMs), Triple(eighth * 9, 60, beatMs),
                    Triple(eighth * 10, 43, beatMs * 2), Triple(eighth * 11, 50, beatMs), Triple(eighth * 12, 55, beatMs), Triple(eighth * 13, 59, beatMs),
                    Triple(eighth * 14, 50, beatMs * 2), Triple(eighth * 15, 57, beatMs), Triple(eighth * 16, 62, beatMs), Triple(eighth * 17, 66, beatMs)
                )
            }
        }

        for ((startMs, midi, durMs) in notes) {
            val isLeadBend = preset.id == "stem_dual_guitar" && midi in setOf(74, 76) && startMs > beatMs * 6
            mixGuitarString(
                buffer = buffer,
                sampleRate = sr,
                startSample = ((startMs / 1000.0) * sr).toInt(),
                midi = midi,
                durationSamples = (((durMs + 350L) / 1000.0) * sr).toInt(),
                velocity = 0.85f,
                bendCents = if (isLeadBend) 120 else 0,
                technique = if (isLeadBend) NoteTechnique.BEND else NoteTechnique.NORMAL,
                toneMode = GuitarToneMode.ACOUSTIC_CLEAN
            )
        }

        val normalized = AudioDecoder.normalizePeak(buffer)
        return DecodedAudio(
            samples = normalized,
            sampleRate = sr,
            durationSeconds = preset.durationSeconds,
            displayName = preset.title,
            waveformBars = AudioDecoder.computeWaveformBars(normalized, 64)
        )
    }

    fun renderTabToPcm(
        events: List<TabNoteEvent>,
        sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE,
        speedMultiplier: Float = 1.0f,
        toneMode: GuitarToneMode = GuitarToneMode.ACOUSTIC_CLEAN
    ): ShortArray {
        if (events.isEmpty()) return ShortArray(sampleRate)
        val tailMs = if (toneMode == GuitarToneMode.ELECTRIC_DISTORTION) 650L else 520L
        val maxEndMs = events.maxOf { ((it.startTimeMs + it.durationMs + tailMs) / speedMultiplier).toLong() }
        val totalSamples = ((maxEndMs / 1000.0) * sampleRate).toInt().coerceIn(sampleRate, sampleRate * 120)
        val floatBuf = FloatArray(totalSamples)

        for (ev in events) {
            val startSample = (((ev.startTimeMs / speedMultiplier) / 1000.0) * sampleRate).toInt()
            val ringExtraMs = when {
                ev.technique == NoteTechnique.PALM_MUTE -> 90L
                toneMode == GuitarToneMode.ELECTRIC_DISTORTION -> 380L
                else -> 320L
            }
            val durSamples = ((((ev.durationMs + ringExtraMs) / speedMultiplier) / 1000.0) * sampleRate).toInt()
            mixGuitarString(
                buffer = floatBuf,
                sampleRate = sampleRate,
                startSample = startSample,
                midi = ev.midiPitch,
                durationSamples = durSamples,
                velocity = (ev.velocity / 127f).coerceIn(0.30f, 1.0f),
                bendCents = ev.bendCents,
                technique = ev.technique,
                toneMode = toneMode
            )
        }

        val toned = applyGuitarToneChain(floatBuf, sampleRate, toneMode)
        val norm = AudioDecoder.normalizePeak(toned)
        return ShortArray(norm.size) { i -> (norm[i] * 29500f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    /**
     * Fractional-delay Karplus-Strong waveguide with pick-position comb excitation,
     * realistic string brightness decay, and pitch bend / vibrato / palm-mute articulation.
     */
    private fun mixGuitarString(
        buffer: FloatArray,
        sampleRate: Int,
        startSample: Int,
        midi: Int,
        durationSamples: Int,
        velocity: Float,
        bendCents: Int,
        technique: NoteTechnique,
        toneMode: GuitarToneMode
    ) {
        if (startSample >= buffer.size || durationSamples <= 32) return
        val baseFreq = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
        val maxPeriod = (sampleRate / (baseFreq * 0.75)).toInt().coerceIn(16, 2400)
        val rng = Random(midi * 131 + startSample)

        // 1. Exciter: white burst shaped by pick-position comb notch + brightness pre-filter
        val initPeriod = (sampleRate / baseFreq).toInt().coerceIn(12, maxPeriod - 4)
        val rawNoise = FloatArray(initPeriod) { rng.nextFloat() * 2f - 1f }

        // Pick position (~18% of string length from bridge for acoustic/bridge twang)
        val pickRatio = if (toneMode == GuitarToneMode.ELECTRIC_DISTORTION) 0.14 else 0.22
        val combLag = (initPeriod * pickRatio).toInt().coerceIn(1, initPeriod - 1)
        val delayLine = FloatArray(maxPeriod)
        for (i in 0 until initPeriod) {
            val delayed = rawNoise[(i - combLag + initPeriod) % initPeriod]
            delayLine[i] = (rawNoise[i] - 0.65f * delayed) * 0.85f
        }

        // Smooth pick attack (warmer for legato h/p & acoustic, crisper for electric pick)
        val smoothPasses = when {
            technique == NoteTechnique.HAMMER_ON || technique == NoteTechnique.PULL_OFF -> 3
            toneMode == GuitarToneMode.ACOUSTIC_CLEAN -> 2
            else -> 1
        }
        repeat(smoothPasses) {
            var p = delayLine[initPeriod - 1]
            for (i in 0 until initPeriod) {
                val cur = delayLine[i]
                delayLine[i] = 0.55f * cur + 0.45f * p
                p = cur
            }
        }

        val endIdx = (startSample + durationSamples).coerceAtMost(buffer.size)
        val actualLen = endIdx - startSample
        val isPalmMute = technique == NoteTechnique.PALM_MUTE
        val baseDecay = when {
            isPalmMute -> 0.962f
            toneMode == GuitarToneMode.ELECTRIC_DISTORTION -> 0.9988f
            else -> 0.9968f
        }
        // Pitch-compensated loop gain so high notes sustain proportionally instead of dying instantly
        val freqScaledGain = baseDecay.toDouble().pow(190.0 / baseFreq.coerceIn(75.0, 950.0)).toFloat()
            .coerceIn(0.945f, 0.9992f)
        val dampingMix = when {
            isPalmMute -> 0.30f // heavy high-frequency damping from palm
            toneMode == GuitarToneMode.ELECTRIC_DISTORTION -> 0.62f // bright pickup harmonics
            else -> 0.48f
        }

        var writePtr = 0
        var prevSample = delayLine[(initPeriod - 1).coerceAtLeast(0)]

        for (i in 0 until actualLen) {
            val tNorm = i.toFloat() / actualLen.coerceAtLeast(1)
            val tSec = i.toDouble() / sampleRate

            // Expressive pitch contour (bend / 5.5Hz vibrato / slide)
            val dynamicCents = when {
                bendCents != 0 -> {
                    val bendCurve = (tNorm * 1.4f).coerceIn(0f, 1f)
                    bendCents * bendCurve
                }
                technique == NoteTechnique.VIBRATO && tSec > 0.08 -> {
                    (28.0 * sin(2.0 * PI * 5.5 * tSec)).toFloat()
                }
                technique == NoteTechnique.SLIDE && tNorm < 0.25f -> {
                    -100f * (1f - tNorm / 0.25f)
                }
                else -> 0f
            }

            val instFreq = baseFreq * 2.0.pow(dynamicCents / 1200.0)
            val exactPeriod = (sampleRate / instFreq).coerceIn(8.0, (maxPeriod - 3).toDouble())
            val intDelay = floor(exactPeriod).toInt()
            val frac = (exactPeriod - intDelay).toFloat()

            val readIdx0 = (writePtr - intDelay + maxPeriod) % maxPeriod
            val readIdx1 = (readIdx0 - 1 + maxPeriod) % maxPeriod
            val delayed = delayLine[readIdx0] * (1f - frac) + delayLine[readIdx1] * frac

            // Karplus-Strong low-pass loop filter
            val filtered = freqScaledGain * (dampingMix * delayed + (1f - dampingMix) * prevSample)
            prevSample = delayed

            // Gentle pick transient snap in first 3ms (unless legato h/p)
            val pluckBurst = if (i < 60 && technique != NoteTechnique.HAMMER_ON && technique != NoteTechnique.PULL_OFF) {
                0.15f * (1f - i / 60f) * (rng.nextFloat() * 2f - 1f)
            } else 0f

            val nextLoopVal = (filtered + pluckBurst).coerceIn(-1.5f, 1.5f)
            delayLine[writePtr] = nextLoopVal
            writePtr = (writePtr + 1) % maxPeriod

            val env = when {
                i < 55 -> i / 55f
                isPalmMute && tNorm > 0.45f -> ((1f - tNorm) / 0.55f).coerceIn(0f, 1f)
                tNorm > 0.78f -> ((1f - tNorm) / 0.22f).coerceIn(0f, 1f)
                else -> 1f
            }

            val gainScale = if (technique == NoteTechnique.HAMMER_ON || technique == NoteTechnique.PULL_OFF) 0.38f else 0.48f
            val outSample = nextLoopVal * velocity * gainScale * env
            val outIdx = startSample + i
            if (outIdx in buffer.indices) {
                buffer[outIdx] = (buffer[outIdx] + outSample).coerceIn(-1.8f, 1.8f)
            }
        }
    }

    /**
     * Shapes the summed string bus through either an Acoustic Dreadnought Body + Room filter
     * or an Electric Bridge Humbucker -> Asymmetric Tube Overdrive -> 4x12 Cabinet Speaker filter.
     */
    internal fun applyGuitarToneChain(
        input: FloatArray,
        sampleRate: Int,
        toneMode: GuitarToneMode
    ): FloatArray {
        if (input.isEmpty()) return input
        return when (toneMode) {
            GuitarToneMode.ACOUSTIC_CLEAN -> applyAcousticBodyAndRoom(input, sampleRate)
            GuitarToneMode.ELECTRIC_DISTORTION -> applyElectricTubeAmpAndCab(input, sampleRate)
        }
    }

    private fun applyAcousticBodyAndRoom(input: FloatArray, sampleRate: Int): FloatArray {
        val out = FloatArray(input.size)
        // Acoustic body resonances (~112 Hz air mode + ~235 Hz spruce top resonance) via peaking biquads
        val airFilter = BiquadFilter.peaking(sampleRate, centerHz = 112.0, q = 1.6, gainDb = 4.2)
        val topFilter = BiquadFilter.peaking(sampleRate, centerHz = 235.0, q = 1.4, gainDb = 2.8)
        val sheenFilter = BiquadFilter.peaking(sampleRate, centerHz = 3200.0, q = 1.1, gainDb = 2.0)

        val d1 = (0.013 * sampleRate).toInt().coerceAtLeast(1)
        val d2 = (0.025 * sampleRate).toInt().coerceAtLeast(1)
        val d3 = (0.039 * sampleRate).toInt().coerceAtLeast(1)

        for (i in input.indices) {
            var s = airFilter.process(input[i])
            s = topFilter.process(s)
            s = sheenFilter.process(s)
            // Subtle room early reflections
            val room = (if (i >= d1) out[i - d1] * 0.14f else 0f) +
                (if (i >= d2) out[i - d2] * 0.09f else 0f) +
                (if (i >= d3) out[i - d3] * 0.05f else 0f)
            out[i] = (s + room * 0.6f).coerceIn(-1.4f, 1.4f)
        }
        return out
    }

    private fun applyElectricTubeAmpAndCab(input: FloatArray, sampleRate: Int): FloatArray {
        val out = FloatArray(input.size)
        // 1. Pre-distortion: tighten sub-bass (<105 Hz) & boost bridge-humbucker mids (~1.5 kHz)
        val tightHp = BiquadFilter.highPass(sampleRate, cutoffHz = 105.0, q = 0.707)
        val midPush = BiquadFilter.peaking(sampleRate, centerHz = 1550.0, q = 1.2, gainDb = 5.0)

        // 2. Post-distortion: 4x12 guitar speaker cabinet (thump ~165 Hz + dual steep low-pass @ 3.3 kHz)
        val cabThump = BiquadFilter.peaking(sampleRate, centerHz = 165.0, q = 1.3, gainDb = 3.5)
        val cabPresence = BiquadFilter.peaking(sampleRate, centerHz = 2200.0, q = 1.4, gainDb = 2.2)
        val cabLp1 = BiquadFilter.lowPass(sampleRate, cutoffHz = 3350.0, q = 0.78)
        val cabLp2 = BiquadFilter.lowPass(sampleRate, cutoffHz = 3700.0, q = 0.85)

        val d1 = (0.015 * sampleRate).toInt().coerceAtLeast(1)
        val d2 = (0.029 * sampleRate).toInt().coerceAtLeast(1)

        val biasOffset = tanh(0.16)
        for (i in input.indices) {
            val pre = midPush.process(tightHp.process(input[i]))
            // Dual-stage asymmetric tube saturation
            val stage1 = (tanh(pre * 5.6 + 0.16) - biasOffset).toFloat()
            val stage2 = tanh(stage1 * 2.9).toFloat()
            // Run through 4x12 speaker cabinet EQ & cone roll-off
            var cab = cabThump.process(stage2)
            cab = cabPresence.process(cab)
            cab = cabLp2.process(cabLp1.process(cab))
            val room = (if (i >= d1) out[i - d1] * 0.10f else 0f) +
                (if (i >= d2) out[i - d2] * 0.06f else 0f)
            out[i] = (cab * 0.85f + room).coerceIn(-1.4f, 1.4f)
        }
        return out
    }

    private class BiquadFilter(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun process(x: Float): Float {
            val xd = x.toDouble()
            val y = b0 * xd + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = xd
            y2 = y1
            y1 = y
            return y.toFloat()
        }

        companion object {
            fun lowPass(sr: Int, cutoffHz: Double, q: Double): BiquadFilter {
                val w0 = 2.0 * PI * cutoffHz.coerceIn(40.0, sr * 0.45) / sr
                val alpha = sin(w0) / (2.0 * q)
                val cosW0 = cos(w0)
                val a0 = 1.0 + alpha
                return BiquadFilter(
                    b0 = ((1.0 - cosW0) / 2.0) / a0,
                    b1 = (1.0 - cosW0) / a0,
                    b2 = ((1.0 - cosW0) / 2.0) / a0,
                    a1 = (-2.0 * cosW0) / a0,
                    a2 = (1.0 - alpha) / a0
                )
            }

            fun highPass(sr: Int, cutoffHz: Double, q: Double): BiquadFilter {
                val w0 = 2.0 * PI * cutoffHz.coerceIn(20.0, sr * 0.45) / sr
                val alpha = sin(w0) / (2.0 * q)
                val cosW0 = cos(w0)
                val a0 = 1.0 + alpha
                return BiquadFilter(
                    b0 = ((1.0 + cosW0) / 2.0) / a0,
                    b1 = -(1.0 + cosW0) / a0,
                    b2 = ((1.0 + cosW0) / 2.0) / a0,
                    a1 = (-2.0 * cosW0) / a0,
                    a2 = (1.0 - alpha) / a0
                )
            }

            fun peaking(sr: Int, centerHz: Double, q: Double, gainDb: Double): BiquadFilter {
                val a = 10.0.pow(gainDb / 40.0)
                val w0 = 2.0 * PI * centerHz.coerceIn(30.0, sr * 0.45) / sr
                val alpha = sin(w0) / (2.0 * q)
                val cosW0 = cos(w0)
                val a0 = 1.0 + alpha / a
                return BiquadFilter(
                    b0 = (1.0 + alpha * a) / a0,
                    b1 = (-2.0 * cosW0) / a0,
                    b2 = (1.0 - alpha * a) / a0,
                    a1 = (-2.0 * cosW0) / a0,
                    a2 = (1.0 - alpha / a) / a0
                )
            }
        }
    }
}
