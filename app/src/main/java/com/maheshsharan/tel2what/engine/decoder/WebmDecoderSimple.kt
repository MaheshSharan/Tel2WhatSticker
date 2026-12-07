package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.maheshsharan.tel2what.engine.frame.FrameData
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.min

/**
 * Decodes Telegram WEBM (video) sticker files to bitmap frames.
 *
 * Uses Android's hardware-accelerated MediaCodec for VP8/VP9 video decoding.
 * The decoder:
 * 1. Extracts video stream via MediaExtractor
 * 2. Decodes frames using MediaCodec (ByteBuffer output mode)
 * 3. Converts YUV color space to RGB bitmaps
 * 4. Samples frames at target FPS to reduce frame count
 *
 * This avoids Surface rendering to prevent YUV/RGBA format mismatch issues.
 * The resulting bitmaps are ready for WebP encoding.
 *
 * @see FrameData for frame + duration representation
 */
object WebmDecoderSimple {
    private const val TAG = "Tel2What:WebmDecoder"

    suspend fun decode(
        webmFile: File,
        targetFps: Int,
        maxDurationMs: Long
    ): List<FrameData> = withContext(Dispatchers.IO) {
        Log.i(TAG, "WebmDecoder: Starting decode of ${webmFile.name}")
        Log.i(TAG, "WebmDecoder: File exists=${webmFile.exists()}, size=${webmFile.length()} bytes")
        Log.i(TAG, "WebmDecoder: Target FPS=$targetFps, maxDuration=${maxDurationMs}ms")
        
        if (!webmFile.exists()) {
            Log.e(TAG, "WebmDecoder: ERROR - WEBM file does not exist!")
            return@withContext emptyList()
        }
        
        if (webmFile.length() == 0L) {
            Log.e(TAG, "WebmDecoder: ERROR - WEBM file is empty!")
            return@withContext emptyList()
        }
        
        val frames = mutableListOf<FrameData>()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        
        try {
            Log.i(TAG, "WebmDecoder: Setting data source")
            extractor.setDataSource(webmFile.absolutePath)
            
            Log.i(TAG, "WebmDecoder: Selecting video track, total tracks=${extractor.trackCount}")
            val trackIndex = selectVideoTrack(extractor)
            if (trackIndex < 0) {
                Log.e(TAG, "WebmDecoder: ERROR - No video track found")
                return@withContext emptyList()
            }
            
            Log.i(TAG, "WebmDecoder: Video track found at index $trackIndex")
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val containerMime = format.getString(MediaFormat.KEY_MIME)
            
            if (containerMime == null) {
                Log.e(TAG, "WebmDecoder: ERROR - MIME type is null!")
                return@withContext emptyList()
            }
            
            Log.i(TAG, "WebmDecoder: Container MIME: $containerMime")
            
            val codecMime = if (containerMime == "video/webm") {
                "video/x-vnd.on2.vp9"
            } else {
                containerMime
            }
            
            Log.i(TAG, "WebmDecoder: Using codec MIME: $codecMime for decoder")
            
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                maxDurationMs * 1000L
            }
            val finalDurationUs = min(durationUs, maxDurationMs * 1000L)
            
            val frameDelayMs = 1000 / targetFps
            val frameDelayUs = (frameDelayMs * 1000).toLong()
            
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)

            Log.i(TAG, "WebmDecoder: Video dimensions: ${width}x${height}")
            Log.i(TAG, "WebmDecoder: Video duration: ${durationUs}us (${durationUs/1000}ms)")
            
            Log.i(TAG, "WebmDecoder: Creating MediaCodec decoder for $codecMime")
            codec = try {
                MediaCodec.createDecoderByType(codecMime)
            } catch (e: Exception) {
                Log.e(TAG, "WebmDecoder: Failed to create decoder for $codecMime, trying VP8 fallback", e)
                try {
                    MediaCodec.createDecoderByType("video/x-vnd.on2.vp8").also {
                        Log.i(TAG, "WebmDecoder: Successfully created VP8 decoder as fallback")
                    }
                } catch (e2: Exception) {
                    Log.e(TAG, "WebmDecoder: VP8 fallback also failed", e2)
                    return@withContext emptyList()
                }
            }
            
            val mediaCodec = codec!!
            
            // Configure WITHOUT surface - decode to ByteBuffer
            mediaCodec.configure(format, null, null, 0)
            mediaCodec.start()
            Log.i(TAG, "WebmDecoder: MediaCodec started (ByteBuffer mode)")

            val info = MediaCodec.BufferInfo()
            var isEOS = false
            var outputEOS = false
            var nextTargetTimeUs = 0L
            var lastPresentationTimeUs = 0L

            Log.i(TAG, "WebmDecoder: Starting decode loop")

            while (!outputEOS) {
                yield()

                if (!isEOS) {
                    val inIndex = mediaCodec.dequeueInputBuffer(10000)
                    if (inIndex >= 0) {
                        val buffer = mediaCodec.getInputBuffer(inIndex)
                        val sampleSize = extractor.readSampleData(buffer!!, 0)
                        if (sampleSize < 0) {
                            Log.d(TAG, "Input EOS reached")
                            mediaCodec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            isEOS = true
                        } else {
                            val presentationTimeUs = extractor.sampleTime
                            if (presentationTimeUs > finalDurationUs) {
                                Log.d(TAG, "Duration cap reached at ${presentationTimeUs}us")
                                mediaCodec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                isEOS = true
                            } else {
                                mediaCodec.queueInputBuffer(inIndex, 0, sampleSize, presentationTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = mediaCodec.dequeueOutputBuffer(info, 10000)
                if (outIndex >= 0) {
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        Log.d(TAG, "Output EOS reached")
                        outputEOS = true
                    }

                    val doCapture = info.presentationTimeUs >= nextTargetTimeUs && info.presentationTimeUs <= finalDurationUs
                    
                    if (doCapture && info.size > 0) {
                        val image = try { mediaCodec.getOutputImage(outIndex) } catch (_: Exception) { null }
                        val bitmap = if (image != null) {
                            try {
                                yuvImageToArgbBitmap(image)
                            } finally {
                                image.close()
                            }
                        } else {
                            val outputBuffer = mediaCodec.getOutputBuffer(outIndex)
                            if (outputBuffer != null) {
                                val outFormat = mediaCodec.outputFormat
                                val stride = if (outFormat.containsKey(MediaFormat.KEY_STRIDE)) outFormat.getInteger(MediaFormat.KEY_STRIDE) else width
                                val sliceHeight = if (outFormat.containsKey(MediaFormat.KEY_SLICE_HEIGHT)) outFormat.getInteger(MediaFormat.KEY_SLICE_HEIGHT) else height
                                yuvBufferToArgbBitmap(outputBuffer, width, height, stride, sliceHeight, info)
                            } else null
                        }

                        if (bitmap != null) {
                            val duration = if (frames.isEmpty()) {
                                frameDelayMs
                            } else {
                                ((info.presentationTimeUs - lastPresentationTimeUs) / 1000).toInt().coerceAtLeast(8)
                            }
                            frames.add(FrameData(bitmap, duration))
                            lastPresentationTimeUs = info.presentationTimeUs
                        }

                        while (nextTargetTimeUs <= info.presentationTimeUs) {
                            nextTargetTimeUs += frameDelayUs
                        }
                    }
                    
                    mediaCodec.releaseOutputBuffer(outIndex, false)
                }
            }

            Log.i(TAG, "WebmDecoder: SUCCESS - Generated ${frames.size} frames")
            Log.i(TAG, "WebmDecoder: Total duration: ${frames.sumOf { it.durationMs }}ms")
        } catch (e: kotlinx.coroutines.CancellationException) {
            frames.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
            frames.clear()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "WebmDecoder: CATASTROPHIC FAILURE - ${e.message}", e)
            frames.forEach { it.bitmap.recycle() }
            frames.clear()
        } finally {
            try { codec?.stop(); codec?.release() } catch (e: Exception) {}
            try { extractor.release() } catch (e: Exception) {}
        }
        return@withContext frames
    }

    private fun selectVideoTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("video/")) {
                return i
            }
        }
        return -1
    }

    private fun yuvImageToArgbBitmap(image: android.media.Image): Bitmap? {
        return try {
            val width = image.width
            val height = image.height
            val planes = image.planes
            val yPlane = planes[0]
            val uPlane = planes[1]
            val vPlane = planes[2]

            val yBuffer = yPlane.buffer
            val uBuffer = uPlane.buffer
            val vBuffer = vPlane.buffer

            val yRowStride = yPlane.rowStride
            val yPixelStride = yPlane.pixelStride
            val uvRowStride = uPlane.rowStride
            val uvPixelStride = uPlane.pixelStride

            val argb = IntArray(width * height)
            for (y in 0 until height) {
                val yRowOffset = y * yRowStride
                val uvRowOffset = (y shr 1) * uvRowStride
                val outRowOffset = y * width
                for (x in 0 until width) {
                    val yVal = (yBuffer.get(yRowOffset + x * yPixelStride).toInt() and 0xFF) - 16
                    val uvCol = (x shr 1) * uvPixelStride
                    val uVal = (uBuffer.get(uvRowOffset + uvCol).toInt() and 0xFF) - 128
                    val vVal = (vBuffer.get(uvRowOffset + uvCol).toInt() and 0xFF) - 128

                    val y1192 = 1192 * yVal.coerceAtLeast(0)
                    val r = ((y1192 + 1634 * vVal) shr 10).coerceIn(0, 255)
                    val g = ((y1192 - 833 * vVal - 400 * uVal) shr 10).coerceIn(0, 255)
                    val b = ((y1192 + 2066 * uVal) shr 10).coerceIn(0, 255)

                    argb[outRowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to convert Image YUV to ARGB: ${e.message}", e)
            null
        }
    }

    private fun yuvBufferToArgbBitmap(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        stride: Int,
        sliceHeight: Int,
        info: MediaCodec.BufferInfo
    ): Bitmap? {
        return try {
            val safeStride = stride.coerceAtLeast(width)
            val safeSlice = sliceHeight.coerceAtLeast(height)
            val yPlaneSize = safeStride * safeSlice
            val uvStride = safeStride / 2
            val uvSlice = safeSlice / 2
            val uStart = info.offset + yPlaneSize
            val vStart = uStart + uvStride * uvSlice

            if (buffer.limit() < vStart + uvStride * uvSlice) {
                return null
            }

            val argb = IntArray(width * height)
            for (y in 0 until height) {
                val yRow = info.offset + y * safeStride
                val uvRow = (y shr 1) * uvStride
                val outRow = y * width
                for (x in 0 until width) {
                    val yVal = (buffer.get(yRow + x).toInt() and 0xFF) - 16
                    val uvCol = x shr 1
                    val uVal = (buffer.get(uStart + uvRow + uvCol).toInt() and 0xFF) - 128
                    val vVal = (buffer.get(vStart + uvRow + uvCol).toInt() and 0xFF) - 128

                    val y1192 = 1192 * yVal.coerceAtLeast(0)
                    val r = ((y1192 + 1634 * vVal) shr 10).coerceIn(0, 255)
                    val g = ((y1192 - 833 * vVal - 400 * uVal) shr 10).coerceIn(0, 255)
                    val b = ((y1192 + 2066 * uVal) shr 10).coerceIn(0, 255)

                    argb[outRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to convert ByteBuffer YUV to ARGB: ${e.message}", e)
            null
        }
    }
}
