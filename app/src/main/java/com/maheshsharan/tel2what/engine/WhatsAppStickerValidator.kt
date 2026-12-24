package com.maheshsharan.tel2what.engine

import android.graphics.BitmapFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Last check before a sticker is marked ready: WhatsApp rejects a whole pack when a single file
 * breaks a rule. Same rules as StickerPackValidator in github.com/WhatsApp/stickers.
 */
object WhatsAppStickerValidator {

    private const val MIN_FRAME_MS = 8
    private const val ANMF = 0x464D4E41 // "ANMF", the chunk that holds one animation frame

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
        return frameProblem(frameDelays(file), isAnimated, config)?.let { StickerConversionResult.ValidationFailed(it) }
            ?: StickerConversionResult.Success(file, bounds.outWidth, bounds.outHeight, sizeBytes, isAnimated)
    }

    private fun frameProblem(delays: List<Int>, isAnimated: Boolean, config: ConversionConfig): String? = when {
        !isAnimated -> if (delays.size > 1) "Still sticker has ${delays.size} frames." else null
        delays.size < 2 -> "Animated sticker has a single frame."
        delays.min() < MIN_FRAME_MS -> "Shortest frame is ${delays.min()} ms; the minimum is $MIN_FRAME_MS ms."
        delays.sum() > config.maxDurationMs -> "Sticker runs ${delays.sum()} ms; the limit is ${config.maxDurationMs} ms."
        else -> null
    }

    /** The delay of each animation frame in ms; empty for a still WebP. */
    internal fun frameDelays(file: File): List<Int> {
        val webp = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val delays = mutableListOf<Int>()
        var chunk = 12 // after "RIFF", the file size and "WEBP"
        while (chunk + 24 <= webp.limit()) {
            val size = webp.getInt(chunk + 4)
            if (size < 0 || size > webp.limit()) break
            if (webp.getInt(chunk) == ANMF) delays += webp.getInt(chunk + 20) and 0xFFFFFF
            chunk += 8 + size + (size and 1)
        }
        return delays
    }
}
