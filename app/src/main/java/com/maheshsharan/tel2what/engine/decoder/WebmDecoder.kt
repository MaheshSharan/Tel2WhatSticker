package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.maheshsharan.tel2what.engine.frame.FrameData
import com.maheshsharan.tel2what.engine.frame.FrameTimingAdjuster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * Decodes Telegram WEBM (VP9/VP8) video stickers into timed ARGB frames, keeping transparency.
 *
 * Colour and alpha are separate VP9 streams inside the WebM (see [WebmDemuxer]); when alpha is
 * present both streams decode concurrently with their own software MediaCodec and merge in native code.
 */
object WebmDecoder {

    private const val TAG = "Tel2What:WebmDecoder"
    private const val DEQUEUE_TIMEOUT_US = 5_000L
    private const val MAX_IDLE_LOOPS = 600
    private const val PTS_TOLERANCE_US = 2_000L

    suspend fun decode(webmFile: File, targetFps: Int, maxDurationMs: Long): List<FrameData> = withContext(Dispatchers.IO) {
        val video = WebmDemuxer.parse(webmFile.readBytes()) ?: readWithExtractor(webmFile)
        if (video == null) {
            Log.e(TAG, "Unsupported or corrupt WebM: ${webmFile.name}")
            return@withContext emptyList()
        }
        val limitUs = maxDurationMs * 1000
        val packets = video.packets.filter { it.ptsUs < limitUs }
        val totalUs = (video.durationUs ?: estimateDuration(packets.map { it.ptsUs })).coerceIn(1, limitUs)
        val timeline = FrameTimingAdjuster.selectPresentationTimes(packets.map { it.ptsUs }, targetFps, totalUs)
        if (timeline.isEmpty()) return@withContext emptyList()
        val wanted = timeline.map { it.first }.toHashSet()

        val bitmaps: Map<Long, Bitmap> = coroutineScope {
            val alphaDeferred = if (video.hasAlpha) {
                val alphaPackets = packets.mapNotNull { p -> p.alpha?.let { p.ptsUs to it } }
                async { decodeStream(video, alphaPackets, wanted) { _, image -> YuvConverter.lumaPlane(image) } }
            } else {
                null
            }
            val colorPackets = packets.map { it.ptsUs to it.data }
            val alphaPlanes = alphaDeferred?.await().orEmpty()
            decodeStream(video, colorPackets, wanted) { pts, image ->
                val alpha = matchByPts(alphaPlanes, pts)
                YuvConverter.toBitmap(image, alpha) ?: YuvConverter.toBitmap(image, null)
            }
        }

        val frames = buildTimelinePreservingDuration(timeline, bitmaps)
        Log.i(TAG, "Decoded ${frames.size}/${timeline.size} frames, alpha=${video.hasAlpha}, ${video.width}x${video.height}")
        frames
    }

    /**
     * Pairs decoded bitmaps with their timeline slots without shrinking animation length
     * if MediaCodec drops or shifts an occasional frame's PTS.
     */
    internal fun buildTimelinePreservingDuration(
        timeline: List<Pair<Long, Int>>,
        decoded: Map<Long, Bitmap>
    ): List<FrameData> {
        if (timeline.isEmpty() || decoded.isEmpty()) return emptyList()
        val remaining = decoded.toMutableMap()
        val frames = mutableListOf<FrameData>()
        var pendingCarryMs = 0

        for ((pts, durationMs) in timeline) {
            val bmp = popMatchingBitmap(remaining, pts)
            if (bmp != null) {
                frames += FrameData(bmp, durationMs + pendingCarryMs)
                pendingCarryMs = 0
            } else if (frames.isNotEmpty()) {
                val last = frames.removeAt(frames.lastIndex)
                frames += last.copy(durationMs = last.durationMs + durationMs)
            } else {
                pendingCarryMs += durationMs
            }
        }
        remaining.values.forEach { if (!it.isRecycled) it.recycle() }
        return frames
    }

    private fun popMatchingBitmap(map: MutableMap<Long, Bitmap>, targetPts: Long): Bitmap? {
        map.remove(targetPts)?.let { return it }
        val nearKey = map.keys.minByOrNull { abs(it - targetPts) }
            ?.takeIf { abs(it - targetPts) <= PTS_TOLERANCE_US }
            ?: return null
        return map.remove(nearKey)
    }

    private fun <T> matchByPts(map: Map<Long, T>, targetPts: Long): T? {
        map[targetPts]?.let { return it }
        val nearKey = map.keys.minByOrNull { abs(it - targetPts) }
            ?.takeIf { abs(it - targetPts) <= PTS_TOLERANCE_US }
            ?: return null
        return map[nearKey]
    }

    private fun estimateDuration(pts: List<Long>): Long {
        if (pts.size < 2) return 1_000_000L
        val sorted = pts.sorted()
        val deltas = sorted.zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
        val typical = deltas.getOrNull(deltas.size / 2) ?: 33_333L
        return sorted.last() - sorted.first() + typical
    }

    /** Feeds [packets] through one decoder and converts the outputs whose pts is in [wanted]. */
    private suspend fun <T : Any> decodeStream(
        video: WebmDemuxer.Video,
        packets: List<Pair<Long, ByteArray>>,
        wanted: Set<Long>,
        convert: (Long, Image) -> T?
    ): Map<Long, T> {
        val collector = Collector(wanted, convert)
        if (packets.isEmpty()) return collector.results
        val codec = createDecoder(video.codecMime) ?: return collector.results
        try {
            val format = MediaFormat.createVideoFormat(video.codecMime, video.width, video.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            }
            codec.configure(format, null, null, 0)
            codec.start()
            val feeder = Feeder(codec, packets)
            val info = MediaCodec.BufferInfo()
            var idle = 0
            var finished = false
            while (!finished && idle < MAX_IDLE_LOOPS) {
                coroutineContext.ensureActive()
                val fed = feeder.feedOne()
                val outIndex = codec.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
                if (outIndex >= 0) {
                    finished = collector.consume(codec, outIndex, info)
                    idle = 0
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || fed) {
                    idle = 0
                } else {
                    idle++
                }
            }
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Decoder failure for ${video.codecMime}", e)
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return collector.results
    }

    /** Converts the decoded frames whose pts is near [wanted] and keeps them by pts. */
    private class Collector<T : Any>(private val wanted: Set<Long>, private val convert: (Long, Image) -> T?) {
        val results = HashMap<Long, T>()

        fun consume(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo): Boolean {
            val pts = info.presentationTimeUs
            val matchesWanted = pts in wanted || wanted.any { abs(it - pts) <= PTS_TOLERANCE_US }
            if (info.size > 0 && matchesWanted && pts !in results) {
                codec.getOutputImage(index)?.use { image -> convert(pts, image)?.let { results[pts] = it } }
            }
            codec.releaseOutputBuffer(index, false)
            return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        }
    }

    /** Queues one packet per call, then end-of-stream. Returns true when it queued something. */
    private class Feeder(private val codec: MediaCodec, private val packets: List<Pair<Long, ByteArray>>) {
        private var next = 0
        private var done = false

        fun feedOne(): Boolean {
            if (done) return false
            val index = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
            if (index < 0) return false
            if (next < packets.size) {
                val (pts, data) = packets[next++]
                codec.getInputBuffer(index)!!.apply { clear(); put(data) }
                codec.queueInputBuffer(index, 0, data.size, pts, 0)
            } else {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                done = true
            }
            return true
        }
    }

    /** Prefers a software decoder: consistent output layout and no hardware instance limits. */
    private fun createDecoder(mime: String): MediaCodec? {
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, ignoreCase = true) } }
            .sortedByDescending { it.isSoftwareOnly }
        for (info in infos) {
            try {
                return MediaCodec.createByCodecName(info.name)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot create ${info.name}", e)
            }
        }
        return null
    }

    /** Fallback for files our demuxer rejects: no alpha, but the stickers still convert. */
    private fun readWithExtractor(file: File): WebmDemuxer.Video? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val packets = mutableListOf<WebmDemuxer.Packet>()
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val data = ByteArray(size)
                buffer.position(0)
                buffer.get(data, 0, size)
                packets += WebmDemuxer.Packet(extractor.sampleTime, data, null)
                extractor.advance()
            }
            val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else null
            WebmDemuxer.Video(
                mime,
                format.getInteger(MediaFormat.KEY_WIDTH),
                format.getInteger(MediaFormat.KEY_HEIGHT),
                duration,
                packets.sortedBy { it.ptsUs }
            ).takeIf { packets.isNotEmpty() }
        } catch (e: Exception) {
            Log.e(TAG, "MediaExtractor fallback failed", e)
            null
        } finally {
            extractor.release()
        }
    }
}
