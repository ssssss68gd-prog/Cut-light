package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.example.data.model.Project
import com.example.data.model.ProjectSnapshot
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val coverThumbPath: String?
)

@Entity(
    tableName = "clips",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class ClipEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val orderIndex: Int,
    val sourceUri: String,
    val displayName: String,
    val sourceDurationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val speed: Float,
    val volume: Float,
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val exposure: Float,
    val sharpness: Float,
    val denoise: Float,
    val isImage: Boolean,
    val transitionType: String,
    val transitionDurationMs: Long,
    val thumbPathsJoined: String
)

@Entity(
    tableName = "text_overlays",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("projectId")]
)
data class TextOverlayEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val xFraction: Float,
    val yFraction: Float,
    val fontSizeSp: Float,
    val colorHex: Long
)

data class ProjectWithRelations(
    @Embedded val project: ProjectEntity,
    @Relation(parentColumn = "id", entityColumn = "projectId")
    val clips: List<ClipEntity>,
    @Relation(parentColumn = "id", entityColumn = "projectId")
    val overlays: List<TextOverlayEntity>
)

fun ProjectEntity.toDomain() = Project(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    coverThumbPath = coverThumbPath
)

fun Project.toEntity() = ProjectEntity(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    coverThumbPath = coverThumbPath
)

fun ClipEntity.toDomain() = TimelineClip(
    id = id,
    projectId = projectId,
    orderIndex = orderIndex,
    sourceUri = sourceUri,
    displayName = displayName,
    sourceDurationMs = sourceDurationMs,
    trimStartMs = trimStartMs,
    trimEndMs = trimEndMs,
    speed = speed,
    volume = volume,
    brightness = brightness,
    contrast = contrast,
    saturation = saturation,
    exposure = exposure,
    sharpness = sharpness,
    denoise = denoise,
    isImage = isImage,
    transitionType = runCatching { TransitionType.valueOf(transitionType) }.getOrDefault(TransitionType.NONE),
    transitionDurationMs = transitionDurationMs,
    thumbPaths = if (thumbPathsJoined.isBlank()) emptyList() else thumbPathsJoined.split("|")
)

fun TimelineClip.toEntity() = ClipEntity(
    id = id,
    projectId = projectId,
    orderIndex = orderIndex,
    sourceUri = sourceUri,
    displayName = displayName,
    sourceDurationMs = sourceDurationMs,
    trimStartMs = trimStartMs,
    trimEndMs = trimEndMs,
    speed = speed,
    volume = volume,
    brightness = brightness,
    contrast = contrast,
    saturation = saturation,
    exposure = exposure,
    sharpness = sharpness,
    denoise = denoise,
    isImage = isImage,
    transitionType = transitionType.name,
    transitionDurationMs = transitionDurationMs,
    thumbPathsJoined = thumbPaths.joinToString("|")
)

fun TextOverlayEntity.toDomain() = TextOverlay(
    id = id,
    projectId = projectId,
    text = text,
    startMs = startMs,
    endMs = endMs,
    xFraction = xFraction,
    yFraction = yFraction,
    fontSizeSp = fontSizeSp,
    colorHex = colorHex
)

fun TextOverlay.toEntity() = TextOverlayEntity(
    id = id,
    projectId = projectId,
    text = text,
    startMs = startMs,
    endMs = endMs,
    xFraction = xFraction,
    yFraction = yFraction,
    fontSizeSp = fontSizeSp,
    colorHex = colorHex
)

fun ProjectWithRelations.toDomain() = ProjectSnapshot(
    project = project.toDomain(),
    clips = clips.sortedBy { it.orderIndex }.map { it.toDomain() },
    overlays = overlays.sortedBy { it.startMs }.map { it.toDomain() }
)
