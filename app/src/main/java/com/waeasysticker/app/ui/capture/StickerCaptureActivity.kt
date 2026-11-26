package com.waeasysticker.app.ui.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.waeasysticker.app.WAEasyStickerApp
import com.waeasysticker.app.capture.CapturePayload
import com.waeasysticker.app.capture.CaptureSessionStore
import com.waeasysticker.app.capture.accessibility.StickerAccessibilityService
import com.waeasysticker.app.capture.projection.MediaProjectionCaptureService
import com.waeasysticker.app.processing.CutoutResult
import com.waeasysticker.app.processing.DetectedBox
import com.waeasysticker.app.processing.RegionSelectionMath
import com.waeasysticker.app.processing.StickerBitmapProcessor
import com.waeasysticker.app.processing.SubjectCutoutEngine
import com.waeasysticker.app.ui.theme.WAEasyStickerTheme
import com.waeasysticker.app.whatsapp.WhatsAppStickerHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StickerCaptureActivity : ComponentActivity() {

    private lateinit var cutoutEngine: SubjectCutoutEngine
    private var activePayload by mutableStateOf<CapturePayload?>(null)
    private var isProcessing by mutableStateOf(false)
    private var cutoutResult by mutableStateOf<CutoutResult?>(null)
    private var savedState by mutableStateOf<OverlaySavedState?>(null)

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svcIntent = Intent(this, MediaProjectionCaptureService::class.java).apply {
                putExtra(MediaProjectionCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(MediaProjectionCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            ContextCompat.startForegroundService(this, svcIntent)
        } else {
            Toast.makeText(this, "Screen capture cancelled", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private val addPackToWhatsAppLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            savedState = savedState?.copy(syncedToWhatsApp = true)
            Toast.makeText(this, "Sticker synced to WhatsApp!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        cutoutEngine = SubjectCutoutEngine()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_TRIGGER_ACCESSIBILITY_CAPTURE, false)) {
            val service = StickerAccessibilityService.instance
            if (service != null) {
                // Close this transparent trampoline and let Accessibility capture once shade finishes collapsing
                service.captureAndLaunchOverlay(delayMs = 380L)
            }
            finish()
            return
        }

        if (intent.getBooleanExtra(EXTRA_REQUEST_PROJECTION, false)) {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mgr.createScreenCaptureIntent())
            return
        }

        if (intent.getBooleanExtra(EXTRA_CAPTURE_BLOCKED, false)) {
            Toast.makeText(
                this,
                "This screen blocks screenshots (protected app).",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        val payload = CaptureSessionStore.peek()
        if (payload == null) {
            finish()
            return
        }

        activePayload = payload
        cutoutResult = null
        savedState = null
        isProcessing = false

        val app = application as WAEasyStickerApp
        setContent {
            WAEasyStickerTheme(darkTheme = true) {
                val packs by app.repository.packs.collectAsState()
                val settings by app.preferences.settings.collectAsState()
                val current = activePayload
                if (current != null) {
                    StickerCaptureOverlay(
                        screenshot = current.screenshot,
                        detectedBoxes = current.detectedBoxes,
                        packs = packs,
                        initialPackId = settings.defaultPackId,
                        initialUseCutout = settings.cutoutByDefault,
                        initialWhiteOutline = settings.whiteOutlineByDefault,
                        isProcessing = isProcessing,
                        cutoutResult = cutoutResult,
                        savedState = savedState,
                        onTapPoint = { x, y -> handleTapSelection(current, x, y) },
                        onCircleDragComplete = { pts, box -> handleCircleSelection(current, pts, box) },
                        onClearSelection = {
                            cutoutResult = null
                            savedState = null
                        },
                        onSaveToWhatsApp = { bmp512, packId ->
                            saveStickerAndSyncWhatsApp(bmp512, packId)
                        },
                        onSyncPackToWhatsApp = { pack ->
                            triggerWhatsAppPackSync(pack)
                        },
                        onOpenWhatsApp = {
                            if (!WhatsAppStickerHelper.launchWhatsApp(this)) {
                                Toast.makeText(this, "WhatsApp not installed", Toast.LENGTH_SHORT).show()
                            }
                            finish()
                        },
                        onDismiss = { finish() }
                    )
                }
            }
        }
    }

    private fun handleTapSelection(payload: CapturePayload, x: Float, y: Float) {
        if (isProcessing) return
        isProcessing = true
        savedState = null

        val snappedBox = RegionSelectionMath.findBestBoxAtPoint(
            x = x,
            y = y,
            boxes = payload.detectedBoxes,
            screenWidth = payload.screenshot.width,
            screenHeight = payload.screenshot.height
        )

        lifecycleScope.launch {
            val result = cutoutEngine.extractAtPoint(
                screenshot = payload.screenshot,
                tapX = x,
                tapY = y,
                snappedBox = snappedBox
            )
            cutoutResult = result
            isProcessing = false
        }
    }

    private fun handleCircleSelection(
        payload: CapturePayload,
        points: List<Pair<Float, Float>>,
        box: DetectedBox
    ) {
        if (isProcessing) return
        isProcessing = true
        savedState = null

        lifecycleScope.launch {
            val result = cutoutEngine.extractFromCrop(
                screenshot = payload.screenshot,
                box = box,
                lassoPoints = points
            )
            cutoutResult = result
            isProcessing = false
        }
    }

    private fun saveStickerAndSyncWhatsApp(bitmap512: Bitmap, packId: String) {
        val app = application as WAEasyStickerApp
        lifecycleScope.launch {
            val (updatedPack, alreadyAdded) = withContext(Dispatchers.IO) {
                val webpBytes = StickerBitmapProcessor.encodeStickerWebP(bitmap512)
                val (pack, _) = app.repository.addStickerToPack(
                    preferredPackId = packId,
                    webpBytes = webpBytes,
                    previewBitmapForTray = bitmap512
                )
                val whitelisted = WhatsAppStickerHelper.isPackAddedInWhatsApp(
                    this@StickerCaptureActivity,
                    pack.identifier
                )
                pack to whitelisted
            }

            savedState = OverlaySavedState(
                pack = updatedPack,
                alreadyInWhatsApp = alreadyAdded,
                syncedToWhatsApp = false
            )

            if (!WhatsAppStickerHelper.isWhatsAppInstalled(this@StickerCaptureActivity)) {
                Toast.makeText(
                    this@StickerCaptureActivity,
                    "Saved to ${updatedPack.name}! Install WhatsApp to import.",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }

            // Always send ENABLE_STICKER_PACK so WhatsApp immediately adds a new pack OR
            // prompts its 1-tap "Update" dialog to refresh its sticker cache with the new sticker!
            triggerWhatsAppPackSync(updatedPack)
        }
    }

    private fun triggerWhatsAppPackSync(pack: com.waeasysticker.app.data.StickerPack) {
        val targetPkg = WhatsAppStickerHelper.getPreferredWhatsAppPackage(this)
        val intent = WhatsAppStickerHelper.createAddPackIntent(pack, targetPkg)
        runCatching {
            addPackToWhatsAppLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(
                this,
                "Saved! Open WA Easy Sticker to sync pack to WhatsApp.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroy() {
        val payloadId = activePayload?.id
        CaptureSessionStore.clear(payloadId)
        cutoutEngine.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CAPTURE_BLOCKED = "extra_capture_blocked"
        const val EXTRA_REQUEST_PROJECTION = "extra_request_projection"
        const val EXTRA_TRIGGER_ACCESSIBILITY_CAPTURE = "extra_trigger_accessibility_capture"
    }
}
