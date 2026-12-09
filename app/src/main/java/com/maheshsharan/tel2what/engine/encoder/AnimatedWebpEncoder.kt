package com.maheshsharan.tel2what.engine.encoder

import android.graphics.Bitmap

/**
 * JNI bridge to libwebp's WebPAnimEncoder (see webp_native_bridge.cpp).
 * Frames must all be ARGB_8888 at the same size; durations are per frame in ms.
 */
class AnimatedWebpEncoder {

    private companion object {
        init {
            System.loadLibrary("native_webp_encoder")
        }
    }

    /** Returns the encoded animated WebP, or null if libwebp rejected the input. */
    fun encode(
        bitmaps: Array<Bitmap>,
        durationsMs: IntArray,
        quality: Int,
        method: Int = 2,
        minimizeSize: Boolean = false
    ): ByteArray? {
        if (bitmaps.isEmpty() || bitmaps.size != durationsMs.size) return null
        return encodeAnimatedWebpNative(
            bitmaps,
            durationsMs,
            bitmaps[0].width,
            bitmaps[0].height,
            quality.coerceIn(0, 100),
            method.coerceIn(0, 6),
            minimizeSize
        )?.takeIf { it.isNotEmpty() }
    }

    @Suppress("LongParameterList") // matches JNI signature in webp_native_bridge.cpp
    private external fun encodeAnimatedWebpNative(
        bitmaps: Array<Bitmap>,
        durationsMs: IntArray,
        width: Int,
        height: Int,
        quality: Int,
        method: Int,
        minimizeSize: Boolean
    ): ByteArray?
}
