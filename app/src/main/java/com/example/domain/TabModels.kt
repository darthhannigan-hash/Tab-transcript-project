package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NoteTechnique(val symbol: String, val label: String) {
    NORMAL("", "Pluck"),
    BEND("b", "Bend"),
    VIBRATO("~", "Vibrato"),
    HAMMER_ON("h", "Hammer-on"),
    PULL_OFF("p", "Pull-off"),
    SLIDE("/", "Slide"),
    PALM_MUTE("pm", "Muted")
}

data class TabNoteEvent(
    val startTimeMs: Long,
    val durationMs: Long,
    /** 0 = lowest-pitched string (e.g. Low E/D), stringCount - 1 = highest-pitched string (high e) */
    val stringIndex: Int,
    val fret: Int,
    val midiPitch: Int,
    val velocity: Int,
    val bendCents: Int = 0,
    val technique: NoteTechnique = NoteTechnique.NORMAL
) {
    fun toCompactString(): String =
        "$startTimeMs|$durationMs|$stringIndex|$fret|$midiPitch|$velocity|$bendCents|${technique.name}"

    companion object {
        fun fromCompactString(raw: String): TabNoteEvent? {
            val parts = raw.split('|')
            if (parts.size < 7) return null
            val start = parts[0].toLongOrNull() ?: return null
            val dur = parts[1].toLongOrNull() ?: return null
            val str = parts[2].toIntOrNull() ?: return null
            val fret = parts[3].toIntOrNull() ?: return null
            val midi = parts[4].toIntOrNull() ?: return null
            val vel = parts[5].toIntOrNull() ?: 90
            val bend = parts[6].toIntOrNull() ?: 0
            val tech = parts.getOrNull(7)?.let { name ->
                enumValues<NoteTechnique>().firstOrNull { it.name == name }
            } ?: if (bend >= 45) NoteTechnique.BEND else NoteTechnique.NORMAL
            return TabNoteEvent(start, dur, str, fret, midi, vel, bend, tech)
        }
    }
}

data class TabBeatColumn(
    val beatIndex: Int,
    val timeMs: Long,
    val notes: List<TabNoteEvent>,
    val chordHint: String? = null
)

data class TabMeasure(
    val measureIndex: Int,
    val startTimeMs: Long,
    val durationMs: Long,
    val beatsPerMeasure: Int,
    val beatColumns: List<TabBeatColumn>
)

data class TuningCandidate(
    val tuning: GuitarTuning,
    val confidence: Float,
    val score: Float,
    val lowestDetectedHz: Float,
    val lowestDetectedNote: String,
    val matchedOpenStrings: Int,
    val reason: String
)

data class TuningAnalysisResult(
    val topTuning: GuitarTuning,
    val confidence: Float,
    val centsOffset: Float,
    val detectedLowestHz: Float,
    val detectedLowestNote: String,
    val candidates: List<TuningCandidate>,
    val chromaProfile: List<Float>,
    val spectrumBars: List<Float>,
    val activeFrameCount: Int
)

enum class GuitarTrackRole(val label: String) {
    COMBINED("Combined Mix"),
    LEAD("Lead Guitar"),
    RHYTHM("Rhythm Guitar")
}

data class GuitarTrackData(
    val role: GuitarTrackRole,
    val events: List<TabNoteEvent>,
    val measures: List<TabMeasure>,
    val asciiTab: String
)

data class TranscriptionResult(
    val id: String = "",
    val title: String,
    val sourceLabel: String,
    val tuningAnalysis: TuningAnalysisResult,
    val selectedTuning: GuitarTuning,
    val bpm: Int,
    val firstBeatOffsetMs: Long = 0L,
    val durationSeconds: Float,
    val events: List<TabNoteEvent>,
    val measures: List<TabMeasure>,
    val asciiTab: String,
    val modelEngine: String,
    val waveformBars: List<Float> = emptyList(),
    val sensitivity: Float = 0.50f,
    val hpssEnabled: Boolean = true,
    val stripCenterVocals: Boolean = false,
    val guitarCountDetected: Int = 1,
    val dualGuitarConfidence: Float = 0f,
    val guitarDetectionSummary: String = "",
    val leadTrack: GuitarTrackData? = null,
    val rhythmTrack: GuitarTrackData? = null,
    val activeTrackRole: GuitarTrackRole = GuitarTrackRole.COMBINED
) {
    val hasDualGuitarTabs: Boolean
        get() = guitarCountDetected >= 2 && leadTrack != null && rhythmTrack != null

    fun displayedEvents(): List<TabNoteEvent> = when {
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.LEAD -> leadTrack!!.events
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.RHYTHM -> rhythmTrack!!.events
        else -> events
    }

    fun displayedMeasures(): List<TabMeasure> = when {
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.LEAD -> leadTrack!!.measures
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.RHYTHM -> rhythmTrack!!.measures
        else -> measures
    }

    fun displayedAsciiTab(): String = when {
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.LEAD -> leadTrack!!.asciiTab
        hasDualGuitarTabs && activeTrackRole == GuitarTrackRole.RHYTHM -> rhythmTrack!!.asciiTab
        else -> asciiTab
    }
}

@Keep
@IgnoreExtraProperties
data class TabTranscription(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val sourceLabel: String = "",
    val tuningId: String = "standard",
    val tuningName: String = "Standard (E A D G B E)",
    val tuningMidi: List<Long> = listOf(40L, 45L, 50L, 55L, 59L, 64L),
    val tuningConfidence: Double = 0.0,
    val centsOffset: Double = 0.0,
    val bpm: Long = 120L,
    val durationSeconds: Double = 0.0,
    val noteCount: Long = 0L,
    val sensitivity: Double = 0.50,
    val guitarCountDetected: Long = 1L,
    val guitarDetectionSummary: String = "",
    val modelEngine: String = "Spotify Basic Pitch (nmp.tflite) + Spectral HPS + Viterbi",
    val asciiTab: String = "",
    val eventsCompact: List<String> = emptyList(),
    val leadEventsCompact: List<String> = emptyList(),
    val rhythmEventsCompact: List<String> = emptyList(),
    val starred: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolveTuning(): GuitarTuning = GuitarTunings.fromSaved(
        id = tuningId,
        name = tuningName,
        midi = tuningMidi.map { it.toInt() }
    )

    fun toNoteEvents(): List<TabNoteEvent> =
        eventsCompact.mapNotNull { TabNoteEvent.fromCompactString(it) }

    fun toLeadNoteEvents(): List<TabNoteEvent> =
        leadEventsCompact.mapNotNull { TabNoteEvent.fromCompactString(it) }

    fun toRhythmNoteEvents(): List<TabNoteEvent> =
        rhythmEventsCompact.mapNotNull { TabNoteEvent.fromCompactString(it) }

    companion object {
        fun toCreateMap(
            userId: String,
            result: TranscriptionResult
        ): Map<String, Any> {
            val compact = result.events.take(2500).map { it.toCompactString() }
            val leadCompact = result.leadTrack?.events?.take(2500)?.map { it.toCompactString() }.orEmpty()
            val rhythmCompact = result.rhythmTrack?.events?.take(2500)?.map { it.toCompactString() }.orEmpty()
            return mapOf(
                "userId" to userId,
                "title" to result.title.take(120).ifBlank { "Untitled Stem" },
                "sourceLabel" to result.sourceLabel.take(120).ifBlank { "Audio Stem" },
                "tuningId" to result.selectedTuning.id.take(40),
                "tuningName" to result.selectedTuning.name.take(80),
                "tuningMidi" to result.selectedTuning.openStringMidi.map { it.toLong() },
                "tuningConfidence" to result.tuningAnalysis.confidence.toDouble().coerceIn(0.0, 1.0),
                "centsOffset" to result.tuningAnalysis.centsOffset.toDouble().coerceIn(-100.0, 100.0),
                "bpm" to result.bpm.toLong().coerceIn(30L, 300L),
                "durationSeconds" to result.durationSeconds.toDouble().coerceIn(0.0, 3600.0),
                "noteCount" to compact.size.toLong().coerceIn(0L, 10000L),
                "sensitivity" to result.sensitivity.toDouble().coerceIn(0.0, 1.0),
                "guitarCountDetected" to result.guitarCountDetected.toLong().coerceIn(1L, 2L),
                "guitarDetectionSummary" to result.guitarDetectionSummary.take(180),
                "modelEngine" to result.modelEngine.take(120).ifBlank { "Spotify Basic Pitch + Viterbi" },
                "asciiTab" to result.asciiTab.take(150000),
                "eventsCompact" to compact,
                "leadEventsCompact" to leadCompact,
                "rhythmEventsCompact" to rhythmCompact,
                "starred" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
    }
}
