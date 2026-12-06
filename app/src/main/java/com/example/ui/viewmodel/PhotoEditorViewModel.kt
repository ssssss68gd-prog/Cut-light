package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.perf.PerformanceTier
import com.example.perf.ThermalAndLoadMonitor
import com.example.perf.ThermalPolicy
import com.example.perf.ThermalScalingPolicy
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

    private val thermalMonitor = ThermalAndLoadMonitor.getInstance(application)
    private val _uiState = MutableStateFlow(PhotoEditorUiState())
    val uiState: StateFlow<PhotoEditorUiState> = _uiState.asStateFlow()

    private var currentThermalPolicy: ThermalScalingPolicy = thermalMonitor.snapshot.value.policy
    private var basePreviewBitmap: Bitmap? = null
    private var fastScrubBitmap: Bitmap? = null
    private var renderJob: Job? = null

    init {
        viewModelScope.launch {
            thermalMonitor.snapshot.collect { snap ->
                val prevTier = currentThermalPolicy.tier
                currentThermalPolicy = snap.policy
                if (prevTier != snap.policy.tier && basePreviewBitmap != null) {
                    renderPreview(_uiState.value.params, immediate = true)
                }
            }
        }
    }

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
            val policy = currentThermalPolicy
            val sampled = PhotoEditorEngine.loadSampledBitmap(
                getApplication(),
                uri,
                maxDimension = policy.photoPreviewMaxPx
            )
            if (sampled == null) {
                _uiState.update {
                    it.copy(isProcessing = false, errorMessage = "Unable to decode the selected photo.")
                }
                return@launch
            }
            val scrubTarget = policy.photoScrubMaxPx
            val maxSide = maxOf(sampled.width, sampled.height)
            val scrub = if (maxSide > scrubTarget) {
                val scale = scrubTarget.toFloat() / maxSide.toFloat()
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
        val exportMaxDim = when (currentThermalPolicy.tier) {
            PerformanceTier.NORMAL -> 2560
            PerformanceTier.WARM -> 1920
            PerformanceTier.CRITICAL -> 1440
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportMessage = null, errorMessage = null) }
            val fullSource = PhotoEditorEngine.loadSampledBitmap(getApplication(), uri, maxDimension = exportMaxDim)
                ?: basePreviewBitmap
            if (fullSource == null) {
                _uiState.update {
                    it.copy(isExporting = false, errorMessage = "Could not load photo for export.")
                }
                return@launch
            }
            val rendered = PhotoEditorEngine.renderEditedBitmap(fullSource, params, pauseHeavyEffects = false)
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
        val policy = currentThermalPolicy
        val settleTarget = selectTargetBitmap(fullBase, scrubBase, policy.photoPreviewMaxPx)
        val scrubTarget = selectTargetBitmap(fullBase, scrubBase, policy.photoScrubMaxPx)
        val pauseHeavy = policy.pausePhotoHeavyEffects

        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            if (!immediate && scrubTarget !== settleTarget) {
                delay(45L)
                _uiState.update { it.copy(isProcessing = true) }
                val quickRendered = PhotoEditorEngine.renderEditedBitmap(scrubTarget, params, pauseHeavyEffects = pauseHeavy)
                _uiState.update { it.copy(previewBitmap = quickRendered) }
                delay(if (policy.tier == PerformanceTier.NORMAL) 180L else 260L)
                val crispRendered = PhotoEditorEngine.renderEditedBitmap(settleTarget, params, pauseHeavyEffects = pauseHeavy)
                _uiState.update { it.copy(previewBitmap = crispRendered, isProcessing = false) }
            } else {
                if (!immediate) delay(if (policy.tier == PerformanceTier.NORMAL) 60L else 95L)
                _uiState.update { it.copy(isProcessing = true) }
                val rendered = PhotoEditorEngine.renderEditedBitmap(settleTarget, params, pauseHeavyEffects = pauseHeavy)
                _uiState.update { it.copy(previewBitmap = rendered, isProcessing = false) }
            }
        }
    }

    private fun selectTargetBitmap(fullBase: Bitmap, scrubBase: Bitmap, maxAllowedPx: Int): Bitmap {
        val maxFullSide = maxOf(fullBase.width, fullBase.height)
        if (maxFullSide <= maxAllowedPx) return fullBase
        val maxScrubSide = maxOf(scrubBase.width, scrubBase.height)
        if (maxAllowedPx <= maxScrubSide + 32) return scrubBase
        val scale = maxAllowedPx.toFloat() / maxFullSide.toFloat()
        return Bitmap.createScaledBitmap(
            fullBase,
            (fullBase.width * scale).toInt().coerceAtLeast(1),
            (fullBase.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    override fun onCleared() {
        renderJob?.cancel()
        basePreviewBitmap = null
        fastScrubBitmap = null
        super.onCleared()
    }
}
