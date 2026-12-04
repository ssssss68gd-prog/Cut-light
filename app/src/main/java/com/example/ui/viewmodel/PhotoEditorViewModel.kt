package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.photo.CleanupPatch
import com.example.photo.PhotoCropAspect
import com.example.photo.PhotoEditParams
import com.example.photo.PhotoEditorEngine
import com.example.photo.PhotoFilterPreset
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PhotoToolTab(val label: String) {
    CROP("Crop & Rotate"),
    FILTERS("Filters"),
    ENHANCE("Enhance"),
    CLEANUP("Clean Up")
}

data class PhotoEditorUiState(
    val sourceUri: Uri? = null,
    val previewBitmap: Bitmap? = null,
    val params: PhotoEditParams = PhotoEditParams(),
    val activeTab: PhotoToolTab = PhotoToolTab.FILTERS,
    val isProcessing: Boolean = false,
    val isExporting: Boolean = false,
    val exportedUri: Uri? = null,
    val exportMessage: String? = null,
    val errorMessage: String? = null
)

class PhotoEditorViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PhotoEditorUiState())
    val uiState: StateFlow<PhotoEditorUiState> = _uiState.asStateFlow()

    private var basePreviewBitmap: Bitmap? = null
    private var fastScrubBitmap: Bitmap? = null
    private var renderJob: Job? = null

    fun loadPhoto(uri: Uri) {
        renderJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    sourceUri = uri,
                    isProcessing = true,
                    exportedUri = null,
                    exportMessage = null,
                    errorMessage = null,
                    params = PhotoEditParams()
                )
            }
            val sampled = PhotoEditorEngine.loadSampledBitmap(getApplication(), uri, maxDimension = 1080)
            if (sampled == null) {
                _uiState.update {
                    it.copy(isProcessing = false, errorMessage = "Unable to decode the selected photo.")
                }
                return@launch
            }
            val maxSide = maxOf(sampled.width, sampled.height)
            val scrub = if (maxSide > 640) {
                val scale = 640f / maxSide.toFloat()
                Bitmap.createScaledBitmap(
                    sampled,
                    (sampled.width * scale).toInt().coerceAtLeast(1),
                    (sampled.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                sampled
            }
            basePreviewBitmap = sampled
            fastScrubBitmap = scrub
            renderPreview(PhotoEditParams(), immediate = true)
        }
    }

    fun selectTab(tab: PhotoToolTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun rotateLeft() {
        updateParams { it.copy(rotationDegrees = (it.rotationDegrees + 270) % 360) }
    }

    fun rotateRight() {
        updateParams { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    fun toggleFlip() {
        updateParams { it.copy(flipHorizontal = !it.flipHorizontal) }
    }

    fun setCropAspect(aspect: PhotoCropAspect) {
        updateParams { it.copy(cropAspect = aspect) }
    }

    fun setFilterPreset(preset: PhotoFilterPreset) {
        updateParams { it.copy(filterPreset = preset) }
    }

    fun setAdjustments(
        brightness: Float = _uiState.value.params.brightness,
        contrast: Float = _uiState.value.params.contrast,
        saturation: Float = _uiState.value.params.saturation,
        sharpness: Float = _uiState.value.params.sharpness,
        denoise: Float = _uiState.value.params.denoise
    ) {
        updateParams(immediate = false) {
            it.copy(
                brightness = brightness.coerceIn(-0.5f, 0.5f),
                contrast = contrast.coerceIn(-0.5f, 0.5f),
                saturation = saturation.coerceIn(-1f, 1f),
                sharpness = sharpness.coerceIn(0f, 1f),
                denoise = denoise.coerceIn(0f, 1f)
            )
        }
    }

    fun toggleAutoLightingBalance() {
        updateParams { it.copy(autoLightingBalance = !it.autoLightingBalance) }
    }

    fun addCleanupPatch(xFraction: Float, yFraction: Float) {
        updateParams {
            it.copy(
                cleanupPatches = it.cleanupPatches + CleanupPatch(
                    xFraction = xFraction.coerceIn(0.03f, 0.97f),
                    yFraction = yFraction.coerceIn(0.03f, 0.97f)
                )
            )
        }
    }

    fun undoCleanupPatch() {
        updateParams {
            if (it.cleanupPatches.isEmpty()) it else it.copy(cleanupPatches = it.cleanupPatches.dropLast(1))
        }
    }

    fun clearCleanupPatches() {
        updateParams { it.copy(cleanupPatches = emptyList()) }
    }

    fun resetAllEdits() {
        updateParams { PhotoEditParams() }
    }

    fun exportPhoto() {
        val uri = _uiState.value.sourceUri ?: return
        val params = _uiState.value.params
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportMessage = null, errorMessage = null) }
            val fullSource = PhotoEditorEngine.loadSampledBitmap(getApplication(), uri, maxDimension = 2560)
                ?: basePreviewBitmap
            if (fullSource == null) {
                _uiState.update {
                    it.copy(isExporting = false, errorMessage = "Could not load photo for export.")
                }
                return@launch
            }
            val rendered = PhotoEditorEngine.renderEditedBitmap(fullSource, params)
            val saved = PhotoEditorEngine.saveBitmapToGallery(getApplication(), rendered)
            if (rendered != fullSource) rendered.recycle()
            if (fullSource != basePreviewBitmap) fullSource.recycle()

            if (saved != null) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportedUri = saved.first,
                        exportMessage = "Saved to ${saved.second}"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(isExporting = false, errorMessage = "Failed to save exported photo.")
                }
            }
        }
    }

    fun dismissExportBanner() {
        _uiState.update { it.copy(exportMessage = null, errorMessage = null) }
    }

    private fun updateParams(immediate: Boolean = true, transform: (PhotoEditParams) -> PhotoEditParams) {
        val next = transform(_uiState.value.params)
        _uiState.update { it.copy(params = next, exportMessage = null) }
        renderPreview(next, immediate)
    }

    private fun renderPreview(params: PhotoEditParams, immediate: Boolean) {
        val fullBase = basePreviewBitmap ?: return
        val scrubBase = fastScrubBitmap ?: fullBase
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            if (!immediate && scrubBase !== fullBase) {
                delay(45L)
                _uiState.update { it.copy(isProcessing = true) }
                val quickRendered = PhotoEditorEngine.renderEditedBitmap(scrubBase, params)
                _uiState.update { it.copy(previewBitmap = quickRendered) }
                delay(180L)
                val crispRendered = PhotoEditorEngine.renderEditedBitmap(fullBase, params)
                _uiState.update { it.copy(previewBitmap = crispRendered, isProcessing = false) }
            } else {
                if (!immediate) delay(60L)
                _uiState.update { it.copy(isProcessing = true) }
                val rendered = PhotoEditorEngine.renderEditedBitmap(fullBase, params)
                _uiState.update { it.copy(previewBitmap = rendered, isProcessing = false) }
            }
        }
    }

    override fun onCleared() {
        renderJob?.cancel()
        basePreviewBitmap = null
        fastScrubBitmap = null
        super.onCleared()
    }
}
