package com.example.audio

import com.example.domain.GuitarTuning
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class GuitarSeparationResult(
    val guitarCountDetected: Int,
    val dualGuitarConfidence: Float,
    val detectionSummary: String,
    val leadNotes: List<RawNoteEvent>,
    val rhythmNotes: List<RawNoteEvent>
)

/**
 * Polyphonic Multi-Guitar Detector & Lead/Rhythm Stream Separator.
 *
 * Analyzes overlapping note streams against physical guitar neck ergonomics:
 *  - Detects whether audio contains 1 unified guitar vs. 2 independent guitars (Lead + Rhythm)
 *    using asynchronous voice overlap, wide register separation (> 14 semitones), neck-stretch
 *    impossibility, simultaneous polyphony density, and pitch-bend decoupling.
 *  - Partitions raw MIDI events into disjoint Lead and Rhythm streams so ViterbiTabSolver can
 *    solve each guitarist's fretboard independently.
 */
object GuitarStreamSeparator {

    fun analyzeAndSeparate(
        rawNotes: List<RawNoteEvent>,
        tuning: GuitarTuning
    ): GuitarSeparationResult {
        if (rawNotes.size < 4) {
            return GuitarSeparationResult(
                guitarCountDetected = 1,
                dualGuitarConfidence = 0.08f,
                detectionSummary = "Single guitar detected • compact phrase (${rawNotes.size} notes)",
                leadNotes = rawNotes,
                rhythmNotes = emptyList()
            )
        }

        val sorted = rawNotes.sortedBy { it.startTimeMs }
        val midTuningBoundary = ((tuning.openStringMidi.getOrNull(2) ?: 50) +
            (tuning.openStringMidi.getOrNull(3) ?: 55)) / 2f + 2.5f

        var asyncDualPairs = 0
        var wideSplitCount = 0
        var unplayableStretchCount = 0
        var bendOverRhythmCount = 0
        var maxConcurrentVoices = 1

        // Group chords struck within 50ms to distinguish chord strums from two independent players
        val chordClusterIds = IntArray(sorted.size)
        var clusterId = 0
        var clusterAnchor = sorted.first().startTimeMs
        for (i in sorted.indices) {
            if (sorted[i].startTimeMs - clusterAnchor > 50L) {
                clusterId++
                clusterAnchor = sorted[i].startTimeMs
            }
            chordClusterIds[i] = clusterId
        }

        for (i in sorted.indices) {
            val a = sorted[i]
            var concurrent = 1
            var hasAsyncHigherOrLower = false
            var hasWidePartner = false

            for (j in sorted.indices) {
                if (i == j) continue
                val b = sorted[j]
                if (b.startTimeMs > a.endTimeMs) break
                val overlapMs = min(a.endTimeMs, b.endTimeMs) - max(a.startTimeMs, b.startTimeMs)
                if (overlapMs >= 55L && a.midiPitch != b.midiPitch) {
                    concurrent++
                    val onsetDiff = abs(a.startTimeMs - b.startTimeMs)
                    val pitchDiff = abs(a.midiPitch - b.midiPitch)
                    val sameStrumCluster = chordClusterIds[i] == chordClusterIds[j]

                    if (!sameStrumCluster && onsetDiff >= 65L && pitchDiff >= 5) {
                        hasAsyncHigherOrLower = true
                    }
                    if (pitchDiff >= 15) {
                        hasWidePartner = true
                        // Check if both notes require incompatible high vs low neck regions simultaneously
                        val aHighFretOnly = a.midiPitch > tuning.highestOpenMidi + 4
                        val bLowFretted = b.midiPitch in (tuning.lowestMidi + 1)..(tuning.openStringMidi.getOrNull(2)?.plus(4) ?: 54)
                        val bHighFretOnly = b.midiPitch > tuning.highestOpenMidi + 4
                        val aLowFretted = a.midiPitch in (tuning.lowestMidi + 1)..(tuning.openStringMidi.getOrNull(2)?.plus(4) ?: 54)
                        if ((aHighFretOnly && bLowFretted) || (bHighFretOnly && aLowFretted)) {
                            unplayableStretchCount++
                        }
                    }
                    if (a.bendCents >= 45 && b.midiPitch <= a.midiPitch - 7) {
                        bendOverRhythmCount++
                    }
                }
            }
            if (concurrent > maxConcurrentVoices) maxConcurrentVoices = concurrent
            if (hasAsyncHigherOrLower) asyncDualPairs++
            if (hasWidePartner) wideSplitCount++
        }

        val n = sorted.size.toFloat()
        val asyncRatio = (asyncDualPairs / n).coerceIn(0f, 1f)
        val wideRatio = (wideSplitCount / n).coerceIn(0f, 1f)
        val stretchRatio = (unplayableStretchCount / (n * 1.5f)).coerceIn(0f, 1f)
        val polyphonyBonus = if (maxConcurrentVoices > tuning.stringCount) 0.25f else 0f
        val bendBonus = if (bendOverRhythmCount >= 1) 0.14f else 0f

        val rawConfidence = (
            asyncRatio * 0.45f +
                wideRatio * 0.35f +
                stretchRatio * 0.35f +
                polyphonyBonus +
                bendBonus
            ).coerceIn(0.05f, 0.98f)

        val isDualGuitar = (rawConfidence >= 0.32f && (asyncDualPairs >= 3 || wideSplitCount >= 4 || unplayableStretchCount >= 2)) ||
            maxConcurrentVoices > tuning.stringCount

        // Score every note on Lead (+positive) vs Rhythm (-negative) scale
        val scores = FloatArray(sorted.size)
        for (i in sorted.indices) {
            val ev = sorted[i]
            var s = 0f

            // Pitch register relative to guitar neck midpoint
            val pitchDelta = ev.midiPitch - midTuningBoundary
            s += (pitchDelta / 7f).coerceIn(-2.0f, 2.2f)

            // Bends / vibrato strongly belong to Lead guitar
            if (ev.bendCents >= 45) s += 2.6f

            // Simultaneous chord membership (strums with >= 2 notes within 50ms) favors Rhythm
            val clusterNotes = sorted.filterIndexed { idx, _ -> chordClusterIds[idx] == chordClusterIds[i] }
            if (clusterNotes.size >= 2) {
                val maxInCluster = clusterNotes.maxOf { it.midiPitch }
                val minInCluster = clusterNotes.minOf { it.midiPitch }
                if (maxInCluster - minInCluster <= 14) {
                    s -= 1.4f
                } else if (ev.midiPitch == maxInCluster && ev.midiPitch >= midTuningBoundary + 3f) {
                    // Simultaneous high lead peak on top of low power chord
                    s += 1.5f
                } else if (ev.midiPitch <= minInCluster + 7) {
                    s -= 1.6f
                }
            }

            // Short low-string palm chugs or sustained bass roots belong to Rhythm
            val dur = ev.endTimeMs - ev.startTimeMs
            if (ev.midiPitch <= (tuning.openStringMidi.getOrNull(2) ?: 50) + 2) {
                if (dur <= 150L || dur >= 350L) s -= 1.2f
            }

            // Overlapping upper skyline note while lower voice rings -> Lead
            val overlapsLower = sorted.any { other ->
                other !== ev &&
                    other.midiPitch <= ev.midiPitch - 7 &&
                    min(ev.endTimeMs, other.endTimeMs) - max(ev.startTimeMs, other.startTimeMs) >= 55L
            }
            val overlapsHigher = sorted.any { other ->
                other !== ev &&
                    other.midiPitch >= ev.midiPitch + 7 &&
                    min(ev.endTimeMs, other.endTimeMs) - max(ev.startTimeMs, other.startTimeMs) >= 55L
            }
            if (overlapsLower && !overlapsHigher) s += 1.4f
            if (overlapsHigher && !overlapsLower) s -= 1.4f

            scores[i] = s
        }

        // Temporal continuity smoothing so melodic phrases stay unified on Lead and chords stay on Rhythm
        val smoothed = scores.copyOf()
        for (i in sorted.indices) {
            var neighborBias = 0f
            var weightSum = 0f
            for (j in sorted.indices) {
                if (i == j) continue
                val dt = abs(sorted[j].startTimeMs - sorted[i].startTimeMs)
                val dp = abs(sorted[j].midiPitch - sorted[i].midiPitch)
                if (dt <= 240L && dp <= 6) {
                    val w = 0.45f * (1f - dt / 260f)
                    neighborBias += scores[j] * w
                    weightSum += w
                }
            }
            if (weightSum > 0f) {
                smoothed[i] = scores[i] * 0.72f + (neighborBias / weightSum) * 0.28f
            }
        }

        var leadList = ArrayList<RawNoteEvent>()
        var rhythmList = ArrayList<RawNoteEvent>()
        for (i in sorted.indices) {
            if (smoothed[i] >= 0f) leadList.add(sorted[i]) else rhythmList.add(sorted[i])
        }

        // If 2 guitars detected but one partition ended up tiny, split cleanly by median pitch
        if (isDualGuitar && (leadList.size < 2 || rhythmList.size < 2)) {
            val medianPitch = sorted.map { it.midiPitch }.sorted()[sorted.size / 2]
            leadList = ArrayList(sorted.filter { it.midiPitch > medianPitch || (it.midiPitch == medianPitch && it.bendCents >= 45) })
            rhythmList = ArrayList(sorted.filter { it !in leadList })
        }

        val count = if (isDualGuitar) 2 else 1
        val summary = if (count == 2) {
            "2 Guitars Detected (${(rawConfidence * 100).roundToInt()}%) • ${leadList.size} Lead & ${rhythmList.size} Rhythm notes separated"
        } else {
            "1 Guitar Detected (${((1f - rawConfidence) * 100).roundToInt()}%) • Unified single-instrument stem"
        }

        return GuitarSeparationResult(
            guitarCountDetected = count,
            dualGuitarConfidence = rawConfidence,
            detectionSummary = summary,
            leadNotes = leadList,
            rhythmNotes = rhythmList
        )
    }
}
