package com.waeasysticker.app.capture

import android.graphics.Bitmap
import com.waeasysticker.app.processing.DetectedBox

enum class CaptureSource {
    ASSISTANT,
    ACCESSIBILITY,
    QUICK_SETTINGS_PROJECTION,
    GALLERY_TEST
}

data class CapturePayload(
    val id: Long,
    val screenshot: Bitmap,
    val detectedBoxes: List<DetectedBox>,
    val source: CaptureSource
)

/**
 * In-memory handoff between background capture triggers (VoiceInteractionSession, AccessibilityService,
 * MediaProjectionCaptureService) and [com.waeasysticker.app.ui.capture.StickerCaptureActivity].
 * Avoids Binder TransactionTooLargeException when passing full-resolution screen bitmaps.
 */
object CaptureSessionStore {

    @Volatile
    private var currentPayload: CapturePayload? = null

    fun put(
        screenshot: Bitmap,
        detectedBoxes: List<DetectedBox>,
        source: CaptureSource
    ): Long {
        val id = System.nanoTime()
        currentPayload = CapturePayload(
            id = id,
            screenshot = screenshot,
            detectedBoxes = detectedBoxes,
            source = source
        )
        return id
    }

    fun peek(): CapturePayload? = currentPayload

    fun clear(id: Long? = null) {
        val cur = currentPayload ?: return
        if (id == null || cur.id == id) {
            currentPayload = null
        }
    }
}
