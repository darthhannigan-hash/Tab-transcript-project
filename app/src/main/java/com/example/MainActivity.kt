package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.audio.BasicPitchTranscriber
import com.example.data.TabRepository
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.ui.AuthScreen
import com.example.ui.FretForgeViewModel
import com.example.ui.LibraryScreen
import com.example.ui.PipelineArchitectureSheetContent
import com.example.ui.StudioScreen
import com.example.ui.TabViewerScreen
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.FretForgeTheme
import com.example.ui.theme.LocalFretForgePalette
import com.example.ui.theme.ThemePickerSheetContent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private const val THEME_PREFS_NAME = "fretforge_prefs"
private const val KEY_SELECTED_THEME_ID = "selected_theme_id"

private enum class AppDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    STUDIO("studio", "Studio", Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    TAB("tab_viewer", "Tablature", Icons.Filled.MusicNote, Icons.Outlined.MusicNote),
    LIBRARY("library", "Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppContent()
        }
    }
}

@Composable
fun AppContent() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(THEME_PREFS_NAME, Context.MODE_PRIVATE)
    }
    var selectedTheme by remember {
        mutableStateOf(AppThemeId.fromStoredName(prefs.getString(KEY_SELECTED_THEME_ID, null)))
    }
    val onSelectTheme: (AppThemeId) -> Unit = { newTheme ->
        selectedTheme = newTheme
        prefs.edit().putString(KEY_SELECTED_THEME_ID, newTheme.name).apply()
    }

    val auth = remember { Firebase.auth }
    val appScope = rememberCoroutineScope()
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    FretForgeTheme(themeId = selectedTheme) {
        if (user == null) {
            AuthScreen(
                selectedTheme = selectedTheme,
                onSelectTheme = onSelectTheme,
                onAuthSuccess = { /* AuthStateFlow updates automatically */ }
            )
        } else {
            key(user.uid) {
                FretForgeMainShell(
                    currentUserId = user.uid,
                    userEmail = user.email,
                    appScope = appScope,
                    selectedTheme = selectedTheme,
                    onSelectTheme = onSelectTheme
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FretForgeMainShell(
    currentUserId: String,
    userEmail: String?,
    appScope: kotlinx.coroutines.CoroutineScope,
    selectedTheme: AppThemeId,
    onSelectTheme: (AppThemeId) -> Unit
) {
    val p = LocalFretForgePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: FretForgeViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FretForgeViewModel(
                    repository = TabRepository(db),
                    transcriber = BasicPitchTranscriber(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.STUDIO.route

    val snackbarHostState = remember { SnackbarHostState() }
    var showPipelineInfo by remember { mutableStateOf(false) }
    var showThemePickerSheet by remember { mutableStateOf(false) }

    LaunchedEffect(currentUserId) {
        viewModel.restoreLinkedFolder(context)
    }

    LaunchedEffect(studioState.snackbarMessage) {
        val msg = studioState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val navigateTo: (AppDestination) -> Unit = { dest ->
        if (currentRoute != dest.route) {
            navController.navigate(dest.route) {
                popUpTo(AppDestination.STUDIO.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BackHandler(enabled = currentRoute != AppDestination.STUDIO.route) {
        navigateTo(AppDestination.STUDIO)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = p.bg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = p.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = p.ink(if (selected) p.primaryLight else p.inkSecondary)
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = p.onPrimary,
                                    selectedTextColor = p.primaryLight,
                                    indicatorColor = p.primary,
                                    unselectedIconColor = p.inkSecondary,
                                    unselectedTextColor = p.inkSecondary
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = p.surface
                    ) {
                        AppDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        color = p.ink(if (selected) p.primaryLight else p.inkSecondary)
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = p.onPrimary,
                                    selectedTextColor = p.primaryLight,
                                    indicatorColor = p.primary,
                                    unselectedIconColor = p.inkSecondary,
                                    unselectedTextColor = p.inkSecondary
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = AppDestination.STUDIO.route
                    ) {
                        composable(AppDestination.STUDIO.route) {
                            StudioScreen(
                                studioState = studioState,
                                recordingState = recordingState,
                                selectedTheme = selectedTheme,
                                onSelectTheme = onSelectTheme,
                                onPickAudioUri = { uri -> viewModel.loadAudioUri(context, uri) },
                                onLinkStemsFolder = { treeUri -> viewModel.linkStemsFolder(context, treeUri) },
                                onRefreshLinkedFolder = { viewModel.refreshLinkedFolder(context) },
                                onUnlinkFolder = { viewModel.clearLinkedFolder(context) },
                                onLoadPreset = { id -> viewModel.loadBuiltInPreset(id) },
                                onStartRecording = { viewModel.startRecording() },
                                onStopRecording = { viewModel.stopRecordingAndAnalyze() },
                                onSelectTuning = { tuning -> viewModel.selectTuningForStage2(tuning) },
                                onSensitivityChange = { s -> viewModel.updateSensitivity(s, redecodeIfActive = false) },
                                onToggleHpss = { enabled -> viewModel.toggleHpssEnabled(enabled) },
                                onToggleStripCenterVocals = { enabled -> viewModel.toggleStripCenterVocals(enabled) },
                                onRunStage2Transcription = {
                                    viewModel.runStage2Transcription {
                                        navigateTo(AppDestination.TAB)
                                    }
                                },
                                onOpenActiveTab = { navigateTo(AppDestination.TAB) },
                                onOpenPipelineInfo = { showPipelineInfo = true }
                            )
                        }
                        composable(AppDestination.TAB.route) {
                            TabViewerScreen(
                                activeTab = studioState.activeTab,
                                playbackState = playbackState,
                                isSaving = studioState.isSaving,
                                canAdjustSensitivity = studioState.rawInferenceCache != null,
                                onSelectTrackRole = { role -> viewModel.selectTrackRole(role) },
                                onSensitivityCommit = { s -> viewModel.updateSensitivity(s, redecodeIfActive = true) },
                                onTogglePlayback = { viewModel.togglePlayback() },
                                onRewind = { viewModel.rewindPlayback() },
                                onSeekMs = { ms -> viewModel.seekPlayback(ms) },
                                onChangeSpeed = { spd -> viewModel.setPlaybackSpeed(spd) },
                                onChangeToneMode = { mode -> viewModel.setGuitarToneMode(context, mode) },
                                onOpenThemePicker = { showThemePickerSheet = true },
                                onAdjustBpm = { delta -> viewModel.updateActiveTabBpm(delta) },
                                onRemapTuning = { newTuning -> viewModel.remapActiveTabToTuning(newTuning) },
                                onSaveToCloud = { viewModel.saveActiveTabToCloud() },
                                onGoToStudio = { navigateTo(AppDestination.STUDIO) },
                                onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                onPreviewNotes = { notes -> viewModel.previewBeatNotes(notes) },
                                onMoveNoteToAlternateString = { note -> viewModel.moveNoteToAlternateString(note) },
                                onNudgeNoteFret = { note, delta -> viewModel.nudgeNoteFret(note, delta) },
                                onRemoveNote = { note -> viewModel.removeNoteEvent(note) }
                            )
                        }
                        composable(AppDestination.LIBRARY.route) {
                            LibraryScreen(
                                libraryState = libraryState,
                                userEmail = userEmail,
                                onOpenThemePicker = { showThemePickerSheet = true },
                                onOpenTab = { item ->
                                    viewModel.openSavedTranscription(item)
                                    navigateTo(AppDestination.TAB)
                                },
                                onToggleStar = { id, cur -> viewModel.toggleStar(id, cur) },
                                onRenameTab = { id, title -> viewModel.renameSavedTab(id, title) },
                                onDeleteTab = { id -> viewModel.deleteSavedTab(id) },
                                onSignOut = {
                                    signOutUser(credentialManager, appScope)
                                },
                                onGoToStudio = { navigateTo(AppDestination.STUDIO) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPipelineInfo) {
        ModalBottomSheet(
            onDismissRequest = { showPipelineInfo = false },
            containerColor = p.surfaceElevated
        ) {
            PipelineArchitectureSheetContent()
        }
    }

    if (showThemePickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showThemePickerSheet = false },
            containerColor = p.surfaceElevated
        ) {
            ThemePickerSheetContent(
                selectedTheme = selectedTheme,
                onPickTheme = { picked ->
                    onSelectTheme(picked)
                    showThemePickerSheet = false
                }
            )
        }
    }
}
