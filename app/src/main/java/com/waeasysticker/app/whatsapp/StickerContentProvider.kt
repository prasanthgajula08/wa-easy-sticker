package com.waeasysticker.app.whatsapp

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.waeasysticker.app.BuildConfig
import com.waeasysticker.app.WAEasyStickerApp
import com.waeasysticker.app.data.StickerPack
import com.waeasysticker.app.data.StickerPackRepository
import com.waeasysticker.app.data.WhatsAppPackSpec
import java.io.FileNotFoundException

/**
 * Implements WhatsApp's official third-party sticker pack ContentProvider contract.
 *
 * Supported URIs:
 * - content://<authority>/metadata
 * - content://<authority>/metadata/<pack_id>
 * - content://<authority>/stickers/<pack_id>
 * - content://<authority>/stickers_asset/<pack_id>/<file_name>
 */
class StickerContentProvider : ContentProvider() {

    private val uriMatcher = UriMatcher(UriMatcher.NO_MATCH)

    private fun getRepository(): StickerPackRepository {
        val appContext = context?.applicationContext
        return if (appContext is WAEasyStickerApp) {
            appContext.repository
        } else {
            StickerPackRepository(requireNotNull(context)).apply { ensureInitialized() }
        }
    }

    override fun onCreate(): Boolean {
        val authority = BuildConfig.CONTENT_PROVIDER_AUTHORITY
        uriMatcher.addURI(authority, METADATA, METADATA_CODE)
        uriMatcher.addURI(authority, "$METADATA/*", METADATA_CODE_FOR_SINGLE_PACK)
        uriMatcher.addURI(authority, "$STICKERS/*", STICKERS_CODE)
        uriMatcher.addURI(authority, "$STICKERS_ASSET/*/*", STICKERS_ASSET_CODE)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val repo = getRepository()
        return when (uriMatcher.match(uri)) {
            METADATA_CODE -> {
                val packs = repo.getPacksSnapshot().filter { WhatsAppPackSpec.isPackReadyForWhatsApp(it) }
                buildPackMetadataCursor(uri, packs)
            }
            METADATA_CODE_FOR_SINGLE_PACK -> {
                val packId = uri.lastPathSegment ?: return buildPackMetadataCursor(uri, emptyList())
                val pack = repo.getPack(packId)?.takeIf { WhatsAppPackSpec.isPackReadyForWhatsApp(it) }
                buildPackMetadataCursor(uri, listOfNotNull(pack))
            }
            STICKERS_CODE -> {
                val packId = uri.lastPathSegment ?: return buildStickersCursor(uri, null)
                buildStickersCursor(uri, repo.getPack(packId))
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        if (uriMatcher.match(uri) != STICKERS_ASSET_CODE) {
            throw FileNotFoundException("Unsupported asset URI: $uri")
        }
        val segments = uri.pathSegments
        if (segments.size != 3) {
            throw FileNotFoundException("Malformed asset URI: $uri")
        }
        val packId = segments[1]
        val fileName = segments[2]
        val file = getRepository().getStickerFile(packId, fileName)
        if (!file.exists()) {
            throw FileNotFoundException("Sticker asset missing: ${file.name}")
        }
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String {
        val authority = BuildConfig.CONTENT_PROVIDER_AUTHORITY
        return when (uriMatcher.match(uri)) {
            METADATA_CODE -> "vnd.android.cursor.dir/vnd.$authority.$METADATA"
            METADATA_CODE_FOR_SINGLE_PACK -> "vnd.android.cursor.item/vnd.$authority.$METADATA"
            STICKERS_CODE -> "vnd.android.cursor.dir/vnd.$authority.$STICKERS"
            STICKERS_ASSET_CODE -> {
                val fileName = uri.lastPathSegment.orEmpty().lowercase()
                if (fileName.endsWith(".png")) "image/png" else "image/webp"
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only provider")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only provider")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("Read-only provider")

    private fun buildPackMetadataCursor(uri: Uri, packs: List<StickerPack>): Cursor {
        val cursor = MatrixCursor(
            arrayOf(
                STICKER_PACK_IDENTIFIER_IN_QUERY,
                STICKER_PACK_NAME_IN_QUERY,
                STICKER_PACK_PUBLISHER_IN_QUERY,
                STICKER_PACK_ICON_IN_QUERY,
                ANDROID_APP_DOWNLOAD_LINK_IN_QUERY,
                IOS_APP_DOWNLOAD_LINK_IN_QUERY,
                PUBLISHER_EMAIL,
                PUBLISHER_WEBSITE,
                PRIVACY_POLICY_WEBSITE,
                LICENSE_AGREEMENT_WEBSITE,
                IMAGE_DATA_VERSION,
                AVOID_CACHE,
                ANIMATED_STICKER_PACK
            )
        )
        packs.forEach { pack ->
            cursor.newRow()
                .add(pack.identifier)
                .add(pack.name)
                .add(pack.publisher)
                .add(pack.trayImageFile)
                .add("")
                .add("")
                .add("")
                .add("")
                .add("")
                .add("")
                .add(pack.imageDataVersion.toString())
                .add(0)
                .add(0)
        }
        cursor.setNotificationUri(context?.contentResolver, uri)
        return cursor
    }

    private fun buildStickersCursor(uri: Uri, pack: StickerPack?): Cursor {
        val cursor = MatrixCursor(
            arrayOf(
                STICKER_FILE_NAME_IN_QUERY,
                STICKER_FILE_EMOJI_IN_QUERY
            )
        )
        pack?.stickers?.forEach { sticker ->
            cursor.newRow()
                .add(sticker.fileName)
                .add(sticker.emojis.joinToString(","))
        }
        cursor.setNotificationUri(context?.contentResolver, uri)
        return cursor
    }

    companion object {
        const val STICKER_PACK_IDENTIFIER_IN_QUERY = "sticker_pack_identifier"
        const val STICKER_PACK_NAME_IN_QUERY = "sticker_pack_name"
        const val STICKER_PACK_PUBLISHER_IN_QUERY = "sticker_pack_publisher"
        const val STICKER_PACK_ICON_IN_QUERY = "sticker_pack_icon"
        const val ANDROID_APP_DOWNLOAD_LINK_IN_QUERY = "android_play_store_link"
        const val IOS_APP_DOWNLOAD_LINK_IN_QUERY = "ios_app_store_link"
        const val PUBLISHER_EMAIL = "sticker_pack_publisher_email"
        const val PUBLISHER_WEBSITE = "sticker_pack_publisher_website"
        const val PRIVACY_POLICY_WEBSITE = "sticker_pack_privacy_policy_website"
        const val LICENSE_AGREEMENT_WEBSITE = "sticker_pack_license_agreement_website"
        const val IMAGE_DATA_VERSION = "image_data_version"
        const val AVOID_CACHE = "whatsapp_will_not_cache_stickers"
        const val ANIMATED_STICKER_PACK = "animated_sticker_pack"

        const val STICKER_FILE_NAME_IN_QUERY = "sticker_file_name"
        const val STICKER_FILE_EMOJI_IN_QUERY = "sticker_emoji"

        const val METADATA = "metadata"
        const val STICKERS = "stickers"
        const val STICKERS_ASSET = "stickers_asset"

        private const val METADATA_CODE = 1
        private const val METADATA_CODE_FOR_SINGLE_PACK = 2
        private const val STICKERS_CODE = 3
        private const val STICKERS_ASSET_CODE = 4
    }
}
