package com.maheshsharan.tel2what.data.repository

import android.util.Log
import com.maheshsharan.tel2what.data.local.dao.StickerDao
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import com.maheshsharan.tel2what.engine.BatchPartitioner
import com.maheshsharan.tel2what.engine.ConversionConfig
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.engine.StickerConversionResult
import com.maheshsharan.tel2what.engine.WhatsAppStickerValidator
import com.maheshsharan.tel2what.service.STATUS_FAILED
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class StickerRepository(
    private val stickerDao: StickerDao,
    private val telegramBotApi: TelegramBotApi,
    private val fileDownloader: FileDownloader,
    private val conversionEngine: StickerConversionEngine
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

    suspend fun updatePackInfo(packId: String, name: String, publisher: String) {
        stickerDao.updatePackInfo(packId, name, publisher)
    }

    suspend fun markPackExported(packId: String) {
        stickerDao.markPackExported(packId)
    }

    /**
     * Partitions currently selected ready stickers into WhatsApp-sized child batches (3..30).
     * Batches already in WhatsApp are left alone; the others keep their name, author and icon
     * and only get their new stickers.
     */
    suspend fun prepareExportBatches(parentPackId: String, appFilesDir: File): List<StickerPackEntity> =
        withContext(Dispatchers.IO) {
            val parent = stickerDao.getPackById(parentPackId) ?: return@withContext emptyList()
            val children = stickerDao.getChildPacksSync(parentPackId)
            val exportedIds = children.filter { it.isExported }.map { it.identifier }.toSet()
            val (newStickers, broken) = stickerDao.getSelectedReadyStickersForPackSync(parentPackId)
                .filter { it.exportPackId !in exportedIds }
                .partition { makeUsable(it, conversionEngine) }
            broken.forEach { stickerDao.updateStickerStatus(it.id, STATUS_FAILED) }
            check(broken.isEmpty() || newStickers.size >= BatchPartitioner.MIN_STICKERS) { "Only ${newStickers.size} usable stickers" }
            val chunks = BatchPartitioner.partition(newStickers)

            val packDir = File(appFilesDir, "packs/$parentPackId").apply { mkdirs() }
            val isSplit = exportedIds.size + chunks.size > 1
            val batches = planExportBatches(parent, children, chunks, System.currentTimeMillis()).zip(chunks) { pack, chunk ->
                withTrayIcon(pack, chunk, parent, packDir, isSplit) to chunk.map { it.id }
            }
            stickerDao.replaceExportBatches(children.filter { !it.isExported }.map { it.identifier }, batches)
            stickerDao.getChildPacksSync(parentPackId)
        }
}

/**
 * Versions before 1.2.2 could save a sticker that makes WhatsApp reject its whole pack, so every file
 * is checked and a bad one converted again. False when it can't be saved.
 */
private suspend fun makeUsable(sticker: StickerEntity, engine: StickerConversionEngine): Boolean {
    val file = File(sticker.imageFile)
    val check = WhatsAppStickerValidator.validateOutput(file, sticker.isAnimated, ConversionConfig())
    if (check is StickerConversionResult.Success) return true
    val fixed = engine.convertSticker(file, file, sticker.isAnimated) is StickerConversionResult.Success
    Log.w("Tel2What:Repository", "$check Converted again: $fixed")
    return fixed
}

/**
 * Gives [pack] an icon, unless it already has one: the picture Home and My Packs show for the pack
 * when it is exported whole, else its own first usable sticker.
 */
private fun withTrayIcon(
    pack: StickerPackEntity,
    stickers: List<StickerEntity>,
    parent: StickerPackEntity,
    packDir: File,
    isSplit: Boolean
): StickerPackEntity {
    if (pack.trayImageFile.isNotEmpty() && File(pack.trayImageFile).exists()) return pack
    val trayFile = File(packDir, "tray_${pack.identifier.substringAfterLast("__")}.webp")
    val copied = !isSplit && runCatching { File(parent.trayImageFile).copyTo(trayFile, overwrite = true) }.isSuccess
    val created = copied || stickers.any { ImageProcessor.processTrayIcon(File(it.imageFile), trayFile) }
    return pack.copy(trayImageFile = if (created) trayFile.absolutePath else parent.trayImageFile)
}

/**
 * One WhatsApp batch per chunk, in order. The n-th chunk reuses the n-th batch that isn't in WhatsApp
 * yet, so going back to change the selection never throws away the user's name, author or icon.
 * New batches come back without a tray icon.
 */
internal fun planExportBatches(
    parent: StickerPackEntity,
    children: List<StickerPackEntity>,
    chunks: List<List<StickerEntity>>,
    now: Long
): List<StickerPackEntity> {
    val prefix = "${parent.identifier}__b"
    fun numberOf(pack: StickerPackEntity) = pack.identifier.removePrefix(prefix).toIntOrNull() ?: 0
    val (exported, reusable) = children.partition { it.isExported }
    val multiBatch = exported.size + chunks.size > 1
    var nextNumber = (children.maxOfOrNull { numberOf(it) } ?: 0) + 1
    return chunks.mapIndexed { i, chunk ->
        val previous = reusable.getOrNull(i)
        val number = previous?.let { numberOf(it) } ?: nextNumber++
        val defaultName = if (multiBatch) "${parent.name} ($number)" else parent.name
        val animated = chunk.any { it.isAnimated }
        if (previous != null) {
            val isDefaultName = previous.name == parent.name || previous.name == "${parent.name} ($number)"
            previous.copy(name = if (isDefaultName) defaultName else previous.name, animatedStickerPack = animated)
        } else {
            parent.copy(
                identifier = "$prefix$number",
                name = defaultName,
                trayImageFile = "",
                animatedStickerPack = animated,
                imageDataVersion = "1",
                dateAdded = now + number,
                parentPackId = parent.identifier,
                isExported = false
            )
        }
    }
}
