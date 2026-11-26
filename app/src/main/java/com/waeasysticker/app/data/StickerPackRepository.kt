package com.waeasysticker.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import com.waeasysticker.app.BuildConfig
import com.waeasysticker.app.processing.StickerBitmapProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Local file-backed repository for sticker packs served by [com.waeasysticker.app.whatsapp.StickerContentProvider].
 *
 * Guarantees every pack has at least 3 stickers (padding with minimal starter stickers until
 * replaced by the user's captures) so WhatsApp accepts the pack on the very first capture.
 */
class StickerPackRepository(private val context: Context) {

    private val rootDir: File = File(context.filesDir, "sticker_packs")
    private val metadataFile: File = File(rootDir, "packs_metadata.json")
    private val lock = Any()

    private val _packs = MutableStateFlow<List<StickerPack>>(emptyList())
    val packs: StateFlow<List<StickerPack>> = _packs.asStateFlow()

    fun ensureInitialized() {
        synchronized(lock) {
            if (!rootDir.exists()) rootDir.mkdirs()
            val loaded = readPacksFromDisk()
            if (loaded.isEmpty()) {
                val defaultPack = createPackLocked(
                    identifier = WhatsAppPackSpec.DEFAULT_PACK_ID,
                    name = WhatsAppPackSpec.DEFAULT_PACK_NAME,
                    publisher = "WA Easy Sticker"
                )
                savePacksLocked(listOf(defaultPack))
            } else {
                // Ensure files exist for all loaded packs
                loaded.forEach { pack ->
                    ensureTrayIconExists(pack)
                }
                _packs.value = loaded
            }
        }
    }

    fun getPacksSnapshot(): List<StickerPack> {
        synchronized(lock) {
            if (_packs.value.isEmpty()) ensureInitialized()
            return _packs.value
        }
    }

    fun getPack(identifier: String): StickerPack? {
        return getPacksSnapshot().firstOrNull { it.identifier == identifier }
    }

    fun getStickerFile(packIdentifier: String, fileName: String): File {
        val safePack = File(rootDir, packIdentifier).canonicalFile
        val candidate = File(safePack, fileName).canonicalFile
        require(candidate.path.startsWith(safePack.path)) { "Invalid sticker asset path" }
        return candidate
    }

    fun createPack(name: String, publisher: String = "WA Easy Sticker"): StickerPack {
        synchronized(lock) {
            val current = getPacksSnapshot().toMutableList()
            var baseId = WhatsAppPackSpec.sanitizeIdentifier(name)
            var candidateId = baseId
            var suffix = 2
            while (current.any { it.identifier == candidateId }) {
                candidateId = "${baseId}_$suffix"
                suffix++
            }
            val newPack = createPackLocked(
                identifier = candidateId,
                name = name.trim().ifEmpty { "My Stickers" },
                publisher = publisher.trim().ifEmpty { "WA Easy Sticker" }
            )
            current.add(newPack)
            savePacksLocked(current)
            notifyProviderChanged(newPack.identifier)
            return newPack
        }
    }

    fun deletePack(packIdentifier: String): Boolean {
        if (packIdentifier == WhatsAppPackSpec.DEFAULT_PACK_ID) return false
        synchronized(lock) {
            val current = getPacksSnapshot().toMutableList()
            val removed = current.removeAll { it.identifier == packIdentifier }
            if (removed) {
                File(rootDir, packIdentifier).deleteRecursively()
                savePacksLocked(current)
                notifyProviderChanged(packIdentifier)
            }
            return removed
        }
    }

    /**
     * Adds a processed 512x512 WebP sticker (already encoded to <= 100KB) into the requested pack.
     * If the pack is full (30 real stickers), automatically creates a rollover pack so saving never fails.
     * Returns the target [StickerPack] that received the sticker.
     */
    fun addStickerToPack(
        preferredPackId: String,
        webpBytes: ByteArray,
        previewBitmapForTray: Bitmap?,
        emojis: List<String> = listOf("✨")
    ): Pair<StickerPack, StickerItem> {
        synchronized(lock) {
            val current = getPacksSnapshot().toMutableList()
            var targetIndex = current.indexOfFirst { it.identifier == preferredPackId }
            if (targetIndex < 0) {
                targetIndex = current.indexOfFirst { it.identifier == WhatsAppPackSpec.DEFAULT_PACK_ID }
            }
            if (targetIndex < 0) {
                val fallback = createPackLocked(
                    WhatsAppPackSpec.DEFAULT_PACK_ID,
                    WhatsAppPackSpec.DEFAULT_PACK_NAME,
                    "WA Easy Sticker"
                )
                current.add(0, fallback)
                targetIndex = 0
            }

            var targetPack = current[targetIndex]
            if (!targetPack.canAddMoreRealStickers) {
                // Roll over to a new numbered pack
                var num = 2
                while (current.any { it.identifier == "${targetPack.identifier}_$num" }) {
                    num++
                }
                val nextPack = createPackLocked(
                    identifier = "${targetPack.identifier}_$num",
                    name = "${targetPack.name} #$num",
                    publisher = targetPack.publisher
                )
                current.add(nextPack)
                targetPack = nextPack
                targetIndex = current.lastIndex
            }

            val packDir = File(rootDir, targetPack.identifier).apply { mkdirs() }
            val fileName = "sticker_${System.currentTimeMillis()}.webp"
            val stickerFile = File(packDir, fileName)
            FileOutputStream(stickerFile).use { it.write(webpBytes) }

            val newItem = StickerItem(
                fileName = fileName,
                emojis = emojis.take(3).ifEmpty { listOf("✨") },
                isPlaceholder = false,
                createdAt = System.currentTimeMillis()
            )

            val updatedStickers = targetPack.stickers.toMutableList()
            val placeholderIdx = updatedStickers.indexOfLast { it.isPlaceholder }
            if (placeholderIdx >= 0) {
                val oldPlaceholder = updatedStickers.removeAt(placeholderIdx)
                File(packDir, oldPlaceholder.fileName).delete()
                // Put newest real sticker at the front so it's easy to find in WhatsApp!
                updatedStickers.add(0, newItem)
            } else {
                updatedStickers.add(0, newItem)
            }

            // Update tray icon with the user's latest sticker if this is their first real sticker
            if (targetPack.realStickerCount == 0 && previewBitmapForTray != null) {
                writeTrayIconBitmap(File(packDir, targetPack.trayImageFile), previewBitmapForTray)
            }

            val updatedPack = targetPack.copy(
                imageDataVersion = targetPack.imageDataVersion + 1,
                stickers = updatedStickers
            )
            current[targetIndex] = updatedPack
            savePacksLocked(current)
            notifyProviderChanged(updatedPack.identifier)
            return updatedPack to newItem
        }
    }

    fun deleteSticker(packIdentifier: String, fileName: String): Boolean {
        synchronized(lock) {
            val current = getPacksSnapshot().toMutableList()
            val packIdx = current.indexOfFirst { it.identifier == packIdentifier }
            if (packIdx < 0) return false
            val pack = current[packIdx]
            val updatedStickers = pack.stickers.toMutableList()
            val removed = updatedStickers.removeAll { it.fileName == fileName }
            if (!removed) return false

            val packDir = File(rootDir, packIdentifier)
            File(packDir, fileName).delete()

            // Maintain WhatsApp's >=3 sticker minimum by replenishing a placeholder if needed
            while (updatedStickers.size < WhatsAppPackSpec.MIN_STICKERS_PER_PACK) {
                val idx = updatedStickers.size + 1
                val placeholderName = "starter_${System.currentTimeMillis()}_$idx.webp"
                writeStarterSticker(File(packDir, placeholderName), idx)
                updatedStickers.add(
                    StickerItem(
                        fileName = placeholderName,
                        emojis = listOf("✨"),
                        isPlaceholder = true
                    )
                )
            }

            current[packIdx] = pack.copy(
                imageDataVersion = pack.imageDataVersion + 1,
                stickers = updatedStickers
            )
            savePacksLocked(current)
            notifyProviderChanged(packIdentifier)
            return true
        }
    }

    private fun createPackLocked(identifier: String, name: String, publisher: String): StickerPack {
        val packDir = File(rootDir, identifier).apply { mkdirs() }
        val trayFile = File(packDir, "tray_icon.png")
        writeDefaultTrayIcon(trayFile)

        val starters = (1..WhatsAppPackSpec.MIN_STICKERS_PER_PACK).map { i ->
            val fileName = "starter_$i.webp"
            writeStarterSticker(File(packDir, fileName), i)
            StickerItem(
                fileName = fileName,
                emojis = listOf(when (i) { 1 -> "👋"; 2 -> "🔥"; else -> "✨" }),
                isPlaceholder = true
            )
        }

        return StickerPack(
            identifier = identifier,
            name = name,
            publisher = publisher,
            trayImageFile = "tray_icon.png",
            imageDataVersion = 1,
            stickers = starters
        )
    }

    private fun ensureTrayIconExists(pack: StickerPack) {
        val packDir = File(rootDir, pack.identifier).apply { mkdirs() }
        val trayFile = File(packDir, pack.trayImageFile)
        if (!trayFile.exists()) {
            writeDefaultTrayIcon(trayFile)
        }
    }

    private fun writeTrayIconBitmap(dest: File, source: Bitmap) {
        val tray = StickerBitmapProcessor.createTrayIconBitmap(source)
        FileOutputStream(dest).use { out ->
            tray.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        tray.recycle()
    }

    private fun writeDefaultTrayIcon(dest: File) {
        val size = WhatsAppPackSpec.TRAY_ICON_DIMENSION_PX
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.parseColor("#128C7E")
        canvas.drawRoundRect(RectF(6f, 6f, size - 6f, size - 6f), 24f, 24f, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 42f
        paint.typeface = Typeface.DEFAULT_BOLD
        val yPos = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText("WA", size / 2f, yPos, paint)
        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    private fun writeStarterSticker(dest: File, index: Int) {
        val size = WhatsAppPackSpec.STICKER_DIMENSION_PX
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgColors = listOf("#128C7E", "#25D366", "#075E54")
        val labels = listOf("HI!", "NICE!", "COOL!")
        val bgColor = Color.parseColor(bgColors[(index - 1) % bgColors.size])
        val label = labels[(index - 1) % labels.size]

        // White sticker border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(48f, 128f, size - 48f, size - 128f), 72f, 72f, borderPaint)

        // Inner pill
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(68f, 148f, size - 68f, size - 148f), 56f, 56f, fillPaint)

        // Text
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 96f
            typeface = Typeface.DEFAULT_BOLD
        }
        val yPos = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, size / 2f, yPos, textPaint)

        val bytes = StickerBitmapProcessor.encodeStickerWebP(bmp)
        FileOutputStream(dest).use { it.write(bytes) }
        bmp.recycle()
    }

    private fun readPacksFromDisk(): List<StickerPack> {
        if (!metadataFile.exists()) return emptyList()
        return try {
            val root = JSONObject(metadataFile.readText())
            val array = root.optJSONArray("packs") ?: return emptyList()
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val stickersArray = obj.optJSONArray("stickers") ?: JSONArray()
                    val stickers = buildList {
                        for (j in 0 until stickersArray.length()) {
                            val sObj = stickersArray.getJSONObject(j)
                            val emojisArr = sObj.optJSONArray("emojis") ?: JSONArray()
                            val emojis = buildList {
                                for (k in 0 until emojisArr.length()) {
                                    add(emojisArr.getString(k))
                                }
                            }
                            add(
                                StickerItem(
                                    fileName = sObj.getString("fileName"),
                                    emojis = emojis.ifEmpty { listOf("✨") },
                                    isPlaceholder = sObj.optBoolean("isPlaceholder", false),
                                    createdAt = sObj.optLong("createdAt", 0L)
                                )
                            )
                        }
                    }
                    add(
                        StickerPack(
                            identifier = obj.getString("identifier"),
                            name = obj.getString("name"),
                            publisher = obj.optString("publisher", "WA Easy Sticker"),
                            trayImageFile = obj.optString("trayImageFile", "tray_icon.png"),
                            imageDataVersion = obj.optInt("imageDataVersion", 1),
                            stickers = stickers
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePacksLocked(packs: List<StickerPack>) {
        val root = JSONObject()
        val array = JSONArray()
        packs.forEach { pack ->
            val pObj = JSONObject().apply {
                put("identifier", pack.identifier)
                put("name", pack.name)
                put("publisher", pack.publisher)
                put("trayImageFile", pack.trayImageFile)
                put("imageDataVersion", pack.imageDataVersion)
                val sArr = JSONArray()
                pack.stickers.forEach { sticker ->
                    sArr.put(
                        JSONObject().apply {
                            put("fileName", sticker.fileName)
                            put("isPlaceholder", sticker.isPlaceholder)
                            put("createdAt", sticker.createdAt)
                            val eArr = JSONArray()
                            sticker.emojis.forEach { eArr.put(it) }
                            put("emojis", eArr)
                        }
                    )
                }
                put("stickers", sArr)
            }
            array.put(pObj)
        }
        root.put("packs", array)
        metadataFile.writeText(root.toString(2))
        _packs.value = packs
    }

    private fun notifyProviderChanged(packIdentifier: String) {
        val authority = BuildConfig.CONTENT_PROVIDER_AUTHORITY
        context.contentResolver.notifyChange(
            Uri.parse("content://$authority/metadata"),
            null
        )
        context.contentResolver.notifyChange(
            Uri.parse("content://$authority/metadata/$packIdentifier"),
            null
        )
        context.contentResolver.notifyChange(
            Uri.parse("content://$authority/stickers/$packIdentifier"),
            null
        )
    }
}
