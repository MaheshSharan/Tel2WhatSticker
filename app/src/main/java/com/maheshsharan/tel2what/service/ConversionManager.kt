package com.maheshsharan.tel2what.service

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil

/**
 * App-scoped owner of Telegram pack download + conversion.
 *
 * Uses a two-stage producer/consumer pipeline: parallel download workers stream
 * stickers from the proxy to disk while conversion workers encode them concurrently.
 * Downloads never wait for encoding, so the speed readout shows the network alone.
 */
class ConversionManager(
    private val appContext: Context,
    private val repository: StickerRepository,
    private val conversionEngine: StickerConversionEngine,
    private val preferences: AppPreferences
) {
    private companion object {
        const val TAG = "Tel2What:ConversionMgr"
        const val BATCH_SIZE = 30
        // Stickers are small files, so latency is the limit, not bandwidth: many requests at once.
        const val DOWNLOAD_WORKERS = 12
        const val CONVERSION_WORKERS = 4
        const val SPEED_TICK_MS = 1000L
        const val NETWORK_ATTEMPTS = 3
        // The proxy's rate-limit window is 60 s; wait it out instead of failing the sticker.
        const val RATE_LIMIT_WAITS = 7
        const val RATE_LIMIT_DELAY_MS = 10_000L
        const val DEFAULT_EMOJI = "😀"
    }

    private data class QueuedDownload(
        val sticker: TelegramSticker,
        val entityId: Long,
        val cacheFile: File?
    )

    private data class BatchRunConfig(
        val batch: List<TelegramSticker>,
        val entities: List<StickerEntity>,
        val cacheDir: File,
        val finalDir: File
    )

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

    /** False when the user chose to convert 30 stickers at a time. */
    @Volatile var autoContinueAll = false
        private set

    fun initAndStart(
        packName: String,
        packTitle: String,
        convertAll: Boolean = false,
        forceRestart: Boolean = false
    ) {
        if (!forceRestart && packName == currentPackName && !_progressData.value.isError) return

        val previous = activeJob
        activeJob = null
        currentPackName = packName
        currentPackTitle = packTitle
        autoContinueAll = convertAll
        pending = emptyList()
        totalInPack = 0
        _stickers.value = emptyList()
        _progressData.value = ConversionProgress(packName, packTitle)

        activeJob = scope.launch {
            previous?.let {
                it.cancel()
                it.join()
            }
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
                    packName = packName,
                    packTitle = packTitle,
                    overallTotal = totalInPack,
                    overallCompleted = ready.size,
                    readyCount = ready.size,
                    isBatchFinished = pending.isEmpty(),
                    isAllFinished = pending.isEmpty()
                )
                if (pending.isNotEmpty()) runPendingBatches()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not open pack $packName", e)
                failPack(e.userMessage())
            }
        }
    }

    fun downloadNextBatch() {
        if (activeJob?.isActive == true || pending.isEmpty()) return
        if (_progressData.value.isStopped || _progressData.value.isStopping) return
        activeJob = scope.launch {
            try {
                runPendingBatches()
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
        _progressData.update { it.copy(isStopping = true) }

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
            _progressData.update {
                it.copy(isStopping = false, isStopped = true, isBatchFinished = true, downloadBytesPerSec = 0L)
            }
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

    private suspend fun runPendingBatches() {
        val done = _progressData.value.overallCompleted
        val toDo = if (autoContinueAll) pending.size else minOf(BATCH_SIZE, pending.size)
        StickerConversionService.start(appContext, currentPackTitle, done, done + toDo)
        try {
            do {
                runSingleBatch()
            } while (autoContinueAll && pending.isNotEmpty())
        } finally {
            StickerConversionService.stop(appContext)
        }
    }

    /** Ensures the pack row exists and drops unfinished rows so they are retried. Returns READY stickers. */
    private suspend fun prepareResume(packName: String, packTitle: String): List<StickerEntity> {
        if (repository.getPackById(packName) == null) {
            repository.insertPack(
                StickerPackEntity(
                    identifier = packName,
                    name = packTitle,
                    publisher = preferences.defaultAuthor.ifBlank { "Telegram" },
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

    private suspend fun runSingleBatch() {
        val batch = if (autoContinueAll) pending else pending.take(BATCH_SIZE)
        if (batch.isEmpty()) return
        pending = pending.drop(batch.size)
        val packName = currentPackName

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
        val doneBefore = _progressData.value.overallCompleted
        val downloadedBytes = AtomicLong(0L)
        _progressData.update {
            it.copy(
                batchTotal = batch.size,
                batchCompleted = 0,
                downloadBytesPerSec = 0L,
                downloadsFinished = false,
                isBatchFinished = false,
                isAllFinished = false,
                errorRes = null,
                isStopping = false,
                isStopped = false
            )
        }

        val cacheDir = File(appContext.cacheDir, "telegram/$packName").apply { mkdirs() }
        val finalDir = File(appContext.filesDir, "packs/$packName").apply { mkdirs() }

        executeProducerConsumerBatch(
            config = BatchRunConfig(batch, withIds, cacheDir, finalDir),
            downloadedBytes = downloadedBytes,
            onItemFinished = {
                reportProgress(batchDone.incrementAndGet(), batch.size, doneBefore, batchStart)
            }
        )

        val sizeBytes = finalDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        repository.getPackById(packName)?.let { repository.updatePack(it.copy(sizeBytes = sizeBytes)) }
        _progressData.update {
            it.copy(isBatchFinished = true, isAllFinished = pending.isEmpty(), downloadBytesPerSec = 0L)
        }
    }

    private suspend fun executeProducerConsumerBatch(
        config: BatchRunConfig,
        downloadedBytes: AtomicLong,
        onItemFinished: () -> Unit
    ) = coroutineScope {
        val downloadQueue = Channel<QueuedDownload>(Channel.UNLIMITED) { it.cacheFile?.delete() }
        val tasks = Channel<Pair<TelegramSticker, Long>>(Channel.UNLIMITED)
        config.batch.forEachIndexed { index, sticker -> tasks.trySend(sticker to config.entities[index].id) }
        tasks.close()

        val speedTicker = launch {
            var previous = 0L
            while (isActive) {
                delay(SPEED_TICK_MS)
                val total = downloadedBytes.get()
                val speed = (total - previous) * 1000L / SPEED_TICK_MS
                previous = total
                _progressData.update { it.copy(downloadBytesPerSec = speed) }
            }
        }

        val remainingProducers = AtomicInteger(DOWNLOAD_WORKERS)
        repeat(DOWNLOAD_WORKERS) {
            launch {
                try {
                    for ((sticker, id) in tasks) {
                        val file = downloadStickerToCache(sticker, config.cacheDir) { bytes ->
                            downloadedBytes.addAndGet(bytes)
                        }
                        downloadQueue.send(QueuedDownload(sticker, id, file))
                    }
                } finally {
                    if (remainingProducers.decrementAndGet() == 0) {
                        downloadQueue.close()
                        if (isActive) _progressData.update { it.copy(downloadsFinished = true) } // false after Stop
                    }
                }
            }
        }

        val workers = List(CONVERSION_WORKERS) {
            launch {
                for (item in downloadQueue) {
                    val ok = convertDownloadedSticker(item, config.finalDir)
                    if (!ok) setStatus(item.entityId, STATUS_FAILED, null)
                    onItemFinished()
                }
            }
        }
        try {
            workers.forEach { it.join() }
        } finally {
            downloadQueue.cancel() // after Stop, deletes downloads that were never converted
            speedTicker.cancel()
        }
    }

    private suspend fun downloadStickerToCache(
        sticker: TelegramSticker,
        cacheDir: File,
        onBytesRead: (Long) -> Unit
    ): File? = try {
        val base = File(cacheDir, sticker.fileUniqueId)
        var waits = 0 // shared by all attempts, so a lasting limit fails the sticker after about a minute
        val outcome = withRetry {
            var res = repository.downloadTelegramFile(sticker.fileId, base, onBytesRead)
            while (res.rateLimited && waits++ < RATE_LIMIT_WAITS) {
                delay(RATE_LIMIT_DELAY_MS)
                res = repository.downloadTelegramFile(sticker.fileId, base, onBytesRead)
            }
            if (!res.success) error("Download failed")
            res
        }
        val file = if (outcome.extension.isNotEmpty()) File(cacheDir, sticker.fileUniqueId + outcome.extension) else base
        file.takeIf { it.exists() && it.length() > 0L }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Download failed for ${sticker.fileUniqueId}", e)
        null
    }

    private suspend fun convertDownloadedSticker(item: QueuedDownload, finalDir: File): Boolean {
        val cacheFile = item.cacheFile ?: return false
        return try {
            setStatus(item.entityId, STATUS_CONVERTING, null)
            val output = File(finalDir, "${item.sticker.fileUniqueId}.webp")
            // By sticker, not by pack: a mixed Telegram pack is exported as separate still and animated packs.
            val result = conversionEngine.convertSticker(cacheFile, output, item.sticker.isAnimated || item.sticker.isVideo)
            if (result is StickerConversionResult.Success) {
                ensureTrayIcon(finalDir, output)
                setStatus(item.entityId, STATUS_READY, output.absolutePath)
                true
            } else {
                output.delete()
                Log.w(TAG, "Sticker ${item.sticker.fileUniqueId} failed: $result")
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Convert failed for ${item.sticker.fileUniqueId}", e)
            false
        } finally {
            cacheFile.delete()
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
                if (attempt < NETWORK_ATTEMPTS - 1) delay(400L shl attempt)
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
        repository.updateStickerStatus(id, status, imagePath)
    }

    private suspend fun ensureTrayIcon(packDir: File, stickerFile: File) = trayMutex.withLock {
        val pack = repository.getPackById(currentPackName) ?: return@withLock
        if (pack.trayImageFile.isNotEmpty() && File(pack.trayImageFile).exists()) return@withLock
        val trayFile = File(packDir, "tray.webp")
        if (ImageProcessor.processTrayIcon(stickerFile, trayFile)) {
            repository.updatePack(pack.copy(trayImageFile = trayFile.absolutePath))
        }
    }

    private fun reportProgress(batchDone: Int, batchTotal: Int, doneBefore: Int, batchStart: Long) {
        val elapsedSec = ((System.currentTimeMillis() - batchStart) / 1000.0).coerceAtLeast(0.001)
        val rate = batchDone / elapsedSec
        _progressData.update {
            val done = maxOf(it.batchCompleted, batchDone) // workers report in parallel; never count backwards
            it.copy(
                overallCompleted = doneBefore + done,
                overallTotal = totalInPack,
                batchCompleted = done,
                batchTotal = batchTotal,
                readyCount = _stickers.value.count { sticker -> sticker.status == STATUS_READY },
                etaSeconds = ceil((batchTotal - batchDone) / rate).toLong().coerceAtLeast(1) // never "0:00" while it works
            )
        }
        StickerConversionService.updateProgress(appContext, doneBefore + batchDone, doneBefore + batchTotal, currentPackTitle)
    }

    private fun failPack(@StringRes message: Int) {
        _progressData.update { it.copy(errorRes = message, isBatchFinished = true, isStopping = false, downloadBytesPerSec = 0L) }
        StickerConversionService.stop(appContext)
    }
}

const val STATUS_DOWNLOADING = "DOWNLOADING"
const val STATUS_CONVERTING = "CONVERTING"
const val STATUS_READY = "READY"
const val STATUS_FAILED = "FAILED"
const val STATUS_STOPPED = "STOPPED"
