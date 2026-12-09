package com.maheshsharan.tel2what.engine.decoder

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class WebmDemuxerTest {

    // --- tiny EBML writer -------------------------------------------------
    private fun id(value: Long): ByteArray {
        val bytes = mutableListOf<Byte>()
        var v = value
        while (v > 0) { bytes.add(0, (v and 0xFF).toByte()); v = v shr 8 }
        return bytes.toByteArray()
    }

    private fun size(n: Int): ByteArray = when {
        n < 0x7F -> byteArrayOf((0x80 or n).toByte())
        n < 0x3FFF -> byteArrayOf((0x40 or (n shr 8)).toByte(), n.toByte())
        else -> byteArrayOf(0x10, (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    }

    private fun el(idValue: Long, vararg children: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { children.forEach { write(it) } }.toByteArray()
        return id(idValue) + size(body.size) + body
    }

    private fun uint(idValue: Long, v: Int) = el(idValue, byteArrayOf((v shr 8).toByte(), v.toByte()))
    private fun str(idValue: Long, s: String) = el(idValue, s.toByteArray())

    private fun block(track: Int, rel: Int, flags: Int, payload: ByteArray) =
        byteArrayOf((0x80 or track).toByte(), (rel shr 8).toByte(), rel.toByte(), flags.toByte()) + payload

    private fun webm(clusterTimecode: Int, vararg blocks: ByteArray): ByteArray {
        val header = el(0x1A45DFA3L, str(0x4282L, "webm"))
        val track = el(0x1654AE6BL, el(0xAEL,
            uint(0xD7L, 1), uint(0x83L, 1), str(0x86L, "V_VP9"),
            el(0xE0L, uint(0xB0L, 512), uint(0xBAL, 384))
        ))
        val cluster = el(0x1F43B675L, uint(0xE7L, clusterTimecode), *blocks)
        return header + el(0x18538067L, el(0x1549A966L, uint(0x2AD7B1L, 1000)), track, cluster)
    }

    // --- tests --------------------------------------------------------------
    @Test
    fun parsesSimpleBlocksAndBlockGroupAlpha() {
        val color0 = byteArrayOf(1, 2, 3)
        val color1 = byteArrayOf(4, 5)
        val alpha1 = byteArrayOf(9, 9, 9, 9)
        val bytes = webm(
            100,
            el(0xA3L, block(1, 0, 0x80, color0)),
            el(0xA0L,
                el(0xA1L, block(1, 33, 0, color1)),
                el(0x75A1L, el(0xA6L, uint(0xEEL, 1), el(0xA5L, alpha1)))
            )
        )
        val video = WebmDemuxer.parse(bytes)
        assertNotNull(video)
        video!!
        assertEquals("video/x-vnd.on2.vp9", video.codecMime)
        assertEquals(512, video.width)
        assertEquals(384, video.height)
        assertEquals(2, video.packets.size)
        // TimecodeScale 1000 ns: ticks are microseconds / 1000 * 1000 = 1 us each.
        assertEquals(100L, video.packets[0].ptsUs)
        assertEquals(133L, video.packets[1].ptsUs)
        assertArrayEquals(color1, video.packets[1].data)
        assertArrayEquals(alpha1, video.packets[1].alpha)
        assertNull(video.packets[0].alpha)
        assertTrue(video.hasAlpha)
    }

    @Test
    fun rejectsNonWebm() {
        assertNull(WebmDemuxer.parse(byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61)))
        assertNull(WebmDemuxer.parse(ByteArray(0)))
    }

    @Test
    fun truncatedFileDoesNotThrow() {
        val bytes = webm(0, el(0xA3L, block(1, 0, 0x80, ByteArray(50))))
        WebmDemuxer.parse(bytes.copyOf(bytes.size - 30)) // must return, value may be null
    }
}
