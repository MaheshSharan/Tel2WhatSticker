package com.maheshsharan.tel2what.engine.frame

import android.graphics.Bitmap

data class FrameData(
    val bitmap: Bitmap,
    val durationMs: Int
)

/** Collects frames from [block]; if it throws, the frames collected so far are recycled. */
inline fun buildFrames(block: (MutableList<FrameData>) -> Unit): List<FrameData> {
    val frames = mutableListOf<FrameData>()
    try {
        block(frames)
    } catch (e: Throwable) {
        frames.forEach { it.bitmap.recycle() }
        throw e
    }
    return frames
}
