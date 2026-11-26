package com.waeasysticker.app.capture.accessibility

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.waeasysticker.app.WAEasyStickerApp
import com.waeasysticker.app.capture.CaptureSessionStore
import com.waeasysticker.app.capture.CaptureSource
import com.waeasysticker.app.capture.assistant.StickerVoiceInteractionSession
import com.waeasysticker.app.data.UserSettings
import com.waeasysticker.app.processing.DetectedBox
import com.waeasysticker.app.ui.capture.StickerCaptureActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Accessibility service that enables:
 * 1. Silent, popup-free screen capture on Android 11+ (API 30+) for the Quick Settings tile
 *    and the optional bottom-edge handle.
 * 2. Reading on-screen image bounds from the active window so tapping an image snaps cleanly.
 * 3. An optional subtle edge pill handle (lets users keep Google Circle to Search on the bottom bar
 *    while still having a 1-gesture long-press trigger to make WhatsApp stickers!).
 */
class StickerAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var handleView: View? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isRunning.value = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val app = application as? WAEasyStickerApp ?: return
        serviceScope.launch {
            app.preferences.settings.collect { settings ->
                syncEdgeHandle(settings)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        removeEdgeHandle()
        serviceScope.cancel()
        if (instance === this) {
            instance = null
        }
        _isRunning.value = false
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun syncEdgeHandle(settings: UserSettings) {
        if (!settings.edgeHandleEnabled) {
            removeEdgeHandle()
            return
        }
        removeEdgeHandle()
        val wm = windowManager ?: return
        val density = resources.displayMetrics.density
        val screenHeight = resources.displayMetrics.heightPixels

        val pill = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(Color.argb(175, 37, 211, 102)) // WhatsApp green translucent pill
                setStroke((1.5f * density).toInt(), Color.argb(210, 255, 255, 255))
            }
            contentDescription = "Long press to capture WhatsApp sticker"
        }

        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong().coerceAtMost(420L)
        var longPressTriggered = false
        val longPressRunnable = Runnable {
            longPressTriggered = true
            pill.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            captureAndLaunchOverlay(delayMs = 60L)
        }

        pill.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressTriggered = false
                    pill.alpha = 1f
                    mainHandler.postDelayed(longPressRunnable, longPressTimeout)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    pill.alpha = 0.72f
                    if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        // Also allow quick tap for effortless capture
                        pill.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        captureAndLaunchOverlay(delayMs = 60L)
                    }
                    true
                }
                else -> false
            }
        }
        pill.alpha = 0.72f

        val params = WindowManager.LayoutParams(
            (12 * density).toInt(),
            (72 * density).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (settings.edgeHandleOnRight) Gravity.END else Gravity.START) or Gravity.TOP
            y = (screenHeight * settings.edgeHandleVerticalBias).toInt()
        }

        runCatching {
            wm.addView(pill, params)
            handleView = pill
        }
    }

    private fun removeEdgeHandle() {
        val view = handleView ?: return
        runCatching { windowManager?.removeView(view) }
        handleView = null
    }

    fun captureAndLaunchOverlay(delayMs: Long = 0L) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Fall back to MediaProjection capture on Android 10
            val intent = Intent(this, StickerCaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(StickerCaptureActivity.EXTRA_REQUEST_PROJECTION, true)
            }
            startActivity(intent)
            return
        }

        // Hide our handle briefly so it doesn't appear inside the captured screenshot
        handleView?.visibility = View.INVISIBLE
        mainHandler.postDelayed({
            val boxes = collectActiveWindowImageBoxes()
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        handleView?.visibility = View.VISIBLE
                        val hardwareBitmap = Bitmap.wrapHardwareBuffer(
                            screenshot.hardwareBuffer,
                            screenshot.colorSpace
                        )
                        val softBitmap = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hardwareBitmap?.recycle()
                        screenshot.hardwareBuffer.close()

                        if (softBitmap != null) {
                            CaptureSessionStore.put(
                                screenshot = softBitmap,
                                detectedBoxes = boxes,
                                source = CaptureSource.ACCESSIBILITY
                            )
                            val intent = Intent(
                                this@StickerAccessibilityService,
                                StickerCaptureActivity::class.java
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                            }
                            startActivity(intent)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        handleView?.visibility = View.VISIBLE
                        val intent = Intent(
                            this@StickerAccessibilityService,
                            StickerCaptureActivity::class.java
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(StickerCaptureActivity.EXTRA_CAPTURE_BLOCKED, true)
                        }
                        startActivity(intent)
                    }
                }
            )
        }, delayMs)
    }

    private fun collectActiveWindowImageBoxes(): List<DetectedBox> {
        val boxes = mutableListOf<DetectedBox>()
        val root = rootInActiveWindow ?: return boxes
        traverseAccessibilityNode(root, boxes, depth = 0)
        return boxes
    }

    private fun traverseAccessibilityNode(
        node: AccessibilityNodeInfo?,
        out: MutableList<DetectedBox>,
        depth: Int
    ) {
        if (node == null || depth > 24 || !node.isVisibleToUser) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val className = node.className?.toString().orEmpty()
        val priority = StickerVoiceInteractionSession.classifyMediaPriority(className, null)
        if (priority > 0 && rect.width() >= 64 && rect.height() >= 64) {
            out.add(
                DetectedBox(
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                    label = className.substringAfterLast('.'),
                    priority = priority
                )
            )
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            traverseAccessibilityNode(child, out, depth + 1)
        }
    }

    companion object {
        @Volatile
        var instance: StickerAccessibilityService? = null
            private set

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
