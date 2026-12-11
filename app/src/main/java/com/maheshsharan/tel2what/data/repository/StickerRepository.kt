package com.maheshsharan.tel2what.data.repository

import com.maheshsharan.tel2what.data.local.dao.StickerDao
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import com.maheshsharan.tel2what.engine.BatchPartitioner
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class StickerRepository(
    private val stickerDao: StickerDao,
    private val telegramBotApi: TelegramBotApi,
    private val fileDownloader: FileDownloader
) {

    fun getAllPacks(): Flow<List<StickerPackEntity>> = stickerDao.getAllPacks()

    suspend fun getPackById(packId: String): StickerPackEntity? = stickerDao.getPackById(packId)

    suspend fun fetchTelegramPackMetadata(packName: String): Result<TelegramStickerSet> =
        telegramBotApi.getStickerSet(packName)

    /** Downloads a sticker or preview directly from the authenticated proxy in one hop. */
    suspend fun downloadTelegramFile(
        fileId: String,
        destBaseFile: File,
        onBytesRead: ((Long) -> Unit)? = null
    ): FileDownloader.DownloadOutcome =
        fileDownloader.downloadProxyFile(telegramBotApi.stickerFilePath(fileId), destBaseFile, onBytesRead)

    suspend fun insertPack(pack: StickerPackEntity) {
        stickerDao.upsertPack(pack)
    }

    suspend fun updatePack(pack: StickerPackEntity) {
        stickerDao.updatePack(pack)
    }

    suspend fun getReadyStickerCount(packId: String): Int = stickerDao.getReadyStickerCount(packId)

    suspend fun insertStickers(stickers: List<StickerEntity>): LongArray =
        stickerDao.insertStickers(stickers)

    suspend fun updateStickerStatus(stickerId: Long, status: String, imageFile: String? = null) {
        if (imageFile == null) {
            stickerDao.updateStickerStatus(stickerId, status)
        } else {
            stickerDao.updateStickerStatusAndFile(stickerId, status, imageFile)
        }
    }

    suspend fun setSelection(packId: String, ids: List<Long>) {
        stickerDao.setSelection(packId, ids)
    }

    suspend fun getChildPacksSync(parentPackId: String): List<StickerPackEntity> =
        stickerDao.getChildPacksSync(parentPackId)

    suspend fun getReadyStickersForExportPackSync(exportPackId: String): List<StickerEntity> =
        stickerDao.getReadyStickersForExportPackSync(exportPackId)

    suspend fun getAllPacksSync(): List<StickerPackEntity> = stickerDao.getAllPacksSync()

    suspend fun deletePack(packId: String) {
        stickerDao.deletePack(packId)
    }

    suspend fun deleteStickers(ids: List<Long>) {
        if (ids.isNotEmpty()) stickerDao.deleteStickers(ids)
    }

    suspend fun getStickersForPackSync(packId: String): List<StickerEntity> =
        stickerDao.getStickersForPackSync(packId)

    /**
     * Partitions currently selected ready stickers into WhatsApp-sized child batches (3..30).
     * Existing exported batches are preserved; unexported child batches are rebuilt cleanly.
     */
    suspend fun prepareExportBatches(parentPackId: String, appFilesDir: File): List<StickerPackEntity> =
        withContext(Dispatchers.IO) {
            val parent = stickerDao.getPackById(parentPackId) ?: return@withContext emptyList()
            val selected = stickerDao.getSelectedReadyStickersForPackSync(parentPackId)
            val existingChildren = stickerDao.getChildPacksSync(parentPackId)
            val (exportedChildren, unexportedChildren) = existingChildren.partition { it.isExported }

            unexportedChildren.forEach { stickerDao.clearExportPackForBatch(it.identifier) }
            stickerDao.deleteUnexportedChildPacks(parentPackId)

            val exportedIds = exportedChildren.map { it.identifier }.toSet()
            val newStickers = selected.filter { it.exportPackId !in exportedIds }
            if (newStickers.size < BatchPartitioner.MIN_STICKERS) {
                return@withContext stickerDao.getChildPacksSync(parentPackId)
            }

            val chunks = BatchPartitioner.partition(newStickers)
            var nextNum = nextBatchNumber(exportedChildren, parentPackId)
            val packDir = File(appFilesDir, "packs/$parentPackId").apply { mkdirs() }
            val multiBatch = (exportedChildren.size + chunks.size) > 1

            for (chunk in chunks) {
                val num = nextNum++
                val batchId = "${parentPackId}__b$num"
                val trayFile = File(packDir, "tray_b$num.webp")
                val trayOk = chunk.any { ImageProcessor.processTrayIcon(File(it.imageFile), trayFile) }
                val animated = chunk.any { it.isAnimated }
                val batchName = if (multiBatch) "${parent.name} ($num)" else parent.name
                val batchPack = parent.copy(
                    identifier = batchId,
                    name = batchName,
                    trayImageFile = if (trayOk) trayFile.absolutePath else parent.trayImageFile,
                    animatedStickerPack = animated,
                    imageDataVersion = "1",
                    dateAdded = System.currentTimeMillis() + num,
                    parentPackId = parentPackId,
                    isExported = false
                )
                stickerDao.upsertPack(batchPack)
                stickerDao.assignExportPack(batchId, chunk.map { it.id })
            }
            stickerDao.getChildPacksSync(parentPackId)
        }

    private fun nextBatchNumber(existing: List<StickerPackEntity>, parentPackId: String): Int {
        val prefix = "${parentPackId}__b"
        val maxExisting = existing.mapNotNull { it.identifier.removePrefix(prefix).toIntOrNull() }.maxOrNull() ?: 0
        return maxExisting + 1
    }
}
