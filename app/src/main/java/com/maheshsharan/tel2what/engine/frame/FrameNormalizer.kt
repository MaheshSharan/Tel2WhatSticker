package com.maheshsharan.tel2what.engine.frame

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Fits any image into WhatsApp's exact sticker size, centred on a transparent canvas. */
object FrameNormalizer {

    private val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /**
     * Returns [source] fitted into [targetWidth] x [targetHeight] with its aspect ratio kept.
     * Returns [source] itself when it already has that size. Otherwise [source] is recycled
     * when [recycleOriginal] is true.
     */
    fun normalizeToSubCanvas(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        recycleOriginal: Boolean = true
    ): Bitmap {
        if (source.width == targetWidth && source.height == targetHeight) return source
        val scale = minOf(targetWidth.toFloat() / source.width, targetHeight.toFloat() / source.height)
        // At least 1 px, so extreme panoramas still produce a valid (thin) sticker.
        val width = (source.width * scale).coerceAtLeast(1f)
        val height = (source.height * scale).coerceAtLeast(1f)
        val left = (targetWidth - width) / 2f
        val top = (targetHeight - height) / 2f
        val result = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        Canvas(result).drawBitmap(source, null, RectF(left, top, left + width, top + height), filterPaint)
        if (recycleOriginal) source.recycle()
        return result
    }

    /** A new [size] x [size] bitmap holding [source] fitted and centred; [source] is left untouched. */
    fun fittedCopy(source: Bitmap, size: Int): Bitmap {
        val fitted = normalizeToSubCanvas(source, size, size, recycleOriginal = false)
        return if (fitted === source) source.copy(Bitmap.Config.ARGB_8888, false) else fitted
    }
}
