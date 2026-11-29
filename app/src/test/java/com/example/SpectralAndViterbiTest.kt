package com.example

import com.example.audio.AudioDecoder
import com.example.audio.BasicPitchTranscriber
import com.example.audio.GuitarStemSynthesizer
import com.example.audio.GuitarStreamSeparator
import com.example.audio.GuitarToneMode
import com.example.audio.RawNoteEvent
import com.example.audio.SensitivityProfile
import com.example.audio.SpectralAnalyzer
import com.example.audio.SpectralPreProcessor
import com.example.audio.ViterbiTabSolver
import com.example.domain.GuitarTunings
import com.example.domain.NoteTechnique
import com.example.domain.TabNoteEvent
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.paletteForTheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class SpectralAndViterbiTest {

    @Test
    fun stage1IdentifiesDropDStemBeforeTranscription() {
        val stem = GuitarStemSynthesizer.synthesizePreset("stem_drop_d")
        val analysis = SpectralAnalyzer.identifyTuning(stem.samples, stem.sampleRate)
        assertEquals("D2", analysis.detectedLowestNote)
        assertTrue(
            "Expected Drop D or D-bass tuning in top 2, got ${analysis.candidates.take(2).map { it.tuning.id }}",
            analysis.candidates.take(2).any { it.tuning.id == GuitarTunings.DROP_D.id }
        )
    }

    @Test
    fun stage1IdentifiesStandardEStemCorrectly() {
        val stem = GuitarStemSynthesizer.synthesizePreset("stem_standard_e")
        val analysis = SpectralAnalyzer.identifyTuning(stem.samples, stem.sampleRate)
        assertEquals("E2", analysis.detectedLowestNote)
        assertEquals(GuitarTunings.STANDARD_E.id, analysis.topTuning.id)
    }

    @Test
    fun stage1IdentifiesDadgadAndOpenGStemsCorrectly() {
        val dadgadStem = GuitarStemSynthesizer.synthesizePreset("stem_dadgad")
        val dadgadAnalysis = SpectralAnalyzer.identifyTuning(dadgadStem.samples, dadgadStem.sampleRate)
        assertEquals("D2", dadgadAnalysis.detectedLowestNote)
        assertTrue(
            "Expected DADGAD in top 2, got ${dadgadAnalysis.candidates.take(2).map { it.tuning.id }}",
            dadgadAnalysis.candidates.take(2).any { it.tuning.id == GuitarTunings.DADGAD.id }
        )

        val openGStem = GuitarStemSynthesizer.synthesizePreset("stem_open_g")
        val openGAnalysis = SpectralAnalyzer.identifyTuning(openGStem.samples, openGStem.sampleRate)
        assertTrue(
            "Expected Open G in top 2, got ${openGAnalysis.candidates.take(2).map { it.tuning.id }}",
            openGAnalysis.candidates.take(2).any { it.tuning.id == GuitarTunings.OPEN_G.id }
        )
    }

    @Test
    fun sensitivityProfileTightensThresholdsToRejectBleed() {
        val strict = SensitivityProfile.fromSensitivity(0.05f)
        val balanced = SensitivityProfile.fromSensitivity(0.50f)
        val highRecall = SensitivityProfile.fromSensitivity(0.95f)

        assertTrue(strict.onsetThreshold > balanced.onsetThreshold)
        assertTrue(balanced.onsetThreshold > highRecall.onsetThreshold)
        assertTrue(strict.frameThreshold > balanced.frameThreshold)
        assertTrue(strict.minNoteLengthMs > highRecall.minNoteLengthMs)
        assertFalse(strict.enableMelodia)
        assertTrue(balanced.enableMelodia)
    }

    @Test
    fun dualGuitarSeparatorDetectsTwoGuitarsAndSplitsLeadFromRhythm() {
        val dualNotes = listOf(
            // Rhythm E5 -> C5 sustained power chords
            RawNoteEvent(0L, 950L, 40, 0.85f, 0),
            RawNoteEvent(5L, 950L, 47, 0.82f, 0),
            RawNoteEvent(10L, 950L, 52, 0.80f, 0),
            // Overlapping async Lead solo with bend
            RawNoteEvent(240L, 620L, 67, 0.85f, 0),
            RawNoteEvent(480L, 860L, 71, 0.88f, 100),
            RawNoteEvent(720L, 980L, 76, 0.90f, 0),
            // Rhythm C5 chord
            RawNoteEvent(1000L, 1950L, 48, 0.85f, 0),
            RawNoteEvent(1005L, 1950L, 55, 0.82f, 0),
            // Overlapping async Lead solo
            RawNoteEvent(1240L, 1580L, 74, 0.88f, 120),
            RawNoteEvent(1520L, 1880L, 71, 0.85f, 0),
            RawNoteEvent(1760L, 1990L, 69, 0.84f, 0)
        )

        val sep = GuitarStreamSeparator.analyzeAndSeparate(dualNotes, GuitarTunings.STANDARD_E)
        assertEquals(2, sep.guitarCountDetected)
        assertTrue(sep.leadNotes.isNotEmpty())
        assertTrue(sep.rhythmNotes.isNotEmpty())
        assertTrue(sep.leadNotes.map { it.midiPitch }.average() > sep.rhythmNotes.map { it.midiPitch }.average())

        // Single-guitar unified chord strums -> 1 guitar detected
        val singleNotes = listOf(
            RawNoteEvent(0L, 450L, 40, 0.85f, 0),
            RawNoteEvent(8L, 450L, 47, 0.82f, 0),
            RawNoteEvent(15L, 450L, 52, 0.80f, 0),
            RawNoteEvent(500L, 950L, 43, 0.85f, 0),
            RawNoteEvent(510L, 950L, 50, 0.82f, 0),
            RawNoteEvent(515L, 950L, 55, 0.80f, 0)
        )
        val singleSep = GuitarStreamSeparator.analyzeAndSeparate(singleNotes, GuitarTunings.STANDARD_E)
        assertEquals(1, singleSep.guitarCountDetected)
    }

    @Test
    fun stage2ViterbiMapsChordsAndClassifiesSongsterrTechniques() {
        val raw = listOf(
            RawNoteEvent(0L, 450L, 38, 0.9f, 0, onsetStrength = 0.8f),       // D2 open
            RawNoteEvent(10L, 450L, 45, 0.85f, 0, onsetStrength = 0.8f),     // A2 open
            RawNoteEvent(15L, 450L, 50, 0.85f, 0, onsetStrength = 0.8f),     // D3 open
            RawNoteEvent(500L, 700L, 55, 0.8f, 0, onsetStrength = 0.75f),    // G3 (string 3, fret 0 in Drop D)
            RawNoteEvent(680L, 860L, 57, 0.7f, 0, onsetStrength = 0.22f),    // A3 legato -> HAMMER_ON (0 -> 2)
            RawNoteEvent(880L, 1060L, 55, 0.7f, 0, onsetStrength = 0.20f),   // G3 legato -> PULL_OFF (2 -> 0)
            RawNoteEvent(1200L, 1750L, 62, 0.85f, 110, onsetStrength = 0.8f) // D4 BEND
        )
        val (events, measures, ascii) = ViterbiTabSolver.solveTablature(
            rawNotes = raw,
            tuning = GuitarTunings.DROP_D,
            bpm = 112,
            durationSeconds = 2.5f
        )
        assertEquals(7, events.size)
        val firstSlice = events.filter { it.startTimeMs < 100L }
        assertEquals(3, firstSlice.map { it.stringIndex }.distinct().size)
        assertTrue(firstSlice.all { it.fret == 0 })
        assertTrue(events.any { it.technique == NoteTechnique.HAMMER_ON })
        assertTrue(events.any { it.technique == NoteTechnique.PULL_OFF })
        assertTrue(events.any { it.technique == NoteTechnique.BEND })
        assertTrue(measures.isNotEmpty())
        assertTrue(ascii.contains("Drop D"))
        assertTrue(ascii.contains("h") && ascii.contains("p") && ascii.contains("b"))
    }

    @Test
    fun overtoneAndBleedSuppressionRemovesGhostsWhilePreservingRealOctaves() {
        val raw = listOf(
            // Fundamental E2 + weak octave overtone ghost + weak semitone bleed
            RawNoteEvent(100L, 600L, 40, 0.90f, 0, onsetStrength = 0.85f),
            RawNoteEvent(105L, 550L, 52, 0.35f, 0, onsetStrength = 0.18f), // +12 ghost -> reject
            RawNoteEvent(110L, 500L, 59, 0.28f, 0, onsetStrength = 0.15f), // +19 ghost -> reject
            RawNoteEvent(108L, 400L, 41, 0.30f, 0, onsetStrength = 0.20f), // +1 bleed -> reject
            // Real octave double-stop (strong independent onset on E3) -> keep!
            RawNoteEvent(700L, 1200L, 43, 0.88f, 0, onsetStrength = 0.80f),
            RawNoteEvent(705L, 1200L, 55, 0.78f, 0, onsetStrength = 0.72f)
        )
        val filtered = BasicPitchTranscriber.suppressHarmonicAndBleedGhosts(raw, sensitivity = 0.50f)
        assertEquals(3, filtered.size)
        assertTrue(filtered.any { it.midiPitch == 40 })
        assertTrue(filtered.any { it.midiPitch == 43 })
        assertTrue(filtered.any { it.midiPitch == 55 })
    }

    @Test
    fun hpssPreprocessorPreservesSustainedGuitarHarmonicEnergy() {
        val sr = 22050
        val len = sr * 2
        val buf = FloatArray(len) { i ->
            val t = i.toDouble() / sr
            val guitarSine = (0.7 * sin(2.0 * PI * 220.0 * t)).toFloat()
            // Inject sharp percussive drum click spike at sample 22050
            val click = if (i in 22050..22065) 0.95f else 0f
            (guitarSine + click).coerceIn(-1f, 1f)
        }
        val cleaned = SpectralPreProcessor.preprocessForGuitar(
            samples = buf,
            sideSamples = null,
            sampleRate = sr,
            hpssEnabled = true,
            stripCenterVocals = false
        )
        var rms = 0.0
        for (v in cleaned) rms += v * v
        rms = sqrt(rms / cleaned.size)
        assertTrue("Expected sustained harmonic tone to remain strong after HPSS, rms=$rms", rms > 0.25)
    }

    @Test
    fun downbeatEstimatorFindsCountInDelayOffset() {
        val sr = 22050
        val stem = GuitarStemSynthesizer.synthesizePreset("stem_drop_d")
        val delaySamples = (0.42f * sr).toInt()
        val shifted = FloatArray(delaySamples + stem.samples.size)
        System.arraycopy(stem.samples, 0, shifted, delaySamples, stem.samples.size)

        val grid = SpectralAnalyzer.estimateBeatGrid(shifted, sr)
        assertTrue("Expected non-zero firstBeatOffsetMs for delayed stem, got ${grid.firstBeatOffsetMs}", grid.firstBeatOffsetMs >= 300L)
    }

    @Test
    fun nativeWavDecoderParses16BitStereoAndComputesSideChannel() {
        val sr = 22050
        val numFrames = sr / 4
        val dataSize = numFrames * 2 * 2 // stereo 16-bit
        val bb = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + dataSize)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1) // PCM
        bb.putShort(2) // Stereo
        bb.putInt(sr)
        bb.putInt(sr * 4)
        bb.putShort(4)
        bb.putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(dataSize)
        for (i in 0 until numFrames) {
            val l = (sin(2.0 * PI * 330.0 * i / sr) * 20000).toInt().toShort()
            val r = (sin(2.0 * PI * 110.0 * i / sr) * 18000).toInt().toShort()
            bb.putShort(l)
            bb.putShort(r)
        }

        val decoded = AudioDecoder.decodeWavBytes(bb.array(), "panned_stem.wav")
        assertNotNull(decoded)
        assertTrue(decoded!!.hasStereoSeparation)
        assertNotNull(decoded.sideSamples)
        assertEquals("panned_stem.wav", decoded.displayName)
    }

    @Test
    fun acousticCleanAndElectricDistortionProduceDistinctGuitarWaveforms() {
        val sampleNotes = listOf(
            TabNoteEvent(0L, 450L, 0, 0, 40, velocity = 110, technique = NoteTechnique.NORMAL),
            TabNoteEvent(0L, 450L, 1, 2, 47, velocity = 104, technique = NoteTechnique.NORMAL),
            TabNoteEvent(500L, 480L, 2, 2, 52, velocity = 112, bendCents = 150, technique = NoteTechnique.BEND)
        )
        val acoustic = GuitarStemSynthesizer.renderTabToPcm(
            events = sampleNotes,
            sampleRate = 22050,
            speedMultiplier = 1.0f,
            toneMode = GuitarToneMode.ACOUSTIC_CLEAN
        )
        val distorted = GuitarStemSynthesizer.renderTabToPcm(
            events = sampleNotes,
            sampleRate = 22050,
            speedMultiplier = 1.0f,
            toneMode = GuitarToneMode.ELECTRIC_DISTORTION
        )
        assertTrue("Distorted amp sustain tail should be >= acoustic tail", distorted.size >= acoustic.size)
        var acPeak = 0
        var distPeak = 0
        var diffSum = 0L
        val commonLen = minOf(acoustic.size, distorted.size)
        for (i in 0 until commonLen) {
            val a = acoustic[i].toInt()
            val d = distorted[i].toInt()
            if (kotlin.math.abs(a) > acPeak) acPeak = kotlin.math.abs(a)
            if (kotlin.math.abs(d) > distPeak) distPeak = kotlin.math.abs(d)
            diffSum += kotlin.math.abs(a - d)
        }
        assertTrue("Expected audible acoustic guitar signal, peak=$acPeak", acPeak > 2000)
        assertTrue("Expected audible distorted electric signal, peak=$distPeak", distPeak > 2000)
        assertTrue("Expected distinct clean vs distorted DSP waveshapes", diffSum / commonLen > 200L)
    }

    @Test
    fun customUiThemesExposeBurkeJimSteveJoshWithRequestedStyling() {
        val names = AppThemeId.entries.map { it.displayName }.toSet()
        assertTrue(names.containsAll(listOf("Studio", "Burke", "Jim", "Steve", "Josh")))

        val burke = paletteForTheme(AppThemeId.BURKE)
        assertEquals(Color.Black, burke.bg)
        assertEquals(Color(0xFF00FF41), burke.inkPrimary)

        val josh = paletteForTheme(AppThemeId.JOSH)
        assertEquals(Color.Black, josh.bg)
        assertTrue(josh.inkPrimary.red > 0.8f && josh.inkPrimary.blue > 0.4f)

        val steve = paletteForTheme(AppThemeId.STEVE)
        assertFalse(steve.isDarkSurface)
        assertTrue(steve.bg.blue > 0.9f && steve.bg.red > 0.7f)
        assertNotNull("Steve theme must specify black border shadow", steve.textShadow)
        assertEquals(Color.Black, steve.textShadow?.color)
        assertEquals(Color(0xFF8FD8FF), steve.inkPrimary)

        val jim = paletteForTheme(AppThemeId.JIM)
        assertEquals(Color.Black, jim.bg)
        assertNotNull("Jim theme must specify diagonal yellow/red streak brush", jim.textBrush)
        assertEquals(Color.Unspecified, jim.ink())
    }
}
