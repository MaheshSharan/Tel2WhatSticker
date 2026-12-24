package com.maheshsharan.tel2what.engine.frame

/** Frame-rate and timing helpers. Durations always add up to the original playback time. */
object FrameTimingAdjuster {

    private const val MAX_TOTAL_MS = 10_000 // WhatsApp's limit for one animated sticker
    // Keep safely above 10 ms so no WebP player treats short frames as a 100 ms browser default.
    private const val MIN_FRAME_MS = 16

    /**
     * Keeps about [targetFps]/[currentFps] of the frames. A dropped frame's time is added to the
     * frame shown before it, so playback speed is unchanged. Bitmaps are shared, never copied or recycled.
     * The result never runs longer than 10 s.
     */
    fun decimateFps(frames: List<FrameData>, currentFps: Int, targetFps: Int): List<FrameData> {
        if (targetFps >= currentFps || frames.isEmpty()) return capTotal(frames)
        val keepRatio = targetFps.toFloat() / currentFps
        val result = mutableListOf<FrameData>()
        var credit = 1f - keepRatio // keep the first frame, then evenly spaced ones
        for (frame in frames) {
            credit += keepRatio
            if (credit >= 1f || result.isEmpty()) {
                if (credit >= 1f) credit -= 1f
                result += frame
            } else {
                val last = result.removeAt(result.lastIndex)
                result += last.copy(durationMs = last.durationMs + frame.durationMs)
            }
        }
        return capTotal(result)
    }

    /**
     * Picks the source frame on screen at each tick of a [targetFps] clock and gives each picked
     * frame the time until the next pick. Keeps real-time playback speed for any source frame rate.
     */
    fun selectPresentationTimes(ptsUs: List<Long>, targetFps: Int, totalUs: Long): List<Pair<Long, Int>> {
        if (ptsUs.isEmpty() || targetFps <= 0) return emptyList()
        val sorted = ptsUs.sorted()
        val start = sorted.first()
        val end = start + totalUs
        val intervalUs = 1_000_000.0 / targetFps
        val picks = mutableListOf<Long>()
        var cursor = 0
        var tick = 0
        while (picks.isEmpty() || start + (tick * intervalUs).toLong() < end) {
            val t = start + (tick * intervalUs).toLong()
            while (cursor + 1 < sorted.size && sorted[cursor + 1] <= t) cursor++
            if (picks.lastOrNull() != sorted[cursor]) picks += sorted[cursor]
            tick++
        }
        return picks.mapIndexed { i, pts ->
            val next = when {
                i + 1 < picks.size -> picks[i + 1]
                end > pts -> end
                else -> pts + intervalUs.toLong()
            }
            pts to ((next - pts) / 1000).toInt().coerceAtLeast(MIN_FRAME_MS)
        }
    }

    /** Enforces the minimum frame delay and trims the animation to WhatsApp's 10 s limit. */
    private fun capTotal(frames: List<FrameData>): List<FrameData> {
        val result = mutableListOf<FrameData>()
        var total = 0
        for (frame in frames) {
            val left = MAX_TOTAL_MS - total
            if (left < MIN_FRAME_MS) break
            // Always leaves room for a second frame: WhatsApp rejects single-frame animations.
            val duration = minOf(frame.durationMs.coerceIn(MIN_FRAME_MS, MAX_TOTAL_MS - MIN_FRAME_MS), left)
            result += frame.copy(durationMs = duration)
            total += duration
        }
        return result
    }
}
