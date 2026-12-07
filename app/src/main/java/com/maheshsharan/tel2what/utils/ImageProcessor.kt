package com.maheshsharan.tel2what.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.File
import java.io.FileOutputStream

object ImageProcessor {

    private const val MAX_TRAY_SIZE_BYTES = 50 * 1024 // 50 KB limit for Tray Icons
    private const val TRAY_DIMENSION = 96

    /**
     * Generates a 96x96 aspect-ratio-preserved tray icon as required by WhatsApp (<50KB).
     */
    fun processTrayIcon(inputFile: File, outputFile: File): Boolean {
        var originalBitmap: Bitmap? = null
        var normalizedBitmap: Bitmap? = null
        return try {
            originalBitmap = BitmapFactory.decodeFile(inputFile.absolutePath) ?: return false
            normalizedBitmap = com.maheshsharan.tel2what.engine.frame.FrameNormalizer.normalizeToSubCanvas(
                originalBitmap,
                TRAY_DIMENSION,
                TRAY_DIMENSION,
                recycleOriginal = false
            )

            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }

            var low = 10
            var high = 100
            var bestBytes: ByteArray? = null
            val baos = java.io.ByteArrayOutputStream()

            while (low <= high) {
                val mid = (low + high) / 2
                baos.reset()
                normalizedBitmap.compress(format, mid, baos)
                val bytes = baos.toByteArray()
                if (bytes.size <= MAX_TRAY_SIZE_BYTES) {
                    bestBytes = bytes
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }

            if (bestBytes != null) {
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { out ->
                    out.write(bestBytes)
                    out.flush()
                }
                true
            } else {
                false
            }
        } catch (e: Exception) {
            android.util.Log.e("Tel2What", "ImageProcessor:processTrayIcon FAILED", e)
            false
        } finally {
            if (normalizedBitmap != null && !normalizedBitmap.isRecycled) normalizedBitmap.recycle()
            if (originalBitmap != null && originalBitmap !== normalizedBitmap && !originalBitmap.isRecycled) {
                originalBitmap.recycle()
            }
        }
    }
}
