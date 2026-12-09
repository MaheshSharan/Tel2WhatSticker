package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieDrawable
import com.maheshsharan.tel2what.engine.frame.FrameData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.yield

/** Renders a Lottie (TGS) animation into transparent, timed frames. */
object FrameExtractor {

    /**
     * Samples the animation at [targetFps] in real time. Animations longer than [maxDurationMs]
     * are cut, not sped up; frame durations add up exactly to the rendered length.
     */
    suspend fun extractFromLottie(
        composition: LottieComposition,
        targetWidth: Int,
        targetHeight: Int,
        targetFps: Int,
        maxDurationMs: Long
    ): List<FrameData> {
        val nativeMs = composition.duration.toDouble().coerceAtLeast(1.0)
        val lengthMs = minOf(nativeMs, maxDurationMs.toDouble())
        // At least 2 frames: WhatsApp rejects one-frame animated stickers.
        val frameCount = Math.round(lengthMs * targetFps / 1000.0).toInt().coerceAtLeast(2)
        val drawable = LottieDrawable().apply {
            this.composition = composition
            setBounds(0, 0, targetWidth, targetHeight)
        }
        val frames = ArrayList<FrameData>(frameCount)
        try {
            var previousEnd = 0
            for (i in 0 until frameCount) {
                yield() // stop promptly when the conversion is cancelled
                // i / frameCount (never 1.0): the last frame must not repeat the first, or loops stutter.
                drawable.progress = ((i * lengthMs / frameCount) / nativeMs).toFloat()
                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                drawable.draw(Canvas(bitmap))
                val end = Math.round((i + 1) * lengthMs / frameCount).toInt()
                frames += FrameData(bitmap, end - previousEnd)
                previousEnd = end
            }
            return frames
        } catch (e: CancellationException) {
            frames.forEach { it.bitmap.recycle() }
            throw e
        } catch (e: Exception) {
            Log.w("Tel2What:Lottie", "Rendering failed", e)
            frames.forEach { it.bitmap.recycle() }
            return emptyList()
        }
    }
}
