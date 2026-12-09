package com.maheshsharan.tel2what.engine

import android.graphics.BitmapFactory
import java.io.File

/**
 * Last check before a sticker is marked ready: WhatsApp silently rejects a whole pack when a
 * single file is over the size limit or not exactly 512x512. Frame timing and the 10 s cap are
 * guaranteed by the encoder pipeline, which builds the timeline itself.
 */
object WhatsAppStickerValidator {

    fun validateOutput(file: File, isAnimated: Boolean, config: ConversionConfig): StickerConversionResult {
        if (!file.exists() || file.length() == 0L) {
            return StickerConversionResult.Failed("Output file does not exist or is empty.")
        }
        val sizeBytes = file.length()
        val limit = if (isAnimated) config.maxAnimatedSizeBytes else config.maxStaticSizeBytes
        if (sizeBytes > limit) {
            return StickerConversionResult.ValidationFailed("Sticker is ${sizeBytes / 1024} KB; the limit is ${limit / 1024} KB.")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth != config.targetWidth || bounds.outHeight != config.targetHeight) {
            return StickerConversionResult.ValidationFailed(
                "Sticker is ${bounds.outWidth}x${bounds.outHeight}; it must be ${config.targetWidth}x${config.targetHeight}."
            )
        }
        return StickerConversionResult.Success(file, bounds.outWidth, bounds.outHeight, sizeBytes, isAnimated)
    }
}
