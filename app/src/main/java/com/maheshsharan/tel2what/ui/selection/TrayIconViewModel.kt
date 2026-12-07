package com.maheshsharan.tel2what.ui.selection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed class TrayIconEvent {
    object NavigateToExport : TrayIconEvent()
}

class TrayIconViewModel(private val repository: StickerRepository) : ViewModel() {

    private val _stickers = MutableStateFlow<List<StickerEntity>>(emptyList())
    val stickers: StateFlow<List<StickerEntity>> = _stickers.asStateFlow()

    private val _selectedIconPath = MutableStateFlow<String?>(null)
    val selectedIconPath: StateFlow<String?> = _selectedIconPath.asStateFlow()

    private val _events = MutableSharedFlow<TrayIconEvent>()
    val events: SharedFlow<TrayIconEvent> = _events.asSharedFlow()

    private var currentPackName = ""
    private var loadedSelectionKey = ""

    fun loadSelectedStickers(packName: String, selectedIds: LongArray) {
        val key = "$packName:${selectedIds.joinToString(",")}"
        if (key == loadedSelectionKey && _stickers.value.isNotEmpty()) {
            return
        }
        loadedSelectionKey = key
        currentPackName = packName

        viewModelScope.launch {
            val allStickers = repository.getStickersForPackSync(packName)
            val idSet = selectedIds.toSet()
            val filtered = allStickers.filter { it.id in idSet }
            _stickers.value = filtered

            if (filtered.isNotEmpty() && _selectedIconPath.value == null) {
                selectIcon(filtered.first().imageFile)
            }
        }
    }

    fun selectIcon(path: String) {
        _selectedIconPath.value = path
    }

    fun saveTrayIconAndContinue() {
        val selectedPath = _selectedIconPath.value
        if (selectedPath.isNullOrEmpty()) {
            viewModelScope.launch { _events.emit(TrayIconEvent.NavigateToExport) }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val file = File(selectedPath)
            if (file.exists()) {
                val packDir = file.parentFile
                val finalTrayFile = File(packDir, "tray.webp")
                ImageProcessor.processTrayIcon(file, finalTrayFile)

                val pack = repository.getPackById(currentPackName)
                if (pack != null) {
                    repository.updatePack(pack.copy(trayImageFile = finalTrayFile.absolutePath))
                }
            }
            _events.emit(TrayIconEvent.NavigateToExport)
        }
    }
}

class TrayIconViewModelFactory(private val repository: StickerRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TrayIconViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TrayIconViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
