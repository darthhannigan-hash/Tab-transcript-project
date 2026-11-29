package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioDecoder
import com.example.audio.AudioRecorderController
import com.example.audio.BasicPitchInferenceCache
import com.example.audio.BasicPitchTranscriber
import com.example.audio.DecodedAudio
import com.example.audio.GuitarStemSynthesizer
import com.example.audio.GuitarStreamSeparator
import com.example.audio.GuitarToneMode
import com.example.audio.PlaybackState
import com.example.audio.RawNoteEvent
import com.example.audio.RecordingState
import com.example.audio.SafAudioItem
import com.example.audio.SensitivityProfile
import com.example.audio.SpectralAnalyzer
import com.example.audio.SpectralPreProcessor
import com.example.audio.TabAudioPlayer
import com.example.audio.ViterbiTabSolver
import com.example.data.TabRepository
import com.example.domain.GuitarTrackData
import com.example.domain.GuitarTrackRole
import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.TabNoteEvent
import com.example.domain.TabTranscription
import com.example.domain.TranscriptionResult
import com.example.domain.TuningAnalysisResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PipelineStage {
    IDLE,
    DECODING,
    ANALYZING_TUNING,
    TUNING_READY,
    TRANSCRIBING_ML,
    COMPLETE,
    ERROR
}

data class StudioUiState(
    val stage: PipelineStage = PipelineStage.IDLE,
    val progress: Float = 0f,
    val statusMessage: String = "Pick an audio file from your phone, link a stems folder, or record live guitar.",
    val decodedAudio: DecodedAudio? = null,
    val tuningAnalysis: TuningAnalysisResult? = null,
    val selectedTuning: GuitarTuning = GuitarTunings.STANDARD_E,
    val estimatedBpm: Int = 112,
    val estimatedFirstBeatMs: Long = 0L,
    val sensitivity: Float = 0.50f,
    val hpssEnabled: Boolean = true,
    val stripCenterVocals: Boolean = false,
    val linkedFolderUri: String? = null,
    val linkedFolderLabel: String = "",
    val folderStems: List<SafAudioItem> = emptyList(),
    val rawInferenceCache: BasicPitchInferenceCache? = null,
    val rawNotes: List<RawNoteEvent> = emptyList(),
    val activeTab: TranscriptionResult? = null,
    val isSaving: Boolean = false,
    val snackbarMessage: String? = null,
    val errorMessage: String? = null
)

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Success(val items: List<TabTranscription>) : LibraryUiState
    data class Error(val message: String) : LibraryUiState
}

class FretForgeViewModel(
    private val repository: TabRepository,
    private val transcriber: BasicPitchTranscriber,
    private val currentUserId: String
) : ViewModel() {

    private val recorder = AudioRecorderController()
    private val player = TabAudioPlayer()
    private var redecodeJob: Job? = null
    private var cleanedSamples: FloatArray? = null

    val recordingState: StateFlow<RecordingState> = recorder.state
    val playbackState: StateFlow<PlaybackState> = player.state

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    val libraryState: StateFlow<LibraryUiState> = repository.observeTranscriptions(currentUserId)
        .map<List<TabTranscription>, LibraryUiState> { LibraryUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing saved tabs", rootError)
            emit(LibraryUiState.Error(rootError.message ?: "Failed to load saved tabs."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LibraryUiState.Loading
        )

    fun restoreLinkedFolder(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedTone = prefs.getString(KEY_GUITAR_TONE_MODE, null)
        val restoredMode = GuitarToneMode.entries.firstOrNull { it.name == savedTone } ?: GuitarToneMode.ACOUSTIC_CLEAN
        player.setToneMode(restoredMode)

        val savedUriStr = prefs.getString(KEY_LINKED_FOLDER_URI, null) ?: return
        val treeUri = runCatching { Uri.parse(savedUriStr) }.getOrNull() ?: return
        val hasPersisted = context.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
        if (!hasPersisted) {
            prefs.edit().remove(KEY_LINKED_FOLDER_URI).apply()
            return
        }
        scanLinkedFolder(context.applicationContext, treeUri, announce = false)
    }

    fun linkStemsFolder(context: Context, treeUri: Uri) {
        val appCtx = context.applicationContext
        try {
            appCtx.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LINKED_FOLDER_URI, treeUri.toString())
            .apply()
        scanLinkedFolder(appCtx, treeUri, announce = true)
    }

    fun refreshLinkedFolder(context: Context) {
        val uriStr = _studioState.value.linkedFolderUri ?: return
        val treeUri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
        scanLinkedFolder(context.applicationContext, treeUri, announce = true)
    }

    fun clearLinkedFolder(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LINKED_FOLDER_URI)
            .apply()
        _studioState.value = _studioState.value.copy(
            linkedFolderUri = null,
            linkedFolderLabel = "",
            folderStems = emptyList(),
            snackbarMessage = "Unlinked phone stems folder"
        )
    }

    private fun scanLinkedFolder(appCtx: Context, treeUri: Uri, announce: Boolean) {
        viewModelScope.launch {
            val folderLabel = runCatching {
                DocumentsContract.getTreeDocumentId(treeUri)?.substringAfterLast(':')?.ifBlank { "Stems Folder" }
            }.getOrNull() ?: "Stems Folder"
            val stems = AudioDecoder.listAudioFilesInTree(appCtx, treeUri)
            _studioState.value = _studioState.value.copy(
                linkedFolderUri = treeUri.toString(),
                linkedFolderLabel = folderLabel,
                folderStems = stems,
                snackbarMessage = if (announce) {
                    if (stems.isEmpty()) "No audio stems found in $folderLabel"
                    else "Found ${stems.size} audio stem${if (stems.size == 1) "" else "s"} in $folderLabel"
                } else _studioState.value.snackbarMessage
            )
        }
    }

    fun loadAudioUri(context: Context, uri: Uri) {
        player.reset()
        cleanedSamples = null
        viewModelScope.launch {
            _studioState.value = _studioState.value.copy(
                stage = PipelineStage.DECODING,
                progress = 0.25f,
                rawInferenceCache = null,
                statusMessage = "Decoding audio stem from storage...",
                errorMessage = null
            )
            try {
                val decoded = AudioDecoder.decodeUri(context.applicationContext, uri)
                runStage1TuningAnalysis(decoded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Audio decoding failed", e)
                _studioState.value = _studioState.value.copy(
                    stage = PipelineStage.ERROR,
                    errorMessage = e.localizedMessage ?: "Could not decode this audio file."
                )
            }
        }
    }

    fun loadBuiltInPreset(presetId: String) {
        player.reset()
        cleanedSamples = null
        viewModelScope.launch {
            _studioState.value = _studioState.value.copy(
                stage = PipelineStage.DECODING,
                progress = 0.25f,
                rawInferenceCache = null,
                statusMessage = "Generating Karplus-Strong guitar stem...",
                errorMessage = null
            )
            try {
                val decoded = withContext(Dispatchers.Default) {
                    GuitarStemSynthesizer.synthesizePreset(presetId)
                }
                runStage1TuningAnalysis(decoded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Preset generation failed", e)
                _studioState.value = _studioState.value.copy(
                    stage = PipelineStage.ERROR,
                    errorMessage = e.localizedMessage ?: "Failed to synthesize stem."
                )
            }
        }
    }

    fun startRecording() {
        player.reset()
        cleanedSamples = null
        try {
            recorder.startRecording(viewModelScope)
            _studioState.value = _studioState.value.copy(
                errorMessage = null,
                rawInferenceCache = null,
                statusMessage = "Recording live guitar stem..."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Recording failed to start", e)
            _studioState.value = _studioState.value.copy(
                errorMessage = e.localizedMessage ?: "Microphone unavailable."
            )
        }
    }

    fun stopRecordingAndAnalyze() {
        viewModelScope.launch {
            val recorded = recorder.stopRecording()
            if (recorded == null || recorded.samples.size < AudioDecoder.TARGET_SAMPLE_RATE / 2) {
                _studioState.value = _studioState.value.copy(
                    snackbarMessage = "Recording too short — play at least 1 second of guitar."
                )
                return@launch
            }
            runStage1TuningAnalysis(recorded)
        }
    }

    fun toggleHpssEnabled(enabled: Boolean) {
        val current = _studioState.value
        if (current.hpssEnabled == enabled) return
        _studioState.value = current.copy(hpssEnabled = enabled)
        val decoded = current.decodedAudio ?: return
        if (current.stage != PipelineStage.TRANSCRIBING_ML) {
            viewModelScope.launch { runStage1TuningAnalysis(decoded) }
        }
    }

    fun toggleStripCenterVocals(enabled: Boolean) {
        val current = _studioState.value
        if (current.stripCenterVocals == enabled) return
        _studioState.value = current.copy(stripCenterVocals = enabled)
        val decoded = current.decodedAudio ?: return
        if (current.stage != PipelineStage.TRANSCRIBING_ML) {
            viewModelScope.launch { runStage1TuningAnalysis(decoded) }
        }
    }

    private suspend fun runStage1TuningAnalysis(decoded: DecodedAudio) {
        val hpss = _studioState.value.hpssEnabled
        val stripVocals = _studioState.value.stripCenterVocals && decoded.hasStereoSeparation
        _studioState.value = _studioState.value.copy(
            stage = PipelineStage.ANALYZING_TUNING,
            progress = 0.55f,
            decodedAudio = decoded,
            rawInferenceCache = null,
            statusMessage = if (hpss) {
                "Stage 1: Isolating guitar harmonics (HPSS) & running FFT tuning ID..."
            } else {
                "Stage 1: Running FFT + Harmonic Product Spectrum tuning analysis..."
            },
            errorMessage = null
        )
        val (isolated, analysis, beatGrid) = withContext(Dispatchers.Default) {
            val clean = SpectralPreProcessor.preprocessForGuitar(
                samples = decoded.samples,
                sideSamples = decoded.sideSamples,
                sampleRate = decoded.sampleRate,
                hpssEnabled = hpss,
                stripCenterVocals = stripVocals
            )
            val tuningRes = SpectralAnalyzer.identifyTuning(clean, decoded.sampleRate)
            val grid = SpectralAnalyzer.estimateBeatGrid(clean, decoded.sampleRate)
            Triple(clean, tuningRes, grid)
        }
        cleanedSamples = isolated
        _studioState.value = _studioState.value.copy(
            stage = PipelineStage.TUNING_READY,
            progress = 1f,
            decodedAudio = decoded,
            tuningAnalysis = analysis,
            selectedTuning = analysis.topTuning,
            estimatedBpm = beatGrid.bpm,
            estimatedFirstBeatMs = beatGrid.firstBeatOffsetMs,
            statusMessage = "Tuning identified: ${analysis.topTuning.shortName} (${(analysis.confidence * 100).toInt()}% confidence) • ${beatGrid.bpm} BPM."
        )
    }

    fun selectTuningForStage2(tuning: GuitarTuning) {
        _studioState.value = _studioState.value.copy(selectedTuning = tuning)
    }

    fun updateSensitivity(newSensitivity: Float, redecodeIfActive: Boolean = false) {
        val clamped = newSensitivity.coerceIn(0f, 1f)
        _studioState.value = _studioState.value.copy(sensitivity = clamped)
        val cache = _studioState.value.rawInferenceCache
        val active = _studioState.value.activeTab
        if (redecodeIfActive && cache != null && active != null) {
            redecodeJob?.cancel()
            redecodeJob = viewModelScope.launch {
                player.reset()
                val result = withContext(Dispatchers.Default) {
                    val rawNotes = transcriber.decodeFromCache(cache, active.selectedTuning, clamped)
                    rawNotes to buildTranscriptionResult(
                        existingId = active.id,
                        title = active.title,
                        sourceLabel = active.sourceLabel,
                        tuningAnalysis = active.tuningAnalysis,
                        tuning = active.selectedTuning,
                        bpm = active.bpm,
                        firstBeatOffsetMs = active.firstBeatOffsetMs,
                        durationSeconds = active.durationSeconds,
                        waveformBars = active.waveformBars,
                        sensitivity = clamped,
                        hpssEnabled = active.hpssEnabled,
                        stripCenterVocals = active.stripCenterVocals,
                        rawNotes = rawNotes,
                        preferredRole = active.activeTrackRole
                    )
                }
                _studioState.value = _studioState.value.copy(
                    rawNotes = result.first,
                    activeTab = result.second,
                    statusMessage = "Re-filtered (${SensitivityProfile.fromSensitivity(clamped).label}): ${result.second.events.size} notes."
                )
            }
        }
    }

    fun selectTrackRole(role: GuitarTrackRole) {
        val active = _studioState.value.activeTab ?: return
        if (!active.hasDualGuitarTabs && role != GuitarTrackRole.COMBINED) return
        if (active.activeTrackRole == role) return
        player.reset()
        _studioState.value = _studioState.value.copy(
            activeTab = active.copy(activeTrackRole = role)
        )
    }

    fun runStage2Transcription(onCompleteNavigateToTab: () -> Unit = {}) {
        val current = _studioState.value
        val decoded = current.decodedAudio ?: return
        val analysis = current.tuningAnalysis ?: return
        val tuning = current.selectedTuning
        val bpm = current.estimatedBpm
        val firstBeatMs = current.estimatedFirstBeatMs
        val sensitivity = current.sensitivity
        val samplesForMl = cleanedSamples ?: decoded.samples

        player.reset()
        viewModelScope.launch {
            _studioState.value = _studioState.value.copy(
                stage = PipelineStage.TRANSCRIBING_ML,
                progress = 0.05f,
                statusMessage = "Stage 2: Initializing Spotify Basic Pitch (nmp.tflite)...",
                errorMessage = null
            )
            try {
                val cache = transcriber.runInference(
                    samples = samplesForMl,
                    centsOffset = analysis.centsOffset
                ) { prog, msg ->
                    _studioState.value = _studioState.value.copy(
                        progress = prog,
                        statusMessage = msg
                    )
                } ?: return@launch

                _studioState.value = _studioState.value.copy(
                    progress = 0.84f,
                    statusMessage = "Suppressing harmonic ghosts, separating Lead/Rhythm & solving fretboard..."
                )

                val (rawNotes, result) = withContext(Dispatchers.Default) {
                    val decodedNotes = transcriber.decodeFromCache(cache, tuning, sensitivity)
                    val cleanTitle = decoded.displayName.substringBeforeLast('.').ifBlank { "Transcribed Stem" }
                    val built = buildTranscriptionResult(
                        existingId = "",
                        title = cleanTitle,
                        sourceLabel = decoded.displayName,
                        tuningAnalysis = analysis,
                        tuning = tuning,
                        bpm = bpm,
                        firstBeatOffsetMs = firstBeatMs,
                        durationSeconds = decoded.durationSeconds,
                        waveformBars = decoded.waveformBars,
                        sensitivity = sensitivity,
                        hpssEnabled = current.hpssEnabled,
                        stripCenterVocals = current.stripCenterVocals && decoded.hasStereoSeparation,
                        rawNotes = decodedNotes,
                        preferredRole = null
                    )
                    decodedNotes to built
                }

                _studioState.value = _studioState.value.copy(
                    stage = PipelineStage.COMPLETE,
                    progress = 1f,
                    rawInferenceCache = cache,
                    rawNotes = rawNotes,
                    activeTab = result,
                    statusMessage = "Transcribed ${result.events.size} notes across ${result.measures.size} measures (${result.guitarCountDetected} guitar${if (result.guitarCountDetected > 1) "s" else ""})."
                )
                onCompleteNavigateToTab()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Stage 2 transcription failed", e)
                _studioState.value = _studioState.value.copy(
                    stage = PipelineStage.ERROR,
                    errorMessage = e.localizedMessage ?: "ML transcription failed."
                )
            }
        }
    }

    private fun buildTranscriptionResult(
        existingId: String,
        title: String,
        sourceLabel: String,
        tuningAnalysis: TuningAnalysisResult,
        tuning: GuitarTuning,
        bpm: Int,
        firstBeatOffsetMs: Long,
        durationSeconds: Float,
        waveformBars: List<Float>,
        sensitivity: Float,
        hpssEnabled: Boolean,
        stripCenterVocals: Boolean,
        rawNotes: List<RawNoteEvent>,
        preferredRole: GuitarTrackRole?
    ): TranscriptionResult {
        val (tabEvents, measures, ascii) = ViterbiTabSolver.solveTablature(
            rawNotes = rawNotes,
            tuning = tuning,
            bpm = bpm,
            durationSeconds = durationSeconds,
            firstBeatOffsetMs = firstBeatOffsetMs
        )
        val separation = GuitarStreamSeparator.analyzeAndSeparate(rawNotes, tuning)
        var leadTrack: GuitarTrackData? = null
        var rhythmTrack: GuitarTrackData? = null

        if (separation.guitarCountDetected >= 2) {
            val (leadEv, leadMeas, leadAscii) = ViterbiTabSolver.solveTablature(
                rawNotes = separation.leadNotes,
                tuning = tuning,
                bpm = bpm,
                durationSeconds = durationSeconds,
                firstBeatOffsetMs = firstBeatOffsetMs
            )
            val (rhyEv, rhyMeas, rhyAscii) = ViterbiTabSolver.solveTablature(
                rawNotes = separation.rhythmNotes,
                tuning = tuning,
                bpm = bpm,
                durationSeconds = durationSeconds,
                firstBeatOffsetMs = firstBeatOffsetMs
            )
            leadTrack = GuitarTrackData(GuitarTrackRole.LEAD, leadEv, leadMeas, leadAscii)
            rhythmTrack = GuitarTrackData(GuitarTrackRole.RHYTHM, rhyEv, rhyMeas, rhyAscii)
        }

        val resolvedRole = when {
            separation.guitarCountDetected < 2 -> GuitarTrackRole.COMBINED
            preferredRole != null -> preferredRole
            else -> GuitarTrackRole.LEAD
        }

        return TranscriptionResult(
            id = existingId,
            title = title,
            sourceLabel = sourceLabel,
            tuningAnalysis = tuningAnalysis,
            selectedTuning = tuning,
            bpm = bpm,
            firstBeatOffsetMs = firstBeatOffsetMs,
            durationSeconds = durationSeconds,
            events = tabEvents,
            measures = measures,
            asciiTab = ascii,
            modelEngine = "Spotify Basic Pitch (nmp.tflite) + HPSS + HPS + Viterbi",
            waveformBars = waveformBars,
            sensitivity = sensitivity,
            hpssEnabled = hpssEnabled,
            stripCenterVocals = stripCenterVocals,
            guitarCountDetected = separation.guitarCountDetected,
            dualGuitarConfidence = separation.dualGuitarConfidence,
            guitarDetectionSummary = separation.detectionSummary,
            leadTrack = leadTrack,
            rhythmTrack = rhythmTrack,
            activeTrackRole = resolvedRole
        )
    }

    fun remapActiveTabToTuning(newTuning: GuitarTuning) {
        val active = _studioState.value.activeTab ?: return
        player.reset()
        viewModelScope.launch {
            val updated = withContext(Dispatchers.Default) {
                val raw = _studioState.value.rawNotes
                val (events, measures, ascii) = if (raw.isNotEmpty()) {
                    ViterbiTabSolver.solveTablature(raw, newTuning, active.bpm, active.durationSeconds, active.firstBeatOffsetMs)
                } else {
                    ViterbiTabSolver.reSolveForTuning(active.events, newTuning, active.bpm, active.durationSeconds, active.firstBeatOffsetMs)
                }
                val newLead = active.leadTrack?.let { lt ->
                    val (lEv, lMeas, lAscii) = ViterbiTabSolver.reSolveForTuning(
                        lt.events, newTuning, active.bpm, active.durationSeconds, active.firstBeatOffsetMs
                    )
                    GuitarTrackData(GuitarTrackRole.LEAD, lEv, lMeas, lAscii)
                }
                val newRhythm = active.rhythmTrack?.let { rt ->
                    val (rEv, rMeas, rAscii) = ViterbiTabSolver.reSolveForTuning(
                        rt.events, newTuning, active.bpm, active.durationSeconds, active.firstBeatOffsetMs
                    )
                    GuitarTrackData(GuitarTrackRole.RHYTHM, rEv, rMeas, rAscii)
                }
                active.copy(
                    selectedTuning = newTuning,
                    events = events,
                    measures = measures,
                    asciiTab = ascii,
                    leadTrack = newLead,
                    rhythmTrack = newRhythm
                )
            }
            _studioState.value = _studioState.value.copy(
                selectedTuning = newTuning,
                activeTab = updated,
                snackbarMessage = "Re-fingered tablature for ${newTuning.shortName}"
            )
            syncUpdatedTabToCloud(updated)
        }
    }

    fun updateActiveTabBpm(delta: Int) {
        val active = _studioState.value.activeTab ?: return
        val newBpm = (active.bpm + delta).coerceIn(40, 240)
        if (newBpm == active.bpm) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.Default) {
                val m = ViterbiTabSolver.quantizeToMeasures(
                    active.events, active.selectedTuning, newBpm, active.durationSeconds, firstBeatOffsetMs = active.firstBeatOffsetMs
                )
                val ascii = ViterbiTabSolver.buildAsciiTab(m, active.selectedTuning)
                val newLead = active.leadTrack?.let { lt ->
                    val lm = ViterbiTabSolver.quantizeToMeasures(
                        lt.events, active.selectedTuning, newBpm, active.durationSeconds, firstBeatOffsetMs = active.firstBeatOffsetMs
                    )
                    lt.copy(measures = lm, asciiTab = ViterbiTabSolver.buildAsciiTab(lm, active.selectedTuning))
                }
                val newRhythm = active.rhythmTrack?.let { rt ->
                    val rm = ViterbiTabSolver.quantizeToMeasures(
                        rt.events, active.selectedTuning, newBpm, active.durationSeconds, firstBeatOffsetMs = active.firstBeatOffsetMs
                    )
                    rt.copy(measures = rm, asciiTab = ViterbiTabSolver.buildAsciiTab(rm, active.selectedTuning))
                }
                active.copy(
                    bpm = newBpm,
                    measures = m,
                    asciiTab = ascii,
                    leadTrack = newLead,
                    rhythmTrack = newRhythm
                )
            }
            _studioState.value = _studioState.value.copy(
                estimatedBpm = newBpm,
                activeTab = updated
            )
            syncUpdatedTabToCloud(updated)
        }
    }

    // --- Easy Auditory Note Matching & 1-Tap Fret/String Editing ---

    fun previewBeatNotes(events: List<TabNoteEvent>) {
        if (events.isNotEmpty()) {
            player.previewChord(viewModelScope, events)
        }
    }

    fun moveNoteToAlternateString(target: TabNoteEvent) {
        val active = _studioState.value.activeTab ?: return
        val tuning = active.selectedTuning
        val candidates = (0 until tuning.stringCount).mapNotNull { s ->
            val fret = target.midiPitch - tuning.openStringMidi[s]
            if (fret in 0..22) s to fret else null
        }
        if (candidates.size <= 1) {
            _studioState.value = _studioState.value.copy(
                snackbarMessage = "No alternate string position exists for ${GuitarTunings.midiToNoteName(target.midiPitch)}"
            )
            return
        }
        val curIdx = candidates.indexOfFirst { it.first == target.stringIndex }.coerceAtLeast(0)
        val currentList = active.displayedEvents()
        val chosen = (1..candidates.size).firstNotNullOfOrNull { offset ->
            val cand = candidates[(curIdx + offset) % candidates.size]
            val occupied = currentList.any {
                it !== target && it.stringIndex == cand.first && kotlin.math.abs(it.startTimeMs - target.startTimeMs) <= 45L
            }
            if (!occupied) cand else null
        } ?: candidates[(curIdx + 1) % candidates.size]

        val edited = target.copy(stringIndex = chosen.first, fret = chosen.second)
        applyEditedNoteToActiveTrack(active, target, edited)
        player.previewChord(viewModelScope, listOf(edited))
    }

    fun nudgeNoteFret(target: TabNoteEvent, deltaSemitones: Int) {
        val active = _studioState.value.activeTab ?: return
        val newFret = (target.fret + deltaSemitones).coerceIn(0, 22)
        if (newFret == target.fret) return
        val openMidi = active.selectedTuning.openStringMidi.getOrNull(target.stringIndex) ?: return
        val newMidi = openMidi + newFret
        val edited = target.copy(fret = newFret, midiPitch = newMidi)
        applyEditedNoteToActiveTrack(active, target, edited)
        player.previewChord(viewModelScope, listOf(edited))
    }

    fun removeNoteEvent(target: TabNoteEvent) {
        val active = _studioState.value.activeTab ?: return
        applyEditedNoteToActiveTrack(active, target, null)
    }

    private fun applyEditedNoteToActiveTrack(
        active: TranscriptionResult,
        oldNote: TabNoteEvent,
        newNote: TabNoteEvent?
    ) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.Default) {
                fun transformList(list: List<TabNoteEvent>): List<TabNoteEvent> {
                    val idx = list.indexOfFirst { it == oldNote }
                    if (idx < 0) return list
                    val m = list.toMutableList()
                    if (newNote != null) m[idx] = newNote else m.removeAt(idx)
                    return m
                }

                val targetRole = if (active.hasDualGuitarTabs) active.activeTrackRole else GuitarTrackRole.COMBINED
                var newEvents = active.events
                var newMeasures = active.measures
                var newAscii = active.asciiTab
                var newLead = active.leadTrack
                var newRhythm = active.rhythmTrack

                if (targetRole == GuitarTrackRole.COMBINED) {
                    newEvents = transformList(active.events)
                    newMeasures = ViterbiTabSolver.quantizeToMeasures(
                        newEvents, active.selectedTuning, active.bpm, active.durationSeconds,
                        firstBeatOffsetMs = active.firstBeatOffsetMs
                    )
                    newAscii = ViterbiTabSolver.buildAsciiTab(newMeasures, active.selectedTuning)
                } else if (targetRole == GuitarTrackRole.LEAD && newLead != null) {
                    val lEv = transformList(newLead.events)
                    val lm = ViterbiTabSolver.quantizeToMeasures(
                        lEv, active.selectedTuning, active.bpm, active.durationSeconds,
                        firstBeatOffsetMs = active.firstBeatOffsetMs
                    )
                    newLead = newLead.copy(events = lEv, measures = lm, asciiTab = ViterbiTabSolver.buildAsciiTab(lm, active.selectedTuning))
                } else if (targetRole == GuitarTrackRole.RHYTHM && newRhythm != null) {
                    val rEv = transformList(newRhythm.events)
                    val rm = ViterbiTabSolver.quantizeToMeasures(
                        rEv, active.selectedTuning, active.bpm, active.durationSeconds,
                        firstBeatOffsetMs = active.firstBeatOffsetMs
                    )
                    newRhythm = newRhythm.copy(events = rEv, measures = rm, asciiTab = ViterbiTabSolver.buildAsciiTab(rm, active.selectedTuning))
                }

                active.copy(
                    events = newEvents,
                    measures = newMeasures,
                    asciiTab = newAscii,
                    leadTrack = newLead,
                    rhythmTrack = newRhythm
                )
            }
            _studioState.value = _studioState.value.copy(activeTab = updated)
            syncUpdatedTabToCloud(updated)
        }
    }

    private suspend fun syncUpdatedTabToCloud(updated: TranscriptionResult) {
        if (updated.id.isNotBlank()) {
            repository.updateTranscriptionMapping(
                tabId = updated.id,
                title = updated.title,
                tuning = updated.selectedTuning,
                bpm = updated.bpm,
                events = updated.events,
                asciiTab = updated.asciiTab,
                leadEvents = updated.leadTrack?.events.orEmpty(),
                rhythmEvents = updated.rhythmTrack?.events.orEmpty()
            )
        }
    }

    fun saveActiveTabToCloud(customTitle: String? = null) {
        val active = _studioState.value.activeTab ?: return
        val toSave = if (!customTitle.isNullOrBlank()) active.copy(title = customTitle.trim()) else active
        viewModelScope.launch {
            _studioState.value = _studioState.value.copy(isSaving = true)
            val res = repository.saveTranscription(toSave)
            res.onSuccess { docId ->
                _studioState.value = _studioState.value.copy(
                    isSaving = false,
                    activeTab = toSave.copy(id = docId),
                    snackbarMessage = "Saved \"${toSave.title}\" to Cloud Tab Library"
                )
            }.onFailure { err ->
                _studioState.value = _studioState.value.copy(
                    isSaving = false,
                    snackbarMessage = err.localizedMessage ?: "Failed to save transcription"
                )
            }
        }
    }

    fun openSavedTranscription(item: TabTranscription) {
        player.reset()
        viewModelScope.launch {
            val tuning = item.resolveTuning()
            val events = item.toNoteEvents()
            val leadEvents = item.toLeadNoteEvents()
            val rhythmEvents = item.toRhythmNoteEvents()
            val bpm = item.bpm.toInt().coerceIn(30, 300)
            val dur = item.durationSeconds.toFloat().coerceAtLeast(2f)

            val (measures, leadTrack, rhythmTrack) = withContext(Dispatchers.Default) {
                val mainMeasures = ViterbiTabSolver.quantizeToMeasures(events, tuning, bpm, dur)
                val lTrack = if (item.guitarCountDetected >= 2L && leadEvents.isNotEmpty()) {
                    val lm = ViterbiTabSolver.quantizeToMeasures(leadEvents, tuning, bpm, dur)
                    GuitarTrackData(GuitarTrackRole.LEAD, leadEvents, lm, ViterbiTabSolver.buildAsciiTab(lm, tuning))
                } else null
                val rTrack = if (item.guitarCountDetected >= 2L && rhythmEvents.isNotEmpty()) {
                    val rm = ViterbiTabSolver.quantizeToMeasures(rhythmEvents, tuning, bpm, dur)
                    GuitarTrackData(GuitarTrackRole.RHYTHM, rhythmEvents, rm, ViterbiTabSolver.buildAsciiTab(rm, tuning))
                } else null
                Triple(mainMeasures, lTrack, rTrack)
            }

            val fakeAnalysis = TuningAnalysisResult(
                topTuning = tuning,
                confidence = item.tuningConfidence.toFloat(),
                centsOffset = item.centsOffset.toFloat(),
                detectedLowestHz = GuitarTunings.midiToHz(tuning.lowestMidi.toDouble()).toFloat(),
                detectedLowestNote = GuitarTunings.midiToNoteName(tuning.lowestMidi, true),
                candidates = emptyList(),
                chromaProfile = List(12) { 0.4f },
                spectrumBars = List(32) { 0.2f },
                activeFrameCount = 0
            )
            val hasDual = item.guitarCountDetected >= 2L && leadTrack != null && rhythmTrack != null
            val result = TranscriptionResult(
                id = item.id,
                title = item.title,
                sourceLabel = item.sourceLabel,
                tuningAnalysis = fakeAnalysis,
                selectedTuning = tuning,
                bpm = bpm,
                durationSeconds = dur,
                events = events,
                measures = measures,
                asciiTab = item.asciiTab.ifBlank { ViterbiTabSolver.buildAsciiTab(measures, tuning) },
                modelEngine = item.modelEngine,
                sensitivity = item.sensitivity.toFloat().coerceIn(0f, 1f),
                guitarCountDetected = item.guitarCountDetected.toInt().coerceIn(1, 2),
                guitarDetectionSummary = item.guitarDetectionSummary,
                leadTrack = leadTrack,
                rhythmTrack = rhythmTrack,
                activeTrackRole = if (hasDual) GuitarTrackRole.LEAD else GuitarTrackRole.COMBINED
            )
            _studioState.value = _studioState.value.copy(
                stage = PipelineStage.COMPLETE,
                rawInferenceCache = null,
                rawNotes = emptyList(),
                selectedTuning = tuning,
                estimatedBpm = bpm,
                estimatedFirstBeatMs = 0L,
                sensitivity = result.sensitivity,
                activeTab = result
            )
        }
    }

    fun toggleStar(tabId: String, currentStarred: Boolean) {
        viewModelScope.launch {
            val res = repository.toggleStar(tabId, !currentStarred)
            res.onFailure { err ->
                _studioState.value = _studioState.value.copy(
                    snackbarMessage = err.localizedMessage ?: "Failed to update star"
                )
            }
        }
    }

    fun renameSavedTab(tabId: String, newTitle: String) {
        viewModelScope.launch {
            val res = repository.renameTranscription(tabId, newTitle)
            res.onSuccess {
                val cur = _studioState.value.activeTab
                if (cur != null && cur.id == tabId) {
                    _studioState.value = _studioState.value.copy(activeTab = cur.copy(title = newTitle.trim()))
                }
                _studioState.value = _studioState.value.copy(snackbarMessage = "Renamed tab")
            }.onFailure { err ->
                _studioState.value = _studioState.value.copy(
                    snackbarMessage = err.localizedMessage ?: "Rename failed"
                )
            }
        }
    }

    fun deleteSavedTab(tabId: String) {
        viewModelScope.launch {
            val res = repository.deleteTranscription(tabId)
            res.onSuccess {
                _studioState.value = _studioState.value.copy(snackbarMessage = "Deleted tab")
            }.onFailure { err ->
                _studioState.value = _studioState.value.copy(
                    snackbarMessage = err.localizedMessage ?: "Delete failed"
                )
            }
        }
    }

    fun togglePlayback() {
        val active = _studioState.value.activeTab ?: return
        val eventsToPlay = active.displayedEvents()
        if (player.state.value.isPlaying) {
            player.pause()
        } else {
            val totalMs = maxOf(
                (active.durationSeconds * 1000L).toLong(),
                eventsToPlay.maxOfOrNull { it.startTimeMs + it.durationMs + 300L } ?: 1000L
            )
            player.play(
                scope = viewModelScope,
                events = eventsToPlay,
                totalDurationMs = totalMs,
                toneMode = player.state.value.toneMode
            )
        }
    }

    fun rewindPlayback() {
        val wasPlaying = player.state.value.isPlaying
        player.pause()
        player.seekTo(0L)
        if (wasPlaying) togglePlayback()
    }

    fun seekPlayback(timeMs: Long) {
        val active = _studioState.value.activeTab ?: return
        val eventsToPlay = active.displayedEvents()
        val wasPlaying = player.state.value.isPlaying
        player.seekTo(timeMs)
        if (wasPlaying) {
            val totalMs = maxOf(
                (active.durationSeconds * 1000L).toLong(),
                eventsToPlay.maxOfOrNull { it.startTimeMs + it.durationMs + 300L } ?: 1000L
            )
            player.play(
                scope = viewModelScope,
                events = eventsToPlay,
                totalDurationMs = totalMs,
                startFromMs = timeMs,
                toneMode = player.state.value.toneMode
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val active = _studioState.value.activeTab
        val wasPlaying = player.state.value.isPlaying
        player.setSpeed(speed)
        if (wasPlaying && active != null) {
            val eventsToPlay = active.displayedEvents()
            val totalMs = maxOf(
                (active.durationSeconds * 1000L).toLong(),
                eventsToPlay.maxOfOrNull { it.startTimeMs + it.durationMs + 300L } ?: 1000L
            )
            player.play(
                scope = viewModelScope,
                events = eventsToPlay,
                totalDurationMs = totalMs,
                startFromMs = player.state.value.currentTimeMs,
                speed = speed,
                toneMode = player.state.value.toneMode
            )
        }
    }

    fun setGuitarToneMode(context: Context, mode: GuitarToneMode) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GUITAR_TONE_MODE, mode.name)
            .apply()
        val active = _studioState.value.activeTab
        val wasPlaying = player.state.value.isPlaying
        val currentMs = player.state.value.currentTimeMs
        val currentSpeed = player.state.value.speed
        player.setToneMode(mode)
        if (wasPlaying && active != null) {
            val eventsToPlay = active.displayedEvents()
            val totalMs = maxOf(
                (active.durationSeconds * 1000L).toLong(),
                eventsToPlay.maxOfOrNull { it.startTimeMs + it.durationMs + 300L } ?: 1000L
            )
            player.play(
                scope = viewModelScope,
                events = eventsToPlay,
                totalDurationMs = totalMs,
                startFromMs = currentMs,
                speed = currentSpeed,
                toneMode = mode
            )
        }
    }

    fun clearSnackbar() {
        _studioState.value = _studioState.value.copy(snackbarMessage = null)
    }

    override fun onCleared() {
        super.onCleared()
        redecodeJob?.cancel()
        recorder.release()
        player.reset()
    }

    companion object {
        private const val TAG = "FretForgeVM"
        private const val PREFS_NAME = "fretforge_prefs"
        private const val KEY_LINKED_FOLDER_URI = "linked_stems_folder_uri"
        private const val KEY_GUITAR_TONE_MODE = "guitar_tone_mode"
    }
}
