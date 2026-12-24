package com.maheshsharan.tel2what.data.network

import android.util.Log
import com.maheshsharan.tel2what.data.network.model.TelegramResponseParser
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.net.UnknownHostException

/** Why a Telegram request failed; the UI turns each into a localized message. */
enum class TelegramError { NOT_FOUND, OFFLINE, NETWORK, BOT_UNAVAILABLE, RATE_LIMITED, UNEXPECTED }

class TelegramException(val error: TelegramError, cause: Throwable? = null) : Exception(error.name, cause)

/**
 * Telegram proxy client. All requests are authenticated with per-device ECDSA
 * signatures over TLS via [ProxyAuthManager]; the bot token never leaves the Worker.
 */
class TelegramBotApi(
    private val client: OkHttpClient,
    private val auth: ProxyAuthManager
) {

    suspend fun getStickerSet(packName: String): Result<TelegramStickerSet> = withContext(Dispatchers.IO) {
        val path = "/v1/pack/${URLEncoder.encode(packName, "UTF-8")}"
        try {
            executeWithAuthRetry(path) { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> TelegramResponseParser.parseStickerSet(body)
                        ?.let { Result.success(it) }
                        ?: Result.failure(TelegramException(TelegramError.UNEXPECTED))
                    response.code == 400 || response.code == 404 -> Result.failure(TelegramException(TelegramError.NOT_FOUND))
                    response.code == 429 -> Result.failure(TelegramException(TelegramError.RATE_LIMITED))
                    response.code == 401 || response.code == 403 -> {
                        Log.e(TAG, "Proxy auth rejected (HTTP ${response.code})")
                        Result.failure(TelegramException(TelegramError.BOT_UNAVAILABLE))
                    }
                    else -> Result.failure(TelegramException(TelegramError.NETWORK))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TelegramException) {
            Result.failure(e)
        } catch (e: UnknownHostException) {
            Result.failure(TelegramException(TelegramError.OFFLINE, e))
        } catch (e: IOException) {
            Result.failure(TelegramException(TelegramError.NETWORK, e))
        }
    }

    /** Signed proxy path for downloading a Telegram sticker/thumbnail by [fileId]. */
    fun stickerFilePath(fileId: String): String = "/v1/file/${URLEncoder.encode(fileId, "UTF-8")}"

    private suspend fun <T> executeWithAuthRetry(path: String, handle: (Response) -> T): T {
        val req1: Request = auth.signedGet(path)
        client.newCall(req1).await().use { res1 ->
            if (res1.code != 401) return handle(res1)
        }
        val req2 = auth.refreshCertAndSignedGet(path, req1)
        client.newCall(req2).await().use { res2 ->
            return handle(res2)
        }
    }

    private companion object {
        const val TAG = "Tel2What:TelegramAPI"
    }
}
