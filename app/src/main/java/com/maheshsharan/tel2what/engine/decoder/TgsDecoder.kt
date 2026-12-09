package com.maheshsharan.tel2what.engine.decoder

import android.util.Log
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.GZIPInputStream

/** Telegram TGS stickers are gzip-compressed Lottie JSON. */
object TgsDecoder {

    suspend fun decode(tgsFile: File): LottieComposition? = withContext(Dispatchers.IO) {
        try {
            // cacheKey = null: every sticker is parsed once, so Lottie's cache would only hold memory.
            val result = GZIPInputStream(tgsFile.inputStream().buffered()).use {
                LottieCompositionFactory.fromJsonInputStreamSync(it, null)
            }
            result.exception?.let { Log.w("Tel2What:TgsDecoder", "Invalid Lottie in ${tgsFile.name}", it) }
            result.value
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Tel2What:TgsDecoder", "Cannot read ${tgsFile.name}", e)
            null
        }
    }
}
