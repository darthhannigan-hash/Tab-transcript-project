package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

data class RecordingState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Float = 0f,
    val liveLevel: Float = 0f,
    val liveBars: List<Float> = List(36) { 0.08f }
)

class AudioRecorderController {
    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private val capturedSamples = ArrayList<Float>(AudioDecoder.TARGET_SAMPLE_RATE * 15)

    @SuppressLint("MissingPermission")
    fun startRecording(scope: CoroutineScope) {
        if (_state.value.isRecording) return
        val sr = AudioDecoder.TARGET_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sr,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sr,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Microphone AudioRecord failed to initialize.")
        }

        synchronized(capturedSamples) {
            capturedSamples.clear()
        }
        audioRecord = recorder
        recorder.startRecording()
        _state.value = RecordingState(isRecording = true, elapsedSeconds = 0f, liveLevel = 0f)

        recordJob = scope.launch(Dispatchers.IO) {
            val readBuf = ShortArray(1024)
            val rollingBars = ArrayDeque<Float>(36)
            repeat(36) { rollingBars.addLast(0.08f) }

            while (isActive && _state.value.isRecording) {
                val read = recorder.read(readBuf, 0, readBuf.size)
                if (read > 0) {
                    var sumSq = 0.0
                    synchronized(capturedSamples) {
                        for (i in 0 until read) {
                            val f = readBuf[i].toFloat() / 32768f
                            capturedSamples.add(f)
                            sumSq += f * f
                        }
                    }
                    val rms = sqrt(sumSq / read).toFloat().coerceIn(0f, 1f)
                    val visualLevel = (rms * 4.5f).coerceIn(0.06f, 1f)
                    rollingBars.removeFirst()
                    rollingBars.addLast(visualLevel)
                    val elapsed = synchronized(capturedSamples) {
                        capturedSamples.size.toFloat() / sr
                    }
                    _state.value = RecordingState(
                        isRecording = true,
                        elapsedSeconds = elapsed,
                        liveLevel = visualLevel,
                        liveBars = rollingBars.toList()
                    )
                    if (elapsed >= 45f) {
                        break
                    }
                }
            }
        }
    }

    fun stopRecording(): DecodedAudio? {
        _state.value = _state.value.copy(isRecording = false)
        recordJob?.cancel()
        recordJob = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null

        val raw = synchronized(capturedSamples) {
            if (capturedSamples.isEmpty()) return null
            FloatArray(capturedSamples.size) { capturedSamples[it] }
        }
        val normalized = AudioDecoder.normalizePeak(raw)
        val sr = AudioDecoder.TARGET_SAMPLE_RATE
        return DecodedAudio(
            samples = normalized,
            sampleRate = sr,
            durationSeconds = normalized.size.toFloat() / sr,
            displayName = "Live Guitar Stem",
            waveformBars = AudioDecoder.computeWaveformBars(normalized, 64)
        )
    }

    fun release() {
        if (_state.value.isRecording) {
            stopRecording()
        }
    }
}
