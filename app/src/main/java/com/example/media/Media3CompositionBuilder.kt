package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.example.data.model.ExportAspectRatio
import com.example.data.model.ExportFps
import com.example.data.model.ExportResolution
import com.example.data.model.TextOverlay
import com.example.data.model.TimelineClip
import com.example.data.model.TransitionType
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
object Media3CompositionBuilder {

    fun buildComposition(
        clips: List<TimelineClip>,
        overlays: List<TextOverlay>,
        exportResolution: ExportResolution? = null,
        exportAspectRatio: ExportAspectRatio = ExportAspectRatio.ORIGINAL,
        exportFps: ExportFps? = null,
        includeOverlaysInEffects: Boolean = false,
        pauseEnhanceEffects: Boolean = false,
        pauseColorEffects: Boolean = false
    ): Composition {
        val editedItems = clips.mapIndexed { index, clip ->
            buildEditedMediaItem(
                clip = clip,
                isFirstClip = index == 0,
                isLastClip = index == clips.lastIndex,
                pauseEnhanceEffects = pauseEnhanceEffects,
                pauseColorEffects = pauseColorEffects
            )
        }

        val sequence = EditedMediaItemSequence.Builder(editedItems).build()
        val compositionEffects = mutableListOf<Effect>()

        if (exportResolution != null) {
            val presentation = createPresentation(exportResolution, exportAspectRatio)
            compositionEffects.add(presentation)
        } else if (exportAspectRatio != ExportAspectRatio.ORIGINAL) {
            val ratio = exportAspectRatio.widthRatio.toFloat() / exportAspectRatio.heightRatio.toFloat()
            compositionEffects.add(
                Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
            )
        }

        if (exportFps != null) {
            compositionEffects.add(
                FrameDropEffect.createDefaultFrameDropEffect(exportFps.fps.toFloat())
            )
        }

        if (includeOverlaysInEffects && overlays.isNotEmpty()) {
            val previewHeight = exportResolution?.heightPx ?: 720
            val textureOverlays: List<TextureOverlay> = overlays
                .filter { it.text.isNotBlank() && it.endMs > it.startMs }
                .map { overlay ->
                    TimedTextBitmapOverlay(
                        overlay = overlay,
                        targetHeightPx = previewHeight
                    )
                }
            if (textureOverlays.isNotEmpty()) {
                compositionEffects.add(OverlayEffect(textureOverlays))
            }
        }

        val builder = Composition.Builder(sequence)
        if (compositionEffects.isNotEmpty()) {
            builder.setEffects(Effects(emptyList(), compositionEffects))
        }
        return builder.build()
    }

    private fun createPresentation(
        resolution: ExportResolution,
        aspectRatio: ExportAspectRatio
    ): Presentation {
        val base = resolution.heightPx
        return when (aspectRatio) {
            ExportAspectRatio.ORIGINAL -> Presentation.createForHeight(base)
            ExportAspectRatio.WIDESCREEN_16_9 -> {
                val width = roundEven((base * 16f / 9f).roundToInt())
                Presentation.createForWidthAndHeight(
                    width,
                    roundEven(base),
                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            }
            ExportAspectRatio.VERTICAL_9_16 -> {
                val height = roundEven((base * 16f / 9f).roundToInt())
                Presentation.createForWidthAndHeight(
                    roundEven(base),
                    height,
                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            }
            ExportAspectRatio.SQUARE_1_1 -> {
                val side = roundEven(base)
                Presentation.createForWidthAndHeight(
                    side,
                    side,
                    Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                )
            }
        }
    }

    private fun roundEven(value: Int): Int = if (value % 2 == 0) value else value + 1

    private fun buildEditedMediaItem(
        clip: TimelineClip,
        isFirstClip: Boolean,
        isLastClip: Boolean,
        pauseEnhanceEffects: Boolean,
        pauseColorEffects: Boolean
    ): EditedMediaItem {
        val mediaItem = if (clip.isImage) {
            MediaItem.Builder()
                .setUri(Uri.parse(clip.sourceUri))
                .setImageDurationMs(clip.trimmedSourceDurationMs.coerceAtLeast(500L))
                .build()
        } else {
            MediaItem.Builder()
                .setUri(Uri.parse(clip.sourceUri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 300L))
                        .build()
                )
                .build()
        }

        val audioProcessors = mutableListOf<AudioProcessor>()
        val videoEffects = mutableListOf<Effect>()

        // Color adjustments (skipped during critical thermal/load preview)
        if (!pauseColorEffects) {
            if (abs(clip.brightness) > 0.01f) {
                videoEffects.add(Brightness(clip.brightness.coerceIn(-1f, 1f)))
            }
            if (abs(clip.contrast) > 0.01f) {
                videoEffects.add(Contrast(clip.contrast.coerceIn(-1f, 1f)))
            }
            if (abs(clip.saturation) > 0.01f) {
                videoEffects.add(
                    HslAdjustment.Builder()
                        .adjustSaturation((clip.saturation * 100f).coerceIn(-100f, 100f))
                        .build()
                )
            }
        }

        // GPU Sharpening & Denoise Enhancers (paused under warm/critical thermal load on preview)
        if (!pauseEnhanceEffects && (clip.sharpness > 0.02f || clip.denoise > 0.02f)) {
            videoEffects.add(
                VideoEnhanceGlEffect(
                    sharpness = clip.sharpness.coerceIn(0f, 1f),
                    denoise = clip.denoise.coerceIn(0f, 1f)
                )
            )
        }

        // Exposure + Fade/Dissolve transition gain via single lightweight RgbMatrix pass
        val effectiveExposure = if (pauseColorEffects) 0f else clip.exposure.coerceIn(-1f, 1f)
        val hasExposure = abs(effectiveExposure) > 0.01f
        val hasTransition = clip.transitionType != TransitionType.NONE
        if (hasExposure || hasTransition) {
            videoEffects.add(
                ExposureAndTransitionMatrix(
                    exposure = effectiveExposure,
                    transitionType = clip.transitionType,
                    transitionDurationUs = clip.transitionDurationMs * 1000L,
                    clipDurationUs = clip.trimmedSourceDurationMs * 1000L,
                    fadeInAtStart = !isFirstClip || clip.transitionType == TransitionType.FADE,
                    fadeOutAtEnd = !isLastClip && clip.transitionType == TransitionType.DISSOLVE
                )
            )
        }

        // Audio volume scaling (for video clips)
        val muteAudio = !clip.isImage && clip.volume <= 0.02f
        if (!clip.isImage && !muteAudio && abs(clip.volume - 1.0f) > 0.03f) {
            val gain = clip.volume.coerceIn(0f, 2f)
            val mixingProcessor = ChannelMixingAudioProcessor().apply {
                putChannelMixingMatrix(ChannelMixingMatrix(1, 1, floatArrayOf(gain)))
                putChannelMixingMatrix(ChannelMixingMatrix(2, 2, floatArrayOf(gain, 0f, 0f, gain)))
            }
            audioProcessors.add(mixingProcessor)
        }

        // Speed adjustment (for video clips)
        if (!clip.isImage && abs(clip.speed - 1.0f) > 0.02f) {
            val speedFactor = clip.speed.coerceIn(0.25f, 4.0f)
            val speedEffectPair = Effects.createExperimentalSpeedChangingEffect(
                object : SpeedProvider {
                    override fun getSpeed(presentationTimeUs: Long): Float = speedFactor
                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
                }
            )
            if (!muteAudio) {
                audioProcessors.add(speedEffectPair.first)
            }
            videoEffects.add(speedEffectPair.second)
        }

        val itemBuilder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(audioProcessors, videoEffects))

        if (clip.isImage) {
            itemBuilder.setFrameRate(30)
        } else {
            itemBuilder.setDurationUs(clip.sourceDurationMs.coerceAtLeast(1000L) * 1000L)
            if (muteAudio) {
                itemBuilder.setRemoveAudio(true)
            }
        }
        return itemBuilder.build()
    }
}

@OptIn(UnstableApi::class)
private class VideoEnhanceGlEffect(
    private val sharpness: Float,
    private val denoise: Float
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return VideoEnhanceShaderProgram(useHdr, sharpness, denoise)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return sharpness <= 0.02f && denoise <= 0.02f
    }
}

@OptIn(UnstableApi::class)
private class VideoEnhanceShaderProgram(
    useHdr: Boolean,
    private val sharpness: Float,
    private val denoise: Float
) : BaseGlShaderProgram(useHdr, 1) {

    private var glProgram: GlProgram? = null
    private var texelStepX = 0.001f
    private var texelStepY = 0.001f

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texelStepX = 1f / inputWidth.coerceAtLeast(1)
        texelStepY = 1f / inputHeight.coerceAtLeast(1)
        if (glProgram == null) {
            try {
                glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                    setBufferAttribute(
                        "aFramePosition",
                        GlUtil.getNormalizedCoordinateBounds(),
                        GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                    )
                }
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: return
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatsUniform("uTexelStep", floatArrayOf(texelStepX, texelStepY))
            program.setFloatUniform("uSharpness", sharpness * 1.4f)
            program.setFloatUniform("uDenoise", denoise * 0.85f)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram?.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        glProgram = null
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec2 uTexelStep;
            uniform float uSharpness;
            uniform float uDenoise;
            varying vec2 vTexSamplingCoord;

            void main() {
                vec4 center = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 n = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, uTexelStep.y)).rgb;
                vec3 s = texture2D(uTexSampler, vTexSamplingCoord - vec2(0.0, uTexelStep.y)).rgb;
                vec3 e = texture2D(uTexSampler, vTexSamplingCoord + vec2(uTexelStep.x, 0.0)).rgb;
                vec3 w = texture2D(uTexSampler, vTexSamplingCoord - vec2(uTexelStep.x, 0.0)).rgb;

                vec3 avg = (n + s + e + w) * 0.25;
                float edgeDiff = length(center.rgb - avg);
                float smoothMask = clamp(1.0 - edgeDiff * 4.5, 0.0, 1.0);
                vec3 denoised = mix(center.rgb, avg, uDenoise * smoothMask);
                vec3 sharpened = denoised + (denoised - avg) * uSharpness;
                gl_FragColor = vec4(clamp(sharpened, 0.0, 1.0), center.a);
            }
        """
    }
}

@OptIn(UnstableApi::class)
private class ExposureAndTransitionMatrix(
    private val exposure: Float,
    private val transitionType: TransitionType,
    private val transitionDurationUs: Long,
    private val clipDurationUs: Long,
    private val fadeInAtStart: Boolean,
    private val fadeOutAtEnd: Boolean
) : RgbMatrix {

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val exposureGain = 2f.pow(exposure)
        var alphaGain = 1f

        if (transitionType != TransitionType.NONE && transitionDurationUs > 0L) {
            if (fadeInAtStart && presentationTimeUs < transitionDurationUs) {
                alphaGain = (presentationTimeUs.toFloat() / transitionDurationUs.toFloat()).coerceIn(0f, 1f)
            } else if (fadeOutAtEnd && clipDurationUs > transitionDurationUs) {
                val tailStart = clipDurationUs - transitionDurationUs
                if (presentationTimeUs > tailStart) {
                    val remaining = clipDurationUs - presentationTimeUs
                    alphaGain = (remaining.toFloat() / transitionDurationUs.toFloat()).coerceIn(0f, 1f)
                }
            }
        }

        val gain = exposureGain * alphaGain
        return floatArrayOf(
            gain, 0f, 0f, 0f,
            0f, gain, 0f, 0f,
            0f, 0f, gain, 0f,
            0f, 0f, 0f, 1f
        )
    }
}

@OptIn(UnstableApi::class)
private class TimedTextBitmapOverlay(
    private val overlay: TextOverlay,
    private val targetHeightPx: Int
) : BitmapOverlay() {

    private val transparentBitmap: Bitmap by lazy {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    }

    private val renderedBitmap: Bitmap by lazy {
        renderTextBitmap(overlay, targetHeightPx)
    }

    private val startUs = overlay.startMs.coerceAtLeast(0L) * 1000L
    private val endUs = overlay.endMs.coerceAtLeast(overlay.startMs + 200L) * 1000L

    private val activeSettings: StaticOverlaySettings by lazy {
        val ndcX = (overlay.xFraction.coerceIn(0.08f, 0.92f) * 2f) - 1f
        val ndcY = 1f - (overlay.yFraction.coerceIn(0.08f, 0.92f) * 2f)
        StaticOverlaySettings.Builder()
            .setOverlayFrameAnchor(0f, 0f)
            .setBackgroundFrameAnchor(ndcX, ndcY)
            .build()
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        return if (presentationTimeUs in startUs..endUs) renderedBitmap else transparentBitmap
    }

    override fun getOverlaySettings(presentationTimeUs: Long): StaticOverlaySettings {
        return activeSettings
    }

    private fun renderTextBitmap(overlay: TextOverlay, heightPx: Int): Bitmap {
        val scaleFactor = (heightPx / 720f).coerceIn(0.65f, 2.2f)
        val textSizePx = overlay.fontSizeSp * 2.2f * scaleFactor

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = overlay.colorHex.toInt()
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setShadowLayer(6f * scaleFactor, 0f, 2f * scaleFactor, 0xCC000000.toInt())
        }

        val lines = overlay.text.lines().ifEmpty { listOf("") }
        val lineHeight = (textPaint.fontSpacing).roundToInt().coerceAtLeast(1)
        val bounds = Rect()
        val maxLineWidth = lines.maxOf { line ->
            textPaint.getTextBounds(line, 0, line.length, bounds)
            textPaint.measureText(line).roundToInt()
        }.coerceAtLeast(24)

        val padX = (22f * scaleFactor).roundToInt()
        val padY = (14f * scaleFactor).roundToInt()
        val bmpWidth = (maxLineWidth + padX * 2).coerceAtLeast(8)
        val bmpHeight = (lineHeight * lines.size + padY * 2).coerceAtLeast(8)

        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x880B0E14.toInt()
        }
        val radius = 14f * scaleFactor
        canvas.drawRoundRect(0f, 0f, bmpWidth.toFloat(), bmpHeight.toFloat(), radius, radius, bgPaint)

        var baselineY = padY - textPaint.ascent()
        lines.forEach { line ->
            canvas.drawText(line, padX.toFloat(), baselineY, textPaint)
            baselineY += lineHeight
        }
        return bitmap
    }
}
