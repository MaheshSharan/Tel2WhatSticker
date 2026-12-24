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

    @Update
    suspend fun updatePack(pack: StickerPackEntity)

    @Transaction
    suspend fun upsertPack(pack: StickerPackEntity) {
        if (insertPack(pack) == -1L) {
            updatePack(pack)
        }
    }

    @Query("SELECT COUNT(*) FROM stickers WHERE packId = :packId AND status = 'READY'")
    suspend fun getReadyStickerCount(packId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStickers(stickers: List<StickerEntity>): LongArray

    /** Library packs only (excludes split WhatsApp export batch rows). */
    @Query("SELECT * FROM sticker_packs WHERE parentPackId IS NULL")
    fun getAllPacks(): Flow<List<StickerPackEntity>>

    @Query("SELECT * FROM sticker_packs WHERE identifier = :packId LIMIT 1")
    suspend fun getPackById(packId: String): StickerPackEntity?

    @Query("SELECT * FROM sticker_packs WHERE parentPackId IS NULL")
    suspend fun getAllPacksSync(): List<StickerPackEntity>

    @Query("SELECT * FROM sticker_packs WHERE parentPackId = :parentPackId ORDER BY dateAdded ASC, identifier ASC")
    suspend fun getChildPacksSync(parentPackId: String): List<StickerPackEntity>

    // Blocking versions for ContentProvider (which cannot use coroutines)
    @Query(
        """
        SELECT * FROM sticker_packs
        WHERE trayImageFile != ''
          AND (parentPackId IS NOT NULL
               OR identifier NOT IN (SELECT DISTINCT parentPackId FROM sticker_packs WHERE parentPackId IS NOT NULL))
        """
    )
    fun getExportablePacksBlocking(): List<StickerPackEntity>

    @Query("SELECT * FROM sticker_packs WHERE identifier = :packId LIMIT 1")
    fun getPackByIdBlocking(packId: String): StickerPackEntity?

    @Query("SELECT * FROM stickers WHERE packId = :packId")
    suspend fun getStickersForPackSync(packId: String): List<StickerEntity>

    // Blocking version for ContentProvider
    @Query("SELECT * FROM stickers WHERE packId = :packId")
    fun getStickersForPackSyncBlocking(packId: String): List<StickerEntity>

    @Query("SELECT * FROM stickers WHERE packId = :packId AND status = 'READY' AND isSelected = 1")
    suspend fun getSelectedReadyStickersForPackSync(packId: String): List<StickerEntity>

    @Query("SELECT * FROM stickers WHERE exportPackId = :exportPackId AND status = 'READY'")
    suspend fun getReadyStickersForExportPackSync(exportPackId: String): List<StickerEntity>

    @Query("SELECT * FROM stickers WHERE exportPackId = :exportPackId AND status = 'READY'")
    fun getReadyStickersForExportPackBlocking(exportPackId: String): List<StickerEntity>

    // Blocking fallback for legacy single-pack exports without exportPackId
    @Query("SELECT * FROM stickers WHERE packId = :packId AND status = 'READY' AND isSelected = 1")
    fun getSelectedReadyStickersForPackSyncBlocking(packId: String): List<StickerEntity>

    @Query("UPDATE stickers SET status = :status WHERE id = :stickerId")
    suspend fun updateStickerStatus(stickerId: Long, status: String)

    @Query("UPDATE stickers SET status = :status, imageFile = :imageFile WHERE id = :stickerId")
    suspend fun updateStickerStatusAndFile(stickerId: Long, status: String, imageFile: String)

    @Query("UPDATE stickers SET isSelected = 0 WHERE packId = :packId")
    suspend fun clearSelection(packId: String)

    @Query("UPDATE stickers SET isSelected = 1 WHERE id IN (:ids)")
    suspend fun markSelected(ids: List<Long>)

    @Transaction
    suspend fun setSelection(packId: String, ids: List<Long>) {
        clearSelection(packId)
        if (ids.isNotEmpty()) markSelected(ids)
    }

    @Query("UPDATE stickers SET exportPackId = :exportPackId WHERE id IN (:ids)")
    suspend fun assignExportPack(exportPackId: String, ids: List<Long>)

    @Query("UPDATE stickers SET exportPackId = NULL WHERE exportPackId = :exportPackId")
    suspend fun clearExportPackForBatch(exportPackId: String)

    @Query("DELETE FROM sticker_packs WHERE identifier = :packId OR parentPackId = :packId")
    suspend fun deletePack(packId: String)

    // Column updates, so a screen holding an older copy of the row can't undo other changes.
    @Query("UPDATE sticker_packs SET name = :name, publisher = :publisher WHERE identifier = :packId")
    suspend fun updatePackInfo(packId: String, name: String, publisher: String)

    @Query("UPDATE sticker_packs SET isExported = 1 WHERE identifier = :packId")
    suspend fun markPackExported(packId: String)

    /** Swaps the not-yet-added batches [previousIds] for [batches] (pack to its sticker ids) in one step. */
    @Transaction
    suspend fun replaceExportBatches(previousIds: List<String>, batches: List<Pair<StickerPackEntity, List<Long>>>) {
        val keptIds = batches.map { it.first.identifier }.toSet()
        previousIds.forEach { clearExportPackForBatch(it) }
        previousIds.filter { it !in keptIds }.forEach { deletePack(it) }
        batches.forEach { (pack, stickerIds) ->
            upsertPack(pack)
            assignExportPack(pack.identifier, stickerIds)
        }
    }

    @Query("DELETE FROM stickers WHERE id IN (:ids)")
    suspend fun deleteStickers(ids: List<Long>)
}
