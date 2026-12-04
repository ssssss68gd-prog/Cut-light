package com.example.ai

import android.graphics.BitmapFactory
import android.util.Log
import com.example.data.model.AiEngineChoice
import com.example.data.model.AiSettings
import com.example.data.model.AiStylePreset
import com.example.data.model.ProjectSnapshot
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }

    private val sceneItemSchema = Schema.obj(
        properties = mapOf(
            "mediaIndex" to Schema.integer(description = "0-based index of the uploaded media item to place in this scene"),
            "trimStartMs" to Schema.integer(description = "Start offset in milliseconds within the source clip (0 for photos)"),
            "durationMs" to Schema.integer(description = "Duration of this scene in milliseconds (between 1000 and 6000)"),
            "speed" to Schema.double(description = "Playback speed multiplier between 0.75 and 1.5 (1.0 for photos)"),
            "transition" to Schema.enumeration(
                values = listOf("NONE", "FADE", "DISSOLVE"),
                description = "Entry transition style for this scene"
            ),
            "captionText" to Schema.string(description = "Short on-screen caption matching this script beat (under 55 chars)"),
            "scriptBeatNote" to Schema.string(description = "Short explanation of why this clip matches this script beat")
        )
    )

    private val editPlanSchema = Schema.obj(
        properties = mapOf(
            "projectTitle" to Schema.string(description = "Short catchy title for the edited draft"),
            "pacingSummary" to Schema.string(description = "1-2 sentence summary of how the AI sequenced the edit and matched pacing"),
            "scenes" to Schema.array(
                items = sceneItemSchema,
                description = "Ordered sequence of scenes covering the script and uploaded media"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = editPlanSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    suspend fun generateDraftEdit(
        baseSnapshot: ProjectSnapshot,
        topic: String,
        scriptNotes: String,
        stylePreset: AiStylePreset,
        engineChoice: AiEngineChoice,
        byokSettings: AiSettings
    ): Result<AiGeneratedEdit> {
        val clips = baseSnapshot.clips
        if (clips.isEmpty()) {
            return Result.failure(IllegalArgumentException("Upload at least one video clip or photo first."))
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
            if (engineChoice == AiEngineChoice.BYOK_PROVIDER) {
                appendLine("Return ONLY valid JSON with keys: projectTitle, pacingSummary, scenes[{mediaIndex, trimStartMs, durationMs, speed, transition, captionText, scriptBeatNote}].")
            }
        }

        return try {
            val rawJson: String
            val modelLabel: String

            if (engineChoice == AiEngineChoice.BYOK_PROVIDER) {
                if (!byokSettings.isConfigured) {
                    return Result.failure(IllegalStateException("Configure your custom API key in AI Settings first, or switch to Built-in Gemini."))
                }
                when (val res = byokClient.generateSuggestion(byokSettings, promptText, "")) {
                    is AiResult.Success -> {
                        rawJson = extractJsonObject(res.text)
                        modelLabel = "${res.provider.displayName} · ${res.model}"
                    }
                    is AiResult.Error -> {
                        return Result.failure(IllegalStateException(res.message))
                    }
                }
            } else {
                val attachedBitmaps = mutableListOf<android.graphics.Bitmap>()
                try {
                    val inputContent = content {
                        text(promptText)
                        // Attach up to 4 tiny 160x120 preview frames so Gemini sees visual subjects cleanly under payload limits
                        clips.take(4).forEachIndexed { idx, clip ->
                            val thumbFile = clip.thumbPaths.firstOrNull()?.let { File(it) }?.takeIf { it.exists() }
                            val bmp = thumbFile?.let { BitmapFactory.decodeFile(it.absolutePath) }
                            if (bmp != null) {
                                attachedBitmaps.add(bmp)
                                text("Thumbnail for mediaIndex [$idx]:")
                                image(bmp)
                            }
                        }
                    }
                    rawJson = runWithFallback { model ->
                        val buffer = StringBuilder()
                        model.generateContentStream(inputContent).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) buffer.append(delta)
                        }
                        buffer.toString()
                    }
                } finally {
                    attachedBitmaps.forEach { if (!it.isRecycled) it.recycle() }
                }
                modelLabel = "Built-in Gemini"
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
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI sequencing timed out", e)
            Result.failure(IllegalStateException("AI generation timed out. Tap Regenerate to retry."))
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

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}
