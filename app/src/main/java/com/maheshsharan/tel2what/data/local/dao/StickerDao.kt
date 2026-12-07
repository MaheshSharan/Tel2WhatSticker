package com.maheshsharan.tel2what.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StickerDao {

    // Use IGNORE so re-inserting an existing pack never triggers ForeignKey.CASCADE deletion.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPack(pack: StickerPackEntity): Long

    // Safe update: generates UPDATE...SET...WHERE, does NOT trigger ForeignKey CASCADE.
    // Use this for all modifications to an existing pack row that already has child sticker rows.
    @Update
    suspend fun updatePack(pack: StickerPackEntity)

    @Transaction
    suspend fun upsertPack(pack: StickerPackEntity) {
        if (insertPack(pack) == -1L) {
            updatePack(pack)
        }
    }

    @Query("UPDATE sticker_packs SET sizeBytes = :sizeBytes WHERE identifier = :packId")
    suspend fun updatePackSize(packId: String, sizeBytes: Long)

    @Query("SELECT COUNT(*) FROM stickers WHERE packId = :packId AND status = 'READY'")
    suspend fun getReadyStickerCount(packId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStickers(stickers: List<StickerEntity>): LongArray

    @Query("SELECT * FROM sticker_packs")
    fun getAllPacks(): Flow<List<StickerPackEntity>>

    @Query("SELECT * FROM sticker_packs WHERE identifier = :packId LIMIT 1")
    suspend fun getPackById(packId: String): StickerPackEntity?

    @Query("SELECT * FROM sticker_packs")
    suspend fun getAllPacksSync(): List<StickerPackEntity>

    // Blocking versions for ContentProvider (which cannot use coroutines)
    @Query("SELECT * FROM sticker_packs")
    fun getAllPacksSyncBlocking(): List<StickerPackEntity>

    @Query("SELECT * FROM sticker_packs WHERE identifier = :packId LIMIT 1")
    fun getPackByIdBlocking(packId: String): StickerPackEntity?

    @Query("SELECT * FROM stickers WHERE packId = :packId")
    fun getStickersForPack(packId: String): Flow<List<StickerEntity>>

    @Query("SELECT * FROM stickers WHERE packId = :packId")
    suspend fun getStickersForPackSync(packId: String): List<StickerEntity>

    // Blocking version for ContentProvider
    @Query("SELECT * FROM stickers WHERE packId = :packId")
    fun getStickersForPackSyncBlocking(packId: String): List<StickerEntity>

    @Query("SELECT * FROM stickers WHERE packId = :packId AND status = 'READY' AND isSelected = 1")
    suspend fun getSelectedReadyStickersForPackSync(packId: String): List<StickerEntity>

    // Blocking version for ContentProvider
    @Query("SELECT * FROM stickers WHERE packId = :packId AND status = 'READY' AND isSelected = 1")
    fun getSelectedReadyStickersForPackSyncBlocking(packId: String): List<StickerEntity>

    @Query("UPDATE stickers SET status = :status WHERE id = :stickerId")
    suspend fun updateStickerStatus(stickerId: Long, status: String)

    @Query("UPDATE stickers SET status = :status, imageFile = :imageFile WHERE id = :stickerId")
    suspend fun updateStickerStatusAndFile(stickerId: Long, status: String, imageFile: String)

    @Query("UPDATE stickers SET isSelected = 0 WHERE packId = :packId")
    suspend fun clearSelection(packId: String)

    @Query("UPDATE stickers SET isSelected = :isSelected WHERE id = :stickerId")
    suspend fun setStickerSelected(stickerId: Long, isSelected: Boolean)

    @Query("DELETE FROM sticker_packs WHERE identifier = :packId")
    suspend fun deletePack(packId: String)

    @Query("DELETE FROM sticker_packs")
    suspend fun deleteAllPacks()

    @Query("DELETE FROM stickers WHERE packId = :packId")
    suspend fun deleteStickersForPack(packId: String)
}
