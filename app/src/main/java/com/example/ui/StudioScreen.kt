package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.audio.GuitarStemSynthesizer
import com.example.audio.RecordingState
import com.example.audio.SensitivityProfile
import com.example.domain.GuitarTuning
import com.example.domain.GuitarTunings
import com.example.domain.TuningCategory
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.LocalFretForgePalette
import com.example.ui.theme.ThemeSelectorBar
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    studioState: StudioUiState,
    recordingState: RecordingState,
    selectedTheme: AppThemeId,
    onSelectTheme: (AppThemeId) -> Unit,
    onPickAudioUri: (android.net.Uri) -> Unit,
    onLinkStemsFolder: (android.net.Uri) -> Unit,
    onRefreshLinkedFolder: () -> Unit,
    onUnlinkFolder: () -> Unit,
    onLoadPreset: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onSelectTuning: (GuitarTuning) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onToggleHpss: (Boolean) -> Unit,
    onToggleStripCenterVocals: (Boolean) -> Unit,
    onRunStage2Transcription: () -> Unit,
    onOpenActiveTab: () -> Unit,
    onOpenPipelineInfo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val context = LocalContext.current
    var showAllTuningsSheet by remember { mutableStateOf(false) }
    var micPermissionDenied by remember { mutableStateOf(false) }

    // 1. Native Android Audio/Music picker
    val getAudioContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            onPickAudioUri(uri)
        }
    }

    // 2. Unrestricted SAF document browser (catches .wav/.flac/.ogg tagged as application/octet-stream)
    val openAnyDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onPickAudioUri(uri)
        }
    }

    // 3. Persistent Phone Stems Folder linker (zero-permission SAF OpenDocumentTree)
    val linkFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onLinkStemsFolder(treeUri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionDenied = false
            onStartRecording()
        } else {
            micPermissionDenied = true
        }
    }

    val controlsEnabled = !recordingState.isRecording && studioState.stage != PipelineStage.TRANSCRIBING_ML

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Studio Console Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, p.outline, RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_studio_hero),
                    contentDescription = "Guitar transcription studio header",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    p.bg.copy(alpha = 0.94f),
                                    p.bg.copy(alpha = 0.60f)
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FretForge Studio",
                            style = MaterialTheme.typography.headlineMedium,
                            color = p.ink()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "HPSS Isolation → Tuning ID → Basic Pitch ML",
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.ink(p.primaryLight)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Model: spotify/basic-pitch (nmp.tflite) • 22.05 kHz",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(p.inkSecondary)
                        )
                    }
                    IconButton(
                        onClick = onOpenPipelineInfo,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(p.surfaceElevated.copy(alpha = 0.85f))
                            .testTag("pipeline_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Open source model & pipeline details",
                            tint = p.inkPrimary
                        )
                    }
                }
            }

            // UI Theme Chooser (Studio, Burke, Jim, Steve, Josh)
            ThemeSelectorBar(
                selectedTheme = selectedTheme,
                onSelectTheme = onSelectTheme
            )

            // Phone Storage Stems Console (Zero-Permission SAF Access)
            Surface(
                color = p.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.outline, RoundedCornerShape(18.dp))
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
                        Text(
                            text = "PHONE STORAGE & LIVE CAPTURE",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(p.primaryLight)
                        )
                        Text(
                            text = "WAV • MP3 • M4A • FLAC • OGG",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(p.inkMuted)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { getAudioContentLauncher.launch("audio/*") },
                            enabled = controlsEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.surfaceElevated,
                                contentColor = p.inkPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(60.dp)
                                .border(1.dp, p.outline, RoundedCornerShape(14.dp))
                                .testTag("pick_audio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LibraryMusic,
                                contentDescription = null,
                                tint = p.primaryLight,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Pick Audio", style = MaterialTheme.typography.titleSmall, color = p.ink())
                                Text("Music / Audio", style = MaterialTheme.typography.labelSmall, color = p.ink(p.inkSecondary))
                            }
                        }

                        Button(
                            onClick = { openAnyDocumentLauncher.launch(arrayOf("*/*")) },
                            enabled = controlsEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.surfaceElevated,
                                contentColor = p.inkPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(60.dp)
                                .border(1.dp, p.outline, RoundedCornerShape(14.dp))
                                .testTag("import_audio_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AudioFile,
                                contentDescription = null,
                                tint = p.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Browse Files", style = MaterialTheme.typography.titleSmall, color = p.ink())
                                Text("Downloads / Drive", style = MaterialTheme.typography.labelSmall, color = p.ink(p.inkSecondary))
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { linkFolderLauncher.launch(null) },
                            enabled = controlsEnabled,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("link_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = p.primaryLight,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (studioState.linkedFolderUri == null) "Link Stems Folder" else "Change Folder",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = p.ink()
                                )
                                Text(
                                    text = studioState.linkedFolderLabel.ifBlank { "1-tap folder browser" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.inkSecondary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (recordingState.isRecording) {
                                    onStopRecording()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        onStartRecording()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            enabled = studioState.stage != PipelineStage.TRANSCRIBING_ML,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (recordingState.isRecording) p.error else p.primary,
                                contentColor = p.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .border(1.dp, p.primaryLight.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .testTag("record_stem_button")
                        ) {
                            Icon(
                                imageVector = if (recordingState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(
                                    text = if (recordingState.isRecording) "Stop & ID" else "Record Guitar",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = p.ink(p.onPrimary),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (recordingState.isRecording) {
                                        String.format("%.1fs live", recordingState.elapsedSeconds)
                                    } else "Live Mic Capture",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.onPrimary)
                                )
                            }
                        }
                    }

                    // Linked Phone Stems Folder Listing
                    if (studioState.linkedFolderUri != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bg.copy(alpha = 0.6f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "FOLDER: ${studioState.linkedFolderLabel.uppercase()} (${studioState.folderStems.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.tertiary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row {
                                    IconButton(
                                        onClick = onRefreshLinkedFolder,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = "Refresh stems folder",
                                            tint = p.inkSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = onUnlinkFolder,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Unlink stems folder",
                                            tint = p.inkMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            if (studioState.folderStems.isEmpty()) {
                                Text(
                                    text = "No WAV, MP3, M4A, FLAC, or OGG files found inside this folder. Tap Refresh or pick another folder.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = p.ink(p.inkMuted)
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    studioState.folderStems.forEach { stem ->
                                        val isLoaded = studioState.decodedAudio?.displayName == stem.displayName
                                        Surface(
                                            color = if (isLoaded) p.surfaceConsole else p.surfaceElevated,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .width(172.dp)
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isLoaded) p.primaryLight else p.outline,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable(enabled = controlsEnabled) {
                                                    onPickAudioUri(stem.uri)
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(
                                                    text = stem.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = p.ink(if (isLoaded) p.primaryLight else p.inkPrimary),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                val mb = stem.sizeBytes / (1024f * 1024f)
                                                Text(
                                                    text = if (mb >= 0.1f) String.format("%.1f MB", mb) else "${stem.sizeBytes / 1024} KB",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = p.ink(p.inkMuted)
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

            if (micPermissionDenied) {
                Surface(
                    color = p.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Microphone permission is required to record live guitar stems. You can still import audio files or test reference stems below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.ink(p.onErrorContainer),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Live Recording Meter
            AnimatedVisibility(visible = recordingState.isRecording) {
                Surface(
                    color = p.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, p.error.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("CAPTURING 22.05 kHz MONO STEM", style = MaterialTheme.typography.labelSmall, color = p.ink(p.error))
                            Text("${String.format("%.1f", recordingState.elapsedSeconds)}s", style = MaterialTheme.typography.labelSmall, color = p.ink())
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            recordingState.liveBars.forEach { lvl ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(lvl.coerceIn(0.08f, 1f))
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (lvl > 0.78f) p.error else p.primaryLight)
                                )
                            }
                        }
                    }
                }
            }

            // Built-in Karplus-Strong Reference Stems
            Column {
                Text(
                    text = "REFERENCE GUITAR STEMS (TEST MULTI-TUNING PIPELINE)",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GuitarStemSynthesizer.PRESETS.forEach { preset ->
                        val isLoaded = studioState.decodedAudio?.displayName == preset.title
                        Surface(
                            color = if (isLoaded) p.surfaceConsole else p.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .width(205.dp)
                                .border(
                                    width = 1.dp,
                                    color = if (isLoaded) p.primaryLight else p.outline,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = studioState.stage != PipelineStage.TRANSCRIBING_ML) {
                                    onLoadPreset(preset.id)
                                }
                                .testTag("preset_${preset.id}")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (preset.id == "stem_dual_guitar") {
                                            "${preset.expectedTuning.shortName.uppercase()} • 2 GTR"
                                        } else {
                                            preset.expectedTuning.shortName.uppercase()
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(p.primaryLight)
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.GraphicEq,
                                        contentDescription = null,
                                        tint = if (isLoaded) p.primaryLight else p.inkMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = p.ink(),
                                    maxLines = 1
                                )
                                Text(
                                    text = preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = p.ink(p.inkSecondary),
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }

            // Processing Progress Banner
            if (studioState.stage == PipelineStage.DECODING ||
                studioState.stage == PipelineStage.ANALYZING_TUNING ||
                studioState.stage == PipelineStage.TRANSCRIBING_ML
            ) {
                Surface(
                    color = p.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, p.primaryLight.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (studioState.stage == PipelineStage.TRANSCRIBING_ML) {
                                    "STAGE 2 • BASIC PITCH ML + VITERBI"
                                } else {
                                    "STAGE 1 • SOURCE ISOLATION & TUNING ID"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink(p.primaryLight)
                            )
                            Text(
                                text = "${(studioState.progress * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = p.ink()
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { studioState.progress.coerceIn(0f, 1f) },
                            color = p.primaryLight,
                            trackColor = p.bg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = studioState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = p.ink(p.inkSecondary)
                        )
                    }
                }
            }

            if (studioState.stage == PipelineStage.ERROR && studioState.errorMessage != null) {
                Surface(
                    color = p.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = studioState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.ink(p.onErrorContainer),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Stage 1 Output: Spectral Tuning Identification Card
            val analysis = studioState.tuningAnalysis
            if (analysis != null) {
                val selected = studioState.selectedTuning
                val hasStereo = studioState.decodedAudio?.hasStereoSeparation == true
                Surface(
                    color = p.surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, p.tertiary.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .testTag("stage1_tuning_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Tuning identified",
                                    tint = p.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "STAGE 1 • TUNING IDENTIFIED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.tertiary)
                                )
                            }
                            Surface(
                                color = p.tertiaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${(analysis.confidence * 100).roundToInt()}% CONFIDENCE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = p.ink(p.tertiary),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = selected.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = p.ink()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val centsLabel = if (analysis.centsOffset >= 0f) {
                            "+${String.format("%.1f", analysis.centsOffset)}¢"
                        } else {
                            "${String.format("%.1f", analysis.centsOffset)}¢"
                        }
                        Text(
                            text = "Floor: ${analysis.detectedLowestNote} (${analysis.detectedLowestHz.toInt()} Hz) • A4 $centsLabel • ${studioState.estimatedBpm} BPM (1st beat +${studioState.estimatedFirstBeatMs}ms)",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(p.inkSecondary)
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "DETECTED TUNING CANDIDATES (TAP TO OVERRIDE)",
                            style = MaterialTheme.typography.labelSmall,
                            color = p.ink(p.inkMuted)
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            analysis.candidates.forEach { cand ->
                                val isSel = cand.tuning.id == selected.id
                                FilterChip(
                                    selected = isSel,
                                    onClick = { onSelectTuning(cand.tuning) },
                                    label = {
                                        Text(
                                            text = "${cand.tuning.shortName} ${(cand.confidence * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = p.ink(if (isSel) p.onPrimary else p.inkPrimary)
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
                            FilterChip(
                                selected = false,
                                onClick = { showAllTuningsSheet = true },
                                leadingIcon = {
                                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = p.primaryLight)
                                },
                                label = {
                                    Text("All 14 Tunings", style = MaterialTheme.typography.labelSmall, color = p.ink())
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = p.surfaceElevated,
                                    labelColor = p.inkPrimary
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        SpectralChromagramCard(
                            analysis = analysis,
                            selectedTuning = selected
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        SourceIsolationCard(
                            hpssEnabled = studioState.hpssEnabled,
                            stripCenterVocals = studioState.stripCenterVocals,
                            hasStereoSeparation = hasStereo,
                            onToggleHpss = onToggleHpss,
                            onToggleStripCenterVocals = onToggleStripCenterVocals
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        SensitivityControlCard(
                            sensitivity = studioState.sensitivity,
                            onSensitivityChange = onSensitivityChange,
                            onSensitivityChangeFinished = {},
                            testTagName = "sensitivity_slider"
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onRunStage2Transcription,
                                enabled = studioState.stage != PipelineStage.TRANSCRIBING_ML,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = p.primary,
                                    contentColor = p.onPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .border(1.dp, p.primaryLight.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                    .testTag("transcribe_stage2_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Transcribe in ${selected.shortName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = p.ink(p.onPrimary),
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (studioState.activeTab != null) {
                                OutlinedButton(
                                    onClick = onOpenActiveTab,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.height(52.dp)
                                ) {
                                    Text("View Tab", style = MaterialTheme.typography.labelLarge, color = p.ink())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAllTuningsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAllTuningsSheet = false },
            containerColor = p.surface
        ) {
            TuningPickerSheetContent(
                selectedTuning = studioState.selectedTuning,
                onPickTuning = {
                    onSelectTuning(it)
                    showAllTuningsSheet = false
                }
            )
        }
    }
}

@Composable
private fun SourceIsolationCard(
    hpssEnabled: Boolean,
    stripCenterVocals: Boolean,
    hasStereoSeparation: Boolean,
    onToggleHpss: (Boolean) -> Unit,
    onToggleStripCenterVocals: (Boolean) -> Unit
) {
    val p = LocalFretForgePalette.current
    Surface(
        color = p.surfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "SONGSTERR-STYLE SOURCE ISOLATION",
                style = MaterialTheme.typography.labelSmall,
                color = p.ink(p.tertiary)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "HPSS Harmonic Guitar Filter",
                        style = MaterialTheme.typography.labelLarge,
                        color = p.ink()
                    )
                    Text(
                        text = "Suppresses drums, cymbals & <52Hz sub-bass rumble",
                        style = MaterialTheme.typography.labelSmall,
                        color = p.ink(p.inkSecondary)
                    )
                }
                Switch(
                    checked = hpssEnabled,
                    onCheckedChange = onToggleHpss,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = p.onPrimary,
                        checkedTrackColor = p.primary
                    ),
                    modifier = Modifier.testTag("hpss_toggle_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Strip Center Vocals (L − R)",
                        style = MaterialTheme.typography.labelLarge,
                        color = p.ink(if (hasStereoSeparation) p.inkPrimary else p.inkMuted)
                    )
                    Text(
                        text = if (hasStereoSeparation) {
                            "Removes centered vocals/kick/snare from stereo mixes"
                        } else {
                            "Mono stem detected — center cancellation not needed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = p.ink(p.inkMuted)
                    )
                }
                Switch(
                    checked = stripCenterVocals && hasStereoSeparation,
                    onCheckedChange = onToggleStripCenterVocals,
                    enabled = hasStereoSeparation,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = p.onPrimary,
                        checkedTrackColor = p.tertiary
                    ),
                    modifier = Modifier.testTag("strip_vocals_switch")
                )
            }
        }
    }
}

@Composable
fun TuningPickerSheetContent(
    selectedTuning: GuitarTuning,
    onPickTuning: (GuitarTuning) -> Unit
) {
    val p = LocalFretForgePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Select Guitar Tuning",
            style = MaterialTheme.typography.headlineSmall,
            color = p.ink()
        )
        Text(
            text = "Viterbi fretboard pathfinding and spectral frequency constraints automatically adapt to any tuning below.",
            style = MaterialTheme.typography.bodySmall,
            color = p.ink(p.inkSecondary)
        )
        Spacer(modifier = Modifier.height(4.dp))

        TuningCategory.entries.forEach { category ->
            Text(
                text = category.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = p.ink(p.primaryLight),
                modifier = Modifier.padding(top = 6.dp)
            )
            GuitarTunings.ALL.filter { it.category == category }.forEach { tuning ->
                val isSelected = tuning.id == selectedTuning.id
                Surface(
                    color = if (isSelected) p.surfaceConsole else p.surfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = if (isSelected) p.primaryLight else p.outline,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onPickTuning(tuning) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tuning.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = p.ink()
                            )
                            Text(
                                text = "${tuning.genreHint} • ${tuning.description}",
                                style = MaterialTheme.typography.bodySmall,
                                color = p.ink(p.inkSecondary)
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = p.primaryLight
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun SensitivityControlCard(
    sensitivity: Float,
    onSensitivityChange: (Float) -> Unit,
    onSensitivityChangeFinished: () -> Unit,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    val profile = SensitivityProfile.fromSensitivity(sensitivity)
    val pct = (profile.sensitivity * 100f).roundToInt()

    Surface(
        color = p.surfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NOTE SENSITIVITY & BLEED FILTER",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Surface(
                    color = if (profile.sensitivity < 0.35f) p.tertiaryContainer else p.surfaceConsole,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "$pct% • ${profile.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = p.ink(if (profile.sensitivity < 0.35f) p.tertiary else p.primaryLight),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Slider(
                value = sensitivity.coerceIn(0f, 1f),
                onValueChange = onSensitivityChange,
                onValueChangeFinished = onSensitivityChangeFinished,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = p.primaryLight,
                    activeTrackColor = p.primaryLight,
                    inactiveTrackColor = p.bg
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTagName)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Reject Vocals / Bleed",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkMuted)
                )
                Text(
                    text = "Onset ${String.format("%.2f", profile.onsetThreshold)} • Min ${profile.minNoteLengthMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
                Text(
                    text = "High Recall",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkMuted)
                )
            }
        }
    }
}
