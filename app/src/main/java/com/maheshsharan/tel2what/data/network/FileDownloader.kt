package com.maheshsharan.tel2what.data.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.IOException

/**
 * Streams a sticker file from the authenticated proxy to disk.
 * Writes to a `.part` file first so aborted downloads never leave a corrupt file.
 */
class FileDownloader(
    private val client: OkHttpClient,
    private val auth: ProxyAuthManager
) {

    data class DownloadOutcome(val success: Boolean, val extension: String = "", val rateLimited: Boolean = false)

    private companion object {
        const val MAX_BYTES = 20L * 1024 * 1024
    }

    suspend fun downloadProxyFile(
        proxyPath: String,
        destBaseFile: File,
        onBytesRead: ((Long) -> Unit)? = null
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        destBaseFile.parentFile?.mkdirs()
        val temp = File(destBaseFile.path + ".part")
        try {
            val request = auth.signedGet(proxyPath)
            var response = client.newCall(request).await()
            if (response.code == 401) {
                response.close()
                response = client.newCall(auth.refreshCertAndSignedGet(proxyPath, request)).await()
            }
            response.use { res ->
                if (res.code == 429) return@withContext DownloadOutcome(false, rateLimited = true)
                val ext = sanitizeExt(res.header("X-Telegram-Ext"))
                val finalFile = if (ext.isNotEmpty() && !destBaseFile.name.endsWith(ext)) {
                    File(destBaseFile.parentFile, destBaseFile.name + ext)
                } else {
                    destBaseFile
                }
                if (!streamToTemp(res, temp, onBytesRead)) return@withContext DownloadOutcome(false)
                val moved = temp.renameTo(finalFile)
                DownloadOutcome(moved, ext)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            DownloadOutcome(false)
        } catch (e: TelegramException) {
            DownloadOutcome(false)
        } finally {
            temp.delete()
        }
    }

    private fun streamToTemp(res: Response, temp: File, onBytesRead: ((Long) -> Unit)?): Boolean {
        val body = res.body
        if (!res.isSuccessful || body == null || body.contentLength() > MAX_BYTES) return false
        return body.byteStream().use { input ->
            temp.outputStream().use { output -> copyWithinLimit(input, output, onBytesRead) }
        }
    }

    private fun copyWithinLimit(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        onBytesRead: ((Long) -> Unit)?
    ): Boolean {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return true
            total += read
            if (total > MAX_BYTES) return false
            output.write(buffer, 0, read)
            onBytesRead?.invoke(read.toLong())
        }
    }

    private fun sanitizeExt(raw: String?): String {
        val ext = raw?.trim()?.lowercase().orEmpty()
        return if (ext.matches(Regex("^\\.[a-z0-9]{1,8}$"))) ext else ""
    }
}
