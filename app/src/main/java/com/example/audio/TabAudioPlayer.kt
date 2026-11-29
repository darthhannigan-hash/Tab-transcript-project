package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.domain.TabNoteEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTimeMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val speed: Float = 1.0f,
    val toneMode: GuitarToneMode = GuitarToneMode.ACOUSTIC_CLEAN
)

class TabAudioPlayer {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var playJob: Job? = null
    private var previewJob: Job? = null
    private var audioTrack: AudioTrack? = null

    fun play(
        scope: CoroutineScope,
        events: List<TabNoteEvent>,
        totalDurationMs: Long,
        startFromMs: Long = _state.value.currentTimeMs,
        speed: Float = _state.value.speed,
        toneMode: GuitarToneMode = _state.value.toneMode
    ) {
        stopInternal()
        if (events.isEmpty()) return
        val safeTotal = totalDurationMs.coerceAtLeast(
            events.maxOf { it.startTimeMs + it.durationMs + 400L }
        )
        val clampedStart = if (startFromMs >= safeTotal - 100L) 0L else startFromMs.coerceAtLeast(0L)
        val shiftedEvents = events
            .filter { it.startTimeMs + it.durationMs >= clampedStart }
            .map { ev -> ev.copy(startTimeMs = (ev.startTimeMs - clampedStart).coerceAtLeast(0L)) }

        _state.value = PlaybackState(
            isPlaying = true,
            currentTimeMs = clampedStart,
            totalDurationMs = safeTotal,
            speed = speed,
            toneMode = toneMode
        )

        playJob = scope.launch(Dispatchers.Default) {
            val sr = AudioDecoder.TARGET_SAMPLE_RATE
            val pcm = GuitarStemSynthesizer.renderTabToPcm(shiftedEvents, sr, speed, toneMode)
            val byteSize = pcm.size * 2
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sr)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteSize.coerceAtLeast(minBuf))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            audioTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()

            val startWallMs = System.currentTimeMillis()
            while (isActive && _state.value.isPlaying) {
                val elapsed = ((System.currentTimeMillis() - startWallMs) * speed).toLong()
                val curMs = (clampedStart + elapsed).coerceAtMost(safeTotal)
                _state.value = _state.value.copy(currentTimeMs = curMs)
                if (curMs >= safeTotal) {
                    _state.value = _state.value.copy(isPlaying = false, currentTimeMs = 0L)
                    break
                }
                delay(32L)
            }
            releaseTrack()
        }
    }

    /**
     * Plays a crisp 550ms one-shot pluck preview of the tapped beat/chord using the active guitar tone
     * (Acoustic Clean or Electric Distortion) so musicians can match pitch by ear immediately.
     */
    fun previewChord(
        scope: CoroutineScope,
        events: List<TabNoteEvent>,
        toneMode: GuitarToneMode = _state.value.toneMode
    ) {
        if (events.isEmpty() || _state.value.isPlaying) return
        previewJob?.cancel()
        releaseTrack()
        val previewEvents = events.map { ev ->
            ev.copy(startTimeMs = 0L, durationMs = 480L)
        }
        previewJob = scope.launch(Dispatchers.Default) {
            val sr = AudioDecoder.TARGET_SAMPLE_RATE
            val pcm = GuitarStemSynthesizer.renderTabToPcm(previewEvents, sr, 1.0f, toneMode)
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sr)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes((pcm.size * 2).coerceAtLeast(minBuf))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            audioTrack = track
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(650L)
            if (audioTrack === track) {
                releaseTrack()
            } else {
                try {
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun pause() {
        val cur = _state.value.currentTimeMs
        stopInternal()
        _state.value = _state.value.copy(isPlaying = false, currentTimeMs = cur)
    }

    fun seekTo(ms: Long) {
        _state.value = _state.value.copy(currentTimeMs = ms.coerceAtLeast(0L))
    }

    fun setSpeed(speed: Float) {
        _state.value = _state.value.copy(speed = speed.coerceIn(0.5f, 1.5f))
    }

    fun setToneMode(mode: GuitarToneMode) {
        _state.value = _state.value.copy(toneMode = mode)
    }

    fun reset() {
        val tone = _state.value.toneMode
        stopInternal()
        _state.value = PlaybackState(toneMode = tone)
    }

    private fun stopInternal() {
        previewJob?.cancel()
        previewJob = null
        playJob?.cancel()
        playJob = null
        releaseTrack()
    }

    private fun releaseTrack() {
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
    }
}
