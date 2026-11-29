package com.example.audio

import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.TuningAnalysisResult
import com.example.domain.TuningCandidate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * DSP Spectral Analysis Engine:
 * 1. Radix-2 Cooley-Tukey 4096-pt FFT with Hann windowing + parabolic interpolation
 * 2. Harmonic Product Spectrum (HPS) for accurate fundamental pitch extraction (suppressing upper harmonics)
 * 3. Stage 1 Guitar Tuning Detection (identifies tuning first from spectral floor, open-string resonance, and chromagram)
 * 4. Spectral Flux Onset & Autocorrelation BPM Tempo Estimation
 */
object SpectralAnalyzer {
    private const val FFT_SIZE = 4096
    private const val HOP_SIZE = 512
    private const val MIN_GUITAR_HZ = 52.0   // ~Ab1 (covers 7-string Drop A = 55 Hz)
    private const val MAX_GUITAR_HZ = 1400.0 // ~F6

    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }

    private val cosTable = DoubleArray(FFT_SIZE / 2) { k -> cos(-2.0 * PI * k / FFT_SIZE) }
    private val sinTable = DoubleArray(FFT_SIZE / 2) { k -> sin(-2.0 * PI * k / FFT_SIZE) }

    fun identifyTuning(samples: FloatArray, sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE): TuningAnalysisResult {
        if (samples.size < FFT_SIZE) {
            val fallback = GuitarTunings.STANDARD_E
            return TuningAnalysisResult(
                topTuning = fallback,
                confidence = 0.50f,
                centsOffset = 0f,
                detectedLowestHz = 82.41f,
                detectedLowestNote = "E2",
                candidates = GuitarTunings.ALL.take(4).mapIndexed { i, t ->
                    TuningCandidate(t, if (i == 0) 0.50f else 0.16f, 0f, 82.41f, "E2", 0, "Short audio clip fallback")
                },
                chromaProfile = List(12) { 0.2f },
                spectrumBars = List(32) { 0.1f },
                activeFrameCount = 0
            )
        }

        val midiHistogram = DoubleArray(89) // MIDI 0..88
        val chroma = DoubleArray(12)
        val spectrumBars = DoubleArray(32)
        val centsWeightedSum = DoubleArray(2) // [weightedCents, weightSum]
        val re = DoubleArray(FFT_SIZE)
        val im = DoubleArray(FFT_SIZE)
        val mag = DoubleArray(FFT_SIZE / 2)
        val hps = DoubleArray(FFT_SIZE / 4)

        // Adaptive RMS gate
        var totalSq = 0.0
        for (v in samples) totalSq += v * v
        val globalRms = sqrt(totalSq / samples.size.coerceAtLeast(1))
        val frameGate = (globalRms * 0.25).coerceAtLeast(0.008)

        var activeFrames = 0
        var pos = 0
        val maxFramesToScan = 220
        val step = (((samples.size - FFT_SIZE) / maxFramesToScan).coerceAtLeast(HOP_SIZE))

        while (pos + FFT_SIZE <= samples.size) {
            var frameSq = 0.0
            for (i in 0 until FFT_SIZE) {
                val s = samples[pos + i].toDouble()
                frameSq += s * s
            }
            val frameRms = sqrt(frameSq / FFT_SIZE)
            if (frameRms >= frameGate) {
                activeFrames++
                for (i in 0 until FFT_SIZE) {
                    re[i] = samples[pos + i].toDouble() * hannWindow[i]
                    im[i] = 0.0
                }
                fftInPlace(re, im)

                val maxBin = ((MAX_GUITAR_HZ * FFT_SIZE) / sampleRate).toInt().coerceAtMost(FFT_SIZE / 2 - 1)
                val minBin = ((MIN_GUITAR_HZ * FFT_SIZE) / sampleRate).toInt().coerceAtLeast(2)
                for (k in 0 until FFT_SIZE / 2) {
                    mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
                }

                // Populate 32 log-spaced visual spectrum bars (55 Hz .. 1400 Hz)
                for (b in 0 until 32) {
                    val fLow = MIN_GUITAR_HZ * (MAX_GUITAR_HZ / MIN_GUITAR_HZ).pow(b / 32.0)
                    val fHigh = MIN_GUITAR_HZ * (MAX_GUITAR_HZ / MIN_GUITAR_HZ).pow((b + 1) / 32.0)
                    val k0 = ((fLow * FFT_SIZE) / sampleRate).toInt().coerceIn(1, maxBin)
                    val k1 = ((fHigh * FFT_SIZE) / sampleRate).toInt().coerceIn(k0, maxBin)
                    var peak = 0.0
                    for (k in k0..k1) if (mag[k] > peak) peak = mag[k]
                    spectrumBars[b] += peak
                }

                // Harmonic Product Spectrum (2x & 3x harmonic confirmation for true fundamentals)
                val hpsLimit = (maxBin).coerceAtMost(FFT_SIZE / 6 - 1)
                for (k in minBin..hpsLimit) {
                    val m1 = mag[k]
                    val m2 = mag[k * 2]
                    val m3 = mag[k * 3]
                    // Geometric + additive harmonic salience avoids zeroing out slightly inharmonic low strings
                    hps[k] = m1 * (0.45 * m2 + 0.35 * m3 + 0.20 * m1)
                }

                // Extract top spectral fundamental peaks per frame
                for (k in (minBin + 1) until (hpsLimit - 1)) {
                    val cur = hps[k]
                    if (cur > hps[k - 1] && cur > hps[k + 1] && cur > 0.01) {
                        // Parabolic interpolation on raw magnitude near k
                        val alpha = mag[k - 1]
                        val beta = mag[k]
                        val gamma = mag[k + 1]
                        val denom = alpha - 2.0 * beta + gamma
                        val delta = if (abs(denom) > 1e-9) (0.5 * (alpha - gamma) / denom).coerceIn(-0.5, 0.5) else 0.0
                        val exactHz = (k + delta) * sampleRate / FFT_SIZE.toDouble()
                        if (exactHz in MIN_GUITAR_HZ..MAX_GUITAR_HZ) {
                            val midiExact = GuitarTunings.hzToMidi(exactHz)
                            val midiInt = midiExact.roundToInt()
                            if (midiInt in 30..84) {
                                val weight = sqrt(cur)
                                midiHistogram[midiInt] += weight
                                val pc = ((midiInt % 12) + 12) % 12
                                chroma[pc] += weight
                                val cents = (midiExact - midiInt) * 100.0
                                centsWeightedSum[0] += cents * weight
                                centsWeightedSum[1] += weight
                            }
                        }
                    }
                }
            }
            pos += step
        }

        // Normalize histograms
        val maxMidiVal = midiHistogram.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        val normMidi = DoubleArray(midiHistogram.size) { midiHistogram[it] / maxMidiVal }

        val maxChroma = chroma.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        val normChroma = List(12) { (chroma[it] / maxChroma).toFloat() }

        val maxBar = spectrumBars.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        val normBars = List(32) { (spectrumBars[it] / maxBar).toFloat().coerceIn(0.05f, 1f) }

        val avgCents = if (centsWeightedSum[1] > 1e-6) {
            (centsWeightedSum[0] / centsWeightedSum[1]).toFloat().coerceIn(-50f, 50f)
        } else 0f

        // Identify reliable lowest active fundamental (MIDI 33..55, >= 14% of peak histogram energy)
        var lowestMidi = 40
        for (m in 33..56) {
            if (normMidi[m] >= 0.14) {
                lowestMidi = m
                break
            }
        }
        val lowestHz = GuitarTunings.midiToHz(lowestMidi.toDouble()).toFloat()
        val lowestNote = GuitarTunings.midiToNoteName(lowestMidi, includeOctave = true)

        // Score all 14 guitar tunings against spectral evidence
        val rawScores = GuitarTunings.ALL.map { tuning ->
            scoreTuningCandidate(tuning, normMidi, normChroma, lowestMidi, lowestHz, lowestNote)
        }.sortedByDescending { it.score }

        // Convert top scores into calibrated probabilities via temperature-scaled softmax
        val topScore = rawScores.first().score.toDouble()
        val exps = rawScores.map { exp(((it.score - topScore) * 1.45).coerceIn(-20.0, 0.0)) }
        val expSum = exps.sum().coerceAtLeast(1e-6)
        val candidates = rawScores.mapIndexed { idx, c ->
            c.copy(confidence = (exps[idx] / expSum).toFloat().coerceIn(0.01f, 0.99f))
        }

        val winner = candidates.first()
        return TuningAnalysisResult(
            topTuning = winner.tuning,
            confidence = winner.confidence,
            centsOffset = avgCents,
            detectedLowestHz = lowestHz,
            detectedLowestNote = lowestNote,
            candidates = candidates.take(6),
            chromaProfile = normChroma,
            spectrumBars = normBars,
            activeFrameCount = activeFrames
        )
    }

    private fun scoreTuningCandidate(
        tuning: GuitarTuning,
        normMidi: DoubleArray,
        normChroma: List<Float>,
        lowestDetectedMidi: Int,
        lowestDetectedHz: Float,
        lowestDetectedNote: String
    ): TuningCandidate {
        var score = 0.0
        val tuningLow = tuning.lowestMidi

        // 1. Lowest-fundamental floor alignment (critical discriminator: E2 vs Eb2 vs D2 vs C2 vs B1)
        when {
            lowestDetectedMidi < tuningLow -> {
                // Audio contains sustained notes BELOW the tuning's lowest open string -> strong penalty
                val semitonesBelow = tuningLow - lowestDetectedMidi
                score -= 2.4 * semitonesBelow
            }
            lowestDetectedMidi == tuningLow -> {
                // Exact match of lowest open string fundamental!
                score += 2.6 + normMidi[tuningLow] * 1.4
            }
            lowestDetectedMidi == tuningLow + 1 || lowestDetectedMidi == tuningLow + 2 -> {
                // Plausible (e.g., player didn't hit lowest open string), slight preference if tuningLow is close
                score += 0.4
            }
            else -> {
                // Tuning goes much lower than anything detected -> mild parsimony penalty (avoids 7-string winning 6-string riffs)
                val unusedLow = lowestDetectedMidi - tuningLow
                score -= 0.45 * unusedLow
            }
        }

        // 2. Open-string resonance matching (open strings ring strongly & sustain longer on guitar)
        var openMatched = 0
        var openEnergy = 0.0
        for (openMidi in tuning.openStringMidi) {
            val e = normMidi[openMidi]
            openEnergy += e
            if (e >= 0.16) openMatched++
        }
        score += (openEnergy / tuning.stringCount) * 2.0 + openMatched * 0.32

        // 3. Chromagram coverage: fraction of active pitch-class energy explained by the tuning's open strings
        // (Avoids dividing by openPcs.size, which unfairly inflated 3-pitch-class open tunings over 5-PC Drop D)
        val openPcs = tuning.openStringMidi.map { ((it % 12) + 12) % 12 }.toSet()
        val totalChroma = normChroma.sum().toDouble().coerceAtLeast(1e-6)
        var pcOverlap = 0.0
        for (pc in openPcs) {
            pcOverlap += normChroma[pc]
        }
        score += (pcOverlap / totalChroma) * 2.8

        // 4. Musical clash & parsimony priors
        // Penalize Open D if natural F (minor 3rd) strongly dominates over F#
        if (tuning.id == "open_d" && normChroma[5] > 0.35f && normChroma[6] < 0.20f) {
            score -= 0.75
        }
        if (tuning.stringCount == 6) score += 0.35
        when (tuning.id) {
            "standard" -> if (lowestDetectedMidi >= 40) score += 0.55
            "drop_d" -> if (lowestDetectedMidi in 38..40) score += 0.50
            "eb_standard", "d_standard", "drop_c" -> score += 0.20
        }

        val reason = buildString {
            append("Low floor $lowestDetectedNote (${lowestDetectedHz.roundToInt()} Hz)")
            append(" • $openMatched/${tuning.stringCount} open strings active")
        }

        return TuningCandidate(
            tuning = tuning,
            confidence = 0f,
            score = score.toFloat(),
            lowestDetectedHz = lowestDetectedHz,
            lowestDetectedNote = lowestDetectedNote,
            matchedOpenStrings = openMatched,
            reason = reason
        )
    }

    data class BeatGridEstimate(
        val bpm: Int,
        val firstBeatOffsetMs: Long
    )

    /**
     * Spectral-flux onset envelope + autocorrelation tempo estimator (64..184 BPM)
     * paired with phase search to snap Measure 1 Beat 1 to the true musical downbeat.
     */
    fun estimateBeatGrid(
        samples: FloatArray,
        sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE
    ): BeatGridEstimate {
        val win = 1024
        val hop = 512
        if (samples.size < win * 8) return BeatGridEstimate(bpm = 110, firstBeatOffsetMs = 0L)

        val re = DoubleArray(win)
        val im = DoubleArray(win)
        val prevMag = DoubleArray(win / 2)
        val fluxList = ArrayList<Double>(samples.size / hop)
        val localHann = DoubleArray(win) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (win - 1))) }

        var pos = 0
        while (pos + win <= samples.size) {
            for (i in 0 until win) {
                re[i] = samples[pos + i] * localHann[i]
                im[i] = 0.0
            }
            fftInPlace(re, im)
            var flux = 0.0
            for (k in 1 until win / 2) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                val diff = m - prevMag[k]
                if (diff > 0.0) flux += diff
                prevMag[k] = m
            }
            fluxList.add(flux)
            pos += hop
        }

        if (fluxList.size < 32) return BeatGridEstimate(bpm = 110, firstBeatOffsetMs = 0L)
        val fps = sampleRate.toDouble() / hop
        val meanFlux = fluxList.average()
        val centered = DoubleArray(fluxList.size) { (fluxList[it] - meanFlux).coerceAtLeast(0.0) }

        var bestBpm = 110
        var bestScore = -1.0
        for (bpm in 64..184 step 2) {
            val lag = ((60.0 / bpm) * fps).roundToInt().coerceAtLeast(2)
            if (lag >= centered.size / 2) continue
            var sum = 0.0
            for (i in 0 until (centered.size - lag)) {
                sum += centered[i] * centered[i + lag]
            }
            val prior = 1.0 - 0.18 * abs(bpm - 112) / 100.0
            val score = sum * prior
            if (score > bestScore) {
                bestScore = score
                bestBpm = bpm
            }
        }

        // Phase search for firstBeatOffsetMs across one beat period (0 .. beatMs)
        val beatMs = 60_000.0 / bestBpm
        val hopMs = (hop * 1000.0) / sampleRate
        val totalMs = (fluxList.size * hopMs).toLong()
        val peakFlux = fluxList.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        // Find first significant musical onset to anchor count-in silence properly
        val firstSignificantFrame = fluxList.indexOfFirst { it >= peakFlux * 0.18 }.coerceAtLeast(0)
        val firstOnsetMs = (firstSignificantFrame * hopMs).toLong()

        var bestOffsetMs = 0L
        var bestPhaseScore = -1.0
        var cand = 0L
        while (cand < beatMs.toLong()) {
            var phaseScore = 0.0
            var beatIdx = 0
            var tMs = cand.toDouble()
            while (tMs < totalMs) {
                val centerFrame = (tMs / hopMs).roundToInt().coerceIn(0, fluxList.lastIndex)
                var localMax = 0.0
                for (df in -1..1) {
                    val fIdx = (centerFrame + df).coerceIn(0, fluxList.lastIndex)
                    if (fluxList[fIdx] > localMax) localMax = fluxList[fIdx]
                }
                val downbeatBoost = if (beatIdx % 4 == 0) 1.35 else 1.0
                phaseScore += localMax * downbeatBoost
                tMs += beatMs
                beatIdx++
            }
            if (phaseScore > bestPhaseScore) {
                bestPhaseScore = phaseScore
                bestOffsetMs = cand
            }
            cand += 20L
        }

        // Advance phase offset by whole beats if there is substantial leading silence before first guitar hit
        while (bestOffsetMs + beatMs * 0.75 < firstOnsetMs && bestOffsetMs + beatMs.toLong() < totalMs) {
            bestOffsetMs += beatMs.toLong()
        }

        return BeatGridEstimate(bpm = bestBpm, firstBeatOffsetMs = bestOffsetMs)
    }

    fun estimateBpm(samples: FloatArray, sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE): Int =
        estimateBeatGrid(samples, sampleRate).bpm

    /**
     * Computes a spectral salience verification map (time frame -> MIDI 33..84 strength)
     * calibrated by Stage-1 ref A4 cents offset to cross-check neural candidates against raw partials.
     */
    fun computeSpectralVerificationGrid(
        samples: FloatArray,
        sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE,
        frameHop: Int = 256,
        centsOffset: Float = 0f
    ): Array<FloatArray> {
        val win = 2048
        val numFrames = ((samples.size - win) / frameHop).coerceAtLeast(1)
        val grid = Array(numFrames) { FloatArray(89) }
        val localHann = DoubleArray(win) { i -> 0.5 * (1.0 - cos(2.0 * PI * i / (win - 1))) }
        val re = DoubleArray(win)
        val im = DoubleArray(win)
        val mag = DoubleArray(win / 2)
        val semiShift = centsOffset / 100.0

        for (f in 0 until numFrames) {
            val start = f * frameHop
            if (start + win > samples.size) break
            for (i in 0 until win) {
                re[i] = samples[start + i] * localHann[i]
                im[i] = 0.0
            }
            fftInPlace(re, im)
            for (k in 0 until win / 2) {
                mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
            }
            var framePeak = 1e-6
            for (midi in 33..84) {
                val hz = GuitarTunings.midiToHz(midi.toDouble() + semiShift)
                val k1 = ((hz * win) / sampleRate).roundToInt().coerceIn(1, win / 2 - 2)
                val k2 = ((hz * 2.0 * win) / sampleRate).roundToInt().coerceIn(1, win / 2 - 2)
                val e1 = maxOf(mag[k1 - 1], mag[k1], mag[k1 + 1])
                val e2 = maxOf(mag[k2 - 1], mag[k2], mag[k2 + 1])
                val salience = (e1 * 0.72 + e2 * 0.28).toFloat()
                grid[f][midi] = salience
                if (salience > framePeak) framePeak = salience.toDouble()
            }
            val inv = (1.0 / framePeak).toFloat()
            for (midi in 33..84) {
                grid[f][midi] = (grid[f][midi] * inv).coerceIn(0f, 1f)
            }
        }
        return grid
    }

    private fun fftInPlace(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        val tableStepBase = FFT_SIZE / n
        while (len <= n) {
            val half = len shr 1
            val step = (FFT_SIZE / len)
            var i = 0
            while (i < n) {
                var k = 0
                for (p in 0 until half) {
                    val idx = (k * tableStepBase / tableStepBase)
                    val wr = if (n == FFT_SIZE) cosTable[idx] else cos(-2.0 * PI * p / len)
                    val wi = if (n == FFT_SIZE) sinTable[idx] else sin(-2.0 * PI * p / len)
                    val u = i + p
                    val v = u + half
                    val tr = re[v] * wr - im[v] * wi
                    val ti = re[v] * wi + im[v] * wr
                    re[v] = re[u] - tr
                    im[v] = im[u] - ti
                    re[u] += tr
                    im[u] += ti
                    k += step
                }
                i += len
            }
            len = len shl 1
        }
    }
}
