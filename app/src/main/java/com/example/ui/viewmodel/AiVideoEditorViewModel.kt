package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiGeneratedEdit
import com.example.ai.AiVideoSequencer
import com.example.data.local.AiSettingsDataStore
import com.example.data.local.CutLiteDatabase
import com.example.data.model.AiEngineChoice
import com.example.data.model.AiSettings
import com.example.data.model.AiStylePreset
import com.example.data.model.ProjectSnapshot
import com.example.data.repository.ProjectRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiVideoEditorUiState(
    val sourceSnapshot: ProjectSnapshot? = null,
    val topic: String = "",
    val scriptNotes: String = "",
    val stylePreset: AiStylePreset = AiStylePreset.FAST_SHORT,
    val engineChoice: AiEngineChoice = AiEngineChoice.BUILTIN_GEMINI,
    val isImportingMedia: Boolean = false,
    val isGeneratingDraft: Boolean = false,
    val generatedEdit: AiGeneratedEdit? = null,
    val errorMessage: String? = null
)

class AiVideoEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val db = CutLiteDatabase.getInstance(application)
    private val repository = ProjectRepository(application, db.editorDao())
    private val settingsDataStore = AiSettingsDataStore(application)
    private val sequencer = AiVideoSequencer()

    val aiSettings: StateFlow<AiSettings> = settingsDataStore.aiSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiSettings())

    private val _uiState = MutableStateFlow(AiVideoEditorUiState())
    val uiState: StateFlow<AiVideoEditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsDataStore.migrateLegacyPlaintextKeyIfNeeded()
        }
    }

    fun importRawMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingMedia = true, errorMessage = null) }
            runCatching {
                val existing = _uiState.value.sourceSnapshot
                if (existing == null) {
                    repository.createProjectFromUris(uris, title = "AI Studio Raw")
                } else {
                    val added = repository.importClipsForProject(
                        projectId = existing.project.id,
                        uris = uris,
                        startingOrderIndex = existing.clips.size
                    )
                    val updated = existing.copy(clips = existing.clips + added)
                    repository.saveSnapshot(updated)
                    updated
                }
            }.onSuccess { snap ->
                _uiState.update {
                    it.copy(
                        isImportingMedia = false,
                        sourceSnapshot = snap,
                        generatedEdit = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImportingMedia = false,
                        errorMessage = err.localizedMessage ?: "Failed to load selected videos or photos."
                    )
                }
            }
        }
    }

    fun clearUploadedMedia() {
        val existingId = _uiState.value.sourceSnapshot?.project?.id
        _uiState.update { it.copy(sourceSnapshot = null, generatedEdit = null, errorMessage = null) }
        if (existingId != null) {
            viewModelScope.launch {
                repository.deleteProject(existingId)
            }
        }
    }

    fun updateTopic(value: String) {
        _uiState.update { it.copy(topic = value, errorMessage = null) }
    }

    fun updateScriptNotes(value: String) {
        _uiState.update { it.copy(scriptNotes = value, errorMessage = null) }
    }

    fun selectStylePreset(preset: AiStylePreset) {
        _uiState.update { it.copy(stylePreset = preset) }
    }

    fun selectEngineChoice(choice: AiEngineChoice) {
        _uiState.update { it.copy(engineChoice = choice, errorMessage = null) }
    }

    fun generateDraftVideo() {
        val base = _uiState.value.sourceSnapshot
        if (base == null || base.clips.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Upload at least one video clip or photo in Step 1.") }
            return
        }
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingDraft = true, errorMessage = null) }
            val result = sequencer.generateDraftEdit(
                baseSnapshot = base,
                topic = state.topic,
                scriptNotes = state.scriptNotes,
                stylePreset = state.stylePreset,
                engineChoice = state.engineChoice,
                byokSettings = aiSettings.value
            )
            result.onSuccess { generated ->
                repository.saveSnapshot(generated.snapshot)
                _uiState.update {
                    it.copy(
                        isGeneratingDraft = false,
                        generatedEdit = generated,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingDraft = false,
                        errorMessage = err.localizedMessage ?: "Failed to generate AI edit."
                    )
                }
            }
        }
    }
}
