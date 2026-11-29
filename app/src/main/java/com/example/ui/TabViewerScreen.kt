package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.audio.GuitarToneMode
import com.example.audio.PlaybackState
import com.example.domain.GuitarTrackRole
import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.TabNoteEvent
import com.example.domain.TranscriptionResult
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalFretForgePalette
import com.example.ui.theme.ShareTechMonoFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabViewerScreen(
    activeTab: TranscriptionResult?,
    playbackState: PlaybackState,
    isSaving: Boolean,
    canAdjustSensitivity: Boolean,
    onSelectTrackRole: (GuitarTrackRole) -> Unit,
    onSensitivityCommit: (Float) -> Unit,
    onTogglePlayback: () -> Unit,
    onRewind: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onChangeSpeed: (Float) -> Unit,
    onChangeToneMode: (GuitarToneMode) -> Unit,
    onOpenThemePicker: () -> Unit,
    onAdjustBpm: (Int) -> Unit,
    onRemapTuning: (GuitarTuning) -> Unit,
    onSaveToCloud: () -> Unit,
    onGoToStudio: () -> Unit,
    onNotify: (String) -> Unit,
    onPreviewNotes: (List<TabNoteEvent>) -> Unit = {},
    onMoveNoteToAlternateString: (TabNoteEvent) -> Unit = {},
    onNudgeNoteFret: (TabNoteEvent, Int) -> Unit = { _, _ -> },
    onRemoveNote: (TabNoteEvent) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val context = LocalContext.current
    var showTuningRemapSheet by remember { mutableStateOf(false) }
    var showRawAscii by remember { mutableStateOf(false) }

    if (activeTab == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(p.bg)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Surface(
                    color = p.surface,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(72.dp)
                        .border(1.dp, p.outline, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = p.primaryLight,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "No Active Tablature",
                    style = MaterialTheme.typography.headlineSmall,
                    color = p.ink()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Analyze an audio stem in Studio to detect its tuning and generate interactive guitar tablature, or open one from your Cloud Library.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = p.ink(p.inkSecondary)
                )
                Spacer(modifier = Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onGoToStudio,
                        colors = ButtonDefaults.buttonColors(containerColor = p.primary, contentColor = p.onPrimary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .border(1.dp, p.primaryLight.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    ) {
                        Text(
                            text = "Open Transcribe Studio",
                            style = MaterialTheme.typography.labelLarge,
                            color = p.ink(p.onPrimary),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenThemePicker,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Filled.Palette, contentDescription = "Themes", tint = p.primaryLight, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Themes", style = MaterialTheme.typography.labelLarge, color = p.ink())
                    }
                }
            }
        }
        return
    }

    val displayedEvents = activeTab.displayedEvents()
    val displayedMeasures = activeTab.displayedMeasures()
    val displayedAsciiTab = activeTab.displayedAsciiTab()
    var sliderSensitivity by remember(activeTab.sensitivity) { mutableStateOf(activeTab.sensitivity) }
    var selectedBeatMs by remember(activeTab.id, activeTab.activeTrackRole, displayedMeasures.size) {
        mutableStateOf(
            displayedMeasures.firstNotNullOfOrNull { m -> m.beatColumns.firstOrNull()?.timeMs }
        )
    }
    var selectedNoteIndex by remember { mutableStateOf(0) }

    val selectedBeatNotes = remember(displayedMeasures, selectedBeatMs) {
        val targetMs = selectedBeatMs ?: return@remember emptyList()
        displayedMeasures
            .flatMap { it.beatColumns }
            .minByOrNull { kotlin.math.abs(it.timeMs - targetMs) }
            ?.takeIf { kotlin.math.abs(it.timeMs - targetMs) <= 85L }
            ?.notes
            ?: emptyList()
    }

    val activeNotesAtPlayhead = remember(displayedEvents, playbackState.currentTimeMs, playbackState.isPlaying, selectedBeatNotes) {
        if (!playbackState.isPlaying && playbackState.currentTimeMs == 0L) {
            selectedBeatNotes
        } else {
            val t = playbackState.currentTimeMs
            val live = displayedEvents.filter { t >= it.startTimeMs && t <= it.startTimeMs + it.durationMs }
            if (live.isEmpty() && !playbackState.isPlaying) selectedBeatNotes else live
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Card with Song Title, Tuning Badge, BPM, Save & Theme Action
            Surface(
                color = p.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTab.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = p.ink()
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${displayedEvents.size} notes • ${displayedMeasures.size} bars • ${String.format("%.1f", activeTab.durationSeconds)}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink(p.inkSecondary)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onOpenThemePicker,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tab_theme_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Palette,
                                    contentDescription = "Choose UI theme",
                                    tint = p.primaryLight
                                )
                            }
                            Button(
                                onClick = onSaveToCloud,
                                enabled = !isSaving,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (activeTab.id.isBlank()) p.primary else p.surfaceConsole,
                                    contentColor = if (activeTab.id.isBlank()) p.onPrimary else p.tertiary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .border(1.dp, p.primaryLight.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .testTag("save_tab_button")
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (activeTab.id.isBlank()) "Save Tab" else "Update Cloud",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = p.ink(if (activeTab.id.isBlank()) p.onPrimary else p.tertiary)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Tuning Remapper + BPM Controls Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = p.surfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, p.tertiary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .testTag("remap_tuning_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("ACTIVE TUNING", style = MaterialTheme.typography.labelSmall, color = p.ink(p.tertiary))
                                    Text(
                                        text = "${activeTab.selectedTuning.shortName} (${activeTab.selectedTuning.formattedStringsLowToHigh()})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = p.ink()
                                    )
                                }
                                IconButton(
                                    onClick = { showTuningRemapSheet = true },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Tune, contentDescription = "Change tuning & re-finger", tint = p.primaryLight)
                                }
                            }
                        }

                        Surface(
                            color = p.surfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, p.outline, RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            ) {
                                IconButton(
                                    onClick = { onAdjustBpm(-4) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease BPM", tint = p.inkSecondary)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${activeTab.bpm}", style = MaterialTheme.typography.titleMedium, color = p.ink(p.primaryLight))
                                    Text("BPM", style = MaterialTheme.typography.labelSmall, color = p.ink(p.inkMuted))
                                }
                                IconButton(
                                    onClick = { onAdjustBpm(4) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase BPM", tint = p.inkSecondary)
                                }
                            }
                        }
                    }

                    if (activeTab.guitarDetectionSummary.isNotBlank() || activeTab.hasDualGuitarTabs) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = p.surfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = if (activeTab.hasDualGuitarTabs) p.primaryLight.copy(alpha = 0.55f) else p.outline,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .testTag("guitar_count_card")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (activeTab.guitarCountDetected >= 2) {
                                            "2 GUITARS DETECTED"
                                        } else {
                                            "1 GUITAR DETECTED"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(if (activeTab.guitarCountDetected >= 2) p.primaryLight else p.tertiary),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Sensitivity ${(activeTab.sensitivity * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(p.inkMuted)
                                    )
                                }
                                if (activeTab.guitarDetectionSummary.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = activeTab.guitarDetectionSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = p.ink(p.inkSecondary)
                                    )
                                }
                                if (activeTab.hasDualGuitarTabs) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val leadCount = activeTab.leadTrack?.events?.size ?: 0
                                        val rhythmCount = activeTab.rhythmTrack?.events?.size ?: 0
                                        listOf(
                                            GuitarTrackRole.LEAD to "Lead ($leadCount)",
                                            GuitarTrackRole.RHYTHM to "Rhythm ($rhythmCount)",
                                            GuitarTrackRole.COMBINED to "Combined (${activeTab.events.size})"
                                        ).forEach { (role, label) ->
                                            val isSelectedRole = activeTab.activeTrackRole == role
                                            FilterChip(
                                                selected = isSelectedRole,
                                                onClick = { onSelectTrackRole(role) },
                                                label = {
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = p.ink(if (isSelectedRole) p.onPrimary else p.inkPrimary),
                                                        fontWeight = if (isSelectedRole) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = p.primary,
                                                    selectedLabelColor = p.onPrimary,
                                                    containerColor = p.surface,
                                                    labelColor = p.inkPrimary
                                                ),
                                                modifier = Modifier.testTag("track_role_${role.name}")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (canAdjustSensitivity) {
                SensitivityControlCard(
                    sensitivity = sliderSensitivity,
                    onSensitivityChange = { sliderSensitivity = it },
                    onSensitivityChangeFinished = { onSensitivityCommit(sliderSensitivity) },
                    testTagName = "viewer_sensitivity_slider"
                )
            }

            // Live Animated Fretboard Neck
            FretboardVisualizer(
                tuning = activeTab.selectedTuning,
                activeEvents = activeNotesAtPlayhead
            )

            // Songsterr-Style Interactive Scrollable Tablature
            InteractiveTabSheet(
                measures = displayedMeasures,
                tuning = activeTab.selectedTuning,
                playheadMs = playbackState.currentTimeMs,
                isPlaying = playbackState.isPlaying,
                selectedTimeMs = selectedBeatMs,
                onSeekMs = onSeekMs,
                onSelectBeat = { timeMs, notes ->
                    selectedBeatMs = timeMs
                    selectedNoteIndex = 0
                    if (notes.isNotEmpty() && !playbackState.isPlaying) {
                        onPreviewNotes(notes)
                    }
                }
            )

            // Quick Note Match Inspector (1-tap ear check & string/fret match editing)
            if (selectedBeatNotes.isNotEmpty()) {
                val safeNoteIdx = selectedNoteIndex.coerceIn(0, selectedBeatNotes.lastIndex)
                val focusedNote = selectedBeatNotes[safeNoteIdx]
                val stringLabel = activeTab.selectedTuning.stringLabels.getOrElse(focusedNote.stringIndex) { "?" }
                val pitchLabel = GuitarTunings.midiToNoteName(focusedNote.midiPitch, includeOctave = true)

                Surface(
                    color = p.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, p.primaryLight.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .testTag("note_match_bar")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "QUICK NOTE MATCHER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.primaryLight)
                                )
                                Text(
                                    text = "String $stringLabel • Fret ${focusedNote.fret} ($pitchLabel) • ${focusedNote.technique.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = p.ink()
                                )
                            }
                            Button(
                                onClick = { onPreviewNotes(listOf(focusedNote)) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = p.primary,
                                    contentColor = p.onPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .border(1.dp, p.primaryLight.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Hear",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = p.ink(p.onPrimary),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (selectedBeatNotes.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                selectedBeatNotes.forEachIndexed { idx, ev ->
                                    val sLbl = activeTab.selectedTuning.stringLabels.getOrElse(ev.stringIndex) { "?" }
                                    val nLbl = GuitarTunings.midiToNoteName(ev.midiPitch, true)
                                    val isSelChip = idx == safeNoteIdx
                                    FilterChip(
                                        selected = isSelChip,
                                        onClick = {
                                            selectedNoteIndex = idx
                                            onPreviewNotes(listOf(ev))
                                        },
                                        label = {
                                            Text(
                                                text = "$sLbl:${ev.fret} ($nLbl)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = p.ink(if (isSelChip) p.onPrimary else p.inkPrimary)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = p.primary,
                                            selectedLabelColor = p.onPrimary,
                                            containerColor = p.surfaceElevated,
                                            labelColor = p.inkPrimary
                                        )
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onMoveNoteToAlternateString(focusedNote) },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp), tint = p.tertiary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Alt String", style = MaterialTheme.typography.labelMedium, color = p.ink())
                            }
                            OutlinedButton(
                                onClick = { onNudgeNoteFret(focusedNote, -1) },
                                enabled = focusedNote.fret > 0,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("-1 Fret", style = MaterialTheme.typography.labelMedium, color = p.ink())
                            }
                            OutlinedButton(
                                onClick = { onNudgeNoteFret(focusedNote, 1) },
                                enabled = focusedNote.fret < 22,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("+1 Fret", style = MaterialTheme.typography.labelMedium, color = p.ink())
                            }
                            OutlinedButton(
                                onClick = { onRemoveNote(focusedNote) },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = p.error)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remove", style = MaterialTheme.typography.labelMedium, color = p.ink(p.error))
                            }
                        }
                    }
                }
            }

            // Playback Transport Console + Acoustic Clean / Electric Distortion Amp Toggle
            Surface(
                color = p.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = onRewind,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .background(p.surfaceElevated)
                            ) {
                                Icon(Icons.Filled.FastRewind, contentDescription = "Rewind to start", tint = p.inkPrimary)
                            }
                            Button(
                                onClick = onTogglePlayback,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = p.primary,
                                    contentColor = p.onPrimary
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .border(1.dp, p.primaryLight.copy(alpha = 0.6f), CircleShape)
                                    .testTag("playback_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (playbackState.isPlaying) "Pause" else "Play tab audio"
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (playbackState.isPlaying) "Pause" else "Play Tab",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = p.ink(p.onPrimary),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Text(
                            text = "${formatTimeMs(playbackState.currentTimeMs)} / ${formatTimeMs((activeTab.durationSeconds * 1000).toLong())}",
                            style = MaterialTheme.typography.labelMedium,
                            color = p.ink(p.primaryLight)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Guitar Tone Toggle: Acoustic Clean vs Electric Distortion
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.surfaceElevated)
                            .border(1.dp, p.outline, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "GUITAR TONE",
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink(p.primaryLight)
                            )
                            Text(
                                text = if (playbackState.toneMode == GuitarToneMode.ACOUSTIC_CLEAN) {
                                    "Dreadnought clean body & room"
                                } else {
                                    "Tube overdrive amp & 4x12 cab"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink(p.inkSecondary)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = playbackState.toneMode == GuitarToneMode.ACOUSTIC_CLEAN,
                                onClick = { onChangeToneMode(GuitarToneMode.ACOUSTIC_CLEAN) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.MusicNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "Acoustic Clean",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(
                                            if (playbackState.toneMode == GuitarToneMode.ACOUSTIC_CLEAN) p.onPrimary else p.inkPrimary
                                        )
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = p.primary,
                                    selectedLabelColor = p.onPrimary,
                                    selectedLeadingIconColor = p.onPrimary,
                                    containerColor = p.surface,
                                    labelColor = p.inkPrimary,
                                    iconColor = p.tertiary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("tone_acoustic")
                            )

                            FilterChip(
                                selected = playbackState.toneMode == GuitarToneMode.ELECTRIC_DISTORTION,
                                onClick = { onChangeToneMode(GuitarToneMode.ELECTRIC_DISTORTION) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "Electric Distortion",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(
                                            if (playbackState.toneMode == GuitarToneMode.ELECTRIC_DISTORTION) p.onPrimary else p.inkPrimary
                                        )
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = p.primary,
                                    selectedLabelColor = p.onPrimary,
                                    selectedLeadingIconColor = p.onPrimary,
                                    containerColor = p.surface,
                                    labelColor = p.inkPrimary,
                                    iconColor = p.secondary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("tone_distortion")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Speed chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SPEED", style = MaterialTheme.typography.labelSmall, color = p.ink(p.inkMuted))
                        listOf(0.5f, 0.75f, 1.0f, 1.25f).forEach { spd ->
                            val selected = kotlin.math.abs(playbackState.speed - spd) < 0.05f
                            FilterChip(
                                selected = selected,
                                onClick = { onChangeSpeed(spd) },
                                label = {
                                    Text(
                                        text = "${spd}x",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(if (selected) p.onPrimary else p.inkPrimary)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = p.primary,
                                    selectedLabelColor = p.onPrimary,
                                    containerColor = p.surfaceElevated,
                                    labelColor = p.inkPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Export / ASCII Tab Console
            Surface(
                color = p.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showRawAscii = !showRawAscii }) {
                            Text(
                                text = if (showRawAscii) "Hide ASCII Tab" else "Preview ASCII Tab",
                                style = MaterialTheme.typography.labelLarge,
                                color = p.ink(p.primaryLight)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(activeTab.title, displayedAsciiTab))
                                    onNotify("Copied ${activeTab.activeTrackRole.label} ASCII tablature to clipboard")
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = p.inkPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy", style = MaterialTheme.typography.labelMedium, color = p.ink())
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "${activeTab.title} (${activeTab.activeTrackRole.label}) - Guitar Tab")
                                        putExtra(Intent.EXTRA_TEXT, displayedAsciiTab)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Export Guitar Tab"))
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = p.inkPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share", style = MaterialTheme.typography.labelMedium, color = p.ink())
                            }
                        }
                    }

                    AnimatedVisibility(visible = showRawAscii) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bg)
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = displayedAsciiTab,
                                fontFamily = if (p.themeId == AppThemeId.BURKE) ShareTechMonoFamily else JetBrainsMonoFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTuningRemapSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTuningRemapSheet = false },
            containerColor = p.surface
        ) {
            TuningPickerSheetContent(
                selectedTuning = activeTab.selectedTuning,
                onPickTuning = { newTuning ->
                    onRemapTuning(newTuning)
                    showTuningRemapSheet = false
                }
            )
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format("%d:%02d", mins, secs)
}
