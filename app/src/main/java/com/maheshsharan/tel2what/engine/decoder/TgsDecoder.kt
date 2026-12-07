package com.maheshsharan.tel2what.engine.decoder

import android.util.Log
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

/**
 * Decodes Telegram TGS (Lottie-based) animated sticker files.
 *
 * TGS format is GZIP-compressed JSON containing Lottie animation data.
 * This decoder:
 * 1. Decompresses the GZIP archive
 * 2. Parses the JSON as a Lottie composition
 * 3. Returns a renderable [LottieComposition]
 *
 * TGS files are vector-based animations that need to be rasterized to
 * bitmap frames for WhatsApp WebP conversion.
 */
object TgsDecoder {

    private const val TAG = "Tel2What:TgsDecoder"

    suspend fun decode(tgsFile: File, cacheDir: File): LottieComposition? = withContext(Dispatchers.IO) {
        if (!tgsFile.exists() || tgsFile.length() == 0L) {
            Log.e(TAG, "TgsDecoder: TGS file missing or empty: ${tgsFile.name}")
            return@withContext null
        }

        try {
            // Stream GZIP directly into Lottie with cacheKey=null to avoid disk I/O and cache collisions
            val lottieResult = GZIPInputStream(FileInputStream(tgsFile).buffered()).use { gis ->
                LottieCompositionFactory.fromJsonInputStreamSync(gis, null)
            }

            if (lottieResult.exception != null) {
                Log.e(TAG, "TgsDecoder: Lottie composition failed to parse.", lottieResult.exception)
                return@withContext null
            }

            val composition = lottieResult.value
            if (composition == null) {
                Log.e(TAG, "TgsDecoder: Composition is null despite no exception")
            }
            return@withContext composition
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "TgsDecoder: Exception during decompression/parsing - ${e.message}", e)
            return@withContext null
        }
    }
}
