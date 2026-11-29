package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.TabTranscription
import com.example.ui.theme.LocalFretForgePalette
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    userEmail: String?,
    onOpenThemePicker: () -> Unit,
    onOpenTab: (TabTranscription) -> Unit,
    onToggleStar: (String, Boolean) -> Unit,
    onRenameTab: (String, String) -> Unit,
    onDeleteTab: (String) -> Unit,
    onSignOut: () -> Unit,
    onGoToStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    var searchQuery by remember { mutableStateOf("") }
    var onlyStarred by remember { mutableStateOf(false) }
    var renamingItem by remember { mutableStateOf<TabTranscription?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deletingItem by remember { mutableStateOf<TabTranscription?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cloud Tab Library",
                        style = MaterialTheme.typography.headlineMedium,
                        color = p.ink()
                    )
                    Text(
                        text = userEmail ?: "Signed in with Google",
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
                            .testTag("library_theme_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "Change UI theme",
                            tint = p.primaryLight
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out",
                            tint = p.inkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Sign Out",
                            style = MaterialTheme.typography.labelMedium,
                            color = p.ink()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search title or tuning...", color = p.ink(p.inkSecondary)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = p.inkSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = onlyStarred,
                    onClick = { onlyStarred = !onlyStarred },
                    leadingIcon = {
                        Icon(
                            imageVector = if (onlyStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Starred filter",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Starred",
                            color = p.ink(if (onlyStarred) p.onPrimary else p.inkPrimary)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = p.primary,
                        selectedLabelColor = p.onPrimary,
                        selectedLeadingIconColor = p.onPrimary,
                        containerColor = p.surfaceElevated,
                        labelColor = p.inkPrimary
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (libraryState) {
                is LibraryUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = p.primaryLight)
                    }
                }
                is LibraryUiState.Error -> {
                    Surface(
                        color = p.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = libraryState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.ink(p.onErrorContainer),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                is LibraryUiState.Success -> {
                    val filtered = libraryState.items.filter { item ->
                        val matchesStar = !onlyStarred || item.starred
                        val q = searchQuery.trim()
                        val matchesQuery = q.isEmpty() ||
                            item.title.contains(q, ignoreCase = true) ||
                            item.tuningName.contains(q, ignoreCase = true)
                        matchesStar && matchesQuery
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Filled.LibraryMusic,
                                    contentDescription = null,
                                    tint = p.inkMuted,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = if (libraryState.items.isEmpty()) {
                                        "No saved guitar tabs yet"
                                    } else {
                                        "No matching transcriptions"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = p.ink()
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(onClick = onGoToStudio) {
                                    Text("Transcribe a stem in Studio", color = p.ink(p.primaryLight))
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(filtered, key = { it.id }) { item ->
                                Surface(
                                    color = p.surface,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, p.outline, RoundedCornerShape(16.dp))
                                        .clickable { onOpenTab(item) }
                                        .testTag("saved_tab_${item.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = p.ink()
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            val guitarLabel = if (item.guitarCountDetected >= 2L) "2 Guitars (Lead+Rhythm)" else "1 Guitar"
                                            Text(
                                                text = "${item.tuningName} • ${item.bpm} BPM • ${item.noteCount} notes • $guitarLabel",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = p.ink(p.tertiary)
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "${item.sourceLabel} • ${(item.tuningConfidence * 100).roundToInt()}% tuning match",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = p.ink(p.inkSecondary)
                                            )
                                        }

                                        IconButton(
                                            onClick = { onToggleStar(item.id, item.starred) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = if (item.starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                                contentDescription = if (item.starred) "Unstar" else "Star",
                                                tint = if (item.starred) p.primaryLight else p.inkSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                renamingItem = item
                                                renameText = item.title
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Edit,
                                                contentDescription = "Rename tab",
                                                tint = p.inkSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingItem = item },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = "Delete tab",
                                                tint = p.error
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

    if (renamingItem != null) {
        AlertDialog(
            onDismissRequest = { renamingItem = null },
            containerColor = p.surfaceElevated,
            title = { Text("Rename Tablature", color = p.ink()) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(120) },
                    singleLine = true,
                    label = { Text("Title", color = p.ink(p.inkSecondary)) }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = renamingItem
                        if (target != null && renameText.isNotBlank()) {
                            onRenameTab(target.id, renameText)
                        }
                        renamingItem = null
                    }
                ) {
                    Text("Save", color = p.ink(p.primaryLight), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingItem = null }) {
                    Text("Cancel", color = p.ink(p.inkSecondary))
                }
            }
        )
    }

    if (deletingItem != null) {
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            containerColor = p.surfaceElevated,
            title = { Text("Delete Tablature?", color = p.ink()) },
            text = {
                Text(
                    "Remove \"${deletingItem?.title}\" from your Cloud Library?",
                    color = p.ink(p.inkSecondary)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingItem?.let { onDeleteTab(it.id) }
                        deletingItem = null
                    }
                ) {
                    Text("Delete", color = p.ink(p.error), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text("Cancel", color = p.ink(p.inkSecondary))
                }
            }
        )
    }
}

@Composable
fun PipelineArchitectureSheetContent() {
    val p = LocalFretForgePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Songsterr-Grade ML & DSP Pipeline",
            style = MaterialTheme.typography.headlineSmall,
            color = p.ink()
        )
        InfoSectionCard(
            title = "Stage 0 — Source Isolation & Vocal Rejection",
            repo = "DSP: 52Hz High-Pass + STFT HPSS Wiener Mask + L−R Side Extraction",
            details = "Separates sustained harmonic guitar partials from broadband drums/cymbals using 2D time-frequency median filtering (HPSS) and optionally subtracts center-panned vocals/kick/snare via stereo L−R cancellation."
        )
        InfoSectionCard(
            title = "Stage 1 — Tuning ID & Downbeat Grid Alignment",
            repo = "4096-pt FFT + Harmonic Product Spectrum + Spectral Flux Downbeat",
            details = "Identifies lowest guitar fundamental (down to A1 7-string), measures A4=440Hz cents drift, and searches beat phase to align Measure 1 Beat 1 cleanly to the musical downbeat."
        )
        InfoSectionCard(
            title = "Stage 2 — Spotify Basic Pitch + Overtone Ghost Filter",
            repo = "github.com/spotify/basic-pitch (nmp.tflite • Apache-2.0)",
            details = "On-device polyphonic audio-to-MIDI neural inference verified against cents-calibrated spectral partials, removing +12/+19 octave harmonic ghosts and semitone bleed based on Sensitivity."
        )
        InfoSectionCard(
            title = "Stage 3 — Dual-Guitar Separator & Guitar Amp Synth",
            repo = "Lead/Rhythm Split + Karplus-Strong + Acoustic Body / Tube Drive Cab",
            details = "Separates Lead and Rhythm guitars, solves ergonomic neck paths, and plays back tablature with real plucked-string synthesis toggleable between Acoustic Clean and Electric Distortion."
        )
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    repo: String,
    details: String
) {
    val p = LocalFretForgePalette.current
    Surface(
        color = p.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = p.ink(p.primaryLight))
            Spacer(modifier = Modifier.height(2.dp))
            Text(repo, style = MaterialTheme.typography.labelSmall, color = p.ink(p.tertiary))
            Spacer(modifier = Modifier.height(6.dp))
            Text(details, style = MaterialTheme.typography.bodySmall, color = p.ink(p.inkSecondary))
        }
    }
}
