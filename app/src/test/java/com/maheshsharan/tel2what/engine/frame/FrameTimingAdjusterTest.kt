package com.maheshsharan.tel2what.engine.frame

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FrameTimingAdjusterTest {

    @Test
    fun `decimateFps returns original when targetFps greater or equal`() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val frames = List(5) { FrameData(bmp, 100) }
        val result = FrameTimingAdjuster.decimateFps(frames, 12, 12)
        assertEquals(5, result.size)
        bmp.recycle()
    }

    @Test
    fun `decimateFps preserves total duration including trailing dropped frames`() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val frames = List(12) { FrameData(bmp, 83) } // 996ms total
        val result = FrameTimingAdjuster.decimateFps(frames, 12, 6)

        assertTrue(result.size < frames.size)
        assertEquals(996, result.sumOf { it.durationMs })
        bmp.recycle()
    }

    @Test
    fun `decimateFps enforces 10000ms total cap and 8ms min frame duration`() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val frames = List(120) { FrameData(bmp, 100) } // 12,000ms
        val result = FrameTimingAdjuster.decimateFps(frames, 12, 6)

        assertTrue(result.sumOf { it.durationMs } <= 10_000)
        assertTrue(result.all { it.durationMs >= 8 })
        bmp.recycle()
    }
}
