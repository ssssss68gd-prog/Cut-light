package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.EditorDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.Project
import com.example.data.model.ProjectSnapshot
import com.example.data.model.TimelineClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val editorDao: EditorDao
) {
    val allProjects: Flow<List<ProjectSnapshot>> = editorDao.observeAllProjects()
        .map { list -> list.map { it.toDomain() } }

    fun observeProject(projectId: String): Flow<ProjectSnapshot?> =
        editorDao.observeProject(projectId).map { it?.toDomain() }

    suspend fun getProjectOnce(projectId: String): ProjectSnapshot? =
        editorDao.getProjectOnce(projectId)?.toDomain()

    suspend fun createProjectFromUris(uris: List<Uri>, title: String? = null): ProjectSnapshot =
        withContext(Dispatchers.IO) {
            val projectId = UUID.randomUUID().toString()
            val clips = uris.mapIndexedNotNull { index, uri ->
                importMediaClip(projectId = projectId, uri = uri, orderIndex = index)
            }
            val now = System.currentTimeMillis()
            val project = Project(
                id = projectId,
                title = title?.takeIf { it.isNotBlank() } ?: "Studio Edit ${(now % 1000)}",
                createdAt = now,
                updatedAt = now,
                coverThumbPath = clips.firstOrNull()?.thumbPaths?.firstOrNull()
            )
            val snapshot = ProjectSnapshot(project = project, clips = clips, overlays = emptyList())
            saveSnapshot(snapshot)
            snapshot
        }

    suspend fun importClipsForProject(
        projectId: String,
        uris: List<Uri>,
        startingOrderIndex: Int
    ): List<TimelineClip> = withContext(Dispatchers.IO) {
        uris.mapIndexedNotNull { offset, uri ->
            importMediaClip(
                projectId = projectId,
                uri = uri,
                orderIndex = startingOrderIndex + offset
            )
        }
    }

    suspend fun saveSnapshot(snapshot: ProjectSnapshot) = withContext(Dispatchers.IO) {
        val updatedProject = snapshot.project.copy(
            updatedAt = System.currentTimeMillis(),
            coverThumbPath = snapshot.clips.firstOrNull()?.thumbPaths?.firstOrNull()
                ?: snapshot.project.coverThumbPath
        )
        editorDao.saveFullProject(
            project = updatedProject.toEntity(),
            clips = snapshot.clips.mapIndexed { idx, clip ->
                clip.copy(orderIndex = idx).toEntity()
            },
            overlays = snapshot.overlays.map { it.toEntity() }
        )
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        editorDao.deleteProjectById(projectId)
        val thumbDir = File(context.filesDir, "thumbs/$projectId")
        if (thumbDir.exists()) thumbDir.deleteRecursively()
        val mediaDir = File(context.filesDir, "imported/$projectId")
        if (mediaDir.exists()) mediaDir.deleteRecursively()
    }

    private fun importMediaClip(projectId: String, uri: Uri, orderIndex: Int): TimelineClip? {
        val mimeType = context.contentResolver.getType(uri).orEmpty()
        val isImage = mimeType.startsWith("image/")
        val usableUri = ensurePersistableOrLocalCopy(projectId, uri, isImage)
        val displayName = resolveDisplayName(uri) ?: if (isImage) "Photo ${orderIndex + 1}" else "Clip ${orderIndex + 1}"
        val clipId = UUID.randomUUID().toString()

        return if (isImage) {
            val durationMs = 3000L
            val thumb = saveImageThumbnail(projectId, clipId, usableUri)
            TimelineClip(
                id = clipId,
                projectId = projectId,
                orderIndex = orderIndex,
                sourceUri = usableUri.toString(),
                displayName = displayName,
                sourceDurationMs = 10_000L,
                trimStartMs = 0L,
                trimEndMs = durationMs,
                isImage = true,
                thumbPaths = listOfNotNull(thumb)
            )
        } else {
            val durationMs = extractDurationMs(usableUri).coerceAtLeast(1000L)
            val thumbPaths = extractDownscaledThumbs(
                projectId = projectId,
                clipId = clipId,
                uri = usableUri,
                durationMs = durationMs
            )
            TimelineClip(
                id = clipId,
                projectId = projectId,
                orderIndex = orderIndex,
                sourceUri = usableUri.toString(),
                displayName = displayName,
                sourceDurationMs = durationMs,
                trimStartMs = 0L,
                trimEndMs = durationMs,
                isImage = false,
                thumbPaths = thumbPaths
            )
        }
    }

    private fun ensurePersistableOrLocalCopy(projectId: String, uri: Uri, isImage: Boolean): Uri {
        if (uri.scheme == "file") return uri
        val persisted = runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        }.getOrDefault(false)
        if (persisted) return uri

        return runCatching {
            val dir = File(context.filesDir, "imported/$projectId").apply { mkdirs() }
            val ext = if (isImage) "jpg" else "mp4"
            val outFile = File(dir, "${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            Uri.fromFile(outFile)
        }.getOrDefault(uri)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun saveImageThumbnail(projectId: String, clipId: String, uri: Uri): String? {
        return runCatching {
            val dir = File(context.filesDir, "thumbs/$projectId/$clipId").apply { mkdirs() }
            val file = File(dir, "t_0.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                val bmp = BitmapFactory.decodeStream(input, null, opts) ?: return null
                val scaled = Bitmap.createScaledBitmap(bmp, 160, 120, true)
                if (scaled != bmp) bmp.recycle()
                FileOutputStream(file).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
                }
                scaled.recycle()
            }
            file.absolutePath
        }.getOrNull()
    }

    private fun extractDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
        } catch (_: Throwable) {
            3000L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractDownscaledThumbs(
        projectId: String,
        clipId: String,
        uri: Uri,
        durationMs: Long,
        count: Int = 5
    ): List<String> {
        val retriever = MediaMetadataRetriever()
        val dir = File(context.filesDir, "thumbs/$projectId/$clipId").apply { mkdirs() }
        val paths = mutableListOf<String>()
        try {
            retriever.setDataSource(context, uri)
            val safeCount = count.coerceIn(1, 6)
            for (i in 0 until safeCount) {
                val timeUs = if (safeCount == 1) 0L else (durationMs * 1000L * i) / (safeCount - 1)
                val frame = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        160,
                        120
                    )
                } else {
                    @Suppress("DEPRECATION")
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { bmp ->
                        Bitmap.createScaledBitmap(bmp, 160, 120, true).also {
                            if (it != bmp) bmp.recycle()
                        }
                    }
                }
                if (frame != null) {
                    val file = File(dir, "t_$i.jpg")
                    FileOutputStream(file).use { out ->
                        frame.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    }
                    frame.recycle()
                    paths.add(file.absolutePath)
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }
        return paths
    }
}
