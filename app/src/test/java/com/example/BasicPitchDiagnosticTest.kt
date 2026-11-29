package com.example

import com.example.audio.AudioDecoder
import com.example.audio.GuitarStemSynthesizer
import com.example.audio.SpectralAnalyzer
import com.example.audio.SpectralPreProcessor
import com.example.domain.GuitarTunings
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class BasicPitchDiagnosticTest {

    @Test
    fun diagnoseDspAndSpectralGridOnPresetsAndScale() {
        val sr = AudioDecoder.TARGET_SAMPLE_RATE
        // 1. Scale
        val scalePitches = listOf(40, 43, 45, 47, 50, 52, 55, 57, 59, 64)
        val scaleSamples = FloatArray(sr * 5)
        for ((idx, midi) in scalePitches.withIndex()) {
            val start = (idx * 0.45 * sr).toInt()
            val len = (0.40 * sr).toInt()
            val f = GuitarTunings.midiToHz(midi.toDouble())
            for (i in 0 until len) {
                if (start + i < scaleSamples.size) {
                    val env = if (i < 200) i / 200f else if (i > len - 1000) (len - i) / 1000f else 1f
                    val t = i.toDouble() / sr
                    val wave = 0.65 * sin(2 * PI * f * t) + 0.25 * sin(2 * PI * 2 * f * t) + 0.12 * sin(2 * PI * 3 * f * t)
                    scaleSamples[start + i] = (wave * env * 0.8).toFloat()
                }
            }
        }

        fun checkGrid(label: String, samples: FloatArray) {
            val grid = SpectralAnalyzer.computeSpectralVerificationGrid(samples, sr, frameHop = 256, centsOffset = 0f)
            val counts = HashMap<Int, Int>()
            for (frame in grid) {
                var bestM = -1
                var bestV = 0.2f
                for (m in 33..84) {
                    if (frame[m] > bestV) {
                        bestV = frame[m]
                        bestM = m
                    }
                }
                if (bestM >= 0) counts[bestM] = (counts[bestM] ?: 0) + 1
            }
            var rms = 0.0
            for (v in samples) rms += v * v
            rms = sqrt(rms / samples.size)
            val top = counts.entries.sortedByDescending { it.value }.take(12)
                .map { "${GuitarTunings.midiToNoteName(it.key)}(${it.key}):${it.value}" }
            println("DIAG [$label] rms=${String.format("%.4f", rms)} frames=${grid.size} topSpectral=$top")
        }

        val cleanedScale = SpectralPreProcessor.preprocessForGuitar(scaleSamples, null, sr, hpssEnabled = true, stripCenterVocals = false)
        checkGrid("SCALE_RAW", scaleSamples)
        checkGrid("SCALE_HPSS", cleanedScale)

        for (presetId in listOf("stem_standard_e", "stem_drop_d", "stem_dadgad", "stem_open_g", "stem_dual_guitar")) {
            val stem = GuitarStemSynthesizer.synthesizePreset(presetId)
            val cleaned = SpectralPreProcessor.preprocessForGuitar(stem.samples, null, sr, hpssEnabled = true, stripCenterVocals = false)
            checkGrid("${presetId}_RAW", stem.samples)
            checkGrid("${presetId}_HPSS", cleaned)
        }
        assertTrue(true)
    }
}
