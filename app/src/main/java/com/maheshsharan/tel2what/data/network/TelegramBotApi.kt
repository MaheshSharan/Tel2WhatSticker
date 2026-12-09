package com.maheshsharan.tel2what.data.network

import android.util.Log
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.data.network.model.TelegramResponseParser
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.UnknownHostException

/** Why a Telegram request failed; the UI turns each into a localized message. */
enum class TelegramError { NOT_FOUND, OFFLINE, NETWORK, BOT_UNAVAILABLE, UNEXPECTED }

class TelegramException(val error: TelegramError, cause: Throwable? = null) : Exception(error.name, cause)

/**
 * Minimal Telegram Bot API client: sticker set metadata and file download URLs.
 * URLs contain the bot token, so they are never logged.
 */
class TelegramBotApi(private val client: OkHttpClient) {

    private val base: HttpUrl = "https://api.telegram.org/".toHttpUrl()
    private val token = BuildConfig.TELEGRAM_BOT_TOKEN

    suspend fun getStickerSet(packName: String): Result<TelegramStickerSet> = withContext(Dispatchers.IO) {
        try {
            val url = base.newBuilder().addPathSegment("bot$token").addPathSegment("getStickerSet")
                .addQueryParameter("name", packName).build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> TelegramResponseParser.parseStickerSet(body)
                        ?.let { Result.success(it) }
                        ?: Result.failure(TelegramException(TelegramError.UNEXPECTED))
                    // Telegram answers 400 "STICKERSET_INVALID" for unknown or private packs.
                    response.code == 400 -> Result.failure(TelegramException(TelegramError.NOT_FOUND))
                    response.code == 401 || response.code == 404 -> {
                        Log.e(TAG, "Bot token rejected (HTTP ${response.code})")
                        Result.failure(TelegramException(TelegramError.BOT_UNAVAILABLE))
                    }
                    else -> Result.failure(TelegramException(TelegramError.NETWORK))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            Result.failure(TelegramException(TelegramError.OFFLINE, e))
        } catch (e: IOException) {
            Result.failure(TelegramException(TelegramError.NETWORK, e))
        }
    }

    /** Returns the file path for [fileId], or null when Telegram can't provide it. */
    suspend fun getFilePath(fileId: String): String? = withContext(Dispatchers.IO) {
        try {
            val url = base.newBuilder().addPathSegment("bot$token").addPathSegment("getFile")
                .addQueryParameter("file_id", fileId).build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string()?.let { TelegramResponseParser.parseFilePath(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "getFile failed: ${e.javaClass.simpleName}")
            null
        }
    }

    fun getDownloadUrl(filePath: String): String =
        base.newBuilder().addPathSegment("file").addPathSegment("bot$token").addPathSegments(filePath).build().toString()

    private companion object {
        const val TAG = "Tel2What:TelegramAPI"
    }
}
