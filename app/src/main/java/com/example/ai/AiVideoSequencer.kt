package com.example.ai

import android.util.Log
import com.example.data.model.AiSettings
import com.example.data.model.AiStylePreset
import com.example.data.model.ProjectSnapshot
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AiScenePlan(
    val sceneOrder: Int,
    val mediaIndex: Int,
    val mediaLabel: String,
    val trimStartMs: Long,
    val durationMs: Long,
    val speed: Float,
    val transitionType: TransitionType,
    val captionText: String,
    val scriptBeatNote: String
)

data class AiGeneratedEdit(
    val projectTitle: String,
    val pacingSummary: String,
    val scenes: List<AiScenePlan>,
    val snapshot: ProjectSnapshot,
    val modelUsedLabel: String
)

class AiVideoSequencer(
    private val byokClient: MultiProviderAiClient = MultiProviderAiClient()
) {
    companion object {
        private const val TAG = "AiVideoSequencer"
    }

    suspend fun generateDraftEdit(
        baseSnapshot: ProjectSnapshot,
        topic: String,
        scriptNotes: String,
        stylePreset: AiStylePreset,
        byokSettings: AiSettings
    ): Result<AiGeneratedEdit> {
        val clips = baseSnapshot.clips
        if (clips.isEmpty()) {
            return Result.failure(IllegalArgumentException("Upload at least one video clip or photo first."))
        }
        if (!byokSettings.isConfigured) {
            return Result.failure(
                IllegalStateException(
                    "Connect your own Gemini, OpenAI, Claude, or xAI API key first. AS Editor never uses developer quotas."
                )
            )
        }

        val mediaInventory = clips.mapIndexed { idx, clip ->
            val kind = if (clip.isImage) "Photo" else "Video (${clip.sourceDurationMs}ms)"
            "[$idx] ${clip.displayName} - $kind"
        }.joinToString("\n")

        val promptText = buildString {
            appendLine("You are an expert mobile video editor assembling a sequenced draft edit.")
            appendLine("Topic: ${topic.ifBlank { "Creative mobile reel" }}")
            appendLine("Script / Voiceover / Pacing Notes: ${scriptNotes.ifBlank { "Create an engaging visual sequence from the uploaded media." }}")
            appendLine("Editing Style: ${stylePreset.label} (${stylePreset.description})")
            appendLine("Uploaded Media Items (0-based index):")
            appendLine(mediaInventory)
            appendLine("Instructions:")
            appendLine("- Order and sequence 3 to ${maxOf(3, clips.size + 2)} scenes using valid mediaIndex values (0..${clips.lastIndex}).")
            appendLine("- Match each script beat to the best visual item, trimStartMs, durationMs (${(stylePreset.targetClipSeconds * 1000).toInt()}ms avg), transition, and short on-screen captionText.")
            appendLine("Return ONLY valid JSON with keys: projectTitle, pacingSummary, scenes[{mediaIndex, trimStartMs, durationMs, speed, transition, captionText, scriptBeatNote}].")
        }

        return try {
            val rawJson: String
            val modelLabel: String

            when (val res = byokClient.generateSuggestion(byokSettings, promptText, "")) {
                is AiResult.Success -> {
                    rawJson = extractJsonObject(res.text)
                    modelLabel = "${res.provider.displayName} · ${res.model}"
                }
                is AiResult.Error -> {
                    return Result.failure(IllegalStateException(res.message))
                }
            }

            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("AI model returned an empty plan. Please try again."))
            }

            val parsed = parseAndAssembleSnapshot(
                baseSnapshot = baseSnapshot,
                jsonString = rawJson,
                stylePreset = stylePreset,
                modelUsedLabel = modelLabel
            )
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI sequencing failed", e)
            Result.failure(IllegalStateException(e.localizedMessage ?: "Failed to generate AI video draft."))
        }
    }

    private fun parseAndAssembleSnapshot(
        baseSnapshot: ProjectSnapshot,
        jsonString: String,
        stylePreset: AiStylePreset,
        modelUsedLabel: String
    ): AiGeneratedEdit {
        val root = JSONObject(jsonString)
        val title = root.optString("projectTitle").ifBlank { "AI Draft Edit" }.take(40)
        val summary = root.optString("pacingSummary").ifBlank {
            "Sequenced ${baseSnapshot.clips.size} media items in ${stylePreset.label} style."
        }
        val scenesArr = root.optJSONArray("scenes") ?: JSONArray()
        val sourceClips = baseSnapshot.clips

        val assembledClips = mutableListOf<TimelineClip>()
        val assembledOverlays = mutableListOf<TextOverlay>()
        val scenePlans = mutableListOf<AiScenePlan>()

        var timelineCursorMs = 0L
        for (i in 0 until scenesArr.length()) {
            val item = scenesArr.optJSONObject(i) ?: continue
            val idx = item.optInt("mediaIndex", i % sourceClips.size).coerceIn(0, sourceClips.lastIndex)
            val src = sourceClips[idx]
            val requestedDur = item.optLong("durationMs", (stylePreset.targetClipSeconds * 1000).toLong())
                .coerceIn(1000L, 7000L)
            val speed = if (src.isImage) 1.0f else item.optDouble("speed", 1.0).toFloat().coerceIn(0.75f, 1.5f)
            val transition = runCatching {
                TransitionType.valueOf(item.optString("transition", stylePreset.defaultTransition.name))
            }.getOrDefault(stylePreset.defaultTransition)

            val maxSourceDur = src.sourceDurationMs.coerceAtLeast(1000L)
            val trimStart = if (src.isImage) 0L else item.optLong("trimStartMs", 0L).coerceIn(0L, (maxSourceDur - 800L).coerceAtLeast(0L))
            val sourceSpanNeeded = (requestedDur * speed).toLong().coerceAtLeast(600L)
            val trimEnd = if (src.isImage) {
                requestedDur
            } else {
                (trimStart + sourceSpanNeeded).coerceAtMost(maxSourceDur).coerceAtLeast(trimStart + 400L)
            }

            val styledClip = applyStylePresetToClip(
                clip = src.copy(
                    id = UUID.randomUUID().toString(),
                    orderIndex = assembledClips.size,
                    trimStartMs = trimStart,
                    trimEndMs = trimEnd,
                    speed = speed,
                    transitionType = transition
                ),
                stylePreset = stylePreset
            )
            assembledClips.add(styledClip)

            val sceneDuration = styledClip.effectiveDurationMs
            val caption = item.optString("captionText").trim().take(72)
            if (caption.isNotEmpty()) {
                assembledOverlays.add(
                    TextOverlay(
                        projectId = baseSnapshot.project.id,
                        text = caption,
                        startMs = timelineCursorMs,
                        endMs = (timelineCursorMs + sceneDuration - 100L).coerceAtLeast(timelineCursorMs + 400L),
                        xFraction = 0.5f,
                        yFraction = 0.78f,
                        fontSizeSp = 24f,
                        colorHex = if (stylePreset == AiStylePreset.HIGH_ENERGY) 0xFF7CC6D4L else 0xFFECEFF4L
                    )
                )
            }

            scenePlans.add(
                AiScenePlan(
                    sceneOrder = scenePlans.size + 1,
                    mediaIndex = idx,
                    mediaLabel = src.displayName,
                    trimStartMs = trimStart,
                    durationMs = sceneDuration,
                    speed = speed,
                    transitionType = transition,
                    captionText = caption,
                    scriptBeatNote = item.optString("scriptBeatNote").ifBlank { "Aligned to script beat ${scenePlans.size + 1}" }
                )
            )
            timelineCursorMs += sceneDuration
        }

        if (assembledClips.isEmpty()) {
            throw IllegalStateException("AI returned zero valid scenes.")
        }

        val updatedSnapshot = baseSnapshot.copy(
            project = baseSnapshot.project.copy(
                title = title,
                updatedAt = System.currentTimeMillis(),
                coverThumbPath = assembledClips.firstOrNull()?.thumbPaths?.firstOrNull()
            ),
            clips = assembledClips,
            overlays = assembledOverlays
        )

        return AiGeneratedEdit(
            projectTitle = title,
            pacingSummary = summary,
            scenes = scenePlans,
            snapshot = updatedSnapshot,
            modelUsedLabel = modelUsedLabel
        )
    }

    private fun applyStylePresetToClip(clip: TimelineClip, stylePreset: AiStylePreset): TimelineClip {
        return when (stylePreset) {
            AiStylePreset.FAST_SHORT -> clip.copy(contrast = 0.10f, saturation = 0.15f, sharpness = 0.25f)
            AiStylePreset.CINEMATIC -> clip.copy(contrast = 0.18f, saturation = -0.08f, exposure = -0.05f)
            AiStylePreset.CLEAN_TUTORIAL -> clip.copy(brightness = 0.05f, sharpness = 0.35f, denoise = 0.15f)
            AiStylePreset.HIGH_ENERGY -> clip.copy(contrast = 0.16f, saturation = 0.28f, sharpness = 0.20f)
        }
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else trimmed
    }
}
