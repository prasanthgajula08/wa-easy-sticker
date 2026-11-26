package com.waeasysticker.app.capture.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.waeasysticker.app.capture.accessibility.StickerAccessibilityService
import com.waeasysticker.app.ui.capture.StickerCaptureActivity

/**
 * Quick Settings Tile ("Make Sticker") so users can capture any screen with one tap
 * from the notification shade even without changing their Default Assistant.
 */
class StickerQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val accessibility = StickerAccessibilityService.instance
        if (accessibility != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Collapse shade via a transparent no-op activity or wait after collapse, then capture silently
            val triggerIntent = Intent(this, StickerCaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(StickerCaptureActivity.EXTRA_TRIGGER_ACCESSIBILITY_CAPTURE, true)
            }
            launchCollapsed(triggerIntent)
        } else {
            val intent = Intent(this, StickerCaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(StickerCaptureActivity.EXTRA_REQUEST_PROJECTION, true)
            }
            launchCollapsed(intent)
        }
    }

    private fun launchCollapsed(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                401,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
