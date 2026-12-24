package com.maheshsharan.tel2what.engine

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

// Real PNG encode/decode needs native graphics; the legacy shadows report fake bounds.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class WhatsAppStickerValidatorTest {

    @Test
    fun `validateOutput fails on missing or empty file`() {
        val config = ConversionConfig()
        val missing = File.createTempFile("missing", ".webp").apply { delete() }
        val result = WhatsAppStickerValidator.validateOutput(missing, isAnimated = false, config = config)
        assertTrue(result is StickerConversionResult.Failed)
    }

    @Test
    fun `validateOutput fails when static sticker exceeds maxStaticSizeBytes`() {
        val config = ConversionConfig(maxStaticSizeBytes = 1024L)
        val tmp = File.createTempFile("oversize", ".webp")
        try {
            FileOutputStream(tmp).use { it.write(ByteArray(2048)) }
            val result = WhatsAppStickerValidator.validateOutput(tmp, isAnimated = false, config = config)
            assertTrue(result is StickerConversionResult.ValidationFailed)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `validateOutput succeeds for 512x512 png within static size limit`() {
        val config = ConversionConfig()
        val tmp = File.createTempFile("valid", ".png")
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        try {
            FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val result = WhatsAppStickerValidator.validateOutput(tmp, isAnimated = false, config = config)
            assertTrue(result is StickerConversionResult.Success)
            val asAnimated = WhatsAppStickerValidator.validateOutput(tmp, isAnimated = true, config = config)
            assertTrue("WhatsApp rejects a pack with a motionless animated sticker", asAnimated is StickerConversionResult.ValidationFailed)
        } finally {
            bmp.recycle()
            tmp.delete()
        }
    }

    @Test
    fun `frameDelays reads every animation frame`() {
        fun chunk(name: String, data: ByteArray) =
            name.toByteArray() + byteArrayOf(data.size.toByte(), 0, 0, 0) + data + ByteArray(data.size % 2)
        // 12 bytes of position and size, a 3-byte delay, flags, then image data of odd length
        fun frame(ms: Int) = chunk("ANMF", ByteArray(12) + byteArrayOf(ms.toByte(), (ms shr 8).toByte(), 0, 0) + ByteArray(5))
        val header = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray() + chunk("VP8X", ByteArray(10)) + chunk("ANIM", ByteArray(6))
        val tmp = File.createTempFile("animated", ".webp")
        try {
            tmp.writeBytes(header + frame(50) + frame(1_000))
            assertEquals(listOf(50, 1_000), WhatsAppStickerValidator.frameDelays(tmp))
            tmp.writeBytes(header)
            assertEquals(emptyList<Int>(), WhatsAppStickerValidator.frameDelays(tmp))
        } finally {
            tmp.delete()
        }
    }
}
