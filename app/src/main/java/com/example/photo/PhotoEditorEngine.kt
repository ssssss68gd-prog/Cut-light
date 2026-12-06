package com.example.photo

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PhotoCropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE_1_1("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    STORY_9_16("9:16", 9f / 16f),
    WIDE_16_9("16:9", 16f / 9f)
}

enum class PhotoFilterPreset(val label: String) {
    NATURAL("Natural"),
    CRISP_STUDIO("Crisp Studio"),
    CINEMA("Cinema"),
    VIVID_POP("Vivid Pop"),
    WARM_FILM("Warm Film"),
    CYBER_CYAN("Cyber Cyan"),
    MONO("Monochrome")
}

data class CleanupPatch(
    val xFraction: Float,
    val yFraction: Float,
    val radiusFraction: Float = 0.055f
)

data class PhotoEditParams(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val cropAspect: PhotoCropAspect = PhotoCropAspect.ORIGINAL,
    val filterPreset: PhotoFilterPreset = PhotoFilterPreset.NATURAL,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val sharpness: Float = 0f,
    val denoise: Float = 0f,
    val autoLightingBalance: Boolean = false,
    val cleanupPatches: List<CleanupPatch> = emptyList()
)

object PhotoEditorEngine {

    internal fun mapFitTapToImageFraction(
        tapX: Float,
        tapY: Float,
        containerW: Float,
        containerH: Float,
        imageW: Int,
        imageH: Int
    ): Pair<Float, Float>? {
        if (containerW <= 0f || containerH <= 0f || imageW <= 0 || imageH <= 0) return null
        val scale = min(containerW / imageW.toFloat(), containerH / imageH.toFloat())
        val renderedW = imageW * scale
        val renderedH = imageH * scale
        val left = (containerW - renderedW) * 0.5f
        val top = (containerH - renderedH) * 0.5f
        if (tapX < left || tapX > left + renderedW || tapY < top || tapY > top + renderedH) {
            return null
        }
        val xf = ((tapX - left) / renderedW).coerceIn(0f, 1f)
        val yf = ((tapY - top) / renderedH).coerceIn(0f, 1f)
        return xf to yf
    }

    suspend fun loadSampledBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val srcW = bounds.outWidth.coerceAtLeast(1)
            val srcH = bounds.outHeight.coerceAtLeast(1)
            var sampleSize = 1
            while (max(srcW / sampleSize, srcH / sampleSize) > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null

            val orientation = context.contentResolver.openInputStream(uri)?.use {
                runCatching {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL

            val oriented = applyExifOrientation(decoded, orientation)
            if (oriented !== decoded) decoded.recycle()

            val maxSide = max(oriented.width, oriented.height)
            if (maxSide > maxDimension) {
                val scale = maxDimension.toFloat() / maxSide.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    oriented,
                    (oriented.width * scale).roundToInt().coerceAtLeast(1),
                    (oriented.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== oriented) oriented.recycle()
                scaled
            } else {
                oriented
            }
        }.getOrNull()
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    suspend fun renderEditedBitmap(
        source: Bitmap,
        params: PhotoEditParams,
        pauseHeavyEffects: Boolean = false
    ): Bitmap = withContext(Dispatchers.Default) {
        var working = applyTransformAndCrop(source, params)

        if (params.cleanupPatches.isNotEmpty()) {
            val patched = applyCleanupPatches(working, params.cleanupPatches)
            if (patched !== working && working !== source) working.recycle()
            working = patched
        }

        if (!pauseHeavyEffects && params.autoLightingBalance) {
            val balanced = applyAutoLightingBalance(working)
            if (balanced !== working && working !== source) working.recycle()
            working = balanced
        }

        if (hasColorAdjustments(params)) {
            val colorGraded = applyColorAndFilter(working, params)
            if (colorGraded !== working && working !== source) working.recycle()
            working = colorGraded
        }

        if (!pauseHeavyEffects && params.denoise > 0.02f) {
            val denoised = applyDenoiseFilter(working, params.denoise)
            if (denoised !== working && working !== source) working.recycle()
            working = denoised
        }

        if (!pauseHeavyEffects && params.sharpness > 0.02f) {
            val sharpened = applySharpenFilter(working, params.sharpness)
            if (sharpened !== working && working !== source) working.recycle()
            working = sharpened
        }

        if (working === source) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            working
        }
    }

    private fun hasColorAdjustments(params: PhotoEditParams): Boolean {
        return params.filterPreset != PhotoFilterPreset.NATURAL ||
            abs(params.contrast) > 0.01f ||
            abs(params.brightness) > 0.01f ||
            abs(params.saturation) > 0.01f
    }

    suspend fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap
    ): Pair<Uri, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "ASEditor_Photo_$timestamp.jpg"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AS Editor")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri to "Pictures/AS Editor/$fileName"
            } else {
                val dir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                    "AS Editor"
                ).apply { mkdirs() }
                val dest = File(dir, fileName)
                FileOutputStream(dest).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                }
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("image/jpeg"), null)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
                uri to dest.absolutePath
            }
        }.getOrNull()
    }

    private fun applyTransformAndCrop(source: Bitmap, params: PhotoEditParams): Bitmap {
        val matrix = Matrix()
        if (params.flipHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        if (params.rotationDegrees != 0) {
            matrix.postRotate(params.rotationDegrees.toFloat())
        }
        val transformed = if (params.flipHorizontal || params.rotationDegrees != 0) {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }

        val targetRatio = params.cropAspect.ratio ?: return transformed
        val w = transformed.width
        val h = transformed.height
        val currentRatio = w.toFloat() / h.toFloat()

        val cropW: Int
        val cropH: Int
        if (currentRatio > targetRatio) {
            cropH = h
            cropW = (h * targetRatio).roundToInt().coerceIn(1, w)
        } else {
            cropW = w
            cropH = (w / targetRatio).roundToInt().coerceIn(1, h)
        }
        val x = ((w - cropW) / 2).coerceAtLeast(0)
        val y = ((h - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(transformed, x, y, cropW, cropH)
        if (cropped != transformed) transformed.recycle()
        return cropped
    }

    private fun applyCleanupPatches(source: Bitmap, patches: List<CleanupPatch>): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val output = pixels.copyOf()

        for (patch in patches) {
            val cx = (patch.xFraction.coerceIn(0f, 1f) * w).roundToInt()
            val cy = (patch.yFraction.coerceIn(0f, 1f) * h).roundToInt()
            val radius = (min(w, h) * patch.radiusFraction).roundToInt().coerceIn(8, 120)
            val outerRing = radius + 4

            val minX = (cx - radius).coerceIn(0, w - 1)
            val maxX = (cx + radius).coerceIn(0, w - 1)
            val minY = (cy - radius).coerceIn(0, h - 1)
            val maxY = (cy + radius).coerceIn(0, h - 1)

            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    val dx = x - cx
                    val dy = y - cy
                    val distSq = dx * dx + dy * dy
                    if (distSq <= radius * radius) {
                        val invDist = 1f / kotlin.math.sqrt(distSq.toFloat().coerceAtLeast(1f))
                        val nx = (cx + (dx * invDist * outerRing)).roundToInt().coerceIn(0, w - 1)
                        val ny = (cy + (dy * invDist * outerRing)).roundToInt().coerceIn(0, h - 1)
                        val sx2 = (cx + (dx * invDist * (outerRing + 6))).roundToInt().coerceIn(0, w - 1)
                        val sy2 = (cy + (dy * invDist * (outerRing + 6))).roundToInt().coerceIn(0, h - 1)

                        val p1 = pixels[ny * w + nx]
                        val p2 = pixels[sy2 * w + sx2]
                        val r = (((p1 ushr 16) and 0xFF) + ((p2 ushr 16) and 0xFF)) / 2
                        val g = (((p1 ushr 8) and 0xFF) + ((p2 ushr 8) and 0xFF)) / 2
                        val b = ((p1 and 0xFF) + (p2 and 0xFF)) / 2

                        val t = kotlin.math.sqrt(distSq.toFloat()) / radius.toFloat()
                        val orig = pixels[y * w + x]
                        val or = (orig ushr 16) and 0xFF
                        val og = (orig ushr 8) and 0xFF
                        val ob = orig and 0xFF
                        val blend = (1f - t * t * 0.45f).coerceIn(0.4f, 1f)
                        val fr = (r * blend + or * (1f - blend)).roundToInt().coerceIn(0, 255)
                        val fg = (g * blend + og * (1f - blend)).roundToInt().coerceIn(0, 255)
                        val fb = (b * blend + ob * (1f - blend)).roundToInt().coerceIn(0, 255)
                        output[y * w + x] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
                    }
                }
            }
        }
        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyAutoLightingBalance(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val hist = IntArray(256)
        for (i in pixels.indices step 2) {
            val c = pixels[i]
            val luma = (77 * ((c ushr 16) and 0xFF) + 150 * ((c ushr 8) and 0xFF) + 29 * (c and 0xFF)) ushr 8
            hist[luma.coerceIn(0, 255)]++
        }
        val sampledCount = (pixels.size + 1) / 2
        val lowTarget = (sampledCount * 0.02f).roundToInt()
        val highTarget = (sampledCount * 0.98f).roundToInt()

        var acc = 0
        var low = 0
        var high = 255
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= lowTarget) {
                low = i
                break
            }
        }
        acc = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= highTarget) {
                high = i
                break
            }
        }
        val span = (high - low).coerceAtLeast(32)
        val scale = 255f / span.toFloat()

        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            val r = (((((c ushr 16) and 0xFF) - low) * scale)).roundToInt().coerceIn(0, 255)
            val g = (((((c ushr 8) and 0xFF) - low) * scale)).roundToInt().coerceIn(0, 255)
            val b = ((((c and 0xFF) - low) * scale)).roundToInt().coerceIn(0, 255)
            out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyColorAndFilter(source: Bitmap, params: PhotoEditParams): Bitmap {
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val cm = ColorMatrix()

        // Preset base
        when (params.filterPreset) {
            PhotoFilterPreset.NATURAL -> Unit
            PhotoFilterPreset.CRISP_STUDIO -> {
                cm.postConcat(contrastBrightnessMatrix(1.12f, 6f))
                cm.postConcat(ColorMatrix().apply { setSaturation(1.10f) })
            }
            PhotoFilterPreset.CINEMA -> {
                cm.postConcat(ColorMatrix(floatArrayOf(
                    1.06f, 0f, 0f, 0f, -6f,
                    0f, 1.01f, 0f, 0f, -2f,
                    0f, 0f, 1.12f, 0f, 4f,
                    0f, 0f, 0f, 1f, 0f
                )))
                cm.postConcat(ColorMatrix().apply { setSaturation(0.88f) })
            }
            PhotoFilterPreset.VIVID_POP -> {
                cm.postConcat(contrastBrightnessMatrix(1.14f, 4f))
                cm.postConcat(ColorMatrix().apply { setSaturation(1.35f) })
            }
            PhotoFilterPreset.WARM_FILM -> {
                cm.postConcat(ColorMatrix(floatArrayOf(
                    1.12f, 0f, 0f, 0f, 10f,
                    0f, 1.03f, 0f, 0f, 4f,
                    0f, 0f, 0.88f, 0f, -8f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            PhotoFilterPreset.CYBER_CYAN -> {
                cm.postConcat(ColorMatrix(floatArrayOf(
                    0.92f, 0f, 0f, 0f, -6f,
                    0f, 1.08f, 0f, 0f, 6f,
                    0f, 0f, 1.18f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            PhotoFilterPreset.MONO -> {
                cm.postConcat(ColorMatrix().apply { setSaturation(0f) })
                cm.postConcat(contrastBrightnessMatrix(1.15f, 0f))
            }
        }

        // User adjustments
        val contrastScale = 1f + params.contrast
        val brightnessShift = params.brightness * 120f
        if (abs(params.contrast) > 0.01f || abs(params.brightness) > 0.01f) {
            cm.postConcat(contrastBrightnessMatrix(contrastScale, brightnessShift))
        }
        if (abs(params.saturation) > 0.01f) {
            val satMatrix = ColorMatrix().apply { setSaturation((1f + params.saturation).coerceIn(0f, 2f)) }
            cm.postConcat(satMatrix)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    private fun contrastBrightnessMatrix(contrast: Float, brightness: Float): ColorMatrix {
        val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun applyDenoiseFilter(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.copyOf()
        val strength = amount.coerceIn(0f, 1f) * 0.85f

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = pixels[idx]
                val n = pixels[idx - w]
                val s = pixels[idx + w]
                val e = pixels[idx + 1]
                val west = pixels[idx - 1]

                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val ar = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((e ushr 16) and 0xFF) + ((west ushr 16) and 0xFF)) ushr 2
                val ag = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((e ushr 8) and 0xFF) + ((west ushr 8) and 0xFF)) ushr 2
                val ab = ((n and 0xFF) + (s and 0xFF) + (e and 0xFF) + (west and 0xFF)) ushr 2

                val diff = abs(cr - ar) + abs(cg - ag) + abs(cb - ab)
                val edgeWeight = (1f - diff / 110f).coerceIn(0f, 1f) * strength
                val fr = (cr + (ar - cr) * edgeWeight).roundToInt().coerceIn(0, 255)
                val fg = (cg + (ag - cg) * edgeWeight).roundToInt().coerceIn(0, 255)
                val fb = (cb + (ab - cb) * edgeWeight).roundToInt().coerceIn(0, 255)
                out[idx] = (c and (0xFF shl 24)) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applySharpenFilter(source: Bitmap, amount: Float): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = pixels.copyOf()
        val k = amount.coerceIn(0f, 1f) * 1.4f

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = pixels[idx]
                val n = pixels[idx - w]
                val s = pixels[idx + w]
                val e = pixels[idx + 1]
                val west = pixels[idx - 1]

                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val ar = (((n ushr 16) and 0xFF) + ((s ushr 16) and 0xFF) + ((e ushr 16) and 0xFF) + ((west ushr 16) and 0xFF)) ushr 2
                val ag = (((n ushr 8) and 0xFF) + ((s ushr 8) and 0xFF) + ((e ushr 8) and 0xFF) + ((west ushr 8) and 0xFF)) ushr 2
                val ab = ((n and 0xFF) + (s and 0xFF) + (e and 0xFF) + (west and 0xFF)) ushr 2

                val fr = (cr + (cr - ar) * k).roundToInt().coerceIn(0, 255)
                val fg = (cg + (cg - ag) * k).roundToInt().coerceIn(0, 255)
                val fb = (cb + (cb - ab) * k).roundToInt().coerceIn(0, 255)
                out[idx] = (c and (0xFF shl 24)) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
