package com.waeasysticker.app.ui

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.waeasysticker.app.BuildConfig
import com.waeasysticker.app.WAEasyStickerApp
import com.waeasysticker.app.capture.CaptureSessionStore
import com.waeasysticker.app.capture.CaptureSource
import com.waeasysticker.app.capture.accessibility.StickerAccessibilityService
import com.waeasysticker.app.data.StickerPack
import com.waeasysticker.app.data.WhatsAppPackSpec
import com.waeasysticker.app.ui.capture.StickerCaptureActivity
import com.waeasysticker.app.ui.theme.WAEasyStickerTheme
import com.waeasysticker.app.update.InstallLaunchResult
import com.waeasysticker.app.update.ReleaseUpdateInfo
import com.waeasysticker.app.update.UpdateStatus
import com.waeasysticker.app.whatsapp.WhatsAppStickerHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private var setupStatus by mutableStateOf(
        SetupStatus(
            isDefaultAssistant = false,
            isAccessibilityRunning = false,
            isWhatsAppInstalled = false,
            whitelistedPackIds = emptySet()
        )
    )

    private var updateStatus by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
    private var pendingDownloadedApk: File? = null
    private var awaitingInstallPermission: Boolean = false
    private var lastAutoUpdateCheckMs: Long = 0L

    private val addPackLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(this, "Sticker pack added to WhatsApp!", Toast.LENGTH_SHORT).show()
        }
        refreshStatus()
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            launchOverlayWithImageUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val app = application as WAEasyStickerApp

        setContent {
            WAEasyStickerTheme {
                val packs by app.repository.packs.collectAsState()
                val settings by app.preferences.settings.collectAsState()
                val accessibilityRunning by StickerAccessibilityService.isRunning.collectAsState()

                MainScreen(
                    packs = packs,
                    settings = settings,
                    status = setupStatus.copy(isAccessibilityRunning = accessibilityRunning),
                    updateStatus = updateStatus,
                    resolveStickerFile = { packId, fileName ->
                        app.repository.getStickerFile(packId, fileName)
                    },
                    onAddPackToWhatsApp = { pack -> addPackToWhatsApp(pack) },
                    onCreatePack = { name ->
                        app.repository.createPack(name)
                        refreshStatus()
                    },
                    onDeletePack = { packId ->
                        app.repository.deletePack(packId)
                        if (settings.defaultPackId == packId) {
                            app.preferences.update {
                                it.copy(defaultPackId = WhatsAppPackSpec.DEFAULT_PACK_ID)
                            }
                        }
                        refreshStatus()
                    },
                    onDeleteSticker = { packId, fileName ->
                        app.repository.deleteSticker(packId, fileName)
                    },
                    onSetDefaultPack = { packId ->
                        app.preferences.update { it.copy(defaultPackId = packId) }
                    },
                    onPickTestImage = {
                        pickPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onOpenAssistantSettings = { openAssistantSettings() },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
                    onUpdateSettings = { transform -> app.preferences.update(transform) },
                    onCheckForUpdates = { checkForUpdates(manual = true) },
                    onInstallUpdate = { downloadAndInstallUpdate() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        resumePendingInstallIfPermitted()
        val app = application as WAEasyStickerApp
        if (app.preferences.settings.value.autoCheckUpdates) {
            checkForUpdates(manual = false)
        }
    }

    private fun checkForUpdates(manual: Boolean) {
        val app = application as WAEasyStickerApp
        val repo = app.preferences.settings.value.updateRepoSlug.trim()
        if (repo.isBlank()) {
            if (manual) updateStatus = UpdateStatus.Error("Set a GitHub repo (owner/repo) first")
            return
        }

        val now = System.currentTimeMillis()
        if (!manual && (now - lastAutoUpdateCheckMs) < 2 * 60_000L) {
            return
        }
        lastAutoUpdateCheckMs = now

        if (manual) {
            updateStatus = UpdateStatus.Checking
        }

        lifecycleScope.launch {
            val result = app.appUpdater.checkForUpdate(repo, BuildConfig.VERSION_NAME)
            result.onSuccess { info ->
                if (info != null) {
                    updateStatus = UpdateStatus.Available(info)
                } else if (manual) {
                    updateStatus = UpdateStatus.UpToDate
                    Toast.makeText(
                        this@MainActivity,
                        "WA Easy Sticker v${BuildConfig.VERSION_NAME} is up to date",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.onFailure { err ->
                if (manual) {
                    updateStatus = UpdateStatus.Error(err.message ?: "Could not check GitHub Releases")
                }
            }
        }
    }

    private fun downloadAndInstallUpdate(info: ReleaseUpdateInfo? = null) {
        val targetInfo = info ?: when (val s = updateStatus) {
            is UpdateStatus.Available -> s.info
            else -> return
        }

        val existingApk = pendingDownloadedApk
        if (existingApk != null && existingApk.exists()) {
            launchDownloadedApk(existingApk, targetInfo)
            return
        }

        val app = application as WAEasyStickerApp
        lifecycleScope.launch {
            updateStatus = UpdateStatus.Downloading(targetInfo, 0)
            val result = app.appUpdater.downloadApk(app, targetInfo) { pct ->
                updateStatus = UpdateStatus.Downloading(targetInfo, pct)
            }
            result.onSuccess { apkFile ->
                pendingDownloadedApk = apkFile
                launchDownloadedApk(apkFile, targetInfo)
            }.onFailure { err ->
                updateStatus = UpdateStatus.Error(err.message ?: "Download failed")
                Toast.makeText(
                    this@MainActivity,
                    "Update download failed: ${err.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun resumePendingInstallIfPermitted() {
        if (!awaitingInstallPermission) return
        val apk = pendingDownloadedApk ?: return
        val info = (updateStatus as? UpdateStatus.Available)?.info ?: return
        if (apk.exists() && packageManager.canRequestPackageInstalls()) {
            awaitingInstallPermission = false
            launchDownloadedApk(apk, info)
        }
    }

    private fun launchDownloadedApk(apkFile: File, info: ReleaseUpdateInfo) {
        val app = application as WAEasyStickerApp
        when (app.appUpdater.launchInstaller(this, apkFile)) {
            InstallLaunchResult.LAUNCHED_INSTALLER -> {
                awaitingInstallPermission = false
                updateStatus = UpdateStatus.Available(info)
            }
            InstallLaunchResult.NEEDS_INSTALL_PERMISSION -> {
                awaitingInstallPermission = true
                updateStatus = UpdateStatus.Available(info)
                Toast.makeText(
                    this,
                    "Enable \"Allow from this source\" for WA Easy Sticker, then return to install",
                    Toast.LENGTH_LONG
                ).show()
            }
            InstallLaunchResult.FAILED -> {
                awaitingInstallPermission = false
                updateStatus = UpdateStatus.Error("Could not launch Android installer")
            }
        }
    }

    private fun refreshStatus() {
        val app = application as WAEasyStickerApp
        lifecycleScope.launch {
            val isAssistant = checkIsDefaultAssistant()
            val accessibilityRunning = StickerAccessibilityService.instance != null
            val waInstalled = WhatsAppStickerHelper.isWhatsAppInstalled(this@MainActivity)
            val whitelisted = withContext(Dispatchers.IO) {
                app.repository.getPacksSnapshot()
                    .filter { WhatsAppStickerHelper.isPackAddedInWhatsApp(this@MainActivity, it.identifier) }
                    .map { it.identifier }
                    .toSet()
            }
            setupStatus = SetupStatus(
                isDefaultAssistant = isAssistant,
                isAccessibilityRunning = accessibilityRunning,
                isWhatsAppInstalled = waInstalled,
                whitelistedPackIds = whitelisted
            )
        }
    }

    private fun checkIsDefaultAssistant(): Boolean {
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            if (roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return true
        }
        val current = Settings.Secure.getString(contentResolver, "assistant")
        return current?.contains(packageName) == true
    }

    private fun openAssistantSettings() {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        }
    }

    private fun openAccessibilitySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    private fun addPackToWhatsApp(pack: StickerPack) {
        if (!WhatsAppStickerHelper.isWhatsAppInstalled(this)) {
            Toast.makeText(this, "WhatsApp is not installed on this device", Toast.LENGTH_LONG).show()
            return
        }
        val targetPkg = WhatsAppStickerHelper.getPreferredWhatsAppPackage(this)
        val intent = WhatsAppStickerHelper.createAddPackIntent(pack, targetPkg)
        runCatching {
            addPackLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(this, "Could not launch WhatsApp sticker import", Toast.LENGTH_LONG).show()
        }
    }

    private fun launchOverlayWithImageUri(uri: Uri) {
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(contentResolver, uri)
                    val decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    decoded.copy(Bitmap.Config.ARGB_8888, false)
                }.getOrNull()
            }
            if (bitmap == null) {
                Toast.makeText(this@MainActivity, "Could not read selected image", Toast.LENGTH_SHORT).show()
                return@launch
            }
            CaptureSessionStore.put(
                screenshot = bitmap,
                detectedBoxes = emptyList(),
                source = CaptureSource.GALLERY_TEST
            )
            startActivity(Intent(this@MainActivity, StickerCaptureActivity::class.java))
        }
    }
}
