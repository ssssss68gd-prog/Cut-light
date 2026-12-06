package com.example.data.model

import java.util.UUID

enum class StudioTab(val label: String) {
    VIDEO("Video"),
    PHOTO("Photo"),
    AI_VIDEO("AI Video")
}

enum class TransitionType(val label: String) {
    NONE("Cut"),
    FADE("Fade"),
    DISSOLVE("Dissolve")
}

enum class ExportAspectRatio(
    val label: String,
    val widthRatio: Int,
    val heightRatio: Int
) {
    ORIGINAL("Original", 0, 0),
    WIDESCREEN_16_9("16:9 Wide", 16, 9),
    VERTICAL_9_16("9:16 Short", 9, 16),
    SQUARE_1_1("1:1 Square", 1, 1)
}

enum class ExportFps(val fps: Int, val label: String) {
    FPS_24(24, "24 fps"),
    FPS_30(30, "30 fps"),
    FPS_60(60, "60 fps")
}

enum class ExportResolution(
    val heightPx: Int,
    val label: String,
    val subtitle: String
) {
    P480(480, "480p", "Fastest · Low RAM & small file"),
    P720(720, "720p", "Balanced · Ideal for battery & mobile"),
    P1080(1080, "1080p", "Full HD · Crisp detail"),
    P2160(2160, "4K Upscale", "Ultra HD · Upscaled export")
}

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val keyHint: String
) {
    GEMINI("Google Gemini", "gemini-2.5-flash", "AIza..."),
    OPENAI("OpenAI (ChatGPT)", "gpt-4o-mini", "sk-..."),
    ANTHROPIC("Anthropic (Claude)", "claude-3-5-haiku-latest", "sk-ant-..."),
    XAI("xAI (Grok)", "grok-2-latest", "xai-...")
}

data class GoogleAccountProfile(
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String? = null
) {
    val isSignedIn: Boolean
        get() = email.isNotBlank()
}

enum class AiStylePreset(
    val label: String,
    val description: String,
    val defaultTransition: TransitionType,
    val targetClipSeconds: Float
) {
    FAST_SHORT("Fast Short-Form", "Snappy 1.5–2.5s cuts, energetic hooks, bold center captions", TransitionType.NONE, 2.0f),
    CINEMATIC("Cinematic Story", "Smooth dissolves, deliberate pacing, rich filmic contrast", TransitionType.DISSOLVE, 3.8f),
    CLEAN_TUTORIAL("Clean Tutorial", "Steady 1.0x pacing, crisp detail sharpening, clear labels", TransitionType.FADE, 3.0f),
    HIGH_ENERGY("High-Energy Hook", "Fast opener, speed boosts, punchy captions, vivid color", TransitionType.FADE, 1.8f)
}

enum class EditorToolTab(val label: String) {
    CUT("Cut"),
    AUDIO("Audio & Speed"),
    ENHANCE("Enhance & Color"),
    TEXT("Text"),
    TRANSITION("Transitions"),
    ORDER("Reorder")
}

enum class AiQuickAction(val label: String, val promptTemplate: String) {
    HOOK("Hook Ideas", "Give 3 punchy 1-sentence opening video hooks (under 12 words each) for this video:"),
    SCRIPT("Short Script", "Write a tight 3-beat short-form video script (Hook, Core Point, Call-to-Action) for:"),
    CAPTION("Captions & Tags", "Write 2 engaging social captions and 5 relevant hashtags for:"),
    PACING("Edit Pacing Tip", "Suggest concise timeline pacing, cut rhythm, and text overlay ideas for:")
}

data class AiSettings(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelOverride: String = ""
) {
    val activeModel: String
        get() = modelOverride.trim().ifEmpty { provider.defaultModel }

    val isConfigured: Boolean
        get() = apiKey.trim().isNotEmpty()
}

data class Project(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val coverThumbPath: String? = null
)

data class TimelineClip(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val orderIndex: Int,
    val sourceUri: String,
    val displayName: String,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val exposure: Float = 0f,
    val sharpness: Float = 0f,
    val denoise: Float = 0f,
    val isImage: Boolean = false,
    val transitionType: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 500L,
    val thumbPaths: List<String> = emptyList()
) {
    val trimmedSourceDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(300L)

    val effectiveDurationMs: Long
        get() = if (isImage) {
            trimmedSourceDurationMs.coerceAtLeast(500L)
        } else {
            (trimmedSourceDurationMs / speed.coerceIn(0.25f, 4.0f)).toLong().coerceAtLeast(250L)
        }
}

data class TextOverlay(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val text: String,
    val startMs: Long = 0L,
    val endMs: Long = 3000L,
    val xFraction: Float = 0.5f,
    val yFraction: Float = 0.80f,
    val fontSizeSp: Float = 24f,
    val colorHex: Long = 0xFFFFFFFFL
)

data class ProjectSnapshot(
    val project: Project,
    val clips: List<TimelineClip>,
    val overlays: List<TextOverlay>
) {
    val totalDurationMs: Long
        get() = clips.sumOf { it.effectiveDurationMs }
}
