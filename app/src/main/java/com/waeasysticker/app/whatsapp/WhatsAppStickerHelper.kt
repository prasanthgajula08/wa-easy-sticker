package com.waeasysticker.app.whatsapp

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.waeasysticker.app.BuildConfig
import com.waeasysticker.app.data.StickerPack

object WhatsAppStickerHelper {

    const val CONSUMER_WHATSAPP_PACKAGE = "com.whatsapp"
    const val SMB_WHATSAPP_PACKAGE = "com.whatsapp.w4b"

    private const val ACTION_ENABLE_STICKER_PACK = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    private const val EXTRA_STICKER_PACK_ID = "sticker_pack_id"
    private const val EXTRA_STICKER_PACK_AUTHORITY = "sticker_pack_authority"
    private const val EXTRA_STICKER_PACK_NAME = "sticker_pack_name"

    private const val WHITELIST_PROVIDER_SUFFIX = ".provider.sticker_whitelist_check"
    private const val QUERY_PATH = "is_whitelisted"
    private const val QUERY_RESULT_COLUMN = "result"

    fun isWhatsAppInstalled(context: Context): Boolean {
        return isPackageInstalled(context, CONSUMER_WHATSAPP_PACKAGE) ||
            isPackageInstalled(context, SMB_WHATSAPP_PACKAGE)
    }

    fun getPreferredWhatsAppPackage(context: Context): String? {
        return when {
            isPackageInstalled(context, CONSUMER_WHATSAPP_PACKAGE) -> CONSUMER_WHATSAPP_PACKAGE
            isPackageInstalled(context, SMB_WHATSAPP_PACKAGE) -> SMB_WHATSAPP_PACKAGE
            else -> null
        }
    }

    fun isPackAddedInWhatsApp(context: Context, packIdentifier: String): Boolean {
        return isPackWhitelistedInApp(context, CONSUMER_WHATSAPP_PACKAGE, packIdentifier) ||
            isPackWhitelistedInApp(context, SMB_WHATSAPP_PACKAGE, packIdentifier)
    }

    fun createAddPackIntent(pack: StickerPack, targetPackage: String? = null): Intent {
        return Intent(ACTION_ENABLE_STICKER_PACK).apply {
            putExtra(EXTRA_STICKER_PACK_ID, pack.identifier)
            putExtra(EXTRA_STICKER_PACK_AUTHORITY, BuildConfig.CONTENT_PROVIDER_AUTHORITY)
            putExtra(EXTRA_STICKER_PACK_NAME, pack.name)
            if (targetPackage != null) {
                setPackage(targetPackage)
            }
        }
    }

    fun launchWhatsApp(context: Context): Boolean {
        val pkg = getPreferredWhatsAppPackage(context) ?: return false
        val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return true
    }

    private fun isPackWhitelistedInApp(
        context: Context,
        whatsappPackage: String,
        packIdentifier: String
    ): Boolean {
        if (!isPackageInstalled(context, whatsappPackage)) return false
        val providerAuthority = "$whatsappPackage$WHITELIST_PROVIDER_SUFFIX"
        val queryUri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_CONTENT)
            .authority(providerAuthority)
            .appendPath(QUERY_PATH)
            .appendQueryParameter("authority", BuildConfig.CONTENT_PROVIDER_AUTHORITY)
            .appendQueryParameter("identifier", packIdentifier)
            .build()

        return try {
            context.contentResolver.query(queryUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val colIdx = cursor.getColumnIndex(QUERY_RESULT_COLUMN)
                    if (colIdx >= 0) cursor.getInt(colIdx) == 1 else false
                } else {
                    false
                }
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
