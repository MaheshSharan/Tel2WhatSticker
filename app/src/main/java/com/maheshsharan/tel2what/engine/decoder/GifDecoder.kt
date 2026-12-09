package com.maheshsharan.tel2what.engine.decoder

import android.content.Context
import android.graphics.Bitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.gifdecoder.GifHeaderParser
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import com.bumptech.glide.load.resource.gif.GifBitmapProvider
import com.maheshsharan.tel2what.engine.frame.FrameData
import com.maheshsharan.tel2what.engine.frame.FrameNormalizer
import com.maheshsharan.tel2what.engine.frame.buildFrames
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

/** Decodes animated GIFs into timed, sticker-sized frames using Glide's GIF decoder. */
object GifDecoder {

    // Browsers treat 0-10 ms GIF delays as 100 ms; matching that keeps playback speed familiar.
    private const val DEFAULT_DELAY_MS = 100

    /** Returns frames fitted to [targetSize] with their delays, or an empty list if the file is not a readable GIF. */
    suspend fun decode(context: Context, file: File, targetSize: Int, maxDurationMs: Long): List<FrameData> {
        val bytes = file.readBytes()
        val header = GifHeaderParser().setData(bytes).parseHeader()
        if (header.status != StandardGifDecoder.STATUS_OK || header.numFrames <= 0) return emptyList()
        val glide = Glide.get(context)
        val decoder = StandardGifDecoder(GifBitmapProvider(glide.bitmapPool, glide.arrayPool), header, ByteBuffer.wrap(bytes))
        decoder.setDefaultBitmapConfig(Bitmap.Config.ARGB_8888)
        return try {
            buildFrames { frames ->
                var totalMs = 0L
                var carryDelayMs = 0
                var index = 0
                while (index < decoder.frameCount && totalMs < maxDurationMs) {
                    coroutineContext.ensureActive()
                    decoder.advance()
                    val delay = decoder.getDelay(index).let { if (it <= 10) DEFAULT_DELAY_MS else it }
                    val raw = decoder.nextFrame
                    if (raw != null) {
                        frames += FrameData(FrameNormalizer.fittedCopy(raw, targetSize), delay + carryDelayMs)
                        carryDelayMs = 0
                    } else if (frames.isNotEmpty()) {
                        val last = frames.removeAt(frames.lastIndex)
                        frames += last.copy(durationMs = last.durationMs + delay)
                    } else {
                        carryDelayMs += delay
                    }
                    totalMs += delay
                    index++
                }
            }
        } finally {
            decoder.clear()
        }
    }
}
