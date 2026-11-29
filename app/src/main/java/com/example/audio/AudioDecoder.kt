package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

data class DecodedAudio(
    val samples: FloatArray,
    val sampleRate: Int,
    val durationSeconds: Float,
    val displayName: String,
    val waveformBars: List<Float>,
    val sideSamples: FloatArray? = null,
    val hasStereoSeparation: Boolean = false
)

data class SafAudioItem(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

object AudioDecoder {
    const val TARGET_SAMPLE_RATE = 22050
    private const val MAX_DURATION_SECONDS = 90
    private const val MAX_TARGET_SAMPLES = TARGET_SAMPLE_RATE * MAX_DURATION_SECONDS

    private val AUDIO_EXTENSIONS = setOf(
        "wav", "mp3", "m4a", "aac", "flac", "ogg", "opus", "mp4", "3gp", "webm", "wma", "aiff", "caf"
    )

    fun tryTakePersistableReadPermission(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            // GetContent / one-time URIs do not support persistable permissions; safe to ignore.
        }
    }

    suspend fun listAudioFilesInTree(context: Context, treeUri: Uri): List<SafAudioItem> =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri) ?: return@withContext emptyList()
            val results = ArrayList<SafAudioItem>()
            val queue = ArrayDeque<String>()
            queue.add(rootDocId)
            var visitedDirs = 0

            while (queue.isNotEmpty() && visitedDirs < 12 && results.size < 60) {
                val parentId = queue.removeFirst()
                visitedDirs++
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                )
                try {
                    resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                        while (cursor.moveToNext() && results.size < 60) {
                            val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                            val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: "audio_stem"
                            val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty()
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                queue.add(docId)
                            } else if (isLikelyAudioFile(name, mime)) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                results.add(SafAudioItem(docUri, name, size, mime))
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Ignore unreadable subfolders
                }
            }
            results.sortedBy { it.displayName.lowercase() }
        }

    fun isLikelyAudioFile(name: String, mime: String): Boolean {
        val lowerMime = mime.lowercase()
        if (lowerMime.startsWith("audio/") ||
            lowerMime == "application/ogg" ||
            lowerMime == "application/x-flac" ||
            lowerMime == "video/mp4"
        ) {
            return true
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in AUDIO_EXTENSIONS
    }

    suspend fun decodeUri(context: Context, uri: Uri): DecodedAudio = withContext(Dispatchers.IO) {
        tryTakePersistableReadPermission(context, uri)
        val displayName = resolveDisplayName(context, uri)

        // 1. Direct RIFF/WAV fast path (supports 8/16/24/32-bit PCM & 32-bit IEEE float stems from DAWs/Demucs/Moises)
        val wavAttempt = tryDecodeWavUri(context, uri, displayName)
        if (wavAttempt != null) {
            return@withContext wavAttempt
        }

        // 2. MediaExtractor -> MediaCodec path (with cache-file fallback for non-seekable / cloud URIs)
        decodeWithMediaCodec(context, uri, displayName)
    }

    private fun tryDecodeWavUri(context: Context, uri: Uri, displayName: String): DecodedAudio? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(12)
                if (readFully(stream, header) < 12) return null
                val riff = String(header, 0, 4, Charsets.US_ASCII)
                val wave = String(header, 8, 4, Charsets.US_ASCII)
                if (riff != "RIFF" || wave != "WAVE") return null

                // Read remaining bytes safely (up to 48 MB for raw WAV stems; larger falls back to streaming MediaExtractor)
                val remaining = readRemainingUpTo(stream, 48 * 1024 * 1024) ?: return null
                val fullBytes = ByteArray(12 + remaining.size)
                System.arraycopy(header, 0, fullBytes, 0, 12)
                System.arraycopy(remaining, 0, fullBytes, 12, remaining.size)
                decodeWavBytes(fullBytes, displayName)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Pure-JVM RIFF/WAV PCM & IEEE-float decoder (also directly unit-testable without MediaCodec).
     */
    fun decodeWavBytes(bytes: ByteArray, displayName: String = "audio_stem.wav"): DecodedAudio? {
        if (bytes.size < 44) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        if (String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") return null

        var audioFormat = -1
        var channels = 1
        var sampleRate = 44100
        var bitsPerSample = 16
        var dataOffset = -1
        var dataLength = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val payloadStart = pos + 8
            val available = (bytes.size - payloadStart).coerceAtLeast(0)
            val safeSize = min(chunkSize, available.toLong()).toInt()

            when (chunkId) {
                "fmt " -> if (safeSize >= 16) {
                    audioFormat = buf.getShort(payloadStart).toInt() and 0xFFFF
                    channels = (buf.getShort(payloadStart + 2).toInt() and 0xFFFF).coerceIn(1, 8)
                    sampleRate = buf.getInt(payloadStart + 4).coerceIn(8000, 192000)
                    bitsPerSample = buf.getShort(payloadStart + 14).toInt() and 0xFFFF
                    // WAVE_FORMAT_EXTENSIBLE: check SubFormat GUID first 2 bytes at offset 24
                    if (audioFormat == 0xFFFE && safeSize >= 26) {
                        audioFormat = buf.getShort(payloadStart + 24).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    dataOffset = payloadStart
                    dataLength = safeSize
                    break
                }
            }
            val step = chunkSize + (chunkSize and 1L) // RIFF chunks are word-aligned
            if (payloadStart + step > Int.MAX_VALUE) break
            pos = (payloadStart + step).toInt()
        }

        if (dataOffset < 0 || dataLength <= 0) return null
        if (audioFormat != 1 && audioFormat != 3) return null // PCM or IEEE Float only
        val bytesPerSample = when (bitsPerSample) {
            8 -> 1
            16 -> 2
            24 -> 3
            32 -> 4
            else -> return null
        }

        val frameBytes = bytesPerSample * channels
        val maxFrames = min(dataLength / frameBytes, sampleRate * MAX_DURATION_SECONDS)
        if (maxFrames <= 0) return null

        val mono = FloatArray(maxFrames)
        val side = if (channels >= 2) FloatArray(maxFrames) else null
        var p = dataOffset

        for (f in 0 until maxFrames) {
            var left = 0f
            var right = 0f
            var sum = 0f
            for (c in 0 until channels) {
                val sample = when {
                    audioFormat == 3 && bitsPerSample == 32 -> {
                        buf.getFloat(p).coerceIn(-1.5f, 1.5f)
                    }
                    bitsPerSample == 8 -> {
                        ((bytes[p].toInt() and 0xFF) - 128) / 128f
                    }
                    bitsPerSample == 16 -> {
                        buf.getShort(p).toFloat() / 32768f
                    }
                    bitsPerSample == 24 -> {
                        val b0 = bytes[p].toInt() and 0xFF
                        val b1 = bytes[p + 1].toInt() and 0xFF
                        val b2 = bytes[p + 2].toInt() // signed high byte
                        val v = (b2 shl 16) or (b1 shl 8) or b0
                        v / 8388608f
                    }
                    bitsPerSample == 32 -> {
                        buf.getInt(p).toFloat() / 2147483648f
                    }
                    else -> 0f
                }
                if (c == 0) left = sample
                if (c == 1) right = sample
                sum += sample
                p += bytesPerSample
            }
            mono[f] = sum / channels
            if (side != null) {
                side[f] = (left - right) * 0.5f
            }
        }

        return finalizeDecodedAudio(
            rawMono = mono,
            rawSide = side,
            sourceSampleRate = sampleRate,
            displayName = displayName
        )
    }

    private fun decodeWithMediaCodec(context: Context, uri: Uri, displayName: String): DecodedAudio {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var tempFile: File? = null
        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (_: Exception) {
                // Fallback for non-seekable / cloud SAF providers: copy stream to private cache file
                tempFile = copyUriToTempFile(context, uri, displayName)
                require(tempFile != null && tempFile.length() > 0L) {
                    "Could not open audio stream from device storage."
                }
                extractor.setDataSource(tempFile.absolutePath)
            }

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            require(audioTrackIndex >= 0 && trackFormat != null) {
                "Selected file does not contain an audio track."
            }
            extractor.selectTrack(audioTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sourceSampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val monoSamples = ArrayList<Float>(TARGET_SAMPLE_RATE * 16)
            val sideSamples = ArrayList<Float>(TARGET_SAMPLE_RATE * 16)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxSourceSamples = sourceSampleRate * MAX_DURATION_SECONDS

            while (!outputDone && monoSamples.size < maxSourceSamples) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inIdx, 0, sampleSize, extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sourceSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val safeChannels = channelCount.coerceAtLeast(1)
                            val frameCount = totalShorts / safeChannels
                            for (f in 0 until frameCount) {
                                var left = 0f
                                var right = 0f
                                var sum = 0f
                                for (c in 0 until safeChannels) {
                                    val s = shortBuf.get().toFloat() / 32768f
                                    if (c == 0) left = s
                                    if (c == 1) right = s
                                    sum += s
                                }
                                monoSamples.add(sum / safeChannels)
                                sideSamples.add(if (safeChannels >= 2) (left - right) * 0.5f else 0f)
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            require(monoSamples.isNotEmpty()) { "Decoded audio stream is empty." }
            val rawMono = FloatArray(monoSamples.size) { monoSamples[it] }
            val rawSide = if (channelCount >= 2) FloatArray(sideSamples.size) { sideSamples[it] } else null
            return finalizeDecodedAudio(rawMono, rawSide, sourceSampleRate, displayName)
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
            try {
                tempFile?.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun finalizeDecodedAudio(
        rawMono: FloatArray,
        rawSide: FloatArray?,
        sourceSampleRate: Int,
        displayName: String
    ): DecodedAudio {
        val resampledMono = resampleTo22050(rawMono, sourceSampleRate)
        val normalizedMono = normalizePeak(resampledMono)
        val duration = normalizedMono.size.toFloat() / TARGET_SAMPLE_RATE

        var processedSide: FloatArray? = null
        var hasStereoSep = false
        if (rawSide != null && rawSide.size == rawMono.size) {
            val resampledSide = resampleTo22050(rawSide, sourceSampleRate)
            val monoRms = computeRms(resampledMono)
            val sideRms = computeRms(resampledSide)
            if (monoRms > 1e-4f && sideRms / monoRms >= 0.08f) {
                hasStereoSep = true
                processedSide = normalizePeak(resampledSide)
            }
        }

        return DecodedAudio(
            samples = normalizedMono,
            sampleRate = TARGET_SAMPLE_RATE,
            durationSeconds = duration,
            displayName = displayName,
            waveformBars = computeWaveformBars(normalizedMono, 64),
            sideSamples = processedSide,
            hasStereoSeparation = hasStereoSep
        )
    }

    private fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (v in samples) sumSq += v * v
        return sqrt(sumSq / samples.size).toFloat()
    }

    private fun copyUriToTempFile(context: Context, uri: Uri, displayName: String): File? {
        val ext = displayName.substringAfterLast('.', "tmp").take(8).filter { it.isLetterOrDigit() }
            .ifBlank { "tmp" }
        val outFile = File(context.cacheDir, "fretforge_stem_${System.currentTimeMillis()}.$ext")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32768)
                }
            } ?: return null
            outFile
        } catch (_: Exception) {
            outFile.delete()
            null
        }
    }

    private fun readFully(stream: InputStream, dst: ByteArray): Int {
        var total = 0
        while (total < dst.size) {
            val n = stream.read(dst, total, dst.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun readRemainingUpTo(stream: InputStream, maxBytes: Int): ByteArray? {
        val chunks = ArrayList<ByteArray>()
        var total = 0
        val buf = ByteArray(32768)
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            chunks.add(buf.copyOf(n))
        }
        val out = ByteArray(total)
        var offset = 0
        for (c in chunks) {
            System.arraycopy(c, 0, out, offset, c.size)
            offset += c.size
        }
        return out
    }

    fun resampleTo22050(input: FloatArray, sourceRate: Int): FloatArray {
        if (input.isEmpty()) return input
        if (sourceRate == TARGET_SAMPLE_RATE) {
            return if (input.size > MAX_TARGET_SAMPLES) input.copyOf(MAX_TARGET_SAMPLES) else input
        }
        val ratio = sourceRate.toDouble() / TARGET_SAMPLE_RATE
        val outLen = min((input.size / ratio).toInt().coerceAtLeast(1), MAX_TARGET_SAMPLES)
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            out[i] = input[idx0] * (1f - frac) + input[idx1] * frac
        }
        return out
    }

    fun normalizePeak(input: FloatArray): FloatArray {
        if (input.isEmpty()) return input
        var maxAbs = 0f
        for (v in input) {
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs < 1e-5f) return input
        val gain = (0.92f / maxAbs).coerceAtMost(8f)
        return FloatArray(input.size) { (input[it] * gain).coerceIn(-1f, 1f) }
    }

    fun computeWaveformBars(samples: FloatArray, barCount: Int = 64): List<Float> {
        if (samples.isEmpty() || barCount <= 0) return List(barCount.coerceAtLeast(1)) { 0f }
        val step = (samples.size / barCount).coerceAtLeast(1)
        val bars = MutableList(barCount) { idx ->
            val start = idx * step
            val end = min(start + step, samples.size)
            if (start >= end) 0f
            else {
                var sumSq = 0.0
                for (i in start until end) {
                    val s = samples[i].toDouble()
                    sumSq += s * s
                }
                sqrt(sumSq / (end - start)).toFloat().coerceIn(0f, 1f)
            }
        }
        val peak = bars.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        return bars.map { (it / peak).coerceIn(0.06f, 1f) }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "audio_stem" } ?: "audio_stem"
    }
}
