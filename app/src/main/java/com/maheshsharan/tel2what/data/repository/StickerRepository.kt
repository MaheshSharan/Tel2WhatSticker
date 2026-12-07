package com.maheshsharan.tel2what.data.repository

import com.maheshsharan.tel2what.data.local.dao.StickerDao
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.network.FileDownloader
import com.maheshsharan.tel2what.data.network.TelegramBotApi
import kotlinx.coroutines.flow.Flow

class StickerRepository(
    private val stickerDao: StickerDao,
    private val telegramBotApi: TelegramBotApi,
    private val fileDownloader: FileDownloader
) {

    fun getAllPacks(): Flow<List<StickerPackEntity>> {
        return stickerDao.getAllPacks()
    }
    
    suspend fun getPackById(packId: String): StickerPackEntity? {
        return stickerDao.getPackById(packId)
    }

    suspend fun fetchTelegramPackMetadata(packName: String): Result<com.maheshsharan.tel2what.data.network.model.TelegramStickerSet> = telegramBotApi.getStickerSet(packName)

    suspend fun fetchFilePath(fileId: String) = telegramBotApi.getFilePath(fileId)
    
    fun getDownloadUrl(filePath: String) = telegramBotApi.getDownloadUrl(filePath)
    
    suspend fun downloadBinary(url: String, destFile: java.io.File) = fileDownloader.downloadFile(url, destFile)

    suspend fun insertPack(pack: StickerPackEntity) {
        stickerDao.upsertPack(pack)
    }

    suspend fun updatePack(pack: StickerPackEntity) {
        stickerDao.updatePack(pack)
    }

    suspend fun updatePackSize(packId: String, sizeBytes: Long) {
        stickerDao.updatePackSize(packId, sizeBytes)
    }

    suspend fun getReadyStickerCount(packId: String): Int {
        return stickerDao.getReadyStickerCount(packId)
    }

    suspend fun insertStickers(stickers: List<StickerEntity>): LongArray {
        return stickerDao.insertStickers(stickers)
    }

    suspend fun updateStickerStatus(stickerId: Long, status: String) {
        stickerDao.updateStickerStatus(stickerId, status)
    }

    suspend fun updateStickerStatusAndFile(stickerId: Long, status: String, imageFile: String) {
        stickerDao.updateStickerStatusAndFile(stickerId, status, imageFile)
    }

    suspend fun clearSelection(packId: String) {
        stickerDao.clearSelection(packId)
    }

    suspend fun setStickerSelected(stickerId: Long, isSelected: Boolean) {
        stickerDao.setStickerSelected(stickerId, isSelected)
    }

    suspend fun getSelectedReadyStickersForPackSync(packId: String): List<StickerEntity> {
        return stickerDao.getSelectedReadyStickersForPackSync(packId)
    }

    suspend fun getAllPacksSync(): List<StickerPackEntity> {
        return stickerDao.getAllPacksSync()
    }

    suspend fun deletePack(packId: String) {
        stickerDao.deletePack(packId)
    }

    suspend fun deleteStickersForPack(packId: String) {
        stickerDao.deleteStickersForPack(packId)
    }

    suspend fun getStickersForPackSync(packId: String): List<StickerEntity> {
        return stickerDao.getStickersForPackSync(packId)
    }
}
