package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.AiProvider
import com.example.data.model.AiQuickAction
import com.example.data.model.EditorToolTab
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import com.example.media.ExportUiState
import com.example.media.Media3CompositionBuilder
import com.example.ui.components.AiAssistantSheet
import com.example.ui.components.AudioAndSpeedToolPanel
import com.example.ui.components.CutToolPanel
import com.example.ui.components.EnhanceAndColorToolPanel
import com.example.ui.components.ExportSheet
import com.example.ui.components.ReorderToolPanel
import com.example.ui.components.StudioHairlineDivider
import com.example.ui.components.TextToolPanel
import com.example.ui.components.ThermalNoticeBanner
import com.example.ui.components.TransitionToolPanel
import com.example.ui.components.formatTimecode
import com.example.ui.components.rememberTactileInteraction
import com.example.ui.components.tactilePressScale
import com.example.ui.theme.StudioStageBackdrop
import com.example.ui.viewmodel.AiAssistantUiState
import com.example.ui.viewmodel.EditorUiState
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

@SuppressLint("RestrictedApi")
@OptIn(UnstableApi::class)
@Composable
fun StudioEditorScreen(
    editorState: EditorUiState,
    exportState: ExportUiState,
    selectedResolution: ExportResolution,
    selectedAspectRatio: ExportAspectRatio,
    selectedFps: ExportFps,
    aiUiState: AiAssistantUiState,
    timelineContext: String,
    onBack: () -> Unit,
    onRenameProject: (String) -> Unit,
    onAppendClips: (List<Uri>) -> Unit,
    onSelectClip: (String) -> Unit,
    onSelectOverlay: (String?) -> Unit,
    onSelectToolTab: (EditorToolTab) -> Unit,
    onUpdatePlayhead: (Long) -> Unit,
    onSetPlaying: (Boolean) -> Unit,
    onSplitClip: () -> Unit,
    onTrimStart: () -> Unit,
    onTrimEnd: () -> Unit,
    onTrimRange: (String, Long, Long) -> Unit,
    onVolumeChanged: (Float) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onEnhanceChanged: (Float, Float, Float, Float, Float, Float) -> Unit,
    onResetEnhance: () -> Unit,
    onTransitionSelected: (TransitionType) -> Unit,
    onMoveClip: (Int) -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onAddOverlay: (String) -> Unit,
    onUpdateOverlay: (TextOverlay) -> Unit,
    onDeleteOverlay: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectExportResolution: (ExportResolution) -> Unit,
    onSelectExportAspectRatio: (ExportAspectRatio) -> Unit,
    onSelectExportFps: (ExportFps) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onResetExportState: () -> Unit,
    onClearStatus: () -> Unit,
    onAiPromptChange: (String) -> Unit,
    onAiQuickAction: (AiQuickAction) -> Unit,
    onAiSendPrompt: () -> Unit,
    onSaveAiSettings: (AiProvider, String, String) -> Unit,
    onClearAiKey: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showExportSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }

    val appendPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8),
        onResult = { uris -> if (uris.isNotEmpty()) onAppendClips(uris) }
    )

    val compositionPlayer = remember {
        CompositionPlayer.Builder(context).build()
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onSetPlaying(isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onSetPlaying(false)
                    compositionPlayer.pause()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                previewError = error.localizedMessage ?: "Preview codec error on this clip."
                onSetPlaying(false)
            }
        }
        compositionPlayer.addListener(listener)
        onDispose {
            compositionPlayer.removeListener(listener)
            compositionPlayer.release()
        }
    }

    val snapshot = editorState.snapshot
    val thermalPolicy = editorState.thermalPolicy
    LaunchedEffect(
        editorState.compositionVersion,
        snapshot?.project?.id,
        selectedAspectRatio,
        thermalPolicy.pauseVideoPreviewEnhance,
        thermalPolicy.pauseVideoPreviewColor
    ) {
        val clips = editorState.snapshot?.clips.orEmpty()
        if (clips.isNotEmpty()) {
            previewError = null
            runCatching {
                val composition = Media3CompositionBuilder.buildComposition(
                    clips = clips,
                    overlays = emptyList(),
                    exportResolution = null,
                    exportAspectRatio = selectedAspectRatio,
                    exportFps = null,
                    includeOverlaysInEffects = false,
                    pauseEnhanceEffects = thermalPolicy.pauseVideoPreviewEnhance,
                    pauseColorEffects = thermalPolicy.pauseVideoPreviewColor
                )
                val targetSeek = editorState.playheadMs.coerceIn(0L, editorState.totalDurationMs)
                compositionPlayer.setComposition(composition)
                compositionPlayer.prepare()
                if (targetSeek > 0L) {
                    compositionPlayer.seekTo(targetSeek)
                }
            }.onFailure { err ->
                previewError = err.localizedMessage ?: "Unable to build preview."
            }
        }
    }

    LaunchedEffect(editorState.isPlaying) {
        while (editorState.isPlaying) {
            onUpdatePlayhead(compositionPlayer.currentPosition)
            delay(60L)
        }
    }

    LaunchedEffect(editorState.statusMessage) {
        editorState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            onClearStatus()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to drafts")
                    }

                    Text(
                        text = snapshot?.project?.title ?: "AS Editor Studio",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showRenameDialog = true }
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                    )

                    IconButton(onClick = onUndo, enabled = editorState.canUndo) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (editorState.canUndo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }
                    IconButton(onClick = onRedo, enabled = editorState.canRedo) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Redo",
                            tint = if (editorState.canRedo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }
                    IconButton(
                        onClick = { showAiSheet = true },
                        modifier = Modifier.testTag("editor_ai_button")
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "Open AI assistant",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    val exportBtnInteraction = rememberTactileInteraction()
                    Button(
                        onClick = {
                            compositionPlayer.pause()
                            onResetExportState()
                            showExportSheet = true
                        },
                        interactionSource = exportBtnInteraction,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(40.dp)
                            .tactilePressScale(exportBtnInteraction)
                            .testTag("open_export_button")
                    ) {
                        Text("Export")
                    }
                }
                StudioHairlineDivider()
            }
        }
    ) { innerPadding ->
        if (editorState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }

        if (snapshot == null || snapshot.clips.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Project has no clips.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Tier 1: Viewport Stage (~38% height)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.38f)
                    .background(StudioStageBackdrop),
                contentAlignment = Alignment.Center
            ) {
                val stageW = maxWidth
                val stageH = maxHeight

                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            player = compositionPlayer
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        if (view.player !== compositionPlayer) {
                            view.player = compositionPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                snapshot.overlays
                    .filter { editorState.playheadMs in it.startMs..it.endMs && it.text.isNotBlank() }
                    .forEach { overlay ->
                        val maxXOffset = (stageW.value * 0.36f).coerceAtLeast(0f)
                        val maxYOffset = (stageH.value * 0.38f).coerceAtLeast(0f)
                        val offsetX = ((overlay.xFraction - 0.5f) * stageW.value).coerceIn(-maxXOffset, maxXOffset)
                        val offsetY = ((overlay.yFraction - 0.5f) * stageH.value).coerceIn(-maxYOffset, maxYOffset)
                        Surface(
                            color = Color(0x880B0E14),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .offset(x = offsetX.dp, y = offsetY.dp)
                                .widthIn(max = (stageW - 24.dp).coerceAtLeast(120.dp))
                                .clickable {
                                    onSelectOverlay(overlay.id)
                                    onSelectToolTab(EditorToolTab.TEXT)
                                }
                        ) {
                            Text(
                                text = overlay.text,
                                color = Color(overlay.colorHex),
                                fontSize = overlay.fontSizeSp.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                if (previewError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = previewError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            StudioHairlineDivider()
            // Playback Transport & Timecode Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatTimecode(editorState.playheadMs)} / ${formatTimecode(editorState.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val target = (editorState.playheadMs - 1000L).coerceAtLeast(0L)
                        compositionPlayer.seekTo(target)
                        onUpdatePlayhead(target)
                    }) {
                        Icon(Icons.Default.FastRewind, contentDescription = "Back 1 second")
                    }
                    IconButton(
                        onClick = {
                            if (editorState.isPlaying) {
                                compositionPlayer.pause()
                            } else {
                                if (editorState.playheadMs >= editorState.totalDurationMs - 80L) {
                                    compositionPlayer.seekTo(0L)
                                    onUpdatePlayhead(0L)
                                }
                                compositionPlayer.play()
                            }
                        },
                        modifier = Modifier.testTag("play_pause_button")
                    ) {
                        Icon(
                            if (editorState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (editorState.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = {
                        val target = (editorState.playheadMs + 1000L).coerceAtMost(editorState.totalDurationMs)
                        compositionPlayer.seekTo(target)
                        onUpdatePlayhead(target)
                    }) {
                        Icon(Icons.Default.FastForward, contentDescription = "Forward 1 second")
                    }
                }
            }
            StudioHairlineDivider()

            ThermalNoticeBanner(
                policy = thermalPolicy,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )

            // Tier 2: Multi-Clip Timeline Deck (~28% height)
            TimelineDeck(
                clips = snapshot.clips,
                overlays = snapshot.overlays,
                selectedClipId = editorState.selectedClip?.id,
                selectedOverlayId = editorState.selectedOverlayId,
                playheadMs = editorState.playheadMs,
                totalDurationMs = editorState.totalDurationMs,
                isImportingClips = editorState.isImportingClips,
                onScrub = { newMs ->
                    compositionPlayer.pause()
                    compositionPlayer.seekTo(newMs)
                    onUpdatePlayhead(newMs)
                },
                onSelectClip = onSelectClip,
                onSelectOverlay = { id ->
                    onSelectOverlay(id)
                    onSelectToolTab(EditorToolTab.TEXT)
                },
                onAddClipClick = {
                    appendPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.28f)
            )

            // Tier 3: Contextual Tool Inspector + Tool Rail (~34% height)
            StudioHairlineDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.34f)
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val activeClip = editorState.selectedClip ?: snapshot.clips.first()
                    val activeIndex = snapshot.clips.indexOfFirst { it.id == activeClip.id }.coerceAtLeast(0)
                    AnimatedContent(
                        targetState = editorState.activeToolTab,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                        label = "tool_panel"
                    ) { tab ->
                        when (tab) {
                            EditorToolTab.CUT -> CutToolPanel(
                                clip = activeClip,
                                onSplitAtPlayhead = onSplitClip,
                                onTrimStartToPlayhead = onTrimStart,
                                onTrimEndToPlayhead = onTrimEnd,
                                onTrimRangeChange = { s, e -> onTrimRange(activeClip.id, s, e) }
                            )
                            EditorToolTab.AUDIO -> AudioAndSpeedToolPanel(
                                clip = activeClip,
                                onVolumeChanged = onVolumeChanged,
                                onSpeedSelected = onSpeedSelected
                            )
                            EditorToolTab.ENHANCE -> EnhanceAndColorToolPanel(
                                clip = activeClip,
                                onEnhanceChanged = onEnhanceChanged,
                                onReset = onResetEnhance
                            )
                            EditorToolTab.TEXT -> TextToolPanel(
                                overlays = snapshot.overlays,
                                selectedOverlay = editorState.selectedOverlay,
                                totalDurationMs = editorState.totalDurationMs,
                                onAddOverlay = { onAddOverlay("Studio Caption") },
                                onSelectOverlay = { onSelectOverlay(it) },
                                onUpdateOverlay = onUpdateOverlay,
                                onDeleteOverlay = onDeleteOverlay
                            )
                            EditorToolTab.TRANSITION -> TransitionToolPanel(
                                clip = activeClip,
                                onTransitionSelected = onTransitionSelected
                            )
                            EditorToolTab.ORDER -> ReorderToolPanel(
                                clipIndex = activeIndex,
                                clipCount = snapshot.clips.size,
                                onMoveLeft = { onMoveClip(-1) },
                                onMoveRight = { onMoveClip(1) },
                                onDuplicate = onDuplicateClip,
                                onDelete = onDeleteClip
                            )
                        }
                    }
                }

                // Bottom Tool Tab Rail
                StudioHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditorToolTab.entries.forEach { tab ->
                        val selected = editorState.activeToolTab == tab
                        val icon: ImageVector = when (tab) {
                            EditorToolTab.CUT -> Icons.Default.ContentCut
                            EditorToolTab.AUDIO -> Icons.AutoMirrored.Filled.VolumeUp
                            EditorToolTab.ENHANCE -> Icons.Default.Tune
                            EditorToolTab.TEXT -> Icons.Default.TextFields
                            EditorToolTab.TRANSITION -> Icons.Default.AutoFixHigh
                            EditorToolTab.ORDER -> Icons.Default.SwapHoriz
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                )
                                .clickable { onSelectToolTab(tab) }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("tool_tab_${tab.name.lowercase()}")
                        ) {
                            Icon(
                                icon,
                                contentDescription = tab.label,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog && snapshot != null) {
        var titleDraft by remember(snapshot.project.title) { mutableStateOf(snapshot.project.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it.take(40) },
                    singleLine = true,
                    label = { Text("Project Title") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameProject(titleDraft)
                    showRenameDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showExportSheet && snapshot != null) {
        ExportSheet(
            selectedResolution = selectedResolution,
            selectedAspectRatio = selectedAspectRatio,
            selectedFps = selectedFps,
            exportState = exportState,
            clipCount = snapshot.clips.size,
            totalDurationMs = editorState.totalDurationMs,
            thermalPolicy = thermalPolicy,
            onSelectResolution = onSelectExportResolution,
            onSelectAspectRatio = onSelectExportAspectRatio,
            onSelectFps = onSelectExportFps,
            onStartExport = onStartExport,
            onCancelExport = onCancelExport,
            onDismiss = {
                onResetExportState()
                showExportSheet = false
            }
        )
    }

    if (showAiSheet) {
        AiAssistantSheet(
            uiState = aiUiState,
            timelineContext = timelineContext,
            startInSettingsTab = false,
            allowInsertOverlay = true,
            onPromptChange = onAiPromptChange,
            onQuickAction = onAiQuickAction,
            onSendPrompt = onAiSendPrompt,
            onSaveSettings = onSaveAiSettings,
            onClearApiKey = onClearAiKey,
            onSignInWithGoogle = onSignInWithGoogle,
            onSignOutGoogle = onSignOutGoogle,
            onInsertAsOverlay = { text ->
                onAddOverlay(text)
                showAiSheet = false
            },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun TimelineDeck(
    clips: List<TimelineClip>,
    overlays: List<TextOverlay>,
    selectedClipId: String?,
    selectedOverlayId: String?,
    playheadMs: Long,
    totalDurationMs: Long,
    isImportingClips: Boolean,
    onScrub: (Long) -> Unit,
    onSelectClip: (String) -> Unit,
    onSelectOverlay: (String) -> Unit,
    onAddClipClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Slider(
            value = playheadMs.toFloat().coerceIn(0f, totalDurationMs.toFloat().coerceAtLeast(1f)),
            onValueChange = { onScrub(it.toLong()) },
            valueRange = 0f..totalDurationMs.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .testTag("timeline_scrubber")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            clips.forEach { clip ->
                val isSelected = clip.id == selectedClipId
                val clipWidthDp = ((clip.effectiveDurationMs / 1000f) * 28f).coerceIn(84f, 220f).dp
                Box(
                    modifier = Modifier
                        .width(clipWidthDp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectClip(clip.id) }
                        .testTag("timeline_clip_${clip.orderIndex}")
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        val thumbs = clip.thumbPaths.take(4)
                        if (thumbs.isNotEmpty()) {
                            thumbs.forEach { path ->
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Color(0xAA0B0E14))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${clip.orderIndex + 1} · ${String.format(Locale.US, "%.1fs", clip.effectiveDurationMs / 1000f)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (clip.transitionType != TransitionType.NONE) {
                            Text(
                                text = clip.transitionType.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .width(64.dp)
                    .fillMaxHeight()
                    .clickable(enabled = !isImportingClips, onClick = onAddClipClick)
                    .testTag("add_clip_timeline_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isImportingClips) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Add, contentDescription = "Add clip", tint = MaterialTheme.colorScheme.primary)
                            Text("Clip", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        if (overlays.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                overlays.forEach { overlay ->
                    val selected = overlay.id == selectedOverlayId
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable { onSelectOverlay(overlay.id) }
                    ) {
                        Text(
                            text = "T · ${overlay.text.take(18)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
