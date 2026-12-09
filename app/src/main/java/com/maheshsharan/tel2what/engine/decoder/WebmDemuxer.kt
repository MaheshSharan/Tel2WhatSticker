package com.maheshsharan.tel2what.engine.decoder

/**
 * Minimal Matroska/WebM demuxer for Telegram video stickers.
 *
 * Android's MediaExtractor drops BlockAdditional data, which is where VP8/VP9
 * WebM files store their alpha channel as a second, luma-only video stream.
 * Without it every transparent sticker gets a black background, so we read the
 * container ourselves: first video track, its frames, and each frame's alpha.
 */
internal object WebmDemuxer {

    class Packet(val ptsUs: Long, val data: ByteArray, val alpha: ByteArray?)

    class Video(
        val codecMime: String,
        val width: Int,
        val height: Int,
        val durationUs: Long?,
        val packets: List<Packet>
    ) {
        val hasAlpha: Boolean get() = packets.any { it.alpha != null }
    }

    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_INFO = 0x1549A966L
    private const val ID_TIMECODE_SCALE = 0x2AD7B1L
    private const val ID_DURATION = 0x4489L
    private const val ID_TRACKS = 0x1654AE6BL
    private const val ID_TRACK_ENTRY = 0xAEL
    private const val ID_TRACK_NUMBER = 0xD7L
    private const val ID_TRACK_TYPE = 0x83L
    private const val ID_CODEC_ID = 0x86L
    private const val ID_VIDEO = 0xE0L
    private const val ID_PIXEL_WIDTH = 0xB0L
    private const val ID_PIXEL_HEIGHT = 0xBAL
    private const val ID_CLUSTER = 0x1F43B675L
    private const val ID_CLUSTER_TIMECODE = 0xE7L
    private const val ID_SIMPLE_BLOCK = 0xA3L
    private const val ID_BLOCK_GROUP = 0xA0L
    private const val ID_BLOCK = 0xA1L
    private const val ID_BLOCK_ADDITIONS = 0x75A1L
    private const val ID_BLOCK_MORE = 0xA6L
    private const val ID_BLOCK_ADD_ID = 0xEEL
    private const val ID_BLOCK_ADDITIONAL = 0xA5L

    private val CODECS = mapOf("V_VP9" to "video/x-vnd.on2.vp9", "V_VP8" to "video/x-vnd.on2.vp8")

    private val MASTERS = setOf(
        ID_SEGMENT, ID_INFO, ID_TRACKS, ID_TRACK_ENTRY, ID_VIDEO, ID_CLUSTER,
        ID_BLOCK_GROUP, ID_BLOCK_ADDITIONS, ID_BLOCK_MORE
    )

    private class Track {
        var number = -1L
        var type = -1L
        var codec = ""
        var width = 0
        var height = 0
    }

    private class RawBlock(val track: Long, val relTimecode: Int, val payload: ByteArray)

    private class RawPacket(val clusterTimecode: Long, val block: RawBlock, val alpha: ByteArray?)

    /** Returns null when the bytes are not a WebM file with a VP8/VP9 video track. */
    fun parse(bytes: ByteArray): Video? = try {
        Parser(bytes).run()
    } catch (e: IndexOutOfBoundsException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private class Parser(private val b: ByteArray) {
        private var pos = 0
        private var timecodeScaleNs = 1_000_000L
        private var durationTicks: Double? = null
        private val tracks = mutableListOf<Track>()
        private var clusterTimecode = 0L
        private val rawPackets = mutableListOf<RawPacket>()

        // Open master elements with a known end. Children are scanned inline, so
        // unknown-size Segment/Cluster elements (live-muxed files) also work.
        private val open = ArrayDeque<Pair<Long, Int>>()
        private var track: Track? = null
        private var groupBlock: RawBlock? = null
        private var groupAlpha: ByteArray? = null
        private var moreAddId = 1L
        private var moreData: ByteArray? = null

        fun run(): Video? {
            if (b.size < 4 || readUInt(0, 4) != ID_EBML) return null
            while (pos < b.size) {
                closeEnded()
                val id = readId()
                val size = readSize()
                val dataStart = pos
                val end = if (size < 0 || dataStart + size > b.size) b.size else (dataStart + size).toInt()
                if (id in MASTERS) {
                    // Masters are entered, not skipped: their children follow inline.
                    enter(id)
                    if (size >= 0) open.addLast(id to end)
                } else {
                    handleLeaf(id, dataStart, end)
                    pos = end
                }
            }
            while (open.isNotEmpty()) leave(open.removeLast().first)
            return build()
        }

        private fun closeEnded() {
            while (open.isNotEmpty() && pos >= open.last().second) leave(open.removeLast().first)
        }

        private fun enter(id: Long) {
            when (id) {
                ID_TRACK_ENTRY -> track = Track()
                ID_BLOCK_GROUP -> {
                    groupBlock = null
                    groupAlpha = null
                }
                ID_BLOCK_MORE -> {
                    moreAddId = 1L
                    moreData = null
                }
            }
        }

        private fun leave(id: Long) {
            when (id) {
                ID_TRACK_ENTRY -> {
                    track?.let { tracks += it }
                    track = null
                }
                ID_BLOCK_MORE -> if (moreAddId == 1L) groupAlpha = moreData
                ID_BLOCK_GROUP -> {
                    groupBlock?.let { rawPackets += RawPacket(clusterTimecode, it, groupAlpha) }
                    groupBlock = null
                    groupAlpha = null
                }
            }
        }

        private fun handleLeaf(id: Long, start: Int, end: Int) {
            val len = end - start
            when (id) {
                ID_TIMECODE_SCALE -> timecodeScaleNs = readUInt(start, len)
                ID_DURATION -> durationTicks = readFloat(start, len)
                ID_TRACK_NUMBER -> track?.number = readUInt(start, len)
                ID_TRACK_TYPE -> track?.type = readUInt(start, len)
                ID_CODEC_ID -> track?.codec = String(b, start, len, Charsets.US_ASCII).trimEnd(Char(0))
                ID_PIXEL_WIDTH -> track?.width = readUInt(start, len).toInt()
                ID_PIXEL_HEIGHT -> track?.height = readUInt(start, len).toInt()
                ID_CLUSTER_TIMECODE -> clusterTimecode = readUInt(start, len)
                ID_SIMPLE_BLOCK -> readBlock(start, end)?.let { rawPackets += RawPacket(clusterTimecode, it, null) }
                ID_BLOCK -> groupBlock = readBlock(start, end)
                ID_BLOCK_ADD_ID -> moreAddId = readUInt(start, len)
                ID_BLOCK_ADDITIONAL -> moreData = b.copyOfRange(start, end)
            }
        }

        private fun readBlock(start: Int, end: Int): RawBlock? {
            pos = start
            val trackNumber = readSize()
            if (pos + 3 > end) return null
            val rel = ((b[pos].toInt() shl 8) or (b[pos + 1].toInt() and 0xFF)).toShort().toInt()
            val flags = b[pos + 2].toInt()
            if (flags and 0x06 != 0) return null // laced blocks never carry video frames
            return RawBlock(trackNumber, rel, b.copyOfRange(pos + 3, end))
        }

        private fun build(): Video? {
            val video = tracks.firstOrNull { it.type == 1L }
                ?: tracks.firstOrNull { it.codec.startsWith("V_") }
                ?: return null
            val mime = CODECS[video.codec]
            fun toUs(ticks: Double) = (ticks * timecodeScaleNs / 1000.0).toLong()
            val packets = rawPackets
                .filter { it.block.track == video.number }
                .map { Packet(toUs((it.clusterTimecode + it.block.relTimecode).toDouble()), it.block.payload, it.alpha) }
                .sortedBy { it.ptsUs }
            val valid = mime != null && video.width > 0 && video.height > 0 && packets.isNotEmpty()
            return if (valid) Video(mime!!, video.width, video.height, durationTicks?.let(::toUs), packets) else null
        }

        private fun readId(): Long {
            val len = vintLength(b[pos].toInt() and 0xFF)
            require(len in 1..4) { "bad element id" }
            val value = readUInt(pos, len)
            pos += len
            return value
        }

        /** Reads an EBML variable-size integer; returns -1 for "unknown size". */
        private fun readSize(): Long {
            val first = b[pos].toInt() and 0xFF
            val len = vintLength(first)
            require(len in 1..8) { "bad vint" }
            val mask = 0xFF shr len
            var value = (first and mask).toLong()
            var allOnes = (first and mask) == mask
            for (i in 1 until len) {
                val byte = b[pos + i].toInt() and 0xFF
                if (byte != 0xFF) allOnes = false
                value = (value shl 8) or byte.toLong()
            }
            pos += len
            return if (allOnes) -1 else value
        }

        private fun vintLength(first: Int): Int = Integer.numberOfLeadingZeros(first) - 23

        private fun readUInt(start: Int, len: Int): Long {
            var v = 0L
            for (i in 0 until len) v = (v shl 8) or (b[start + i].toLong() and 0xFF)
            return v
        }

        private fun readFloat(start: Int, len: Int): Double? = when (len) {
            4 -> java.lang.Float.intBitsToFloat(readUInt(start, 4).toInt()).toDouble()
            8 -> java.lang.Double.longBitsToDouble(readUInt(start, 8))
            else -> null
        }
    }
}
