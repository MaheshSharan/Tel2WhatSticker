package com.maheshsharan.tel2what.engine.frame

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Decodes a still image (or the first frame of an animated one) no larger than [maxSize] px.
 * ImageDecoder applies EXIF rotation, so camera photos come out upright, and decoding straight
 * to the target size keeps a 50 MP photo from needing hundreds of MB of memory.
 */
object StillImageDecoder {

    fun decode(file: File, maxSize: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // native code needs CPU-readable pixels
            val longest = max(info.size.width, info.size.height)
            if (longest > maxSize) {
                val scale = maxSize.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }
    } catch (e: Exception) {
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sampleSize(file, maxSize) })
    }

    private fun sampleSize(file: File, maxSize: Int): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        return sample
    }
}
