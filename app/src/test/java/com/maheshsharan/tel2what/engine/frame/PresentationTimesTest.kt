package com.maheshsharan.tel2what.engine.frame

import org.junit.Assert.assertEquals
import org.junit.Test

class PresentationTimesTest {

    @Test
    fun downsamples30fpsTo10fpsKeepingRealTime() {
        val pts = (0 until 90).map { it * 33_333L } // 3 s at 30 fps
        val timeline = FrameTimingAdjuster.selectPresentationTimes(pts, 10, 3_000_000L)
        assertEquals(30, timeline.size)
        assertEquals(3000, timeline.sumOf { it.second }, 40)
    }

    @Test
    fun neverInventsFramesForSlowSources() {
        val pts = listOf(0L, 500_000L) // 2 fps source, 1 s long
        val timeline = FrameTimingAdjuster.selectPresentationTimes(pts, 20, 1_000_000L)
        assertEquals(listOf(0L, 500_000L), timeline.map { it.first })
        assertEquals(listOf(500, 500), timeline.map { it.second })
    }

    @Test
    fun emptyInputGivesEmptyTimeline() {
        assertEquals(0, FrameTimingAdjuster.selectPresentationTimes(emptyList(), 20, 1_000_000L).size)
    }

    private fun assertEquals(expected: Int, actual: Int, tolerance: Int) {
        org.junit.Assert.assertTrue("expected ~$expected, got $actual", kotlin.math.abs(expected - actual) <= tolerance)
    }
}
