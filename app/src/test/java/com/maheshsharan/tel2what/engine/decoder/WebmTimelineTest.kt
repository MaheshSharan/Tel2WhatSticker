package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WebmTimelineTest {

    @Test
    fun `missing decoded frames transfer duration so total playback stays 1x`() {
        val timeline = listOf(
            0L to 50,
            50_000L to 50,
            100_000L to 50,
            150_000L to 50,
            200_000L to 50,
            250_000L to 50
        )
        // Simulate MediaCodec dropping every second frame (50% decoded)
        val decoded = mapOf(
            0L to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
            100_000L to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
            200_000L to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        )

        val frames = WebmDecoder.buildTimelinePreservingDuration(timeline, decoded)
        assertEquals(3, frames.size)
        assertEquals(300, frames.sumOf { it.durationMs })
        assertEquals(listOf(100, 100, 100), frames.map { it.durationMs })
        frames.forEach { it.bitmap.recycle() }
    }

    @Test
    fun `leading missing frames and slightly shifted pts preserve total duration`() {
        val timeline = listOf(0L to 50, 50_000L to 50, 100_000L to 50)
        val decoded = mapOf(
            50_800L to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
            100_000L to Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        )

        val frames = WebmDecoder.buildTimelinePreservingDuration(timeline, decoded)
        assertEquals(2, frames.size)
        assertEquals(150, frames.sumOf { it.durationMs })
        assertTrue(frames[0].durationMs == 100)
        frames.forEach { it.bitmap.recycle() }
    }
}
