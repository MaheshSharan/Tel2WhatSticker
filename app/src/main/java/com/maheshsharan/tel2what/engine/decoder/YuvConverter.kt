package com.maheshsharan.tel2what.engine.decoder

import android.graphics.Bitmap
import android.media.Image
import java.nio.ByteBuffer

/** Native YUV 4:2:0 (+ optional alpha) to premultiplied ARGB_8888 conversion. */
internal object YuvConverter {

    init {
        System.loadLibrary("native_webp_encoder")
    }

    /** Converts the visible (cropped) area of [image]; [alpha] is a tightly packed width*height plane. */
    fun toBitmap(image: Image, alpha: ByteArray?): Bitmap? {
        val crop = image.cropRect
        val bitmap = Bitmap.createBitmap(crop.width(), crop.height(), Bitmap.Config.ARGB_8888)
        val (y, u, v) = image.planes
        val ok = nativeYuvToBitmap(
            y.buffer, y.rowStride, y.pixelStride,
            u.buffer, v.buffer, u.rowStride, u.pixelStride,
            alpha, crop.left, crop.top, bitmap
        )
        if (!ok) {
            bitmap.recycle()
            return null
        }
        return bitmap
    }

    /** Copies the cropped luma plane, which is how a VP8/VP9 alpha stream carries its alpha. */
    fun lumaPlane(image: Image): ByteArray {
        val crop = image.cropRect
        val plane = image.planes[0]
        val width = crop.width()
        val out = ByteArray(width * crop.height())
        val buffer = plane.buffer.duplicate()
        for (row in 0 until crop.height()) {
            val start = (row + crop.top) * plane.rowStride + crop.left * plane.pixelStride
            if (plane.pixelStride == 1) {
                buffer.position(start)
                buffer.get(out, row * width, width)
            } else {
                for (x in 0 until width) out[row * width + x] = buffer.get(start + x * plane.pixelStride)
            }
        }
        return out
    }

    @Suppress("LongParameterList") // mirrors the JNI signature: one value per plane property
    private external fun nativeYuvToBitmap(
        yBuffer: ByteBuffer, yRowStride: Int, yPixelStride: Int,
        uBuffer: ByteBuffer, vBuffer: ByteBuffer, uvRowStride: Int, uvPixelStride: Int,
        alpha: ByteArray?, cropLeft: Int, cropTop: Int,
        bitmap: Bitmap
    ): Boolean
}
