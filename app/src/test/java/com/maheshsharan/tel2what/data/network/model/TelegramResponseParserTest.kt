package com.maheshsharan.tel2what.data.network.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TelegramResponseParserTest {

    @Test
    fun `parseStickerSet returns null emoji when missing or json null`() {
        val json = """
            {
              "ok": true,
              "result": {
                "name": "test_pack",
                "title": "Test Pack",
                "sticker_type": "regular",
                "stickers": [
                  {
                    "file_id": "f1",
                    "file_unique_id": "u1",
                    "is_animated": true,
                    "is_video": false,
                    "emoji": null
                  },
                  {
                    "file_id": "f2",
                    "file_unique_id": "u2",
                    "is_animated": false,
                    "is_video": false,
                    "emoji": "🔥"
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = TelegramResponseParser.parseStickerSet(json)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.stickers.size)
        assertNull(parsed.stickers[0].emoji)
        assertEquals("🔥", parsed.stickers[1].emoji)
    }

    @Test
    fun `parseFilePath returns null when file_path is empty`() {
        val json = """{"ok": true, "result": {"file_path": ""}}"""
        assertNull(TelegramResponseParser.parseFilePath(json))
    }

    @Test
    fun `parseFilePath returns valid path`() {
        val json = """{"ok": true, "result": {"file_path": "stickers/file_1.tgs"}}"""
        assertEquals("stickers/file_1.tgs", TelegramResponseParser.parseFilePath(json))
    }
}
