package com.example.audio

import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.NoteTechnique
import com.example.domain.TabBeatColumn
import com.example.domain.TabMeasure
import com.example.domain.TabNoteEvent
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dynamic Programming (Viterbi) Fretboard Optimization Engine
 * Inspired by open-source `tuttut` & `AutoTab` fretboard graph pathfinding.
 *
 * Maps polyphonic pitch events `(startMs, midi, bendCents)` onto physically playable
 * `(stringIndex, fret)` coordinates for ANY detected/selected GuitarTuning.
 */
object ViterbiTabSolver {

    private const val MAX_FRET = 22
    private const val CHORD_GROUP_WINDOW_MS = 55L
    private const val MAX_SOLVER_COMBOS = 96

    private data class FretCandidate(
        val rawNote: RawNoteEvent,
        val stringIndex: Int,
        val fret: Int
    )

    private data class ChordAssignment(
        val notes: List<FretCandidate>,
        val centroidFret: Float,
        val localCost: Float
    )

    fun solveTablature(
        rawNotes: List<RawNoteEvent>,
        tuning: GuitarTuning,
        bpm: Int,
        durationSeconds: Float,
        firstBeatOffsetMs: Long = 0L
    ): Triple<List<TabNoteEvent>, List<TabMeasure>, String> {
        if (rawNotes.isEmpty()) {
            val emptyMeasure = listOf(TabMeasure(1, firstBeatOffsetMs, ((60_000.0 / bpm) * 4).toLong(), 4, emptyList()))
            return Triple(emptyList(), emptyMeasure, buildAsciiTab(emptyMeasure, tuning))
        }

        // 1. Group simultaneous/strummed notes into chord slices
        val sorted = rawNotes.sortedBy { it.startTimeMs }
        val slices = ArrayList<List<RawNoteEvent>>()
        var currentGroup = ArrayList<RawNoteEvent>()
        var anchorTime = sorted.first().startTimeMs

        for (ev in sorted) {
            if (ev.startTimeMs - anchorTime <= CHORD_GROUP_WINDOW_MS) {
                // Keep distinct MIDI pitches per chord slice
                if (currentGroup.none { it.midiPitch == ev.midiPitch }) {
                    currentGroup.add(ev)
                }
            } else {
                slices.add(currentGroup.take(tuning.stringCount))
                currentGroup = ArrayList()
                currentGroup.add(ev)
                anchorTime = ev.startTimeMs
            }
        }
        if (currentGroup.isNotEmpty()) {
            slices.add(currentGroup.take(tuning.stringCount))
        }

        // 2. Enumerate playable string/fret assignments for each chord slice
        val sliceOptions = slices.map { group ->
            enumerateChordAssignments(group, tuning)
        }

        // 3. Viterbi Dynamic Programming across slices to minimize hand-shift & uncomfortable stretches
        val nSlices = sliceOptions.size
        val dpCost = Array(nSlices) { FloatArray(0) }
        val dpBack = Array(nSlices) { IntArray(0) }

        dpCost[0] = FloatArray(sliceOptions[0].size) { idx -> sliceOptions[0][idx].localCost }
        dpBack[0] = IntArray(sliceOptions[0].size) { -1 }

        for (t in 1 until nSlices) {
            val curOpts = sliceOptions[t]
            val prevOpts = sliceOptions[t - 1]
            dpCost[t] = FloatArray(curOpts.size) { Float.MAX_VALUE / 2 }
            dpBack[t] = IntArray(curOpts.size) { 0 }

            for (cIdx in curOpts.indices) {
                val cur = curOpts[cIdx]
                var bestPrev = 0
                var bestTotal = Float.MAX_VALUE / 2
                for (pIdx in prevOpts.indices) {
                    val prev = prevOpts[pIdx]
                    val transition = computeTransitionCost(prev, cur)
                    val total = dpCost[t - 1][pIdx] + cur.localCost + transition
                    if (total < bestTotal) {
                        bestTotal = total
                        bestPrev = pIdx
                    }
                }
                dpCost[t][cIdx] = bestTotal
                dpBack[t][cIdx] = bestPrev
            }
        }

        // Backtrack optimal path
        var bestLastIdx = 0
        var bestLastCost = Float.MAX_VALUE
        for (i in dpCost[nSlices - 1].indices) {
            if (dpCost[nSlices - 1][i] < bestLastCost) {
                bestLastCost = dpCost[nSlices - 1][i]
                bestLastIdx = i
            }
        }
        val chosen = IntArray(nSlices)
        var cursor = bestLastIdx
        for (t in (nSlices - 1) downTo 0) {
            chosen[t] = cursor
            cursor = dpBack[t][cursor]
        }

        // Build TabNoteEvents with Songsterr-style expressive technique classification
        val tabEvents = ArrayList<TabNoteEvent>()
        val lastNoteByString = HashMap<Int, TabNoteEvent>()
        for (t in 0 until nSlices) {
            val sliceStart = slices[t].minOf { it.startTimeMs }
            val assignment = sliceOptions[t][chosen[t]]
            for (fc in assignment.notes) {
                val dur = (fc.rawNote.endTimeMs - fc.rawNote.startTimeMs).coerceAtLeast(80L)
                val prevOnSameString = lastNoteByString[fc.stringIndex]
                val isLegatoFollowUp = prevOnSameString != null &&
                    (sliceStart - prevOnSameString.startTimeMs) in 40L..290L &&
                    fc.rawNote.onsetStrength < 0.38f

                val tech = when {
                    fc.rawNote.bendCents >= 60 -> NoteTechnique.BEND
                    fc.rawNote.vibratoDepthCents >= 33 && dur >= 280L -> NoteTechnique.VIBRATO
                    kotlin.math.abs(fc.rawNote.slideDeltaSemitones) >= 1 -> NoteTechnique.SLIDE
                    isLegatoFollowUp && prevOnSameString != null && fc.fret > prevOnSameString.fret -> NoteTechnique.HAMMER_ON
                    isLegatoFollowUp && prevOnSameString != null && fc.fret < prevOnSameString.fret -> NoteTechnique.PULL_OFF
                    dur <= 130L -> NoteTechnique.PALM_MUTE
                    else -> NoteTechnique.NORMAL
                }
                val builtEvent = TabNoteEvent(
                    startTimeMs = sliceStart,
                    durationMs = dur,
                    stringIndex = fc.stringIndex,
                    fret = fc.fret,
                    midiPitch = fc.rawNote.midiPitch,
                    velocity = (fc.rawNote.amplitude * 127f).roundToInt().coerceIn(35, 127),
                    bendCents = fc.rawNote.bendCents,
                    technique = tech
                )
                tabEvents.add(builtEvent)
                lastNoteByString[fc.stringIndex] = builtEvent
            }
        }

        val measures = quantizeToMeasures(
            events = tabEvents,
            tuning = tuning,
            bpm = bpm,
            durationSeconds = durationSeconds,
            firstBeatOffsetMs = firstBeatOffsetMs
        )
        val ascii = buildAsciiTab(measures, tuning)
        return Triple(tabEvents, measures, ascii)
    }

    fun reSolveForTuning(
        existingEvents: List<TabNoteEvent>,
        newTuning: GuitarTuning,
        bpm: Int,
        durationSeconds: Float,
        firstBeatOffsetMs: Long = 0L
    ): Triple<List<TabNoteEvent>, List<TabMeasure>, String> {
        val raw = existingEvents.map { ev ->
            RawNoteEvent(
                startTimeMs = ev.startTimeMs,
                endTimeMs = ev.startTimeMs + ev.durationMs,
                midiPitch = ev.midiPitch,
                amplitude = ev.velocity / 127f,
                bendCents = ev.bendCents,
                onsetStrength = when (ev.technique) {
                    NoteTechnique.HAMMER_ON, NoteTechnique.PULL_OFF -> 0.25f
                    else -> 0.65f
                },
                vibratoDepthCents = if (ev.technique == NoteTechnique.VIBRATO) 45 else 0,
                slideDeltaSemitones = if (ev.technique == NoteTechnique.SLIDE) 1 else 0
            )
        }
        return solveTablature(raw, newTuning, bpm, durationSeconds, firstBeatOffsetMs)
    }

    private fun enumerateChordAssignments(
        group: List<RawNoteEvent>,
        tuning: GuitarTuning
    ): List<ChordAssignment> {
        val perNoteOptions = group.map { note ->
            val opts = ArrayList<FretCandidate>()
            for (s in 0 until tuning.stringCount) {
                val fret = note.midiPitch - tuning.openStringMidi[s]
                if (fret in 0..MAX_FRET) {
                    opts.add(FretCandidate(note, s, fret))
                }
            }
            // If out of tuning range (e.g. remapped to a higher tuning), octave-fold softly to preserve note
            if (opts.isEmpty()) {
                var foldedMidi = note.midiPitch
                while (foldedMidi < tuning.lowestMidi) foldedMidi += 12
                while (foldedMidi > tuning.highestOpenMidi + MAX_FRET) foldedMidi -= 12
                for (s in 0 until tuning.stringCount) {
                    val fret = foldedMidi - tuning.openStringMidi[s]
                    if (fret in 0..MAX_FRET) {
                        opts.add(FretCandidate(note.copy(midiPitch = foldedMidi), s, fret))
                    }
                }
            }
            opts
        }.filter { it.isNotEmpty() }

        if (perNoteOptions.isEmpty()) {
            return listOf(ChordAssignment(emptyList(), 0f, 0f))
        }

        val results = ArrayList<ChordAssignment>()
        val usedStrings = BooleanArray(tuning.stringCount)
        val current = ArrayList<FretCandidate>(perNoteOptions.size)

        fun backtrack(depth: Int) {
            if (results.size >= MAX_SOLVER_COMBOS) return
            if (depth == perNoteOptions.size) {
                results.add(scoreLocalChord(current.toList()))
                return
            }
            for (cand in perNoteOptions[depth]) {
                if (!usedStrings[cand.stringIndex]) {
                    usedStrings[cand.stringIndex] = true
                    current.add(cand)
                    backtrack(depth + 1)
                    current.removeAt(current.lastIndex)
                    usedStrings[cand.stringIndex] = false
                }
            }
        }

        backtrack(0)

        // Fallback if simultaneous polyphony couldn't find non-colliding strings: greedy pick
        if (results.isEmpty()) {
            val greedy = ArrayList<FretCandidate>()
            val taken = BooleanArray(tuning.stringCount)
            for (opts in perNoteOptions) {
                val pick = opts.firstOrNull { !taken[it.stringIndex] } ?: opts.first()
                taken[pick.stringIndex] = true
                greedy.add(pick)
            }
            results.add(scoreLocalChord(greedy))
        }

        return results.sortedBy { it.localCost }.take(24)
    }

    private fun scoreLocalChord(notes: List<FretCandidate>): ChordAssignment {
        val fretted = notes.filter { it.fret > 0 }.map { it.fret }
        val openCount = notes.count { it.fret == 0 }
        val minFret = fretted.minOrNull() ?: 0
        val maxFret = fretted.maxOrNull() ?: 0
        val span = if (fretted.size >= 2) maxFret - minFret else 0
        val centroid = if (fretted.isNotEmpty()) fretted.average().toFloat() else 0f

        var cost = 0f
        // Reward open strings (characteristic of natural guitar voicings)
        cost -= openCount * 1.15f
        // Slight preference for lower comfortable neck positions (frets 0..12)
        cost += centroid * 0.42f
        if (maxFret > 15) cost += (maxFret - 15) * 0.8f
        // Heavy penalty for impossible hand stretches (> 4 frets)
        if (span > 4) {
            cost += (span - 4) * 5.5f
        } else if (span > 0) {
            cost += span * 0.45f
        }
        // Slight string-order naturalness penalty if higher pitch sits on lower string awkwardly
        for (i in 0 until notes.size) {
            for (j in i + 1 until notes.size) {
                val a = notes[i]
                val b = notes[j]
                if (a.rawNote.midiPitch > b.rawNote.midiPitch && a.stringIndex < b.stringIndex) {
                    cost += 0.9f
                }
            }
        }
        return ChordAssignment(notes, centroid, cost)
    }

    private fun computeTransitionCost(prev: ChordAssignment, cur: ChordAssignment): Float {
        if (prev.notes.isEmpty() || cur.notes.isEmpty()) return 0f
        var cost = 0f
        // Fretboard hand shift distance (ignoring pure open-string chords)
        val prevHasFret = prev.notes.any { it.fret > 0 }
        val curHasFret = cur.notes.any { it.fret > 0 }
        if (prevHasFret && curHasFret) {
            val shift = abs(cur.centroidFret - prev.centroidFret)
            cost += shift * 0.85f
            if (shift > 5f) cost += (shift - 5f) * 1.6f
        }
        // Legato / pedal continuity bonus when repeating same pitch on same string
        for (cn in cur.notes) {
            val sameStringPitch = prev.notes.any {
                it.stringIndex == cn.stringIndex && abs(it.fret - cn.fret) <= 2
            }
            if (sameStringPitch) cost -= 0.35f
        }
        return cost
    }

    fun quantizeToMeasures(
        events: List<TabNoteEvent>,
        tuning: GuitarTuning,
        bpm: Int,
        durationSeconds: Float,
        beatsPerMeasure: Int = 4,
        firstBeatOffsetMs: Long = 0L
    ): List<TabMeasure> {
        val beatMs = (60_000.0 / bpm.coerceIn(40, 240))
        val sixteenthMs = beatMs / 4.0
        val measureMs = (beatMs * beatsPerMeasure).toLong().coerceAtLeast(1000L)
        val totalMs = maxOf(
            (durationSeconds * 1000L).toLong(),
            events.maxOfOrNull { it.startTimeMs + it.durationMs } ?: (firstBeatOffsetMs + measureMs)
        )
        val effectiveSpanMs = (totalMs - firstBeatOffsetMs).coerceAtLeast(measureMs)
        val measureCount = ((effectiveSpanMs + measureMs - 1) / measureMs).toInt().coerceIn(1, 128)

        // Snap each event to nearest 16th-note grid slot relative to detected downbeat offset
        val quantizedBySlot = HashMap<Int, MutableList<TabNoteEvent>>()
        for (ev in events) {
            val relMs = (ev.startTimeMs - firstBeatOffsetMs).coerceAtLeast(0L)
            val slot = (relMs / sixteenthMs).roundToInt().coerceAtLeast(0)
            val list = quantizedBySlot.getOrPut(slot) { ArrayList() }
            if (list.none { it.stringIndex == ev.stringIndex }) {
                list.add(ev)
            }
        }

        val slotsPerMeasure = beatsPerMeasure * 4
        return (0 until measureCount).map { mIdx ->
            val mStart = firstBeatOffsetMs + mIdx * measureMs
            val cols = ArrayList<TabBeatColumn>()
            for (s in 0 until slotsPerMeasure) {
                val globalSlot = mIdx * slotsPerMeasure + s
                val slotNotes = quantizedBySlot[globalSlot]
                if (!slotNotes.isNullOrEmpty()) {
                    val chordHint = if (slotNotes.size >= 3) inferChordHint(slotNotes) else null
                    cols.add(
                        TabBeatColumn(
                            beatIndex = s,
                            timeMs = firstBeatOffsetMs + (globalSlot * sixteenthMs).roundToInt().toLong(),
                            notes = slotNotes.sortedBy { it.stringIndex },
                            chordHint = chordHint
                        )
                    )
                }
            }
            TabMeasure(
                measureIndex = mIdx + 1,
                startTimeMs = mStart,
                durationMs = measureMs,
                beatsPerMeasure = beatsPerMeasure,
                beatColumns = cols
            )
        }
    }

    private fun inferChordHint(notes: List<TabNoteEvent>): String? {
        val pcs = notes.map { ((it.midiPitch % 12) + 12) % 12 }.distinct().sorted()
        if (pcs.size < 2) return null
        val root = notes.minByOrNull { it.midiPitch }?.midiPitch ?: return null
        val rootPc = ((root % 12) + 12) % 12
        val rootName = GuitarTunings.midiToNoteName(root, includeOctave = false)
        val intervals = pcs.map { (it - rootPc + 12) % 12 }.toSet()
        return when {
            intervals.containsAll(setOf(0, 4, 7)) -> rootName
            intervals.containsAll(setOf(0, 3, 7)) -> "${rootName}m"
            intervals.containsAll(setOf(0, 5, 7)) -> "${rootName}sus4"
            intervals.containsAll(setOf(0, 7)) && intervals.size == 2 -> "${rootName}5"
            else -> null
        }
    }

    fun buildAsciiTab(measures: List<TabMeasure>, tuning: GuitarTuning): String {
        if (measures.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("# FretForge Tablature | Tuning: ${tuning.name}")
        val highToLow = (tuning.stringCount - 1 downTo 0)
        val chunks = measures.chunked(3)
        for (chunk in chunks) {
            val lineBuilders = Array(tuning.stringCount) { sIdx ->
                val label = tuning.stringLabels[sIdx].padEnd(2, ' ')
                StringBuilder("$label|")
            }
            for (measure in chunk) {
                val colsBySlot = measure.beatColumns.associateBy { it.beatIndex }
                val totalSlots = measure.beatsPerMeasure * 4
                for (slot in 0 until totalSlots) {
                    val col = colsBySlot[slot]
                    if (col == null) {
                        if (slot % 2 == 0) {
                            for (s in 0 until tuning.stringCount) lineBuilders[s].append("-")
                        }
                    } else {
                        val width = col.notes.maxOf { n ->
                            val suffix = if (n.technique == NoteTechnique.PALM_MUTE) "" else n.technique.symbol
                            (n.fret.toString() + suffix).length
                        }.coerceAtLeast(1) + 1
                        val byString = col.notes.associateBy { it.stringIndex }
                        for (s in 0 until tuning.stringCount) {
                            val ev = byString[s]
                            if (ev != null) {
                                val suffix = if (ev.technique == NoteTechnique.PALM_MUTE) "" else ev.technique.symbol
                                val token = ev.fret.toString() + suffix
                                lineBuilders[s].append(token.padEnd(width, '-'))
                            } else {
                                lineBuilders[s].append("-".repeat(width))
                            }
                        }
                    }
                }
                for (s in 0 until tuning.stringCount) lineBuilders[s].append("|")
            }
            for (s in highToLow) {
                sb.appendLine(lineBuilders[s].toString())
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }
}
