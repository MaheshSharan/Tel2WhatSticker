package com.maheshsharan.tel2what.engine

import android.graphics.Bitmap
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
        } finally {
            bmp.recycle()
            tmp.delete()
        }
    }
}
