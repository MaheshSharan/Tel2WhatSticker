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
    fun `10 s cap also applies when no frames are dropped`() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val frames = List(5) { FrameData(bmp, 3_000) } // a GIF with long frames: 15 s
        val result = FrameTimingAdjuster.decimateFps(frames, 20, 20)
        assertEquals(listOf(3_000, 3_000, 3_000, 1_000), result.map { it.durationMs })
        bmp.recycle()
    }

    @Test
    fun `cap never leaves a single frame or one that is too short`() {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        fun capped(vararg ms: Int) = FrameTimingAdjuster.decimateFps(ms.map { FrameData(bmp, it) }, 20, 20).map { it.durationMs }
        assertEquals(listOf(9_984, 16), capped(9_995, 100))
        assertEquals(listOf(5_000, 4_990), capped(5_000, 4_990, 100))
        assertEquals(listOf(5_000, 5_000), capped(5_000, 5_000))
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
