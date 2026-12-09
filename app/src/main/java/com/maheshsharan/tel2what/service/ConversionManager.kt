package com.maheshsharan.tel2what.service

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.model.TelegramSticker
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.engine.StickerConversionResult
import com.maheshsharan.tel2what.ui.common.userMessage
import com.maheshsharan.tel2what.ui.conversion.ConversionProgress
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * App-scoped owner of Telegram pack download + conversion.
 *
 * One pack at a time. Work survives screen changes; a foreground service keeps the
 * process alive while it runs. Re-opening a pack resumes it: stickers already READY are
 * kept, anything unfinished or failed is retried.
 */
class ConversionManager(
    private val appContext: Context,
    private val repository: StickerRepository,
    private val conversionEngine: StickerConversionEngine
) {
    private companion object {
        const val TAG = "Tel2What:ConversionMgr"
        const val BATCH_SIZE = 30
        const val MAX_CONCURRENT_WORKERS = 4
        const val NETWORK_ATTEMPTS = 3
        const val DEFAULT_EMOJI = "😀"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val trayMutex = Mutex()

    private val _progressData = MutableStateFlow(ConversionProgress())
    val progressData: StateFlow<ConversionProgress> = _progressData.asStateFlow()

    private val _stickers = MutableStateFlow<List<StickerEntity>>(emptyList())
    val stickers: StateFlow<List<StickerEntity>> = _stickers.asStateFlow()

    @Volatile private var activeJob: Job? = null
    @Volatile private var pending: List<TelegramSticker> = emptyList()
    @Volatile private var totalInPack = 0
    @Volatile private var currentPackName = ""
    @Volatile private var currentPackTitle = ""
    @Volatile private var currentPackIsAnimated = false

    /**
     * Opens [packName]. Calling it again for the pack already on screen is a no-op, so rotation
     * and back navigation never duplicate work; [forceRestart] reloads and retries unfinished stickers.
     */
    fun initAndStart(packName: String, packTitle: String, forceRestart: Boolean = false) {
        if (!forceRestart && packName == currentPackName && !_progressData.value.isError) return

        activeJob?.cancel()
        currentPackName = packName
        currentPackTitle = packTitle
        pending = emptyList()
        totalInPack = 0
        _stickers.value = emptyList()
        _progressData.value = ConversionProgress()

        activeJob = scope.launch {
            try {
                val set = withRetry { repository.fetchTelegramPackMetadata(packName).getOrThrow() }
                if (set.stickers.isEmpty()) {
                    failPack(R.string.error_empty_pack)
                    return@launch
                }
                currentPackIsAnimated = set.stickers.any { it.isAnimated || it.isVideo }
                val ready = prepareResume(packName, packTitle)
                val readyIds = ready.map { File(it.imageFile).nameWithoutExtension }.toSet()
                pending = set.stickers.filter { it.fileUniqueId !in readyIds }
                totalInPack = set.stickers.size
                _stickers.value = ready
                _progressData.value = ConversionProgress(
                    overallTotal = totalInPack,
                    overallCompleted = ready.size,
                    readyCount = ready.size,
                    isBatchFinished = pending.isEmpty(),
                    isAllFinished = pending.isEmpty()
                )
                if (pending.isNotEmpty()) runBatch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not open pack $packName", e)
                failPack(e.userMessage())
            }
        }
    }

    fun downloadNextBatch() {
        if (activeJob?.isActive == true || pending.isEmpty() || _progressData.value.isStopped) return
        activeJob = scope.launch {
            try {
                runBatch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Batch failed", e)
                failPack(R.string.conversion_failed)
            }
        }
    }

    fun stopConversion() {
        val job = activeJob ?: return
        activeJob = null
        scope.launch {
            job.cancel()
            job.join()
            val stoppedIds = stateMutex.withLock {
                val ids = mutableListOf<Long>()
                _stickers.update { list ->
                    list.map {
                        if (it.status == STATUS_DOWNLOADING || it.status == STATUS_CONVERTING) {
                            if (it.id > 0) ids += it.id
                            it.copy(status = STATUS_STOPPED)
                        } else {
                            it
                        }
                    }
                }
                ids
            }
            stoppedIds.forEach { repository.updateStickerStatus(it, STATUS_STOPPED) }
            _progressData.update { it.copy(isStopped = true, isBatchFinished = true) }
            StickerConversionService.stop(appContext)
        }
    }

    /** Cancels and clears in-memory state if [packId] is the pack being converted (e.g. it was deleted). */
    suspend fun forget(packId: String) {
        if (packId != currentPackName) return
        activeJob?.let {
            activeJob = null
            it.cancel()
            it.join()
        }
        currentPackName = ""
        pending = emptyList()
        _stickers.value = emptyList()
        _progressData.value = ConversionProgress()
        StickerConversionService.stop(appContext)
    }

    /** Ensures the pack row exists and drops unfinished rows so they are retried. Returns READY stickers. */
    private suspend fun prepareResume(packName: String, packTitle: String): List<StickerEntity> {
        if (repository.getPackById(packName) == null) {
            repository.insertPack(
                StickerPackEntity(
                    identifier = packName,
                    name = packTitle,
                    publisher = "Telegram",
                    trayImageFile = "",
                    publisherEmail = "",
                    publisherWebsite = "",
                    privacyPolicyWebsite = "",
                    licenseAgreementWebsite = "",
                    animatedStickerPack = currentPackIsAnimated,
                    imageDataVersion = "1",
                    avoidCache = false,
                    sizeBytes = 0,
                    dateAdded = System.currentTimeMillis()
                )
            )
        }
        val existing = repository.getStickersForPackSync(packName)
        val (ready, unfinished) = existing.partition { it.status == STATUS_READY && File(it.imageFile).exists() }
        unfinished.forEach { if (it.imageFile.isNotEmpty()) File(it.imageFile).delete() }
        repository.deleteStickers(unfinished.map { it.id })
        return ready
    }

    private suspend fun runBatch() {
        val batch = pending.take(BATCH_SIZE)
        if (batch.isEmpty()) return
        pending = pending.drop(batch.size)
        val packName = currentPackName
        StickerConversionService.start(appContext, currentPackTitle)

        val placeholders = batch.map {
            StickerEntity(
                packId = packName,
                imageFile = "",
                emojis = it.emoji ?: DEFAULT_EMOJI,
                accessibilityText = "Sticker",
                status = STATUS_DOWNLOADING,
                isAnimated = it.isAnimated || it.isVideo
            )
        }
        val ids = repository.insertStickers(placeholders)
        val withIds = placeholders.mapIndexed { i, p -> p.copy(id = ids.getOrElse(i) { 0L }) }
        stateMutex.withLock { _stickers.update { it + withIds } }

        val batchStart = System.currentTimeMillis()
        val batchDone = AtomicInteger(0)
        val overallDone = AtomicInteger(_progressData.value.overallCompleted)
        _progressData.update {
            it.copy(
                batchTotal = batch.size,
                batchCompleted = 0,
                isBatchFinished = false,
                isAllFinished = false,
                errorRes = null,
                isStopped = false
            )
        }

        val cacheDir = File(appContext.cacheDir, "telegram/$packName").apply { mkdirs() }
        val finalDir = File(appContext.filesDir, "packs/$packName").apply { mkdirs() }
        val workers = Semaphore(MAX_CONCURRENT_WORKERS)

        // Children of the batch job: stopping or switching packs cancels every worker.
        coroutineScope {
            batch.mapIndexed { index, sticker ->
                async {
                    workers.withPermit {
                        val id = withIds[index].id
                        if (!processSticker(sticker, id, cacheDir, finalDir)) setStatus(id, STATUS_FAILED, null)
                        reportProgress(batchDone.incrementAndGet(), batch.size, overallDone.incrementAndGet(), batchStart)
                    }
                }
            }.awaitAll()
        }

        val sizeBytes = finalDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        repository.updatePackSize(packName, sizeBytes)
        _progressData.update { it.copy(isBatchFinished = true, isAllFinished = pending.isEmpty()) }
        StickerConversionService.stop(appContext)
    }

    /** Downloads and converts one sticker. Returns false on failure; only cancellation propagates. */
    private suspend fun processSticker(sticker: TelegramSticker, id: Long, cacheDir: File, finalDir: File): Boolean {
        var cacheFile: File? = null
        return try {
            val filePath = withRetry { repository.fetchFilePath(sticker.fileId) ?: error("No file path") }
            val extension = filePath.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
            val target = File(cacheDir, sticker.fileUniqueId + extension)
            cacheFile = target
            withRetry { if (!repository.downloadBinary(repository.getDownloadUrl(filePath), target)) error("Download failed") }
            setStatus(id, STATUS_CONVERTING, null)
            val output = File(finalDir, "${sticker.fileUniqueId}.webp")
            val result = conversionEngine.convertSticker(target, output, currentPackIsAnimated)
            if (result is StickerConversionResult.Success) {
                ensureTrayIcon(finalDir, output)
                setStatus(id, STATUS_READY, output.absolutePath)
                true
            } else {
                output.delete()
                Log.w(TAG, "Sticker ${sticker.fileUniqueId} failed: $result")
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sticker ${sticker.fileUniqueId} failed", e)
            false
        } finally {
            cacheFile?.delete()
        }
    }

    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var lastError: Exception? = null
        repeat(NETWORK_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (attempt < NETWORK_ATTEMPTS - 1) delay(500L shl attempt)
            }
        }
        throw lastError ?: error("Operation failed")
    }

    private suspend fun setStatus(id: Long, status: String, imagePath: String?) {
        stateMutex.withLock {
            _stickers.update { list ->
                list.map { if (it.id == id) it.copy(status = status, imageFile = imagePath ?: it.imageFile) else it }
            }
        }
        if (id <= 0) return
        if (imagePath != null) {
            repository.updateStickerStatusAndFile(id, status, imagePath)
        } else {
            repository.updateStickerStatus(id, status)
        }
    }

    private suspend fun ensureTrayIcon(packDir: File, stickerFile: File) = trayMutex.withLock {
        val pack = repository.getPackById(currentPackName) ?: return@withLock
        if (pack.trayImageFile.isNotEmpty() && File(pack.trayImageFile).exists()) return@withLock
        val trayFile = File(packDir, "tray.webp")
        if (ImageProcessor.processTrayIcon(stickerFile, trayFile)) {
            repository.updatePack(pack.copy(trayImageFile = trayFile.absolutePath))
        }
    }

    private fun reportProgress(batchDone: Int, batchTotal: Int, overallDone: Int, batchStart: Long) {
        val elapsedSec = ((System.currentTimeMillis() - batchStart) / 1000.0).coerceAtLeast(0.001)
        val speed = batchDone / elapsedSec
        val ready = _stickers.value.count { it.status == STATUS_READY }
        _progressData.update {
            it.copy(
                overallCompleted = overallDone,
                overallTotal = totalInPack,
                batchCompleted = batchDone,
                batchTotal = batchTotal,
                readyCount = ready,
                etaSeconds = if (speed > 0) ((batchTotal - batchDone) / speed).toLong() else null
            )
        }
        StickerConversionService.updateProgress(appContext, overallDone, totalInPack, currentPackTitle)
    }

    private fun failPack(@StringRes message: Int) {
        _progressData.update { it.copy(errorRes = message, isBatchFinished = true) }
        StickerConversionService.stop(appContext)
    }
}

const val STATUS_DOWNLOADING = "DOWNLOADING"
const val STATUS_CONVERTING = "CONVERTING"
const val STATUS_READY = "READY"
const val STATUS_FAILED = "FAILED"
const val STATUS_STOPPED = "STOPPED"
