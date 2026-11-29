package com.example.audio

import android.content.Context
import android.util.Log
import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class RawNoteEvent(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val midiPitch: Int,
    val amplitude: Float,
    val bendCents: Int,
    val onsetStrength: Float = 0.6f,
    val vibratoDepthCents: Int = 0,
    val slideDeltaSemitones: Int = 0
)

data class SensitivityProfile(
    val sensitivity: Float,
    val label: String,
    val onsetThreshold: Float,
    val frameThreshold: Float,
    val minNoteLengthMs: Int,
    val onsetMinAmp: Float,
    val onsetMinSpectral: Float,
    val melodiaMinAmp: Float,
    val melodiaMinSpectral: Float,
    val enableMelodia: Boolean
) {
    companion object {
        fun fromSensitivity(raw: Float): SensitivityProfile {
            val s = raw.coerceIn(0f, 1f)
            // Piecewise linear interpolation anchored at 0.0 (Strict), 0.5 (Balanced), 1.0 (High Recall)
            fun lerp3(low: Float, mid: Float, high: Float): Float = if (s <= 0.5f) {
                low + (mid - low) * (s / 0.5f)
            } else {
                mid + (high - mid) * ((s - 0.5f) / 0.5f)
            }
            val label = when {
                s < 0.28f -> "Strict Bleed Filter"
                s < 0.45f -> "Clean Isolation"
                s <= 0.60f -> "Balanced"
                s <= 0.80f -> "Detailed"
                else -> "High Recall"
            }
            return SensitivityProfile(
                sensitivity = s,
                label = label,
                onsetThreshold = lerp3(0.68f, 0.44f, 0.24f),
                frameThreshold = lerp3(0.44f, 0.28f, 0.16f),
                minNoteLengthMs = lerp3(135f, 95f, 60f).roundToInt(),
                onsetMinAmp = lerp3(0.45f, 0.30f, 0.16f),
                onsetMinSpectral = lerp3(0.16f, 0.08f, 0.03f),
                melodiaMinAmp = lerp3(0.50f, 0.34f, 0.20f),
                melodiaMinSpectral = lerp3(0.18f, 0.10f, 0.04f),
                enableMelodia = s >= 0.22f
            )
        }
    }
}

class BasicPitchInferenceCache(
    val notes: Array<FloatArray>,
    val onsets: Array<FloatArray>,
    val contours: Array<FloatArray>,
    val spectralGrid: Array<FloatArray>
)

/**
 * On-device ML transcription engine powered by Spotify's open-source Basic Pitch (`nmp.tflite`)
 * combined with spectral harmonic verification.
 *
 * Reference: https://github.com/spotify/basic-pitch (Apache-2.0)
 */
class BasicPitchTranscriber(private val context: Context) {

    companion object {
        private const val TAG = "BasicPitchML"
        private const val MODEL_ASSET = "nmp.tflite"

        // Exact Spotify Basic Pitch ICASSP 2022 constants
        const val SAMPLE_RATE = 22050
        const val FFT_HOP = 256
        const val AUDIO_WINDOW_LENGTH = 2
        const val ANNOTATIONS_FPS = SAMPLE_RATE / FFT_HOP // 86
        const val ANNOT_N_FRAMES = ANNOTATIONS_FPS * AUDIO_WINDOW_LENGTH // 172
        const val AUDIO_N_SAMPLES = SAMPLE_RATE * AUDIO_WINDOW_LENGTH - FFT_HOP // 43844
        const val N_FREQ_BINS_NOTES = 88
        const val CONTOURS_BINS_PER_SEMITONE = 3
        const val N_FREQ_BINS_CONTOURS = N_FREQ_BINS_NOTES * CONTOURS_BINS_PER_SEMITONE // 264
        const val MIDI_OFFSET = 21 // A0
        const val DEFAULT_OVERLAPPING_FRAMES = 30
        const val OVERLAP_LEN = DEFAULT_OVERLAPPING_FRAMES * FFT_HOP // 7680
        const val HOP_SIZE = AUDIO_N_SAMPLES - OVERLAP_LEN // 36164
        const val MAGIC_ALIGNMENT_OFFSET = 0.0018

        /**
         * Suppresses +12 (octave), +19 (octave+5th), and +24 harmonic overtone ghosts and +/-1 semitone
         * spectral leakage bleed when a much stronger fundamental starts at virtually the same instant.
         */
        internal fun suppressHarmonicAndBleedGhosts(
            sortedNotes: List<RawNoteEvent>,
            sensitivity: Float
        ): List<RawNoteEvent> {
            if (sortedNotes.size <= 1) return sortedNotes
            val ordered = sortedNotes.sortedBy { it.startTimeMs }
            val keep = BooleanArray(ordered.size) { true }
            val overtoneRatioCap = (0.78f - sensitivity * 0.14f).coerceIn(0.55f, 0.85f)

            for (i in ordered.indices) {
                val cand = ordered[i]
                for (j in ordered.indices) {
                    if (i == j || !keep[j]) continue
                    val dom = ordered[j]
                    val overlap = min(cand.endTimeMs, dom.endTimeMs) - max(cand.startTimeMs, dom.startTimeMs)
                    val sameStart = abs(cand.startTimeMs - dom.startTimeMs) <= 45L
                    if (!sameStart && overlap < ((cand.endTimeMs - cand.startTimeMs) * 0.60).toLong()) continue

                    val interval = cand.midiPitch - dom.midiPitch
                    if (interval in setOf(12, 19, 24) &&
                        sameStart &&
                        cand.amplitude < dom.amplitude * overtoneRatioCap &&
                        cand.onsetStrength < 0.42f
                    ) {
                        keep[i] = false
                        break
                    }
                    if (abs(interval) == 1 &&
                        sameStart &&
                        cand.amplitude < dom.amplitude * 0.56f
                    ) {
                        keep[i] = false
                        break
                    }
                }
            }
            return ordered.filterIndexed { idx, _ -> keep[idx] }
        }
    }

    private fun loadModelBuffer(): MappedByteBuffer {
        val afd = context.assets.openFd(MODEL_ASSET)
        FileInputStream(afd.fileDescriptor).use { fis ->
            return fis.channel.map(
                FileChannel.MapMode.READ_ONLY,
                afd.startOffset,
                afd.declaredLength
            )
        }
    }

    suspend fun transcribe(
        samples: FloatArray,
        tuning: GuitarTuning,
        sensitivity: Float = 0.50f,
        centsOffset: Float = 0f,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): List<RawNoteEvent> {
        val cache = runInference(samples, centsOffset, onProgress) ?: return emptyList()
        onProgress(0.86f, "Decoding polyphonic note events & pitch bends...")
        return decodeFromCache(cache, tuning, sensitivity)
    }

    suspend fun runInference(
        samples: FloatArray,
        centsOffset: Float = 0f,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): BasicPitchInferenceCache? = withContext(Dispatchers.Default) {
        if (samples.isEmpty()) return@withContext null

        onProgress(0.10f, "Loading Spotify Basic Pitch (nmp.tflite)...")
        val modelBuffer = loadModelBuffer()
        val options = Interpreter.Options().apply { setNumThreads(4) }
        val interpreter = Interpreter(modelBuffer, options)

        try {
            val halfOverlap = OVERLAP_LEN / 2 // 3840
            val padded = FloatArray(halfOverlap + samples.size)
            System.arraycopy(samples, 0, padded, halfOverlap, samples.size)

            val windowCount = ((padded.size + HOP_SIZE - 1) / HOP_SIZE).coerceAtLeast(1)
            val nOlap = DEFAULT_OVERLAPPING_FRAMES / 2 // 15
            val validFramesPerWindow = ANNOT_N_FRAMES - 2 * nOlap // 142

            val totalFramesMax = windowCount * validFramesPerWindow
            val unwrappedNotes = Array(totalFramesMax) { FloatArray(N_FREQ_BINS_NOTES) }
            val unwrappedOnsets = Array(totalFramesMax) { FloatArray(N_FREQ_BINS_NOTES) }
            val unwrappedContours = Array(totalFramesMax) { FloatArray(N_FREQ_BINS_CONTOURS) }

            val signatureKeys = interpreter.signatureKeys
            val useSignature = signatureKeys.contains("serving_default")
            val inputName = if (useSignature) {
                interpreter.getSignatureInputs("serving_default").firstOrNull() ?: "input_2"
            } else {
                "input_2"
            }

            // Discover output indices if signature isn't used
            var noteOutIdx = 1
            var onsetOutIdx = 2
            var contourOutIdx = 0
            if (!useSignature) {
                for (idx in 0 until interpreter.outputTensorCount) {
                    val t = interpreter.getOutputTensor(idx)
                    val shape = t.shape()
                    val lastDim = shape.lastOrNull() ?: 0
                    val name = t.name().lowercase()
                    when {
                        lastDim == N_FREQ_BINS_CONTOURS || name.contains("contour") -> contourOutIdx = idx
                        name.contains("onset") -> onsetOutIdx = idx
                        else -> noteOutIdx = idx
                    }
                }
            }

            val inputArray = Array(1) { Array(AUDIO_N_SAMPLES) { FloatArray(1) } }
            val noteOutBuf = Array(1) { Array(ANNOT_N_FRAMES) { FloatArray(N_FREQ_BINS_NOTES) } }
            val onsetOutBuf = Array(1) { Array(ANNOT_N_FRAMES) { FloatArray(N_FREQ_BINS_NOTES) } }
            val contourOutBuf = Array(1) { Array(ANNOT_N_FRAMES) { FloatArray(N_FREQ_BINS_CONTOURS) } }

            var writtenFrames = 0
            for (w in 0 until windowCount) {
                val startSample = w * HOP_SIZE
                for (i in 0 until AUDIO_N_SAMPLES) {
                    val srcIdx = startSample + i
                    inputArray[0][i][0] = if (srcIdx < padded.size) padded[srcIdx] else 0f
                }

                if (useSignature) {
                    val inputs = mapOf(inputName to inputArray)
                    val outputs = mapOf(
                        "note" to noteOutBuf,
                        "onset" to onsetOutBuf,
                        "contour" to contourOutBuf
                    )
                    interpreter.runSignature(inputs, outputs, "serving_default")
                } else {
                    val outMap = HashMap<Int, Any>(3)
                    outMap[noteOutIdx] = noteOutBuf
                    outMap[onsetOutIdx] = onsetOutBuf
                    outMap[contourOutIdx] = contourOutBuf
                    interpreter.runForMultipleInputsOutputs(arrayOf(inputArray), outMap)
                }

                for (f in nOlap until (ANNOT_N_FRAMES - nOlap)) {
                    if (writtenFrames >= totalFramesMax) break
                    System.arraycopy(noteOutBuf[0][f], 0, unwrappedNotes[writtenFrames], 0, N_FREQ_BINS_NOTES)
                    System.arraycopy(onsetOutBuf[0][f], 0, unwrappedOnsets[writtenFrames], 0, N_FREQ_BINS_NOTES)
                    System.arraycopy(contourOutBuf[0][f], 0, unwrappedContours[writtenFrames], 0, N_FREQ_BINS_CONTOURS)
                    writtenFrames++
                }

                val frac = 0.15f + 0.55f * ((w + 1).toFloat() / windowCount)
                onProgress(frac, "Running Basic Pitch neural inference (${w + 1}/$windowCount windows)...")
            }

            val expectedFrames = ((samples.size.toDouble() / SAMPLE_RATE) * ANNOTATIONS_FPS).roundToInt()
                .coerceIn(1, writtenFrames)
            val notes = Array(expectedFrames) { unwrappedNotes[it] }
            val onsets = Array(expectedFrames) { unwrappedOnsets[it] }
            val contours = Array(expectedFrames) { unwrappedContours[it] }

            onProgress(0.76f, "Cross-verifying harmonics with cents-calibrated spectral salience...")
            val spectralGrid = SpectralAnalyzer.computeSpectralVerificationGrid(
                samples = samples,
                sampleRate = SAMPLE_RATE,
                frameHop = FFT_HOP,
                centsOffset = centsOffset
            )

            BasicPitchInferenceCache(
                notes = notes,
                onsets = onsets,
                contours = contours,
                spectralGrid = spectralGrid
            )
        } finally {
            interpreter.close()
        }
    }

    fun decodeFromCache(
        cache: BasicPitchInferenceCache,
        tuning: GuitarTuning,
        sensitivity: Float = 0.50f
    ): List<RawNoteEvent> {
        val profile = SensitivityProfile.fromSensitivity(sensitivity)
        val minGuitarMidi = (tuning.lowestMidi - 1).coerceAtLeast(31)
        val maxGuitarMidi = (tuning.highestOpenMidi + 22).coerceAtMost(88)
        val minFreqHz = GuitarTunings.midiToHz(minGuitarMidi.toDouble()).toFloat()
        val maxFreqHz = GuitarTunings.midiToHz(maxGuitarMidi.toDouble()).toFloat()
        val minNoteLenFrames = ((profile.minNoteLengthMs / 1000.0) * ANNOTATIONS_FPS).roundToInt().coerceAtLeast(3)

        val rawNotes = decodePolyphonicNotes(
            frames = cache.notes,
            onsets = cache.onsets,
            contours = cache.contours,
            spectralGrid = cache.spectralGrid,
            profile = profile,
            minNoteLen = minNoteLenFrames,
            minFreqHz = minFreqHz,
            maxFreqHz = maxFreqHz
        )
        Log.d(TAG, "Decoded ${rawNotes.size} notes (sensitivity=${profile.sensitivity}, tuning=${tuning.id})")
        return rawNotes
    }

    private fun decodePolyphonicNotes(
        frames: Array<FloatArray>,
        onsets: Array<FloatArray>,
        contours: Array<FloatArray>,
        spectralGrid: Array<FloatArray>,
        profile: SensitivityProfile,
        minNoteLen: Int,
        minFreqHz: Float,
        maxFreqHz: Float,
        energyTol: Int = 11
    ): List<RawNoteEvent> {
        val onsetThresh = profile.onsetThreshold
        val frameThresh = profile.frameThreshold
        val nFrames = frames.size
        if (nFrames < 3) return emptyList()

        val minIdx = (GuitarTunings.hzToMidi(minFreqHz.toDouble()).roundToInt() - MIDI_OFFSET)
            .coerceIn(0, N_FREQ_BINS_NOTES - 1)
        val maxIdx = (GuitarTunings.hzToMidi(maxFreqHz.toDouble()).roundToInt() - MIDI_OFFSET)
            .coerceIn(minIdx + 1, N_FREQ_BINS_NOTES)

        // Constrain frequency range
        val cFrames = Array(nFrames) { t ->
            FloatArray(N_FREQ_BINS_NOTES) { f ->
                if (f in minIdx until maxIdx) frames[t][f] else 0f
            }
        }
        val cOnsets = Array(nFrames) { t ->
            FloatArray(N_FREQ_BINS_NOTES) { f ->
                if (f in minIdx until maxIdx) onsets[t][f] else 0f
            }
        }

        // Inferred onsets from frame amplitude jumps (get_infered_onsets, n_diff = 2)
        val inferred = getInferredOnsets(cOnsets, cFrames, nDiff = 2)

        // Collect local onset peaks backwards in time
        val onsetPeaks = ArrayList<Pair<Int, Int>>()
        for (t in (nFrames - 2) downTo 1) {
            for (f in minIdx until maxIdx) {
                val v = inferred[t][f]
                if (v >= onsetThresh && v > inferred[t - 1][f] && v >= inferred[t + 1][f]) {
                    onsetPeaks.add(t to f)
                }
            }
        }

        val remaining = Array(nFrames) { t -> cFrames[t].copyOf() }
        val events = ArrayList<Triple<Int, Int, Int>>() // startFrame, endFrame, freqIdx
        val amplitudes = ArrayList<Float>()
        val onsetStrengths = ArrayList<Float>()

        for ((startIdx, freqIdx) in onsetPeaks) {
            if (startIdx >= nFrames - 1) continue
            var i = startIdx + 1
            var k = 0
            while (i < nFrames - 1 && k < energyTol) {
                if (remaining[i][freqIdx] < frameThresh) k++ else k = 0
                i++
            }
            i -= k
            if (i - startIdx <= minNoteLen) continue

            // Spectral harmonic verification: check if raw audio FFT confirms fundamental at freqIdx + MIDI_OFFSET
            val midi = freqIdx + MIDI_OFFSET
            val spectralSupport = averageSpectralSalience(spectralGrid, startIdx, i, midi)
            val meanFrameAmp = averageFrameAmp(cFrames, startIdx, i, freqIdx)
            if (meanFrameAmp < profile.onsetMinAmp || spectralSupport < profile.onsetMinSpectral) {
                if (meanFrameAmp < profile.onsetMinAmp + 0.14f && spectralSupport < profile.onsetMinSpectral) continue
                if (meanFrameAmp < profile.onsetMinAmp * 0.72f) continue
            }

            for (t in startIdx until i) {
                remaining[t][freqIdx] = 0f
                if (freqIdx + 1 < N_FREQ_BINS_NOTES) remaining[t][freqIdx + 1] = 0f
                if (freqIdx - 1 >= 0) remaining[t][freqIdx - 1] = 0f
            }
            events.add(Triple(startIdx, i, freqIdx))
            amplitudes.add(meanFrameAmp)
            onsetStrengths.add(cOnsets[startIdx][freqIdx].coerceIn(0f, 1f))
        }

        // Melodia trick: pick up sustained/legato notes without sharp onsets
        var guard = 0
        while (profile.enableMelodia && guard < 400) {
            guard++
            var bestT = -1
            var bestF = -1
            var bestVal = frameThresh
            for (t in 0 until nFrames) {
                for (f in minIdx until maxIdx) {
                    if (remaining[t][f] > bestVal) {
                        bestVal = remaining[t][f]
                        bestT = t
                        bestF = f
                    }
                }
            }
            if (bestT < 0 || bestF < 0) break
            remaining[bestT][bestF] = 0f

            var i = bestT + 1
            var k = 0
            while (i < nFrames - 1 && k < energyTol) {
                if (remaining[i][bestF] < frameThresh) k++ else k = 0
                remaining[i][bestF] = 0f
                if (bestF + 1 < N_FREQ_BINS_NOTES) remaining[i][bestF + 1] = 0f
                if (bestF - 1 >= 0) remaining[i][bestF - 1] = 0f
                i++
            }
            val iEnd = (i - 1 - k).coerceIn(bestT, nFrames - 1)

            i = bestT - 1
            k = 0
            while (i > 0 && k < energyTol) {
                if (remaining[i][bestF] < frameThresh) k++ else k = 0
                remaining[i][bestF] = 0f
                if (bestF + 1 < N_FREQ_BINS_NOTES) remaining[i][bestF + 1] = 0f
                if (bestF - 1 >= 0) remaining[i][bestF - 1] = 0f
                i--
            }
            val iStart = (i + 1 + k).coerceIn(0, bestT)

            if (iEnd - iStart <= minNoteLen) continue
            val midi = bestF + MIDI_OFFSET
            val spectralSupport = averageSpectralSalience(spectralGrid, iStart, iEnd, midi)
            val meanFrameAmp = averageFrameAmp(cFrames, iStart, iEnd, bestF)
            if (meanFrameAmp < profile.melodiaMinAmp && spectralSupport < profile.melodiaMinSpectral) continue
            if (profile.sensitivity < 0.42f && spectralSupport < profile.melodiaMinSpectral) continue

            // Check peak onset near iStart to distinguish legato hammer-ons/pull-offs from re-picks
            var localOnset = 0f
            for (dt in -2..2) {
                val tt = (iStart + dt).coerceIn(0, nFrames - 1)
                if (cOnsets[tt][bestF] > localOnset) localOnset = cOnsets[tt][bestF]
            }

            events.add(Triple(iStart, iEnd, bestF))
            amplitudes.add(meanFrameAmp)
            onsetStrengths.add(localOnset.coerceIn(0f, 1f))
        }

        // Convert frames -> timestamps via model_frames_to_time + compute expressive pitch contours
        val timesSec = modelFramesToTime(nFrames)
        val rawResult = ArrayList<RawNoteEvent>(events.size)
        for (idx in events.indices) {
            val (sF, eF, fIdx) = events[idx]
            val midi = fIdx + MIDI_OFFSET
            val startMs = (timesSec[sF.coerceIn(0, timesSec.lastIndex)] * 1000.0).roundToInt().toLong()
            val endMs = (timesSec[eF.coerceIn(0, timesSec.lastIndex)] * 1000.0).roundToInt().toLong()
                .coerceAtLeast(startMs + 60L)
            val (bendCents, vibratoCents, slideSemis) = analyzePitchContour(contours, sF, eF, midi)
            rawResult.add(
                RawNoteEvent(
                    startTimeMs = startMs,
                    endTimeMs = endMs,
                    midiPitch = midi,
                    amplitude = amplitudes[idx].coerceIn(0.1f, 1.0f),
                    bendCents = bendCents,
                    onsetStrength = onsetStrengths[idx],
                    vibratoDepthCents = vibratoCents,
                    slideDeltaSemitones = slideSemis
                )
            )
        }

        // Deduplicate near-identical overlapping events on same MIDI pitch
        val sorted = rawResult.sortedBy { it.startTimeMs }
        val deduped = ArrayList<RawNoteEvent>(sorted.size)
        for (ev in sorted) {
            val dup = deduped.lastOrNull {
                it.midiPitch == ev.midiPitch && abs(it.startTimeMs - ev.startTimeMs) <= 65L
            }
            if (dup == null) {
                deduped.add(ev)
            } else if (ev.amplitude > dup.amplitude) {
                deduped[deduped.lastIndex] = ev
            }
        }
        return suppressHarmonicAndBleedGhosts(deduped, profile.sensitivity)
    }

    private fun getInferredOnsets(
        onsets: Array<FloatArray>,
        frames: Array<FloatArray>,
        nDiff: Int = 2
    ): Array<FloatArray> {
        val nFrames = frames.size
        var maxOnset = 1e-6f
        for (t in 0 until nFrames) {
            for (f in 0 until N_FREQ_BINS_NOTES) {
                if (onsets[t][f] > maxOnset) maxOnset = onsets[t][f]
            }
        }
        val frameDiff = Array(nFrames) { FloatArray(N_FREQ_BINS_NOTES) }
        var maxDiff = 1e-6f
        for (t in nDiff until nFrames) {
            for (f in 0 until N_FREQ_BINS_NOTES) {
                var minD = Float.MAX_VALUE
                for (n in 1..nDiff) {
                    val d = frames[t][f] - frames[t - n][f]
                    if (d < minD) minD = d
                }
                val posD = max(0f, minD)
                frameDiff[t][f] = posD
                if (posD > maxDiff) maxDiff = posD
            }
        }
        val scale = maxOnset / maxDiff
        return Array(nFrames) { t ->
            FloatArray(N_FREQ_BINS_NOTES) { f ->
                max(onsets[t][f], frameDiff[t][f] * scale)
            }
        }
    }

    private fun modelFramesToTime(nFrames: Int): DoubleArray {
        val windowOffset = (FFT_HOP.toDouble() / SAMPLE_RATE) *
            (ANNOT_N_FRAMES - (AUDIO_N_SAMPLES.toDouble() / FFT_HOP)) + MAGIC_ALIGNMENT_OFFSET
        return DoubleArray(nFrames) { t ->
            val orig = (t.toDouble() * FFT_HOP) / SAMPLE_RATE
            val winNum = floor(t.toDouble() / ANNOT_N_FRAMES)
            (orig - windowOffset * winNum).coerceAtLeast(0.0)
        }
    }

    private fun analyzePitchContour(
        contours: Array<FloatArray>,
        startFrame: Int,
        endFrame: Int,
        midiPitch: Int
    ): Triple<Int, Int, Int> {
        val hz = GuitarTunings.midiToHz(midiPitch.toDouble())
        val centerBin = 12.0 * CONTOURS_BINS_PER_SEMITONE * (ln(hz / 27.5) / ln(2.0))
        val cCenter = centerBin.roundToInt().coerceIn(0, N_FREQ_BINS_CONTOURS - 1)
        val deltas = ArrayList<Int>((endFrame - startFrame).coerceAtLeast(1))

        for (t in startFrame until endFrame.coerceAtMost(contours.size)) {
            val lo = (cCenter - 5).coerceAtLeast(0)
            val hi = (cCenter + 7).coerceAtMost(N_FREQ_BINS_CONTOURS - 1)
            var peakIdx = cCenter
            var peakVal = 0f
            for (b in lo..hi) {
                if (contours[t][b] > peakVal) {
                    peakVal = contours[t][b]
                    peakIdx = b
                }
            }
            if (peakVal > 0.34f) {
                deltas.add(peakIdx - cCenter)
            }
        }
        if (deltas.isEmpty()) return Triple(0, 0, 0)

        val maxUpBins = deltas.maxOrNull() ?: 0
        val minDownBins = deltas.minOrNull() ?: 0

        // Vibrato: >= 3 direction reversals spanning >= 1 bin (~33 cents) around center
        var reversals = 0
        var prevDir = 0
        for (i in 1 until deltas.size) {
            val diff = deltas[i] - deltas[i - 1]
            val dir = when {
                diff > 0 -> 1
                diff < 0 -> -1
                else -> 0
            }
            if (dir != 0) {
                if (prevDir != 0 && dir != prevDir) reversals++
                prevDir = dir
            }
        }
        val spanBins = maxUpBins - minDownBins
        val vibratoCents = if (reversals >= 3 && spanBins in 1..3 && deltas.size >= 14) {
            ((spanBins * 100) / CONTOURS_BINS_PER_SEMITONE).coerceIn(33, 95)
        } else 0

        // Monotonic drift across note head vs tail -> slide
        var slideSemis = 0
        if (deltas.size >= 8) {
            val third = (deltas.size / 3).coerceAtLeast(2)
            val headMean = deltas.take(third).average()
            val tailMean = deltas.takeLast(third).average()
            val driftBins = tailMean - headMean
            if (abs(driftBins) >= 2.2 && reversals <= 2) {
                slideSemis = (driftBins / CONTOURS_BINS_PER_SEMITONE).roundToInt().coerceIn(-3, 3)
            }
        }

        val bendCents = if (maxUpBins >= 2 && vibratoCents == 0) {
            ((maxUpBins * 100) / CONTOURS_BINS_PER_SEMITONE).coerceAtMost(250)
        } else 0

        return Triple(bendCents, vibratoCents, slideSemis)
    }

    private fun averageSpectralSalience(
        grid: Array<FloatArray>,
        startFrame: Int,
        endFrame: Int,
        midi: Int
    ): Float {
        if (grid.isEmpty() || midi !in 0..88) return 0f
        val s = startFrame.coerceIn(0, grid.lastIndex)
        val e = endFrame.coerceIn(s + 1, grid.size)
        var sum = 0f
        for (t in s until e) sum += grid[t][midi]
        return sum / (e - s)
    }

    private fun averageFrameAmp(
        frames: Array<FloatArray>,
        startFrame: Int,
        endFrame: Int,
        freqIdx: Int
    ): Float {
        var sum = 0f
        var cnt = 0
        for (t in startFrame until endFrame.coerceAtMost(frames.size)) {
            sum += frames[t][freqIdx]
            cnt++
        }
        return if (cnt > 0) sum / cnt else 0f
    }
}
