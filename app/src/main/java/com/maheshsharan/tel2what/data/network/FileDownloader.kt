package com.maheshsharan.tel2what.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Streams a URL to a file. Writes to a temp file first so a failed download never leaves a partial file. */
class FileDownloader(private val client: OkHttpClient) {

    private companion object {
        // Telegram bots can only download files up to 20 MB; anything bigger is not a sticker.
        const val MAX_BYTES = 20L * 1024 * 1024
    }

    suspend fun downloadFile(url: String, destFile: File): Boolean = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val temp = File(destFile.path + ".part")
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null || body.contentLength() > MAX_BYTES) return@withContext false
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) return@withContext false
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            temp.renameTo(destFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            false
        } finally {
            temp.delete()
        }
    }
}
