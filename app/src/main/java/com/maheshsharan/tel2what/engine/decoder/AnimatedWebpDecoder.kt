package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import com.maheshsharan.tel2what.engine.frame.FrameData
import com.maheshsharan.tel2what.engine.frame.FrameNormalizer
import com.maheshsharan.tel2what.engine.frame.buildFrames
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.coroutines.coroutineContext

/** Decodes animated WebP files with libwebp's WebPAnimDecoder (see webp_native_bridge.cpp). */
internal object AnimatedWebpDecoder {

    init {
        System.loadLibrary("native_webp_encoder")
    }

    /** Number of frames, or 0 if the file is not a decodable WebP. */
    fun frameCount(file: File): Int {
        val info = IntArray(3)
        val handle = nativeOpen(file.readBytes(), info)
        if (handle == 0L) return 0
        nativeClose(handle)
        return info[2]
    }

    /**
     * Returns frames already fitted to [targetSize] x [targetSize], so a large animation never
     * holds full-size frames in memory. Delays of 10 ms or less play as 100 ms, like browsers do.
     */
    suspend fun decode(file: File, targetSize: Int, maxDurationMs: Long): List<FrameData> {
        val info = IntArray(3)
        val handle = nativeOpen(file.readBytes(), info)
        if (handle == 0L) return emptyList()
        val canvas = Bitmap.createBitmap(info[0], info[1], Bitmap.Config.ARGB_8888)
        return try {
            buildFrames { frames ->
                var previousEnd = 0
                var total = 0L
                var end = 0
                while (total < maxDurationMs && nativeNextFrame(handle, canvas).also { end = it } >= 0) {
                    coroutineContext.ensureActive()
                    val delay = (end - previousEnd).let { if (it <= 10) DEFAULT_DELAY_MS else it }
                    previousEnd = end
                    frames += FrameData(FrameNormalizer.fittedCopy(canvas, targetSize), delay)
                    total += delay
                }
            }
        } finally {
            nativeClose(handle)
            canvas.recycle()
        }
    }

    private const val DEFAULT_DELAY_MS = 100

    private external fun nativeOpen(data: ByteArray, outInfo: IntArray): Long
    private external fun nativeNextFrame(handle: Long, bitmap: Bitmap): Int
    private external fun nativeClose(handle: Long)
}
