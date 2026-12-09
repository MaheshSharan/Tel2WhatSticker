package com.maheshsharan.tel2what.data.repository

import com.maheshsharan.tel2what.data.local.dao.StickerDao
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import kotlinx.coroutines.flow.Flow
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
    suspend fun downloadTelegramFile(fileId: String, destBaseFile: File): FileDownloader.DownloadOutcome =
        fileDownloader.downloadProxyFile(telegramBotApi.stickerFilePath(fileId), destBaseFile)

    suspend fun insertPack(pack: StickerPackEntity) {
        stickerDao.upsertPack(pack)
    }

    suspend fun updatePack(pack: StickerPackEntity) {
        stickerDao.updatePack(pack)
    }

    suspend fun updatePackSize(packId: String, sizeBytes: Long) {
        stickerDao.updatePackSize(packId, sizeBytes)
    }

    suspend fun getReadyStickerCount(packId: String): Int = stickerDao.getReadyStickerCount(packId)

    suspend fun insertStickers(stickers: List<StickerEntity>): LongArray =
        stickerDao.insertStickers(stickers)

    suspend fun updateStickerStatus(stickerId: Long, status: String) {
        stickerDao.updateStickerStatus(stickerId, status)
    }

    suspend fun updateStickerStatusAndFile(stickerId: Long, status: String, imageFile: String) {
        stickerDao.updateStickerStatusAndFile(stickerId, status, imageFile)
    }

    suspend fun setSelection(packId: String, ids: List<Long>) {
        stickerDao.setSelection(packId, ids)
    }

    suspend fun getSelectedReadyStickersForPackSync(packId: String): List<StickerEntity> =
        stickerDao.getSelectedReadyStickersForPackSync(packId)

    suspend fun getAllPacksSync(): List<StickerPackEntity> = stickerDao.getAllPacksSync()

    suspend fun deletePack(packId: String) {
        stickerDao.deletePack(packId)
    }

    suspend fun deleteStickers(ids: List<Long>) {
        if (ids.isNotEmpty()) stickerDao.deleteStickers(ids)
    }

    suspend fun getStickersForPackSync(packId: String): List<StickerEntity> =
        stickerDao.getStickersForPackSync(packId)
}
