package com.maheshsharan.tel2what.service

import android.content.Context
import android.util.Log
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.model.TelegramSticker
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.engine.StickerConversionResult
import com.maheshsharan.tel2what.ui.conversion.ConversionProgress
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
 * Application-scoped manager owning Telegram pack download & conversion jobs.
 * Decouples long-running work from Fragment/ViewModel lifecycles and keeps
 * state mutations thread-safe across parallel workers.
 */
class ConversionManager(
    private val appContext: Context,
    private val repository: StickerRepository,
    private val conversionEngine: StickerConversionEngine
) {
    private companion object {
        private const val TAG = "Tel2What:ConversionMgr"
        private const val BATCH_SIZE = 30
        private const val MAX_CONCURRENT_WORKERS = 4
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val trayMutex = Mutex()

    private val _progressData = MutableStateFlow(ConversionProgress())
    val progressData: StateFlow<ConversionProgress> = _progressData.asStateFlow()

    private val _stickers = MutableStateFlow<List<StickerEntity>>(emptyList())
    val stickers: StateFlow<List<StickerEntity>> = _stickers.asStateFlow()

    private var activeJob: Job? = null
    private var currentIndex = 0
    private var allTelegramStickers = listOf<TelegramSticker>()
    private var currentPackTitle = ""
    private var currentPackName = ""
    private var currentPackIsAnimated = false
    private var batchStartTimeMillis: Long = 0L

    @Volatile
    private var isStopped = false

    fun initAndStart(packName: String, packTitle: String, forceRestart: Boolean = false) {
        val currentProgress = _progressData.value
        val alreadyActiveForSamePack = currentPackName == packName &&
            activeJob?.isActive == true &&
            !forceRestart &&
            !currentProgress.isStopped &&
            !currentProgress.isError

        if (alreadyActiveForSamePack) return

        // Cancel any previous pack job before starting a new one
        activeJob?.cancel()

        isStopped = false
        currentPackName = packName
        currentPackTitle = packTitle
        currentIndex = 0
        allTelegramStickers = emptyList()
        _stickers.value = emptyList()
        _progressData.value = ConversionProgress()

        StickerConversionService.start(appContext, packTitle)

        activeJob = scope.launch {
            try {
                val result = repository.fetchTelegramPackMetadata(packName)
                if (result.isSuccess) {
                    val set = result.getOrNull()
                    if (set != null) {
                        allTelegramStickers = set.stickers
                        currentPackIsAnimated = set.stickerType != "regular" ||
                            allTelegramStickers.any { it.isAnimated || it.isVideo }

                        _progressData.update {
                            it.copy(
                                overallTotal = allTelegramStickers.size,
                                overallCompleted = 0,
                                batchTotal = 0,
                                batchCompleted = 0,
                                readyCount = 0,
                                isBatchFinished = false,
                                isAllFinished = false,
                                isError = false,
                                errorMessage = "",
                                isStopped = false
                            )
                        }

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

                        runNextBatchInternal()
                    } else {
                        failPack("Failed to parse Telegram pack metadata.")
                    }
                } else {
                    failPack(result.exceptionOrNull()?.message ?: "Failed to fetch pack details.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "initAndStart failed", e)
                failPack(e.message ?: "Unexpected error starting conversion.")
            }
        }
    }

    fun downloadNextBatch() {
        if (isStopped) return
        if (activeJob?.isActive == true) return
        activeJob = scope.launch {
            runNextBatchInternal()
        }
    }

    private suspend fun runNextBatchInternal() {
        if (isStopped) return

        val remaining = allTelegramStickers.size - currentIndex
        if (remaining <= 0) {
            _progressData.update { it.copy(isBatchFinished = true, isAllFinished = true) }
            StickerConversionService.stop(appContext)
            return
        }

        val limit = minOf(BATCH_SIZE, remaining)
        val batch = allTelegramStickers.subList(currentIndex, currentIndex + limit)
        currentIndex += limit

        val startIndexForThisBatch = _stickers.value.size
        batchStartTimeMillis = System.currentTimeMillis()

        val placeholders = batch.map {
            StickerEntity(
                packId = currentPackName,
                imageFile = "",
                emojis = it.emoji ?: "😀",
                accessibilityText = "Sticker",
                status = "DOWNLOADING",
                isSelected = false,
                isAnimated = it.isAnimated || it.isVideo
            )
        }

        stateMutex.withLock {
            _stickers.update { it + placeholders }
        }

        _progressData.update {
            it.copy(
                overallTotal = allTelegramStickers.size,
                batchCompleted = 0,
                batchTotal = placeholders.size,
                isBatchFinished = false,
                isAllFinished = false,
                isError = false,
                errorMessage = "",
                isStopped = false
            )
        }

        val cacheDir = File(appContext.cacheDir, "telegram/$currentPackName").apply { mkdirs() }
        val finalDir = File(appContext.filesDir, "packs/$currentPackName").apply { mkdirs() }

        val insertedIds = repository.insertStickers(placeholders)
        applyInsertedIds(startIndexForThisBatch, insertedIds)

        val batchCompletedCounter = AtomicInteger(0)
        val initialDone = _stickers.value.count { it.status == "READY" || it.status == "FAILED" }
        val overallCompletedCounter = AtomicInteger(initialDone)
        val concurrencySemaphore = Semaphore(MAX_CONCURRENT_WORKERS)

        val deferreds = batch.mapIndexed { index, telegramSticker ->
            scope.async {
                if (isStopped) return@async
                concurrencySemaphore.withPermit {
                    if (isStopped) return@withPermit
                    val globalIndex = startIndexForThisBatch + index
                    val stickerId = getStickerId(globalIndex)
                    var cacheFile: File? = null

                    try {
                        val filePathInfo = repository.fetchFilePath(telegramSticker.fileId)
                        if (filePathInfo == null) {
                            markFailed(globalIndex, stickerId)
                            return@withPermit
                        }

                        val downloadUrl = repository.getDownloadUrl(filePathInfo)
                        val extension = if (filePathInfo.contains(".")) {
                            "." + filePathInfo.substringAfterLast(".")
                        } else {
                            ""
                        }

                        cacheFile = File(cacheDir, "${telegramSticker.fileUniqueId}$extension")
                        val downloadSuccess = repository.downloadBinary(downloadUrl, cacheFile)
                        if (!downloadSuccess) {
                            markFailed(globalIndex, stickerId)
                            return@withPermit
                        }

                        setStatus(globalIndex, stickerId, "CONVERTING")
                        val finalFile = File(finalDir, "${telegramSticker.fileUniqueId}.webp")

                        val result = conversionEngine.convertSticker(
                            inputFile = cacheFile,
                            outputFile = finalFile,
                            isAnimatedPack = currentPackIsAnimated
                        )

                        if (result is StickerConversionResult.Success) {
                            ensureTrayIconIfMissing(finalDir, finalFile)
                            markReady(globalIndex, stickerId, finalFile.absolutePath)
                        } else {
                            Log.e(TAG, "Conversion failed idx=$index id=$stickerId result=$result")
                            markFailed(globalIndex, stickerId)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Worker exception idx=$index id=$stickerId", e)
                        markFailed(globalIndex, stickerId)
                    } finally {
                        cacheFile?.let { if (it.exists()) it.delete() }
                        if (!isStopped) {
                            val batchDone = batchCompletedCounter.incrementAndGet()
                            val overallDone = overallCompletedCounter.incrementAndGet()
                            updateProgress(batchDone, placeholders.size, overallDone, allTelegramStickers.size)
                        }
                    }
                }
            }
        }

        deferreds.awaitAll()

        if (!isStopped) {
            val totalSizeBytes = finalDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
            repository.updatePackSize(currentPackName, totalSizeBytes)

            val isAllFinished = currentIndex >= allTelegramStickers.size
            _progressData.update {
                it.copy(
                    isBatchFinished = true,
                    isAllFinished = isAllFinished
                )
            }
            if (isAllFinished) {
                StickerConversionService.stop(appContext)
            }
        }
    }

    fun stopConversion() {
        isStopped = true
        val jobToCancel = activeJob
        activeJob = null

        scope.launch {
            val toStopIds = stateMutex.withLock {
                val ids = mutableListOf<Long>()
                _stickers.update { list ->
                    list.map { sticker ->
                        if (sticker.status == "DOWNLOADING" || sticker.status == "CONVERTING") {
                            if (sticker.id > 0) ids.add(sticker.id)
                            sticker.copy(status = "STOPPED")
                        } else {
                            sticker
                        }
                    }
                }
                ids
            }

            toStopIds.forEach { id ->
                repository.updateStickerStatus(id, "STOPPED")
            }

            jobToCancel?.cancel()
            StickerConversionService.stop(appContext)

            _progressData.update {
                it.copy(
                    isStopped = true,
                    isBatchFinished = true
                )
            }
        }
    }

    private fun failPack(message: String) {
        _progressData.update {
            it.copy(
                isError = true,
                errorMessage = message,
                isBatchFinished = true
            )
        }
        StickerConversionService.stop(appContext)
    }

    private suspend fun applyInsertedIds(startIndex: Int, ids: LongArray) {
        if (ids.isEmpty()) return
        stateMutex.withLock {
            _stickers.update { currentList ->
                val mutable = currentList.toMutableList()
                ids.forEachIndexed { offset, id ->
                    val index = startIndex + offset
                    if (index in mutable.indices) {
                        mutable[index] = mutable[index].copy(id = id)
                    }
                }
                mutable
            }
        }
    }

    private suspend fun getStickerId(index: Int): Long = stateMutex.withLock {
        _stickers.value.getOrNull(index)?.id ?: 0L
    }

    private suspend fun setStatus(index: Int, stickerId: Long, status: String) {
        updateStickerInMemory(index, status, imagePath = null)
        if (stickerId > 0) {
            repository.updateStickerStatus(stickerId, status)
        }
    }

    private suspend fun markReady(index: Int, stickerId: Long, imagePath: String) {
        updateStickerInMemory(index, "READY", imagePath)
        if (stickerId > 0) {
            repository.updateStickerStatusAndFile(stickerId, "READY", imagePath)
        }
    }

    private suspend fun markFailed(index: Int, stickerId: Long) {
        updateStickerInMemory(index, "FAILED", imagePath = null)
        if (stickerId > 0) {
            repository.updateStickerStatus(stickerId, "FAILED")
        }
    }

    private suspend fun updateStickerInMemory(index: Int, status: String, imagePath: String?) {
        stateMutex.withLock {
            _stickers.update { currentList ->
                val item = currentList.getOrNull(index) ?: return@update currentList
                val mutable = currentList.toMutableList()
                mutable[index] = item.copy(
                    status = status,
                    imageFile = imagePath ?: item.imageFile
                )
                mutable
            }
        }
    }

    private suspend fun ensureTrayIconIfMissing(packDir: File, firstStickerFile: File) {
        trayMutex.withLock {
            val pack = repository.getPackById(currentPackName)
            if (pack != null && pack.trayImageFile.isEmpty()) {
                val trayFile = File(packDir, "tray.webp")
                if (ImageProcessor.processTrayIcon(firstStickerFile, trayFile)) {
                    repository.updatePack(pack.copy(trayImageFile = trayFile.absolutePath))
                }
            }
        }
    }

    private fun updateProgress(batchDone: Int, batchTotal: Int, overallDone: Int, overallTotal: Int) {
        val readyCount = _stickers.value.count { it.status == "READY" }
        val elapsedSeconds = ((System.currentTimeMillis() - batchStartTimeMillis) / 1000.0).coerceAtLeast(0.001)
        val speed = batchDone / elapsedSeconds
        val etaSeconds = if (speed > 0.0) {
            ((batchTotal - batchDone) / speed).toLong().coerceAtLeast(0)
        } else {
            null
        }

        _progressData.update {
            it.copy(
                overallCompleted = overallDone,
                overallTotal = overallTotal,
                batchCompleted = batchDone,
                batchTotal = batchTotal,
                readyCount = readyCount,
                speedStickersPerSec = speed,
                etaSeconds = etaSeconds
            )
        }

        StickerConversionService.updateProgress(appContext, overallDone, overallTotal, currentPackTitle)
    }
}
