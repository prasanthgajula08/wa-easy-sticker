package com.waeasysticker.app.capture.assistant

import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import com.waeasysticker.app.capture.CaptureSessionStore
import com.waeasysticker.app.capture.CaptureSource
import com.waeasysticker.app.capture.accessibility.StickerAccessibilityService
import com.waeasysticker.app.processing.DetectedBox
import com.waeasysticker.app.ui.capture.StickerCaptureActivity

/**
 * Registers WA Easy Sticker as a Default Digital Assistant so long-pressing the bottom
 * navigation bar (or swiping from a bottom corner) triggers instant screen capture with
 * silent screenshot + view hierarchy bounds — just like Circle to Search.
 */
class StickerVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class StickerVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return StickerVoiceInteractionSession(this)
    }
}

/**
 * Minimal RecognitionService stub required by Android's Default Digital Assistant picker
 * on many OEMs so our VoiceInteractionService appears in Settings -> Default Assistant.
 */
class StickerRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) = Unit
    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}

class StickerVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var capturedBitmap: Bitmap? = null
    private var detectedBoxes: List<DetectedBox> = emptyList()
    private var assistReceived = false
    private var screenshotReceived = false
    private var launched = false

    private val launchTimeoutRunnable = Runnable {
        launchOverlayIfReady(force = true)
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        // Disable default VoiceInteractionSession window so we launch our translucent
        // StickerCaptureActivity directly over any app via startAssistantActivity().
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        capturedBitmap = null
        detectedBoxes = emptyList()
        assistReceived = false
        screenshotReceived = false
        launched = false
        // Wait briefly for both onHandleScreenshot & onHandleAssist to arrive
        mainHandler.postDelayed(launchTimeoutRunnable, 450L)
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        val structure = state.assistStructure
        if (structure != null) {
            detectedBoxes = extractImageBoxes(structure)
        }
        assistReceived = true
        launchOverlayIfReady(force = false)
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot != null) {
            // Copy to software ARGB_8888 so Canvas/ML Kit/pixel reads always succeed
            capturedBitmap = screenshot.copy(Bitmap.Config.ARGB_8888, false)
        }
        screenshotReceived = true
        launchOverlayIfReady(force = false)
    }

    private fun launchOverlayIfReady(force: Boolean) {
        if (launched) return
        if (!force && !(screenshotReceived && assistReceived)) return
        if (capturedBitmap == null && !force) return

        launched = true
        mainHandler.removeCallbacks(launchTimeoutRunnable)

        val bmp = capturedBitmap
        if (bmp != null) {
            CaptureSessionStore.put(
                screenshot = bmp,
                detectedBoxes = detectedBoxes,
                source = CaptureSource.ASSISTANT
            )
            val intent = Intent(context, StickerCaptureActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            launchViaAssistantApi(intent)
        } else {
            val accessibility = StickerAccessibilityService.instance
            if (accessibility != null) {
                accessibility.captureAndLaunchOverlay(delayMs = 50L)
            } else {
                // Screenshot blocked (e.g. FLAG_SECURE app) or Use Screenshot is disabled in Assistant settings
                val intent = Intent(context, StickerCaptureActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(StickerCaptureActivity.EXTRA_CAPTURE_BLOCKED, true)
                }
                launchViaAssistantApi(intent)
            }
        }
        // Delay finish slightly so Android completes the BAL-exempt assistant activity handoff
        mainHandler.postDelayed({ runCatching { finish() } }, 350L)
    }

    private fun launchViaAssistantApi(intent: Intent) {
        // startAssistantActivity() is Android's BAL-exempt API for launching UI from a
        // VoiceInteractionSession over ANY foreground app (even when WA Easy Sticker is closed).
        runCatching {
            startAssistantActivity(intent)
        }.onFailure {
            runCatching { context.startActivity(intent) }
        }
    }

    override fun onHide() {
        super.onHide()
        mainHandler.removeCallbacks(launchTimeoutRunnable)
    }

    companion object {
        fun extractImageBoxes(structure: AssistStructure): List<DetectedBox> {
            val boxes = mutableListOf<DetectedBox>()
            for (i in 0 until structure.windowNodeCount) {
                val window = structure.getWindowNodeAt(i)
                val root = window.rootViewNode ?: continue
                traverseNode(
                    node = root,
                    parentLeft = window.left,
                    parentTop = window.top,
                    out = boxes
                )
            }
            return boxes
        }

        private fun traverseNode(
            node: AssistStructure.ViewNode,
            parentLeft: Int,
            parentTop: Int,
            out: MutableList<DetectedBox>
        ) {
            if (node.visibility != android.view.View.VISIBLE) return

            val absLeft = parentLeft + node.left
            val absTop = parentTop + node.top
            val absRight = absLeft + node.width
            val absBottom = absTop + node.height

            val className = node.className.orEmpty()
            val priority = classifyMediaPriority(className, node.htmlInfo?.tag)
            if (priority > 0 && node.width >= 64 && node.height >= 64) {
                out.add(
                    DetectedBox(
                        left = absLeft,
                        top = absTop,
                        right = absRight,
                        bottom = absBottom,
                        label = className.substringAfterLast('.'),
                        priority = priority
                    )
                )
            }

            val childBaseLeft = absLeft - node.scrollX
            val childBaseTop = absTop - node.scrollY
            for (c in 0 until node.childCount) {
                traverseNode(node.getChildAt(c), childBaseLeft, childBaseTop, out)
            }
        }

        internal fun classifyMediaPriority(className: String, htmlTag: String?): Int {
            val lowerClass = className.lowercase()
            val lowerTag = htmlTag?.lowercase().orEmpty()
            return when {
                lowerTag == "img" || lowerTag == "picture" || lowerTag == "canvas" -> 10
                lowerClass.contains("imageview") || lowerClass.contains("draweeview") ||
                    lowerClass.contains("photoview") || lowerClass.contains("fresco") -> 9
                lowerClass.contains("videoview") || lowerClass.contains("textureview") ||
                    lowerClass.contains("surfaceview") || lowerClass.contains("playerview") -> 7
                lowerClass.contains("cardview") -> 3
                else -> 0
            }
        }
    }
}
