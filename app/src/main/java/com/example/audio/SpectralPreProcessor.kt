package com.example.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Songsterr-inspired Stage 0 / Source-Isolation Pre-Processor:
 * 1. Optional Stereo Center-Vocal & Kick/Snare Cancellation (L - R side signal extraction)
 * 2. High-Pass Rumble Filter (~52 Hz) to eliminate sub-bass thump below 7-string Drop A (55 Hz)
 * 3. Harmonic-Percussive Source Separation (STFT + 2D median Wiener mask) to isolate pitched
 *    guitar strings and suppress drum/cymbal/percussive bleed before Basic Pitch & FFT analysis.
 */
object SpectralPreProcessor {
    private const val FFT_SIZE = 1024
    private const val HOP_SIZE = 256
    private const val TIME_MEDIAN_RADIUS = 4      // 9-frame (~104 ms) horizontal median for harmonic lines
    private const val FREQ_MEDIAN_RADIUS = 4      // 9-bin (~193 Hz) vertical median for percussive hits

    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }
    private val cosTable = DoubleArray(FFT_SIZE / 2) { k -> cos(-2.0 * PI * k / FFT_SIZE) }
    private val sinTable = DoubleArray(FFT_SIZE / 2) { k -> sin(-2.0 * PI * k / FFT_SIZE) }

    fun preprocessForGuitar(
        samples: FloatArray,
        sideSamples: FloatArray? = null,
        sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE,
        hpssEnabled: Boolean = true,
        stripCenterVocals: Boolean = false
    ): FloatArray {
        if (samples.size < FFT_SIZE * 2) return samples

        // 1. Optional Stereo Side Extraction (strips mono-centered vocals/kick/snare)
        val source = if (stripCenterVocals && sideSamples != null && sideSamples.size == samples.size) {
            FloatArray(samples.size) { i -> sideSamples[i] * 0.85f + samples[i] * 0.15f }
        } else {
            samples
        }

        // 2. First-order high-pass filter (~52 Hz) to strip sub-bass rumble below guitar range
        val hp = highPass52Hz(source, sampleRate)
        if (!hpssEnabled) {
            return AudioDecoder.normalizePeak(hp)
        }

        // 3. Harmonic-Percussive Source Separation (HPSS) via STFT Wiener mask
        val harmonic = extractHarmonicComponent(hp)
        // Preserve 12% of original high-passed transient attack so pluck onsets stay sharp for Basic Pitch
        val blended = FloatArray(hp.size) { i -> harmonic[i] * 0.88f + hp[i] * 0.12f }
        return AudioDecoder.normalizePeak(blended)
    }

    fun highPass52Hz(input: FloatArray, sampleRate: Int = AudioDecoder.TARGET_SAMPLE_RATE): FloatArray {
        if (input.isEmpty()) return input
        val rc = 1.0 / (2.0 * PI * 52.0)
        val dt = 1.0 / sampleRate.coerceAtLeast(8000)
        val alpha = (rc / (rc + dt)).toFloat()
        val out = FloatArray(input.size)
        var prevIn = input[0]
        var prevOut = 0f
        for (i in input.indices) {
            val cur = input[i]
            val y = alpha * (prevOut + cur - prevIn)
            out[i] = y
            prevIn = cur
            prevOut = y
        }
        return out
    }

    fun extractHarmonicComponent(input: FloatArray): FloatArray {
        if (input.size < FFT_SIZE) return input.copyOf()
        val nFrames = ((input.size - FFT_SIZE) / HOP_SIZE) + 1
        val nBins = FFT_SIZE / 2 + 1

        val specRe = Array(nFrames) { FloatArray(FFT_SIZE) }
        val specIm = Array(nFrames) { FloatArray(FFT_SIZE) }
        val mag = Array(nFrames) { FloatArray(nBins) }

        val re = DoubleArray(FFT_SIZE)
        val im = DoubleArray(FFT_SIZE)

        for (t in 0 until nFrames) {
            val start = t * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                re[i] = input[start + i].toDouble() * hannWindow[i]
                im[i] = 0.0
            }
            fft1024(re, im)
            for (k in 0 until FFT_SIZE) {
                specRe[t][k] = re[k].toFloat()
                specIm[t][k] = im[k].toFloat()
            }
            for (k in 0 until nBins) {
                mag[t][k] = sqrt(re[k] * re[k] + im[k] * im[k]).toFloat()
            }
        }

        // Reusable 9-element buffers for allocation-free median filtering
        val scratch9 = FloatArray(9)
        val out = FloatArray(input.size)
        val norm = FloatArray(input.size)

        for (t in 0 until nFrames) {
            for (k in 0 until nBins) {
                // Time-axis median -> harmonic energy
                var hCount = 0
                for (dt in -TIME_MEDIAN_RADIUS..TIME_MEDIAN_RADIUS) {
                    val tt = (t + dt).coerceIn(0, nFrames - 1)
                    scratch9[hCount++] = mag[tt][k]
                }
                val hMed = medianOfSmall(scratch9, hCount)

                // Frequency-axis median -> percussive energy
                var pCount = 0
                for (dk in -FREQ_MEDIAN_RADIUS..FREQ_MEDIAN_RADIUS) {
                    val kk = (k + dk).coerceIn(0, nBins - 1)
                    scratch9[pCount++] = mag[t][kk]
                }
                val pMed = medianOfSmall(scratch9, pCount)

                val h2 = hMed * hMed
                val p2 = pMed * pMed
                val mask = (h2 / (h2 + p2 + 1e-8f)).coerceIn(0.04f, 1.0f)

                val mr = specRe[t][k] * mask
                val mi = specIm[t][k] * mask
                re[k] = mr.toDouble()
                im[k] = -mi.toDouble() // Conjugate for IFFT via forward FFT
                if (k in 1 until (FFT_SIZE / 2)) {
                    val mirror = FFT_SIZE - k
                    re[mirror] = mr.toDouble()
                    im[mirror] = mi.toDouble()
                }
            }

            fft1024(re, im)
            val start = t * HOP_SIZE
            val invN = 1.0 / FFT_SIZE
            for (i in 0 until FFT_SIZE) {
                val w = hannWindow[i]
                val s = (re[i] * invN).toFloat() * w
                val idx = start + i
                if (idx < out.size) {
                    out[idx] += s
                    norm[idx] += w * w
                }
            }
        }

        for (i in out.indices) {
            if (norm[i] > 1e-4f) {
                out[i] /= norm[i]
            } else {
                out[i] = input[i]
            }
        }
        return out
    }

    private fun medianOfSmall(arr: FloatArray, count: Int): Float {
        // Insertion sort on <= 9 items (zero heap allocations)
        for (i in 1 until count) {
            val key = arr[i]
            var j = i - 1
            while (j >= 0 && arr[j] > key) {
                arr[j + 1] = arr[j]
                j--
            }
            arr[j + 1] = key
        }
        return arr[count / 2]
    }

    private fun fft1024(re: DoubleArray, im: DoubleArray) {
        val n = FFT_SIZE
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
        while (len <= n) {
            val half = len shr 1
            val step = n / len
            var i = 0
            while (i < n) {
                var k = 0
                for (p in 0 until half) {
                    val wr = cosTable[k]
                    val wi = sinTable[k]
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
