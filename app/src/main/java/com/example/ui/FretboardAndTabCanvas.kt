package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.GuitarTuning
import com.example.domain.NoteTechnique
import com.example.domain.TabMeasure
import com.example.domain.TabNoteEvent
import com.example.domain.TuningAnalysisResult
import com.example.ui.theme.LocalFretForgePalette

@Composable
fun SpectralChromagramCard(
    analysis: TuningAnalysisResult,
    selectedTuning: GuitarTuning,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val pitchNames = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    val openPcs = selectedTuning.openStringMidi.map { ((it % 12) + 12) % 12 }.toSet()

    Surface(
        color = p.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SPECTRAL ENERGY & CHROMAGRAM",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Text(
                    text = "Floor: ${analysis.detectedLowestNote} (${analysis.detectedLowestHz.toInt()} Hz)",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.tertiary)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            // 32-band Log Spectrum
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.fretboardWood)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                val bars = analysis.spectrumBars
                if (bars.isNotEmpty()) {
                    val slotW = size.width / bars.size
                    val barW = (slotW * 0.65f).coerceAtLeast(2f)
                    bars.forEachIndexed { i, amp ->
                        val h = (amp.coerceIn(0.06f, 1f) * size.height)
                        val x = i * slotW + (slotW - barW) / 2f
                        val y = size.height - h
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(p.primaryLight, p.secondary.copy(alpha = 0.65f))),
                            topLeft = Offset(x, y),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 12-Bin Pitch Class Chromagram
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                analysis.chromaProfile.forEachIndexed { pc, energy ->
                    val isOpenString = pc in openPcs
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .width(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(p.fretboardWood),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(energy.coerceIn(0.08f, 1f))
                                    .background(if (isOpenString) p.tertiary else p.primaryLight.copy(alpha = 0.72f))
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = pitchNames[pc],
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(if (isOpenString) p.tertiary else p.inkSecondary),
                            fontWeight = if (isOpenString) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FretboardVisualizer(
    tuning: GuitarTuning,
    activeEvents: List<TabNoteEvent>,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val fretCount = 15
    val stringCount = tuning.stringCount
    val activeMap = activeEvents.associateBy { it.stringIndex }

    Surface(
        color = p.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE FRETBOARD • ${tuning.shortName.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Text(
                    text = if (activeEvents.isEmpty()) "Ready" else activeEvents.joinToString("  ") {
                        "${tuning.stringLabels.getOrElse(it.stringIndex) { "?" }}:${it.fret}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.primaryLight)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((stringCount * 22 + 16).dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.fretboardWood)
            ) {
                val leftPad = 36f
                val rightPad = 14f
                val topPad = 14f
                val bottomPad = 14f
                val neckW = size.width - leftPad - rightPad
                val neckH = size.height - topPad - bottomPad
                val fretW = neckW / fretCount
                val stringStep = if (stringCount > 1) neckH / (stringCount - 1) else neckH

                // Nut
                drawLine(
                    color = Color(0xFFD6CEC2),
                    start = Offset(leftPad, topPad - 4f),
                    end = Offset(leftPad, size.height - bottomPad + 4f),
                    strokeWidth = 6f
                )

                // Fret wires + pearl inlays
                val inlayFrets = setOf(3, 5, 7, 9, 12, 15)
                for (f in 1..fretCount) {
                    val x = leftPad + f * fretW
                    drawLine(
                        color = Color(0xFF5A5248),
                        start = Offset(x, topPad),
                        end = Offset(x, size.height - bottomPad),
                        strokeWidth = 2f
                    )
                    if (f in inlayFrets) {
                        val cx = x - fretW / 2f
                        if (f == 12) {
                            drawCircle(Color(0xFF3E3830), radius = 5f, center = Offset(cx, topPad + neckH * 0.30f))
                            drawCircle(Color(0xFF3E3830), radius = 5f, center = Offset(cx, topPad + neckH * 0.70f))
                        } else {
                            drawCircle(Color(0xFF3E3830), radius = 5.5f, center = Offset(cx, topPad + neckH / 2f))
                        }
                    }
                }

                // Guitar strings (high string at top, low string at bottom)
                for (s in 0 until stringCount) {
                    val visualRow = (stringCount - 1) - s
                    val y = topPad + visualRow * stringStep
                    val thickness = 1.6f + (stringCount - 1 - visualRow) * 0.48f
                    val isStruck = activeMap.containsKey(s)
                    drawLine(
                        color = if (isStruck) p.primaryLight else Color(0xFF9E8D76),
                        start = Offset(leftPad, y),
                        end = Offset(size.width - rightPad, y),
                        strokeWidth = if (isStruck) thickness + 1.4f else thickness
                    )
                }

                // Active note dots
                for ((sIdx, ev) in activeMap) {
                    val visualRow = (stringCount - 1) - sIdx
                    val y = topPad + visualRow * stringStep
                    val clampedFret = ev.fret.coerceIn(0, fretCount)
                    val cx = if (clampedFret == 0) leftPad - 16f else leftPad + (clampedFret - 0.5f) * fretW
                    val dotColor = when {
                        ev.fret == 0 -> p.tertiary
                        ev.technique == NoteTechnique.BEND -> p.secondary
                        else -> p.primaryLight
                    }
                    drawCircle(
                        color = dotColor.copy(alpha = 0.28f),
                        radius = 15f,
                        center = Offset(cx, y)
                    )
                    drawCircle(
                        color = dotColor,
                        radius = 9.5f,
                        center = Offset(cx, y)
                    )
                }
            }
        }
    }
}

@Composable
fun InteractiveTabSheet(
    measures: List<TabMeasure>,
    tuning: GuitarTuning,
    playheadMs: Long,
    isPlaying: Boolean,
    selectedTimeMs: Long? = null,
    onSeekMs: (Long) -> Unit,
    onSelectBeat: (Long, List<TabNoteEvent>) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val listState = rememberLazyListState()
    val activeMeasureIdx = measures.indexOfLast { playheadMs >= it.startTimeMs }.coerceAtLeast(0)

    LaunchedEffect(activeMeasureIdx, isPlaying) {
        if (isPlaying && activeMeasureIdx in measures.indices) {
            listState.animateScrollToItem(activeMeasureIdx)
        }
    }

    Surface(
        color = p.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(vertical = 14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "INTERACTIVE TABLATURE",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Text(
                    text = "${measures.size} Measures • Tap beat to hear & match",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkMuted)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                // Sticky Tuning String Labels Column (high to low)
                Column(
                    modifier = Modifier
                        .padding(start = 12.dp, top = 26.dp, end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    for (s in (tuning.stringCount - 1) downTo 0) {
                        Box(
                            modifier = Modifier
                                .height(22.dp)
                                .width(26.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(p.surfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tuning.stringLabels.getOrElse(s) { "-" },
                                style = MaterialTheme.typography.labelMedium,
                                color = p.ink(p.primaryLight),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(measures, key = { it.measureIndex }) { measure ->
                        MeasureCard(
                            measure = measure,
                            tuning = tuning,
                            playheadMs = playheadMs,
                            selectedTimeMs = selectedTimeMs,
                            isActiveMeasure = measure.measureIndex - 1 == activeMeasureIdx,
                            onSeekMs = onSeekMs,
                            onSelectBeat = onSelectBeat
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasureCard(
    measure: TabMeasure,
    tuning: GuitarTuning,
    playheadMs: Long,
    selectedTimeMs: Long?,
    isActiveMeasure: Boolean,
    onSeekMs: (Long) -> Unit,
    onSelectBeat: (Long, List<TabNoteEvent>) -> Unit
) {
    val p = LocalFretForgePalette.current
    val stringCount = tuning.stringCount
    val colsBySlot = measure.beatColumns.associateBy { it.beatIndex }
    val slotIndices = (0 until measure.beatsPerMeasure * 4 step 1).filter { slot ->
        colsBySlot.containsKey(slot) || slot % 2 == 0
    }
    val measureWidth = (slotIndices.size * 28 + 20).coerceAtLeast(156).dp

    Column(
        modifier = Modifier
            .width(measureWidth)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActiveMeasure) p.surfaceElevated else p.bg.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = if (isActiveMeasure) p.primaryLight.copy(alpha = 0.55f) else p.outline,
                shape = RoundedCornerShape(10.dp)
            )
            .padding(vertical = 6.dp)
    ) {
        // Measure header + chord hint
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "M${measure.measureIndex}",
                style = MaterialTheme.typography.labelSmall,
                color = p.ink(if (isActiveMeasure) p.primaryLight else p.inkMuted)
            )
            val chord = measure.beatColumns.firstNotNullOfOrNull { it.chordHint }
            if (chord != null) {
                Text(
                    text = chord,
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.tertiary),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))

        // Tab grid with string lines + beat columns
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            // Horizontal string lines background
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(stringCount) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(p.outline)
                        )
                    }
                }
            }

            // Playhead cursor inside active measure
            if (isActiveMeasure && measure.durationMs > 0L) {
                val frac = ((playheadMs - measure.startTimeMs).toFloat() / measure.durationMs).coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier.matchParentSize()
                ) {
                    val x = frac * size.width
                    drawLine(
                        color = p.primaryLight,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 3f
                    )
                }
            }

            // Beat columns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (slot in slotIndices) {
                    val col = colsBySlot[slot]
                    val slotTimeMs = measure.startTimeMs + ((slot.toFloat() / (measure.beatsPerMeasure * 4)) * measure.durationMs).toLong()
                    val targetMs = col?.timeMs ?: slotTimeMs
                    val isNearPlayhead = isActiveMeasure && kotlin.math.abs(playheadMs - slotTimeMs) <= 130L
                    val isSelectedCol = selectedTimeMs != null && kotlin.math.abs(selectedTimeMs - targetMs) <= 40L
                    val byString = col?.notes?.associateBy { it.stringIndex } ?: emptyMap()

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isSelectedCol) p.primary.copy(alpha = 0.16f) else Color.Transparent
                            )
                            .clickable {
                                onSeekMs(targetMs)
                                onSelectBeat(targetMs, col?.notes.orEmpty())
                            },
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        for (s in (stringCount - 1) downTo 0) {
                            val note = byString[s]
                            Box(
                                modifier = Modifier.height(22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (note != null) {
                                    val bgColor = when {
                                        isNearPlayhead -> p.primary
                                        isSelectedCol -> p.primaryContainer
                                        note.fret == 0 -> p.tertiaryContainer
                                        note.technique == NoteTechnique.BEND -> p.secondaryContainer
                                        note.technique == NoteTechnique.HAMMER_ON ||
                                            note.technique == NoteTechnique.PULL_OFF ||
                                            note.technique == NoteTechnique.SLIDE -> p.primaryContainer
                                        note.technique == NoteTechnique.VIBRATO -> p.tertiaryContainer
                                        else -> p.surfaceConsole
                                    }
                                    val txtColor = when {
                                        isNearPlayhead -> p.onPrimary
                                        isSelectedCol -> p.primaryLight
                                        note.fret == 0 -> p.tertiary
                                        note.technique == NoteTechnique.BEND -> p.secondary
                                        note.technique == NoteTechnique.HAMMER_ON ||
                                            note.technique == NoteTechnique.PULL_OFF ||
                                            note.technique == NoteTechnique.SLIDE -> p.primaryLight
                                        note.technique == NoteTechnique.VIBRATO -> p.tertiary
                                        else -> p.inkPrimary
                                    }
                                    val suffix = if (note.technique == NoteTechnique.PALM_MUTE) "" else note.technique.symbol
                                    val label = note.fret.toString() + suffix
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(bgColor)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = p.ink(txtColor),
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
