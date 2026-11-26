package com.waeasysticker.app.data

data class StickerItem(
    val fileName: String,
    val emojis: List<String> = listOf("✨"),
    val isPlaceholder: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class StickerPack(
    val identifier: String,
    val name: String,
    val publisher: String = "WA Easy Sticker",
    val trayImageFile: String = "tray_icon.png",
    val imageDataVersion: Int = 1,
    val stickers: List<StickerItem> = emptyList()
) {
    val realStickerCount: Int
        get() = stickers.count { !it.isPlaceholder }

    val canAddMoreRealStickers: Boolean
        get() = stickers.any { it.isPlaceholder } || stickers.size < WhatsAppPackSpec.MAX_STICKERS_PER_PACK
}

object WhatsAppPackSpec {
    const val MIN_STICKERS_PER_PACK = 3
    const val MAX_STICKERS_PER_PACK = 30
    const val STICKER_DIMENSION_PX = 512
    const val MAX_STATIC_STICKER_BYTES = 100 * 1024 // 100 KB
    const val TRAY_ICON_DIMENSION_PX = 96
    const val MAX_TRAY_ICON_BYTES = 50 * 1024 // 50 KB
    const val DEFAULT_PACK_ID = "quick_stickers"
    const val DEFAULT_PACK_NAME = "Quick Stickers"

    private val IDENTIFIER_REGEX = Regex("^[a-zA-Z0-9._-]{1,128}$")

    fun isValidIdentifier(id: String): Boolean = IDENTIFIER_REGEX.matches(id)

    fun sanitizeIdentifier(name: String): String {
        val cleaned = name.lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "_")
            .trim('_')
            .take(64)
        return if (cleaned.isNotEmpty() && isValidIdentifier(cleaned)) cleaned else "pack_${System.currentTimeMillis()}"
    }

    fun isPackReadyForWhatsApp(pack: StickerPack): Boolean {
        return isValidIdentifier(pack.identifier) &&
            pack.name.isNotBlank() &&
            pack.publisher.isNotBlank() &&
            pack.stickers.size in MIN_STICKERS_PER_PACK..MAX_STICKERS_PER_PACK
    }
}
