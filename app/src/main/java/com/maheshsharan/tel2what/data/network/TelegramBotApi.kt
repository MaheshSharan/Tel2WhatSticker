package com.maheshsharan.tel2what.data.network

import android.util.Log
import com.maheshsharan.tel2what.data.network.model.TelegramResponseParser
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class TelegramBotApi(
    private val client: OkHttpClient = OkHttpClient()
) {

    private val botToken = com.maheshsharan.tel2what.BuildConfig.TELEGRAM_BOT_TOKEN

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun getStickerSet(packName: String): Result<TelegramStickerSet> = withContext(Dispatchers.IO) {
        val url = "https://api.telegram.org/bot$botToken/getStickerSet"
        
        val jsonBody = JSONObject().apply {
            put("name", packName)
        }.toString()

        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    return@withContext Result.failure(Exception("Invalid Telegram Bot Token. Please configure a valid token in your local.properties file."))
                } else if (response.code == 404) {
                    // Telegram returns 404 for bad tokens or invalid bot endpoints (HTTP/2 omits reason phrase).
                    return@withContext Result.failure(Exception("Bot endpoint not found. Your Bot Token might be invalid or restricted."))
                }

                val bodyStr = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    return@withContext if (response.code == 400) {
                        if (bodyStr.contains("sticker set not found", ignoreCase = true)) {
                            Result.failure(Exception("Sticker pack not found. Make sure the Telegram link is correct and the pack is public."))
                        } else {
                            val desc = try { JSONObject(bodyStr).getString("description") } catch (e: Exception) { "Bad Request" }
                            Result.failure(Exception("Telegram API Error: $desc"))
                        }
                    } else {
                        Result.failure(Exception("Telegram API error (HTTP ${response.code})"))
                    }
                }
                
                val parsed = TelegramResponseParser.parseStickerSet(bodyStr)
                if (parsed != null) {
                    return@withContext Result.success(parsed)
                } else {
                    return@withContext Result.failure(Exception("Failed to parse the sticker pack data from Telegram."))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            return@withContext Result.failure(Exception("No internet connection. Please check your network and try again."))
        } catch (e: Exception) {
            Log.e("Tel2What:TelegramAPI", "getStickerSet failed", e)
            return@withContext Result.failure(Exception("Network error: ${e.localizedMessage}"))
        }
    }

    suspend fun getFilePath(fileId: String): String? = withContext(Dispatchers.IO) {
        Log.i("Tel2What:TelegramAPI", "Fetching file path for fileId: $fileId")
        val url = "https://api.telegram.org/bot$botToken/getFile?file_id=$fileId"
        
        val request = Request.Builder()
            .url(url)
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                Log.i("Tel2What:TelegramAPI", "getFile response code: ${response.code}")
                if (!response.isSuccessful) {
                    Log.e("Tel2What:TelegramAPI", "getFile failed with HTTP ${response.code}")
                    return@withContext null
                }
                val bodyStr = response.body?.string()
                if (bodyStr == null) {
                    Log.e("Tel2What:TelegramAPI", "getFile response body is null")
                    return@withContext null
                }
                Log.d("Tel2What:TelegramAPI", "getFile response: $bodyStr")
                val filePath = TelegramResponseParser.parseFilePath(bodyStr)
                Log.i("Tel2What:TelegramAPI", "Parsed file path: $filePath")
                return@withContext filePath
            }
        } catch (e: Exception) {
            Log.e("Tel2What:TelegramAPI", "getFile exception: ${e.message}", e)
            e.printStackTrace()
            return@withContext null
        }
    }
    
    fun getDownloadUrl(filePath: String): String {
        return "https://api.telegram.org/file/bot$botToken/$filePath"
    }
}
