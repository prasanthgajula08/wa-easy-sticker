package com.waeasysticker.app.data

import android.content.Context
import com.waeasysticker.app.update.GitHubAppUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSettings(
    val defaultPackId: String = WhatsAppPackSpec.DEFAULT_PACK_ID,
    val cutoutByDefault: Boolean = true,
    val whiteOutlineByDefault: Boolean = true,
    val edgeHandleEnabled: Boolean = false,
    val edgeHandleOnRight: Boolean = true,
    val edgeHandleVerticalBias: Float = 0.78f,
    val autoCheckUpdates: Boolean = true,
    val updateRepoSlug: String = GitHubAppUpdater.DEFAULT_REPO_SLUG
)

class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("wa_easy_sticker_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun loadSettings(): UserSettings = UserSettings(
        defaultPackId = prefs.getString(KEY_DEFAULT_PACK_ID, WhatsAppPackSpec.DEFAULT_PACK_ID)
            ?: WhatsAppPackSpec.DEFAULT_PACK_ID,
        cutoutByDefault = prefs.getBoolean(KEY_CUTOUT_DEFAULT, true),
        whiteOutlineByDefault = prefs.getBoolean(KEY_WHITE_OUTLINE_DEFAULT, true),
        edgeHandleEnabled = prefs.getBoolean(KEY_EDGE_HANDLE_ENABLED, false),
        edgeHandleOnRight = prefs.getBoolean(KEY_EDGE_HANDLE_RIGHT, true),
        edgeHandleVerticalBias = prefs.getFloat(KEY_EDGE_HANDLE_Y, 0.78f),
        autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true),
        updateRepoSlug = prefs.getString(KEY_UPDATE_REPO_SLUG, GitHubAppUpdater.DEFAULT_REPO_SLUG)
            ?: GitHubAppUpdater.DEFAULT_REPO_SLUG
    )

    fun update(transform: (UserSettings) -> UserSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString(KEY_DEFAULT_PACK_ID, next.defaultPackId)
            .putBoolean(KEY_CUTOUT_DEFAULT, next.cutoutByDefault)
            .putBoolean(KEY_WHITE_OUTLINE_DEFAULT, next.whiteOutlineByDefault)
            .putBoolean(KEY_EDGE_HANDLE_ENABLED, next.edgeHandleEnabled)
            .putBoolean(KEY_EDGE_HANDLE_RIGHT, next.edgeHandleOnRight)
            .putFloat(KEY_EDGE_HANDLE_Y, next.edgeHandleVerticalBias)
            .putBoolean(KEY_AUTO_CHECK_UPDATES, next.autoCheckUpdates)
            .putString(KEY_UPDATE_REPO_SLUG, next.updateRepoSlug)
            .apply()
    }

    companion object {
        private const val KEY_DEFAULT_PACK_ID = "default_pack_id"
        private const val KEY_CUTOUT_DEFAULT = "cutout_default"
        private const val KEY_WHITE_OUTLINE_DEFAULT = "white_outline_default"
        private const val KEY_EDGE_HANDLE_ENABLED = "edge_handle_enabled"
        private const val KEY_EDGE_HANDLE_RIGHT = "edge_handle_right"
        private const val KEY_EDGE_HANDLE_Y = "edge_handle_y"
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        private const val KEY_UPDATE_REPO_SLUG = "update_repo_slug"
    }
}
