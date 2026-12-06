package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.StudioTab
import com.example.perf.ThermalAndLoadMonitor
import com.example.ui.components.StudioHairlineDivider
import com.example.ui.screens.AiVideoEditorTabScreen
import com.example.ui.screens.PhotoEditorTabScreen
import com.example.ui.screens.ProjectsHubScreen
import com.example.ui.screens.StudioEditorScreen
import com.example.ui.theme.CutLiteTheme
import com.example.ui.viewmodel.AiVideoEditorViewModel
import com.example.ui.viewmodel.AiViewModel
import com.example.ui.viewmodel.EditorViewModel
import com.example.ui.viewmodel.PhotoEditorViewModel
import com.example.ui.viewmodel.ProjectsViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContent {
            CutLiteTheme {
                val lifecycleOwner = LocalLifecycleOwner.current
                val thermalMonitor = remember(applicationContext) {
                    ThermalAndLoadMonitor.getInstance(applicationContext)
                }
                val thermalSnapshot by thermalMonitor.snapshot.collectAsStateWithLifecycle()

                DisposableEffect(lifecycleOwner, thermalMonitor) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> thermalMonitor.setForegroundActive(true)
                            Lifecycle.Event.ON_PAUSE -> thermalMonitor.setForegroundActive(false)
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        thermalMonitor.setForegroundActive(true)
                    }
                    onDispose {
                        thermalMonitor.setForegroundActive(false)
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                val projectsViewModel: ProjectsViewModel = viewModel()
                val editorViewModel: EditorViewModel = viewModel()
                val photoViewModel: PhotoEditorViewModel = viewModel()
                val aiVideoViewModel: AiVideoEditorViewModel = viewModel()
                val aiViewModel: AiViewModel = viewModel()

                val projects by projectsViewModel.projects.collectAsStateWithLifecycle()
                val isImporting by projectsViewModel.isImporting.collectAsStateWithLifecycle()
                val importError by projectsViewModel.errorMessage.collectAsStateWithLifecycle()

                val editorState by editorViewModel.uiState.collectAsStateWithLifecycle()
                val exportState by editorViewModel.exportState.collectAsStateWithLifecycle()
                val selectedResolution by editorViewModel.selectedExportResolution.collectAsStateWithLifecycle()
                val selectedAspectRatio by editorViewModel.selectedExportAspectRatio.collectAsStateWithLifecycle()
                val selectedFps by editorViewModel.selectedExportFps.collectAsStateWithLifecycle()

                val photoState by photoViewModel.uiState.collectAsStateWithLifecycle()
                val aiVideoState by aiVideoViewModel.uiState.collectAsStateWithLifecycle()
                val aiAssistantState by aiViewModel.uiState.collectAsStateWithLifecycle()

                var activeTab by rememberSaveable { mutableStateOf(StudioTab.VIDEO) }
                var activeVideoProjectId by rememberSaveable { mutableStateOf<String?>(null) }

                val openProjectInVideoTab: (String, Boolean) -> Unit = { projectId, forceReload ->
                    activeVideoProjectId = projectId
                    editorViewModel.loadProject(projectId, forceReload = forceReload)
                    activeTab = StudioTab.VIDEO
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    val tabContent: @Composable (Modifier) -> Unit = { contentMod ->
                        Box(modifier = contentMod) {
                            Crossfade(
                                targetState = activeTab,
                                animationSpec = tween(durationMillis = 180),
                                label = "studio_tab_crossfade"
                            ) { currentTab ->
                                when (currentTab) {
                                    StudioTab.VIDEO -> {
                                    if (activeVideoProjectId != null && editorState.snapshot != null) {
                                        val contextSummary = editorViewModel.buildTimelineContextSummary()
                                        StudioEditorScreen(
                                            editorState = editorState,
                                            exportState = exportState,
                                            selectedResolution = selectedResolution,
                                            selectedAspectRatio = selectedAspectRatio,
                                            selectedFps = selectedFps,
                                            aiUiState = aiAssistantState,
                                            timelineContext = contextSummary,
                                            onBack = {
                                                activeVideoProjectId = null
                                                editorViewModel.closeProject()
                                            },
                                            onRenameProject = editorViewModel::renameProject,
                                            onAppendClips = editorViewModel::appendClips,
                                            onSelectClip = editorViewModel::selectClip,
                                            onSelectOverlay = editorViewModel::selectOverlay,
                                            onSelectToolTab = editorViewModel::selectToolTab,
                                            onUpdatePlayhead = editorViewModel::updatePlayhead,
                                            onSetPlaying = editorViewModel::setPlaying,
                                            onSplitClip = editorViewModel::splitSelectedClipAtPlayhead,
                                            onTrimStart = editorViewModel::trimSelectedClipStartToPlayhead,
                                            onTrimEnd = editorViewModel::trimSelectedClipEndToPlayhead,
                                            onTrimRange = editorViewModel::updateClipTrim,
                                            onVolumeChanged = editorViewModel::updateSelectedClipVolume,
                                            onSpeedSelected = editorViewModel::updateSelectedClipSpeed,
                                            onEnhanceChanged = { b, c, s, e, sh, dn ->
                                                editorViewModel.updateSelectedClipEnhanceAndColor(b, c, s, e, sh, dn)
                                            },
                                            onResetEnhance = editorViewModel::resetSelectedClipEnhance,
                                            onTransitionSelected = editorViewModel::updateSelectedClipTransition,
                                            onMoveClip = editorViewModel::moveSelectedClip,
                                            onDuplicateClip = editorViewModel::duplicateSelectedClip,
                                            onDeleteClip = editorViewModel::deleteSelectedClip,
                                            onAddOverlay = editorViewModel::addTextOverlay,
                                            onUpdateOverlay = editorViewModel::updateTextOverlay,
                                            onDeleteOverlay = editorViewModel::deleteTextOverlay,
                                            onUndo = editorViewModel::undo,
                                            onRedo = editorViewModel::redo,
                                            onSelectExportResolution = editorViewModel::setExportResolution,
                                            onSelectExportAspectRatio = editorViewModel::setExportAspectRatio,
                                            onSelectExportFps = editorViewModel::setExportFps,
                                            onStartExport = editorViewModel::startExport,
                                            onCancelExport = editorViewModel::cancelExport,
                                            onResetExportState = editorViewModel::resetExportState,
                                            onClearStatus = editorViewModel::clearStatusMessage,
                                            onAiPromptChange = aiViewModel::updatePromptInput,
                                            onAiQuickAction = { action -> aiViewModel.runQuickAction(action, contextSummary) },
                                            onAiSendPrompt = { aiViewModel.sendCustomPrompt(contextSummary) },
                                            onSaveAiSettings = aiViewModel::saveSettings,
                                            onClearAiKey = aiViewModel::clearApiKey,
                                            onSignInWithGoogle = { aiViewModel.signInWithGoogle(this@MainActivity) },
                                            onSignOutGoogle = aiViewModel::signOutGoogle
                                        )
                                    } else {
                                        ProjectsHubScreen(
                                            projects = projects,
                                            isImporting = isImporting,
                                            errorMessage = importError,
                                            aiUiState = aiAssistantState,
                                            thermalPolicy = thermalSnapshot.policy,
                                            onCreateProjectFromUris = { uris ->
                                                projectsViewModel.createProjectFromUris(uris) { id ->
                                                    openProjectInVideoTab(id, true)
                                                }
                                            },
                                            onOpenProject = { id ->
                                                openProjectInVideoTab(id, false)
                                            },
                                            onDeleteProject = projectsViewModel::deleteProject,
                                            onClearError = projectsViewModel::clearError,
                                            onAiPromptChange = aiViewModel::updatePromptInput,
                                            onAiQuickAction = { action -> aiViewModel.runQuickAction(action, "") },
                                            onAiSendPrompt = { aiViewModel.sendCustomPrompt("") },
                                            onSaveAiSettings = aiViewModel::saveSettings,
                                            onClearAiKey = aiViewModel::clearApiKey,
                                            onSignInWithGoogle = { aiViewModel.signInWithGoogle(this@MainActivity) },
                                            onSignOutGoogle = aiViewModel::signOutGoogle
                                        )
                                    }
                                }

                                StudioTab.PHOTO -> {
                                    PhotoEditorTabScreen(
                                        state = photoState,
                                        thermalPolicy = thermalSnapshot.policy,
                                        onPickPhoto = photoViewModel::loadPhoto,
                                        onSelectTab = photoViewModel::selectTab,
                                        onRotateLeft = photoViewModel::rotateLeft,
                                        onRotateRight = photoViewModel::rotateRight,
                                        onFlip = photoViewModel::toggleFlip,
                                        onSelectAspect = photoViewModel::setCropAspect,
                                        onSelectFilter = photoViewModel::setFilterPreset,
                                        onAdjust = photoViewModel::setAdjustments,
                                        onToggleAutoLighting = photoViewModel::toggleAutoLightingBalance,
                                        onAddCleanupPatch = photoViewModel::addCleanupPatch,
                                        onUndoCleanupPatch = photoViewModel::undoCleanupPatch,
                                        onClearCleanupPatches = photoViewModel::clearCleanupPatches,
                                        onResetAll = photoViewModel::resetAllEdits,
                                        onExportPhoto = photoViewModel::exportPhoto
                                    )
                                }

                                StudioTab.AI_VIDEO -> {
                                    AiVideoEditorTabScreen(
                                        state = aiVideoState,
                                        byokSettings = aiAssistantState.settings,
                                        aiAssistantUiState = aiAssistantState,
                                        thermalPolicy = thermalSnapshot.policy,
                                        onImportMedia = aiVideoViewModel::importRawMedia,
                                        onClearMedia = aiVideoViewModel::clearUploadedMedia,
                                        onTopicChange = aiVideoViewModel::updateTopic,
                                        onScriptChange = aiVideoViewModel::updateScriptNotes,
                                        onSelectStyle = aiVideoViewModel::selectStylePreset,
                                        onGenerateDraft = aiVideoViewModel::generateDraftVideo,
                                        onOpenInVideoEditor = { projectId ->
                                            openProjectInVideoTab(projectId, true)
                                        },
                                        onAiPromptChange = aiViewModel::updatePromptInput,
                                        onAiQuickAction = { action -> aiViewModel.runQuickAction(action, "") },
                                        onAiSendPrompt = { aiViewModel.sendCustomPrompt("") },
                                        onSaveAiSettings = aiViewModel::saveSettings,
                                        onClearAiKey = aiViewModel::clearApiKey,
                                        onSignInWithGoogle = { aiViewModel.signInWithGoogle(this@MainActivity) },
                                        onSignOutGoogle = aiViewModel::signOutGoogle
                                    )
                                }
                            }
                        }
                    }
                }

                    if (useRail) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                        ) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                                StudioTab.entries.forEach { tab ->
                                    val selected = activeTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { activeTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = tabIcon(tab, selected),
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                                    )
                                }
                            }
                            VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            tabContent(Modifier.weight(1f).fillMaxSize())
                        }
                    } else {
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            bottomBar = {
                                Column {
                                    StudioHairlineDivider()
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        tonalElevation = 0.dp
                                    ) {
                                        StudioTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { activeTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab, selected),
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                ),
                                                modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            val statusModifier = if (activeTab == StudioTab.VIDEO && activeVideoProjectId != null && editorState.snapshot != null) {
                                Modifier.statusBarsPadding()
                            } else if (activeTab != StudioTab.VIDEO) {
                                Modifier.statusBarsPadding()
                            } else {
                                Modifier
                            }
                            tabContent(
                                Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .then(statusModifier)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: StudioTab, selected: Boolean) = when (tab) {
    StudioTab.VIDEO -> if (selected) Icons.Filled.Movie else Icons.Outlined.Movie
    StudioTab.PHOTO -> if (selected) Icons.Filled.Photo else Icons.Outlined.Photo
    StudioTab.AI_VIDEO -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
}
