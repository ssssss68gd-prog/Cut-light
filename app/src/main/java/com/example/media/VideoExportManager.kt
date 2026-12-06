package com.example.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(
        val progressPercent: Int,
        val resolution: ExportResolution,
        val aspectRatio: ExportAspectRatio,
        val fps: ExportFps
    ) : ExportUiState
    data class Success(
        val outputUri: Uri,
        val fileSizeBytes: Long,
        val resolution: ExportResolution,
        val aspectRatio: ExportAspectRatio,
        val fps: ExportFps,
        val displayPath: String
    ) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

@OptIn(UnstableApi::class)
class VideoExportManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var activeTempFile: File? = null
    private var isPolling = false

    fun startExport(
        projectTitle: String,
        clips: List<TimelineClip>,
        overlays: List<TextOverlay>,
        resolution: ExportResolution,
        aspectRatio: ExportAspectRatio = ExportAspectRatio.ORIGINAL,
        fps: ExportFps = ExportFps.FPS_30
    ) {
        if (clips.isEmpty()) {
            _exportState.value = ExportUiState.Error("Add at least one video clip or photo before exporting.")
            return
        }
        cancelExport(resetState = false)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        pruneStaleCacheExports(exportDir)
        val safeName = projectTitle.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "AS_Editor" }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val tempFile = File(exportDir, "${safeName}_${resolution.label}_$timestamp.mp4")
        activeTempFile = tempFile

        _exportState.value = ExportUiState.Exporting(
            progressPercent = 0,
            resolution = resolution,
            aspectRatio = aspectRatio,
            fps = fps
        )

        val composition = Media3CompositionBuilder.buildComposition(
            clips = clips,
            overlays = overlays,
            exportResolution = resolution,
            exportAspectRatio = aspectRatio,
            exportFps = fps,
            includeOverlaysInEffects = true
        )

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    stopPolling()
                    activeTransformer = null
                    scope.launch {
                        val exportedSizeBytes = tempFile.length()
                        val saved = saveToDeviceGallery(tempFile, tempFile.name)
                        if (saved != null) {
                            runCatching { tempFile.delete() }
                            if (activeTempFile == tempFile) {
                                activeTempFile = null
                            }
                            _exportState.value = ExportUiState.Success(
                                outputUri = saved.first,
                                fileSizeBytes = exportedSizeBytes,
                                resolution = resolution,
                                aspectRatio = aspectRatio,
                                fps = fps,
                                displayPath = saved.second
                            )
                        } else {
                            val fallbackUri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                tempFile
                            )
                            _exportState.value = ExportUiState.Success(
                                outputUri = fallbackUri,
                                fileSizeBytes = exportedSizeBytes,
                                resolution = resolution,
                                aspectRatio = aspectRatio,
                                fps = fps,
                                displayPath = "App Cache (${tempFile.name})"
                            )
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    stopPolling()
                    activeTransformer = null
                    runCatching { tempFile.delete() }
                    _exportState.value = ExportUiState.Error(
                        exportException.localizedMessage ?: "Export failed on this device codec."
                    )
                }
            })
            .build()

        activeTransformer = transformer
        transformer.start(composition, tempFile.absolutePath)
        startPolling(transformer, resolution, aspectRatio, fps)
    }

    fun cancelExport(resetState: Boolean = true) {
        stopPolling()
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        runCatching { activeTempFile?.delete() }
        activeTempFile = null
        if (resetState) {
            _exportState.value = ExportUiState.Idle
        }
    }

    fun resetState() {
        _exportState.value = ExportUiState.Idle
    }

    private fun pruneStaleCacheExports(exportDir: File, maxAgeMs: Long = 2 * 60 * 60 * 1000L) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        exportDir.listFiles()?.forEach { file ->
            if (file.isFile && file != activeTempFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private fun startPolling(
        transformer: Transformer,
        resolution: ExportResolution,
        aspectRatio: ExportAspectRatio,
        fps: ExportFps
    ) {
        isPolling = true
        val progressHolder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (!isPolling) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _exportState.value = ExportUiState.Exporting(
                        progressPercent = progressHolder.progress.coerceIn(0, 99),
                        resolution = resolution,
                        aspectRatio = aspectRatio,
                        fps = fps
                    )
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED && isPolling) {
                    mainHandler.postDelayed(this, 350L)
                }
            }
        }
        mainHandler.post(runnable)
    }

    private fun stopPolling() {
        isPolling = false
        mainHandler.removeCallbacksAndMessages(null)
    }

    private suspend fun saveToDeviceGallery(tempFile: File, fileName: String): Pair<Uri, String>? =
        withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AS Editor")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching null
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(tempFile).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri to "Movies/AS Editor/$fileName"
                } else {
                    val moviesDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                        "AS Editor"
                    ).apply { mkdirs() }
                    val destFile = File(moviesDir, fileName)
                    tempFile.copyTo(destFile, overwrite = true)
                    MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf("video/mp4"), null)
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        destFile
                    )
                    uri to destFile.absolutePath
                }
            }.getOrNull()
        }
}
