package com.maheshsharan.tel2what.ui.storage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.service.ConversionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PackStorageInfo(
    val pack: StickerPackEntity,
    val totalStickers: Int,
    val sizeBytes: Long,
    val exportedBatches: Int = 0,
    val totalBatches: Int = 0
)

data class StorageUiState(
    val isLoading: Boolean = true,
    val packs: List<PackStorageInfo> = emptyList(),
    val totalBytes: Long = 0L,
    val cacheBytes: Long = 0L
)

class StorageViewModel(
    private val repository: StickerRepository,
    private val conversionManager: ConversionManager,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(StorageUiState())
    val state: StateFlow<StorageUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.value = withContext(Dispatchers.IO) {
                val infos = repository.getAllPacksSync()
                    .sortedByDescending { it.dateAdded }
                    .map { pack ->
                        val children = repository.getChildPacksSync(pack.identifier)
                        PackStorageInfo(
                            pack = pack,
                            totalStickers = repository.getReadyStickerCount(pack.identifier),
                            sizeBytes = folderSize(packDir(pack.identifier)),
                            exportedBatches = children.count { it.isExported },
                            totalBatches = children.size
                        )
                    }
                StorageUiState(
                    isLoading = false,
                    packs = infos,
                    totalBytes = infos.sumOf { it.sizeBytes },
                    cacheBytes = folderSize(appContext.cacheDir)
                )
            }
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                conversionManager.forget(packId)
                repository.deletePack(packId) // stickers go with it (foreign key cascade)
                packDir(packId).deleteRecursively()
                File(appContext.cacheDir, "telegram/$packId").deleteRecursively()
            }
            load()
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.getAllPacksSync().forEach {
                    conversionManager.forget(it.identifier)
                    repository.deletePack(it.identifier)
                }
                File(appContext.filesDir, "packs").deleteRecursively()
                File(appContext.cacheDir, "telegram").deleteRecursively()
            }
            load()
        }
    }

    /** Clears image caches only; in-flight downloads and temp files of running work are left alone. */
    fun clearCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Glide.get(appContext).clearDiskCache() }
            Glide.get(appContext).clearMemory()
            load()
        }
    }

    private fun packDir(packId: String) = File(appContext.filesDir, "packs/$packId")

    private fun folderSize(folder: File): Long =
        folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
