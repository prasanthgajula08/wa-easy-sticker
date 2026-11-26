package com.waeasysticker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppPackSpecTest {

    @Test
    fun sanitizeIdentifier_createsValidWhatsAppPackId() {
        assertEquals("my_funny_memes", WhatsAppPackSpec.sanitizeIdentifier("My Funny Memes!!"))
        assertTrue(WhatsAppPackSpec.isValidIdentifier(WhatsAppPackSpec.sanitizeIdentifier("🔥🚀")))
    }

    @Test
    fun isPackReadyForWhatsApp_enforcesMinAndMaxStickerBounds() {
        val twoStickers = StickerPack(
            identifier = "pack_a",
            name = "Pack A",
            stickers = listOf(StickerItem("1.webp"), StickerItem("2.webp"))
        )
        assertFalse(WhatsAppPackSpec.isPackReadyForWhatsApp(twoStickers))

        val threeStickers = twoStickers.copy(
            stickers = twoStickers.stickers + StickerItem("3.webp")
        )
        assertTrue(WhatsAppPackSpec.isPackReadyForWhatsApp(threeStickers))

        val thirtyOneStickers = twoStickers.copy(
            stickers = (1..31).map { StickerItem("$it.webp") }
        )
        assertFalse(WhatsAppPackSpec.isPackReadyForWhatsApp(thirtyOneStickers))
    }
}
