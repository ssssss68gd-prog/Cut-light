package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiResult
import com.example.ai.MultiProviderAiClient
import com.example.auth.GoogleSignInHelper
import com.example.auth.GoogleSignInResult
import com.example.data.local.AiSettingsDataStore
import com.example.data.local.CutLiteDatabase
import com.example.data.model.AiProvider
import com.example.data.model.AiQuickAction
import com.example.data.model.AiSettings
import com.example.data.model.EditorToolTab
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.data.model.GoogleAccountProfile
import com.example.data.model.ProjectSnapshot
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import com.example.data.repository.ProjectRepository
import com.example.media.ExportUiState
import com.example.media.VideoExportManager
import com.example.perf.ThermalAndLoadMonitor
import com.example.perf.ThermalPolicy
import com.example.perf.ThermalScalingPolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class ProjectsViewModel(application: Application) : AndroidViewModel(application) {
    private val db = CutLiteDatabase.getInstance(application)
    private val repository = ProjectRepository(application, db.editorDao())

    private val _isImporting = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val projects: StateFlow<List<ProjectSnapshot>> = repository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun createProjectFromUris(uris: List<Uri>, onCreated: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isImporting.value = true
            _errorMessage.value = null
            runCatching {
                repository.createProjectFromUris(uris)
            }.onSuccess { snapshot ->
                _isImporting.value = false
                if (snapshot.clips.isEmpty()) {
                    _errorMessage.value = "Could not load the selected video clips."
                } else {
                    onCreated(snapshot.project.id)
                }
            }.onFailure { err ->
                _isImporting.value = false
                _errorMessage.value = err.localizedMessage ?: "Failed to import clips."
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }
}

data class AiAssistantUiState(
    val settings: AiSettings = AiSettings(),
    val googleAccount: GoogleAccountProfile? = null,
    val isSigningInWithGoogle: Boolean = false,
    val promptInput: String = "",
    val isGenerating: Boolean = false,
    val generatedText: String = "",
    val generatedByLabel: String = "",
    val errorMessage: String? = null,
    val settingsSavedBanner: Boolean = false
)

class AiViewModel(application: Application) : AndroidViewModel(application) {
    private val dataStore = AiSettingsDataStore(application)
    private val aiClient = MultiProviderAiClient()

    val settings: StateFlow<AiSettings> = dataStore.aiSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiSettings())

    val googleAccount: StateFlow<GoogleAccountProfile?> = dataStore.googleAccount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            dataStore.migrateLegacyPlaintextKeyIfNeeded()
        }
        viewModelScope.launch {
            settings.collect { latest ->
                _uiState.update { it.copy(settings = latest) }
            }
        }
        viewModelScope.launch {
            googleAccount.collect { account ->
                _uiState.update { it.copy(googleAccount = account) }
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        if (_uiState.value.isSigningInWithGoogle) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningInWithGoogle = true, errorMessage = null) }
            when (val res = GoogleSignInHelper.signIn(activityContext)) {
                is GoogleSignInResult.Success -> {
                    dataStore.saveGoogleAccount(res.profile)
                    _uiState.update {
                        it.copy(
                            isSigningInWithGoogle = false,
                            googleAccount = res.profile,
                            errorMessage = null
                        )
                    }
                }
                is GoogleSignInResult.Cancelled -> {
                    _uiState.update { it.copy(isSigningInWithGoogle = false) }
                }
                is GoogleSignInResult.Error -> {
                    _uiState.update {
                        it.copy(isSigningInWithGoogle = false, errorMessage = res.message)
                    }
                }
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            GoogleSignInHelper.signOut(getApplication())
            dataStore.clearGoogleAccount()
            _uiState.update { it.copy(googleAccount = null, errorMessage = null) }
        }
    }

    fun updatePromptInput(value: String) {
        _uiState.update { it.copy(promptInput = value, errorMessage = null) }
    }

    fun saveSettings(provider: AiProvider, apiKey: String, modelOverride: String) {
        viewModelScope.launch {
            dataStore.saveAiSettings(
                AiSettings(
                    provider = provider,
                    apiKey = apiKey,
                    modelOverride = modelOverride
                )
            )
            _uiState.update { it.copy(settingsSavedBanner = true, errorMessage = null) }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            dataStore.clearApiKey()
            _uiState.update { it.copy(settingsSavedBanner = false) }
        }
    }

    fun runQuickAction(action: AiQuickAction, timelineContext: String) {
        val topic = _uiState.value.promptInput.trim()
            .ifEmpty { "my mobile video edit" }
        sendPrompt("${action.promptTemplate} $topic", timelineContext)
    }

    fun sendCustomPrompt(timelineContext: String) {
        val prompt = _uiState.value.promptInput.trim()
        if (prompt.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter a topic or question first.") }
            return
        }
        sendPrompt(prompt, timelineContext)
    }

    private fun sendPrompt(prompt: String, timelineContext: String) {
        val currentSettings = settings.value
        viewModelScope.launch {
            _uiState.update {
                it.copy(isGenerating = true, errorMessage = null, settingsSavedBanner = false)
            }
            when (val result = aiClient.generateSuggestion(currentSettings, prompt, timelineContext)) {
                is AiResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            generatedText = result.text,
                            generatedByLabel = "${result.provider.displayName} · ${result.model}",
                            errorMessage = null
                        )
                    }
                }
                is AiResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = result.message
                        )
                    }
                }
            }
        }
    }
}

data class EditorUiState(
    val isLoading: Boolean = false,
    val snapshot: ProjectSnapshot? = null,
    val selectedClipId: String? = null,
    val selectedOverlayId: String? = null,
    val activeToolTab: EditorToolTab = EditorToolTab.CUT,
    val playheadMs: Long = 0L,
    val isPlaying: Boolean = false,
    val compositionVersion: Int = 0,
    val isImportingClips: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val thermalPolicy: ThermalScalingPolicy = ThermalPolicy.NORMAL_POLICY,
    val statusMessage: String? = null
) {
    val selectedClip: TimelineClip?
        get() = snapshot?.clips?.firstOrNull { it.id == selectedClipId }
            ?: snapshot?.clips?.firstOrNull()

    val selectedOverlay: TextOverlay?
        get() = snapshot?.overlays?.firstOrNull { it.id == selectedOverlayId }

    val totalDurationMs: Long
        get() = snapshot?.totalDurationMs ?: 0L
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val db = CutLiteDatabase.getInstance(application)
    private val repository = ProjectRepository(application, db.editorDao())
    private val settingsDataStore = AiSettingsDataStore(application)
    private val exportManager = VideoExportManager(application)
    private val thermalMonitor = ThermalAndLoadMonitor.getInstance(application)

    private val _uiState = MutableStateFlow(
        EditorUiState(thermalPolicy = thermalMonitor.snapshot.value.policy)
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val exportState: StateFlow<ExportUiState> = exportManager.exportState

    val selectedExportResolution: StateFlow<ExportResolution> =
        settingsDataStore.defaultExportResolution
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExportResolution.P720)

    val selectedExportAspectRatio: StateFlow<ExportAspectRatio> =
        settingsDataStore.defaultExportAspectRatio
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExportAspectRatio.ORIGINAL)

    val selectedExportFps: StateFlow<ExportFps> =
        settingsDataStore.defaultExportFps
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ExportFps.FPS_30)

    private val undoStack = ArrayDeque<ProjectSnapshot>()
    private val redoStack = ArrayDeque<ProjectSnapshot>()
    private var saveJob: Job? = null
    private var rebuildPlayerJob: Job? = null
    private var pendingSnapshotToSave: ProjectSnapshot? = null

    init {
        viewModelScope.launch {
            thermalMonitor.snapshot.collect { snap ->
                _uiState.update { current ->
                    val effectsChanged = current.snapshot != null && (
                        current.thermalPolicy.pauseVideoPreviewEnhance != snap.policy.pauseVideoPreviewEnhance ||
                            current.thermalPolicy.pauseVideoPreviewColor != snap.policy.pauseVideoPreviewColor
                        )
                    current.copy(
                        thermalPolicy = snap.policy,
                        compositionVersion = if (effectsChanged) current.compositionVersion + 1 else current.compositionVersion
                    )
                }
            }
        }
    }

    fun loadProject(projectId: String, forceReload: Boolean = false) {
        if (!forceReload && _uiState.value.snapshot?.project?.id == projectId) return
        flushPendingSaveAsync()
        rebuildPlayerJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val loaded = repository.getProjectOnce(projectId)
            undoStack.clear()
            redoStack.clear()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    snapshot = loaded,
                    selectedClipId = loaded?.clips?.firstOrNull()?.id,
                    selectedOverlayId = loaded?.overlays?.firstOrNull()?.id,
                    playheadMs = 0L,
                    isPlaying = false,
                    compositionVersion = it.compositionVersion + 1,
                    canUndo = false,
                    canRedo = false
                )
            }
        }
    }

    fun closeProject() {
        rebuildPlayerJob?.cancel()
        flushPendingSaveAsync()
        _uiState.update { EditorUiState(thermalPolicy = thermalMonitor.snapshot.value.policy) }
    }

    fun selectToolTab(tab: EditorToolTab) {
        _uiState.update { it.copy(activeToolTab = tab) }
    }

    fun selectClip(clipId: String) {
        _uiState.update { it.copy(selectedClipId = clipId) }
    }

    fun selectOverlay(overlayId: String?) {
        _uiState.update { it.copy(selectedOverlayId = overlayId) }
    }

    fun updatePlayhead(ms: Long) {
        val maxMs = _uiState.value.totalDurationMs.coerceAtLeast(0L)
        val clamped = ms.coerceIn(0L, maxMs)
        val clipAtPlayhead = findClipAtTimelineMs(clamped)
        _uiState.update {
            it.copy(
                playheadMs = clamped,
                selectedClipId = clipAtPlayhead?.id ?: it.selectedClipId
            )
        }
    }

    fun setPlaying(playing: Boolean) {
        _uiState.update { it.copy(isPlaying = playing) }
    }

    fun renameProject(newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        mutateSnapshot(rebuildPlayer = false) { snap ->
            snap.copy(project = snap.project.copy(title = trimmed))
        }
    }

    fun appendClips(uris: List<Uri>) {
        val current = _uiState.value.snapshot ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingClips = true) }
            val newClips = repository.importClipsForProject(
                projectId = current.project.id,
                uris = uris,
                startingOrderIndex = current.clips.size
            )
            _uiState.update { it.copy(isImportingClips = false) }
            if (newClips.isNotEmpty()) {
                mutateSnapshot(rebuildPlayer = true) { snap ->
                    snap.copy(clips = snap.clips + newClips)
                }
                _uiState.update { it.copy(selectedClipId = newClips.first().id) }
            }
        }
    }

    fun updateClipTrim(clipId: String, newStartMs: Long, newEndMs: Long) {
        mutateSnapshot(rebuildPlayer = false) { snap ->
            snap.copy(
                clips = snap.clips.map { clip ->
                    if (clip.id == clipId) {
                        val safeStart = newStartMs.coerceIn(0L, (clip.sourceDurationMs - 300L).coerceAtLeast(0L))
                        val safeEnd = newEndMs.coerceIn(safeStart + 300L, clip.sourceDurationMs)
                        clip.copy(trimStartMs = safeStart, trimEndMs = safeEnd)
                    } else clip
                }
            )
        }
        schedulePlayerRebuild()
    }

    fun trimSelectedClipStartToPlayhead() {
        val snap = _uiState.value.snapshot ?: return
        val clip = _uiState.value.selectedClip ?: return
        val clipStartOnTimeline = clipTimelineStartMs(snap.clips, clip.id)
        val localTimelineOffset = (_uiState.value.playheadMs - clipStartOnTimeline).coerceAtLeast(0L)
        val sourceOffset = (localTimelineOffset * clip.speed).toLong()
        val proposedStart = clip.trimStartMs + sourceOffset
        if (clip.trimEndMs - proposedStart < 300L) {
            setStatus("Minimum clip length is 0.3s.")
            return
        }
        updateClipTrim(clip.id, proposedStart, clip.trimEndMs)
    }

    fun trimSelectedClipEndToPlayhead() {
        val snap = _uiState.value.snapshot ?: return
        val clip = _uiState.value.selectedClip ?: return
        val clipStartOnTimeline = clipTimelineStartMs(snap.clips, clip.id)
        val localTimelineOffset = (_uiState.value.playheadMs - clipStartOnTimeline).coerceAtLeast(0L)
        val sourceOffset = (localTimelineOffset * clip.speed).toLong()
        val proposedEnd = clip.trimStartMs + sourceOffset
        if (proposedEnd - clip.trimStartMs < 300L) {
            setStatus("Minimum clip length is 0.3s.")
            return
        }
        updateClipTrim(clip.id, clip.trimStartMs, proposedEnd)
    }

    fun splitSelectedClipAtPlayhead() {
        val snap = _uiState.value.snapshot ?: return
        val playhead = _uiState.value.playheadMs
        val target = findClipAtTimelineMs(playhead) ?: _uiState.value.selectedClip ?: return
        val clipStartTimeline = clipTimelineStartMs(snap.clips, target.id)
        val localTimelineOffset = (playhead - clipStartTimeline).coerceAtLeast(0L)
        val splitSourcePoint = target.trimStartMs + (localTimelineOffset * target.speed).toLong()

        if (splitSourcePoint - target.trimStartMs < 300L || target.trimEndMs - splitSourcePoint < 300L) {
            setStatus("Move playhead further inside the clip to split.")
            return
        }

        val firstHalf = target.copy(trimEndMs = splitSourcePoint)
        val secondHalf = target.copy(
            id = UUID.randomUUID().toString(),
            trimStartMs = splitSourcePoint
        )

        mutateSnapshot(rebuildPlayer = true) { currentSnap ->
            val updated = buildList {
                currentSnap.clips.forEach { clip ->
                    if (clip.id == target.id) {
                        add(firstHalf)
                        add(secondHalf)
                    } else {
                        add(clip)
                    }
                }
            }.mapIndexed { idx, clip -> clip.copy(orderIndex = idx) }
            currentSnap.copy(clips = updated)
        }
        _uiState.update { it.copy(selectedClipId = secondHalf.id) }
    }

    fun updateSelectedClipSpeed(speed: Float) {
        val clip = _uiState.value.selectedClip ?: return
        mutateSnapshot(rebuildPlayer = true) { snap ->
            snap.copy(
                clips = snap.clips.map {
                    if (it.id == clip.id) it.copy(speed = speed.coerceIn(0.5f, 2.0f)) else it
                }
            )
        }
    }

    fun updateSelectedClipVolume(volume: Float) {
        val clip = _uiState.value.selectedClip ?: return
        mutateSnapshot(rebuildPlayer = false, recordUndo = false) { snap ->
            snap.copy(
                clips = snap.clips.map {
                    if (it.id == clip.id) it.copy(volume = volume.coerceIn(0f, 2f)) else it
                }
            )
        }
        schedulePlayerRebuild()
    }

    fun updateSelectedClipEnhanceAndColor(
        brightness: Float = _uiState.value.selectedClip?.brightness ?: 0f,
        contrast: Float = _uiState.value.selectedClip?.contrast ?: 0f,
        saturation: Float = _uiState.value.selectedClip?.saturation ?: 0f,
        exposure: Float = _uiState.value.selectedClip?.exposure ?: 0f,
        sharpness: Float = _uiState.value.selectedClip?.sharpness ?: 0f,
        denoise: Float = _uiState.value.selectedClip?.denoise ?: 0f
    ) {
        val clip = _uiState.value.selectedClip ?: return
        mutateSnapshot(rebuildPlayer = false, recordUndo = false) { snap ->
            snap.copy(
                clips = snap.clips.map {
                    if (it.id == clip.id) {
                        it.copy(
                            brightness = brightness.coerceIn(-0.6f, 0.6f),
                            contrast = contrast.coerceIn(-0.6f, 0.6f),
                            saturation = saturation.coerceIn(-1f, 1f),
                            exposure = exposure.coerceIn(-0.8f, 0.8f),
                            sharpness = sharpness.coerceIn(0f, 1f),
                            denoise = denoise.coerceIn(0f, 1f)
                        )
                    } else it
                }
            )
        }
        schedulePlayerRebuild()
    }

    fun resetSelectedClipEnhance() {
        val clip = _uiState.value.selectedClip ?: return
        mutateSnapshot(rebuildPlayer = true) { snap ->
            snap.copy(
                clips = snap.clips.map {
                    if (it.id == clip.id) {
                        it.copy(
                            brightness = 0f,
                            contrast = 0f,
                            saturation = 0f,
                            exposure = 0f,
                            sharpness = 0f,
                            denoise = 0f
                        )
                    } else it
                }
            )
        }
    }

    fun updateSelectedClipTransition(transition: TransitionType) {
        val clip = _uiState.value.selectedClip ?: return
        mutateSnapshot(rebuildPlayer = true) { snap ->
            snap.copy(
                clips = snap.clips.map {
                    if (it.id == clip.id) it.copy(transitionType = transition) else it
                }
            )
        }
    }

    fun moveSelectedClip(delta: Int) {
        val snap = _uiState.value.snapshot ?: return
        val clip = _uiState.value.selectedClip ?: return
        val currentIdx = snap.clips.indexOfFirst { it.id == clip.id }
        val targetIdx = currentIdx + delta
        if (currentIdx < 0 || targetIdx !in snap.clips.indices) return

        mutateSnapshot(rebuildPlayer = true) { currentSnap ->
            val mutable = currentSnap.clips.toMutableList()
            val moved = mutable.removeAt(currentIdx)
            mutable.add(targetIdx, moved)
            currentSnap.copy(
                clips = mutable.mapIndexed { idx, item -> item.copy(orderIndex = idx) }
            )
        }
    }

    fun duplicateSelectedClip() {
        val clip = _uiState.value.selectedClip ?: return
        val copy = clip.copy(id = UUID.randomUUID().toString())
        mutateSnapshot(rebuildPlayer = true) { currentSnap ->
            val idx = currentSnap.clips.indexOfFirst { it.id == clip.id }
            val mutable = currentSnap.clips.toMutableList()
            mutable.add((idx + 1).coerceAtMost(mutable.size), copy)
            currentSnap.copy(
                clips = mutable.mapIndexed { order, item -> item.copy(orderIndex = order) }
            )
        }
        _uiState.update { it.copy(selectedClipId = copy.id) }
    }

    fun deleteSelectedClip() {
        val snap = _uiState.value.snapshot ?: return
        if (snap.clips.size <= 1) {
            setStatus("Keep at least one clip in the timeline.")
            return
        }
        val targetId = _uiState.value.selectedClip?.id ?: return
        mutateSnapshot(rebuildPlayer = true) { currentSnap ->
            val remaining = currentSnap.clips
                .filterNot { it.id == targetId }
                .mapIndexed { idx, item -> item.copy(orderIndex = idx) }
            currentSnap.copy(clips = remaining)
        }
        val nextSelected = _uiState.value.snapshot?.clips?.firstOrNull()?.id
        _uiState.update { it.copy(selectedClipId = nextSelected, playheadMs = 0L) }
    }

    fun addTextOverlay(initialText: String = "New Title") {
        val snap = _uiState.value.snapshot ?: return
        val total = snap.totalDurationMs.coerceAtLeast(1000L)
        val start = _uiState.value.playheadMs.coerceIn(0L, (total - 500L).coerceAtLeast(0L))
        val end = (start + 3000L).coerceAtMost(total)
        val overlay = TextOverlay(
            projectId = snap.project.id,
            text = initialText.take(120),
            startMs = start,
            endMs = end.coerceAtLeast(start + 400L)
        )
        mutateSnapshot(rebuildPlayer = false) { currentSnap ->
            currentSnap.copy(overlays = currentSnap.overlays + overlay)
        }
        _uiState.update {
            it.copy(
                selectedOverlayId = overlay.id,
                activeToolTab = EditorToolTab.TEXT
            )
        }
    }

    fun updateTextOverlay(updated: TextOverlay) {
        mutateSnapshot(rebuildPlayer = false, recordUndo = false) { snap ->
            snap.copy(
                overlays = snap.overlays.map { if (it.id == updated.id) updated else it }
            )
        }
    }

    fun deleteTextOverlay(overlayId: String) {
        mutateSnapshot(rebuildPlayer = false) { snap ->
            snap.copy(overlays = snap.overlays.filterNot { it.id == overlayId })
        }
        _uiState.update {
            it.copy(selectedOverlayId = _uiState.value.snapshot?.overlays?.firstOrNull()?.id)
        }
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        _uiState.value.snapshot?.let { redoStack.addLast(it) }
        _uiState.update {
            it.copy(
                snapshot = previous,
                selectedClipId = previous.clips.firstOrNull { c -> c.id == it.selectedClipId }?.id
                    ?: previous.clips.firstOrNull()?.id,
                compositionVersion = it.compositionVersion + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleSave(previous)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        _uiState.value.snapshot?.let { undoStack.addLast(it) }
        _uiState.update {
            it.copy(
                snapshot = next,
                selectedClipId = next.clips.firstOrNull { c -> c.id == it.selectedClipId }?.id
                    ?: next.clips.firstOrNull()?.id,
                compositionVersion = it.compositionVersion + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleSave(next)
    }

    fun setExportResolution(resolution: ExportResolution) {
        viewModelScope.launch {
            settingsDataStore.saveDefaultExportResolution(resolution)
        }
    }

    fun setExportAspectRatio(aspectRatio: ExportAspectRatio) {
        viewModelScope.launch {
            settingsDataStore.saveDefaultExportAspectRatio(aspectRatio)
        }
    }

    fun setExportFps(fps: ExportFps) {
        viewModelScope.launch {
            settingsDataStore.saveDefaultExportFps(fps)
        }
    }

    fun startExport() {
        val snap = _uiState.value.snapshot ?: return
        val policy = _uiState.value.thermalPolicy
        val requestedRes = selectedExportResolution.value
        val requestedFps = selectedExportFps.value
        val effectiveRes = ThermalPolicy.clampResolution(requestedRes, policy.maxExportResolution)
        val effectiveFps = ThermalPolicy.clampFps(requestedFps, policy.maxExportFps)
        val wasCapped = effectiveRes != requestedRes || effectiveFps != requestedFps

        _uiState.update {
            it.copy(
                isPlaying = false,
                statusMessage = if (wasCapped) {
                    "Export scaled to ${effectiveRes.label} ${effectiveFps.label} for thermal protection."
                } else it.statusMessage
            )
        }
        exportManager.startExport(
            projectTitle = snap.project.title,
            clips = snap.clips,
            overlays = snap.overlays,
            resolution = effectiveRes,
            aspectRatio = selectedExportAspectRatio.value,
            fps = effectiveFps
        )
    }

    fun cancelExport() {
        exportManager.cancelExport(resetState = true)
    }

    fun resetExportState() {
        exportManager.resetState()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun buildTimelineContextSummary(): String {
        val snap = _uiState.value.snapshot ?: return ""
        val secs = snap.totalDurationMs / 1000.0
        val clipNames = snap.clips.joinToString(", ") { it.displayName }
        return "Project '${snap.project.title}', ${snap.clips.size} clips ($clipNames), total duration ${"%.1f".format(secs)}s."
    }

    private fun mutateSnapshot(
        rebuildPlayer: Boolean,
        recordUndo: Boolean = true,
        transform: (ProjectSnapshot) -> ProjectSnapshot
    ) {
        val current = _uiState.value.snapshot ?: return
        if (rebuildPlayer) {
            rebuildPlayerJob?.cancel()
        }
        if (recordUndo) {
            if (undoStack.size >= 20) undoStack.removeFirst()
            undoStack.addLast(current)
            redoStack.clear()
        }
        val updated = transform(current)
        _uiState.update {
            it.copy(
                snapshot = updated,
                compositionVersion = if (rebuildPlayer) it.compositionVersion + 1 else it.compositionVersion,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleSave(updated)
    }

    private fun schedulePlayerRebuild(
        delayMs: Long = _uiState.value.thermalPolicy.videoPlayerRebuildDebounceMs
    ) {
        rebuildPlayerJob?.cancel()
        rebuildPlayerJob = viewModelScope.launch {
            delay(delayMs)
            _uiState.update { it.copy(compositionVersion = it.compositionVersion + 1) }
        }
    }

    private fun scheduleSave(snapshot: ProjectSnapshot) {
        pendingSnapshotToSave = snapshot
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(250L)
            val toSave = pendingSnapshotToSave ?: return@launch
            pendingSnapshotToSave = null
            repository.saveSnapshot(toSave)
        }
    }

    private fun flushPendingSaveAsync() {
        saveJob?.cancel()
        val toSave = pendingSnapshotToSave ?: return
        pendingSnapshotToSave = null
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob()
        ).launch {
            repository.saveSnapshot(toSave)
        }
    }

    private fun setStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    private fun findClipAtTimelineMs(timelineMs: Long): TimelineClip? {
        val clips = _uiState.value.snapshot?.clips.orEmpty()
        var cursor = 0L
        for (clip in clips) {
            val end = cursor + clip.effectiveDurationMs
            if (timelineMs <= end) return clip
            cursor = end
        }
        return clips.lastOrNull()
    }

    private fun clipTimelineStartMs(clips: List<TimelineClip>, clipId: String): Long {
        var cursor = 0L
        for (clip in clips) {
            if (clip.id == clipId) return cursor
            cursor += clip.effectiveDurationMs
        }
        return 0L
    }

    override fun onCleared() {
        rebuildPlayerJob?.cancel()
        flushPendingSaveAsync()
        exportManager.cancelExport(resetState = false)
        super.onCleared()
    }
}
