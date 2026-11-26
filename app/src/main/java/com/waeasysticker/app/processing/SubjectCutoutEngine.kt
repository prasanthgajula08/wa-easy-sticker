package com.waeasysticker.app.processing

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

data class CutoutResult(
    val selectedBox: DetectedBox,
    val fullCropBitmap: Bitmap,
    val cutoutBitmap: Bitmap?,
    val statusNote: String? = null
)

/**
 * On-device AI subject segmentation engine powered by Google ML Kit Subject Segmentation.
 * Runs 100% locally with zero API keys or network calls after Play Services caches the model.
 */
class SubjectCutoutEngine {

    private val foregroundSegmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        SubjectSegmentation.getClient(options)
    }

    private val multiSubjectSegmenter by lazy {
        val subjectOptions = SubjectSegmenterOptions.SubjectResultOptions.Builder()
            .enableSubjectBitmap()
            .build()
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .enableMultipleSubjects(subjectOptions)
            .build()
        SubjectSegmentation.getClient(options)
    }

    /**
     * Handles a single tap on the frozen screenshot.
     *
     * Strategy:
     * 1. If the view hierarchy ([snappedBox]) gave us a clean image/card region, crop it and run
     *    AI foreground cutout directly on that image.
     * 2. Otherwise (e.g. full-screen photo, video frame, game, canvas), run multi-subject
     *    segmentation on the screenshot to locate the exact object under the user's finger!
     * 3. Always returns [fullCropBitmap] so the user can toggle between Cutout and Full Image.
     */
    suspend fun extractAtPoint(
        screenshot: Bitmap,
        tapX: Float,
        tapY: Float,
        snappedBox: DetectedBox?
    ): CutoutResult = withContext(Dispatchers.Default) {
        if (snappedBox != null) {
            val crop = StickerBitmapProcessor.cropRegion(screenshot, snappedBox)
            val cutout = runForegroundCutoutSafe(crop)
            return@withContext CutoutResult(
                selectedBox = snappedBox,
                fullCropBitmap = crop,
                cutoutBitmap = cutout.first,
                statusNote = cutout.second
            )
        }

        // Try multi-subject detection directly on a scaled copy of the screen
        val detectedSubject = detectSubjectAtTap(screenshot, tapX, tapY)
        if (detectedSubject != null) {
            val (subjectBox, _) = detectedSubject
            val crop = StickerBitmapProcessor.cropRegion(screenshot, subjectBox)
            val cutout = runForegroundCutoutSafe(crop)
            return@withContext CutoutResult(
                selectedBox = subjectBox,
                fullCropBitmap = crop,
                cutoutBitmap = cutout.first,
                statusNote = cutout.second
            )
        }

        // Fallback: crop a smart square around the tap and segment its foreground
        val fallbackBox = RegionSelectionMath.computeFallbackTapBox(
            x = tapX,
            y = tapY,
            screenWidth = screenshot.width,
            screenHeight = screenshot.height
        )
        val crop = StickerBitmapProcessor.cropRegion(screenshot, fallbackBox)
        val cutout = runForegroundCutoutSafe(crop)
        CutoutResult(
            selectedBox = fallbackBox,
            fullCropBitmap = crop,
            cutoutBitmap = cutout.first,
            statusNote = cutout.second
        )
    }

    suspend fun extractFromCrop(
        screenshot: Bitmap,
        box: DetectedBox,
        lassoPoints: List<Pair<Float, Float>>? = null
    ): CutoutResult = withContext(Dispatchers.Default) {
        val fullCrop = if (lassoPoints != null && lassoPoints.size >= 8) {
            StickerBitmapProcessor.cropLassoPolygon(screenshot, lassoPoints, box)
        } else {
            StickerBitmapProcessor.cropRegion(screenshot, box)
        }
        val cutout = runForegroundCutoutSafe(fullCrop)
        CutoutResult(
            selectedBox = box,
            fullCropBitmap = fullCrop,
            cutoutBitmap = cutout.first,
            statusNote = cutout.second
        )
    }

    private suspend fun detectSubjectAtTap(
        screenshot: Bitmap,
        tapX: Float,
        tapY: Float
    ): Pair<DetectedBox, Bitmap?>? {
        return try {
            val maxDim = 960f
            val scale = minOf(1f, maxDim / max(screenshot.width, screenshot.height).toFloat())
            val scaledW = (screenshot.width * scale).roundToInt().coerceAtLeast(1)
            val scaledH = (screenshot.height * scale).roundToInt().coerceAtLeast(1)
            val scaledBmp = if (scale < 0.99f) {
                Bitmap.createScaledBitmap(screenshot, scaledW, scaledH, true)
            } else {
                screenshot
            }

            val result = multiSubjectSegmenter.process(InputImage.fromBitmap(scaledBmp, 0)).await()
            val sx = tapX * scale
            val sy = tapY * scale

            val hit = result.subjects
                .filter { s ->
                    sx >= s.startX && sx <= s.startX + s.width &&
                        sy >= s.startY && sy <= s.startY + s.height
                }
                .minByOrNull { it.width.toLong() * it.height.toLong() }

            if (scaledBmp !== screenshot) scaledBmp.recycle()

            if (hit != null) {
                val padX = (hit.width * 0.08f / scale).roundToInt()
                val padY = (hit.height * 0.08f / scale).roundToInt()
                val box = DetectedBox(
                    left = (hit.startX / scale).roundToInt() - padX,
                    top = (hit.startY / scale).roundToInt() - padY,
                    right = ((hit.startX + hit.width) / scale).roundToInt() + padX,
                    bottom = ((hit.startY + hit.height) / scale).roundToInt() + padY,
                    label = "AI Subject",
                    priority = 10
                ).clamped(screenshot.width, screenshot.height)
                box to hit.bitmap
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun runForegroundCutoutSafe(bitmap: Bitmap): Pair<Bitmap?, String?> {
        return try {
            val input = InputImage.fromBitmap(bitmap, 0)
            val result = foregroundSegmenter.process(input).await()
            val fg = result.foregroundBitmap
            if (fg != null && StickerBitmapProcessor.hasMeaningfulForeground(fg)) {
                fg to null
            } else {
                null to "No distinct subject found — showing full image"
            }
        } catch (e: Exception) {
            null to "AI cutout initializing via Play Services — showing full image"
        }
    }

    fun close() {
        runCatching { foregroundSegmenter.close() }
        runCatching { multiSubjectSegmenter.close() }
    }
}
