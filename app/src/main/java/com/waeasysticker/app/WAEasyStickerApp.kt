package com.waeasysticker.app

import android.app.Application
import com.waeasysticker.app.data.AppPreferences
import com.waeasysticker.app.data.StickerPackRepository
import com.waeasysticker.app.update.GitHubAppUpdater

class WAEasyStickerApp : Application() {
    lateinit var repository: StickerPackRepository
        private set

    lateinit var preferences: AppPreferences
        private set

    val appUpdater: GitHubAppUpdater by lazy { GitHubAppUpdater() }

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(this)
        repository = StickerPackRepository(this)
        repository.ensureInitialized()
    }
}
