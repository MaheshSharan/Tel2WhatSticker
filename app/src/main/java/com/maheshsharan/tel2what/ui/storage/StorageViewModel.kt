package com.maheshsharan.tel2what.ui.storage

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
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
    val sizeBytes: Long
)

class StorageViewModel(
    private val repository: StickerRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    private val _storageInfo = MutableStateFlow<List<PackStorageInfo>>(emptyList())
    val storageInfo: StateFlow<List<PackStorageInfo>> = _storageInfo.asStateFlow()

    private val _totalUsageBytes = MutableStateFlow(0L)
    val totalUsageBytes: StateFlow<Long> = _totalUsageBytes.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun loadStorageData() {
        viewModelScope.launch {
            _isLoading.value = true
            val (packInfos, totalBytes) = withContext(Dispatchers.IO) {
                val packs = repository.getAllPacksSync()
                val infos = mutableListOf<PackStorageInfo>()
                var total = 0L

                for (pack in packs) {
                    val packDir = File(appContext.filesDir, "packs/${pack.identifier}")
                    val bytes = getFolderSize(packDir)
                    val stickers = repository.getStickersForPackSync(pack.identifier)
                    infos.add(PackStorageInfo(pack, stickers.size, bytes))
                    total += bytes
                }
                infos to total
            }
            _storageInfo.value = packInfos
            _totalUsageBytes.value = totalBytes
            _isLoading.value = false
        }
    }

    private fun getFolderSize(folder: File?): Long {
        if (folder == null || !folder.exists()) return 0L
        var length = 0L
        val files = folder.listFiles() ?: return 0L
        for (file in files) {
            length += if (file.isFile) file.length() else getFolderSize(file)
        }
        return length
    }

    fun clearPackCache(packId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(appContext.cacheDir, "telegram/$packId").deleteRecursively()
            }
            loadStorageData()
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(appContext.filesDir, "packs/$packId").deleteRecursively()
                File(appContext.cacheDir, "telegram/$packId").deleteRecursively()
                repository.deletePack(packId)
                repository.deleteStickersForPack(packId)
            }
            loadStorageData()
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                File(appContext.filesDir, "packs").deleteRecursively()
                File(appContext.cacheDir, "telegram").deleteRecursively()
                val packs = repository.getAllPacksSync()
                packs.forEach { pack ->
                    repository.deletePack(pack.identifier)
                    repository.deleteStickersForPack(pack.identifier)
                }
            }
            loadStorageData()
        }
    }
}

class StorageViewModelFactory(
    private val repository: StickerRepository,
    private val context: Context
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(StorageViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return StorageViewModel(repository, context) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
