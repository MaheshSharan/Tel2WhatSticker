package com.maheshsharan.tel2what.update

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.data.network.await
import com.maheshsharan.tel2what.update.ApkVerifier.toHex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: AppRelease) : UpdateCheckResult()
    object UpToDate : UpdateCheckResult()
    object RateLimited : UpdateCheckResult()
    object NetworkError : UpdateCheckResult()
}

sealed class UpdateDownloadState {
    object Idle : UpdateDownloadState()
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long, val bytesPerSec: Long) : UpdateDownloadState()
    object Verifying : UpdateDownloadState()
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState()
    data class Error(@StringRes val messageRes: Int) : UpdateDownloadState()
}

/**
 * Coordinates GitHub Releases checks, verified APK downloads into private cache, and install intents.
 */
class AppUpdateManager(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val preferences: AppPreferences
) {

    private companion object {
        const val RELEASES_URL = "https://api.github.com/repos/MaheshSharan/Tel2WhatSticker/releases/latest"
        const val UPDATES_DIR = "updates"
        const val CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000
        const val PROGRESS_TICK_MS = 150L
        const val MAX_APK_BYTES = 100L * 1024 * 1024
        const val HTTP_NOT_MODIFIED = 304
        const val HTTP_FORBIDDEN = 403
        const val HTTP_TOO_MANY = 429
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _availableRelease = MutableStateFlow<AppRelease?>(null)
    val availableRelease: StateFlow<AppRelease?> = _availableRelease.asStateFlow()

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    private var downloadJob: Job? = null

    suspend fun checkForUpdate(force: Boolean = false): UpdateCheckResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && now - preferences.lastUpdateCheckMs < CHECK_INTERVAL_MS) {
            return@withContext UpdateCheckResult.UpToDate
        }
        val req = Request.Builder()
            .url(RELEASES_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Tel2What/${BuildConfig.VERSION_NAME}")
            .apply {
                if (!force) preferences.updateEtag?.let { header("If-None-Match", it) }
            }
            .build()

        runCatching {
            okHttpClient.newCall(req).await().use { res -> handleCheckResponse(res, force, now) }
        }.getOrElse { e ->
            if (e is CancellationException) throw e
            UpdateCheckResult.NetworkError
        }
    }

    private fun handleCheckResponse(res: okhttp3.Response, force: Boolean, now: Long): UpdateCheckResult {
        val result = when {
            !ReleaseParser.isAllowedUrl(res.request.url.toString()) -> UpdateCheckResult.NetworkError
            res.code == HTTP_NOT_MODIFIED -> {
                preferences.lastUpdateCheckMs = now
                evaluateReleaseJson(preferences.cachedReleaseJson.orEmpty(), force)
            }
            res.code == HTTP_FORBIDDEN || res.code == HTTP_TOO_MANY -> UpdateCheckResult.RateLimited
            !res.isSuccessful -> UpdateCheckResult.NetworkError
            else -> parseSuccessfulRelease(res, force, now)
        }
        return result
    }

    private fun parseSuccessfulRelease(res: okhttp3.Response, force: Boolean, now: Long): UpdateCheckResult {
        val body = res.body?.string().orEmpty()
        res.header("ETag")?.let { preferences.updateEtag = it }
        preferences.lastUpdateCheckMs = now
        if (body.isNotEmpty()) preferences.cachedReleaseJson = body
        return evaluateReleaseJson(body, force)
    }

    private fun evaluateReleaseJson(json: String, force: Boolean): UpdateCheckResult {
        val release = ReleaseParser.parseLatestRelease(json)
        val isApplicable = release != null &&
            ReleaseParser.isNewerVersion(release.versionName, BuildConfig.VERSION_NAME) &&
            (force || release.versionName != preferences.skippedUpdateVersion)
        return if (isApplicable) {
            _availableRelease.value = release
            UpdateCheckResult.UpdateAvailable(release!!)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    fun startDownload(release: AppRelease) {
        if (!ReleaseParser.isAllowedUrl(release.downloadUrl)) {
            _downloadState.value = UpdateDownloadState.Error(R.string.update_download_failed)
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val dir = File(appContext.cacheDir, UPDATES_DIR).apply { mkdirs() }
            val temp = File(dir, "update.tmp")
            val finalApk = File(dir, "Tel2What-update.apk")
            temp.delete()
            finalApk.delete()
            _downloadState.value = UpdateDownloadState.Downloading(0L, release.sizeBytes, 0L)

            val outcome = runCatching { fetchAndVerify(release, temp, finalApk) }
            outcome.onFailure { e ->
                temp.delete()
                finalApk.delete()
                if (e is CancellationException) throw e
                _downloadState.value = UpdateDownloadState.Error(R.string.update_download_failed)
            }
        }
    }

    private suspend fun fetchAndVerify(release: AppRelease, temp: File, finalApk: File) {
        val req = Request.Builder()
            .url(release.downloadUrl)
            .header("User-Agent", "Tel2What/${BuildConfig.VERSION_NAME}")
            .build()

        val actualSha = okHttpClient.newCall(req).await().use { res ->
            if (!res.isSuccessful || !ReleaseParser.isAllowedUrl(res.request.url.toString())) {
                error("Unexpected response")
            }
            val body = res.body ?: error("Empty body")
            val total = body.contentLength().takeIf { it > 0L } ?: release.sizeBytes
            streamAndHash(body, total, temp)
        }

        _downloadState.value = UpdateDownloadState.Verifying
        if (!temp.renameTo(finalApk) ||
            !ApkVerifier.verifyDownloadedApk(appContext, finalApk, actualSha, release.expectedSha256)
        ) {
            temp.delete()
            finalApk.delete()
            _downloadState.value = UpdateDownloadState.Error(R.string.update_verify_failed)
            return
        }
        _downloadState.value = UpdateDownloadState.ReadyToInstall(finalApk)
    }

    private suspend fun streamAndHash(body: okhttp3.ResponseBody, total: Long, temp: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var downloaded = 0L
        val startMs = System.currentTimeMillis()
        var lastTickMs = 0L

        body.byteStream().use { input ->
            temp.outputStream().use { output ->
                downloaded = copyHashedStream(input, output, buffer, digest) { bytes ->
                    val now = System.currentTimeMillis()
                    if (now - lastTickMs >= PROGRESS_TICK_MS) {
                        val elapsed = (now - startMs).coerceAtLeast(100L)
                        _downloadState.value = UpdateDownloadState.Downloading(bytes, total, (bytes * 1000L) / elapsed)
                        lastTickMs = now
                    }
                }
            }
        }
        if (downloaded > MAX_APK_BYTES) error("APK exceeds limit")
        return digest.digest().toHex()
    }

    private suspend fun copyHashedStream(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        buffer: ByteArray,
        digest: MessageDigest,
        onProgress: (Long) -> Unit
    ): Long {
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) return total
            total += read
            if (total > MAX_APK_BYTES) error("APK exceeds limit")
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            onProgress(total)
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        if (_downloadState.value !is UpdateDownloadState.ReadyToInstall) {
            File(appContext.cacheDir, UPDATES_DIR).deleteRecursively()
        }
        _downloadState.value = UpdateDownloadState.Idle
    }

    fun skipVersion(versionName: String) {
        preferences.skippedUpdateVersion = versionName
        _availableRelease.value = null
        _downloadState.value = UpdateDownloadState.Idle
    }

    fun cleanupStaleApks() {
        val active = _downloadState.value is UpdateDownloadState.Downloading ||
            _downloadState.value is UpdateDownloadState.Verifying ||
            _downloadState.value is UpdateDownloadState.ReadyToInstall
        if (!active) {
            File(appContext.cacheDir, UPDATES_DIR).deleteRecursively()
        }
    }

    fun launchInstaller(context: Context, apkFile: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
