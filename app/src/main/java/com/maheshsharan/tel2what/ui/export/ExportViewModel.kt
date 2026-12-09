package com.maheshsharan.tel2what.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ExportUiState(
    val pack: StickerPackEntity? = null,
    val stickerCount: Int = 0,
    val isLoading: Boolean = true
)

class ExportViewModel(private val repository: StickerRepository) : ViewModel() {

    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    fun load(packId: String) {
        if (_state.value.pack?.identifier == packId) return
        viewModelScope.launch {
            val pack = repository.getPackById(packId)
            val count = repository.getSelectedReadyStickersForPackSync(packId).size
            _state.value = ExportUiState(pack, count, isLoading = false)
        }
    }

    /**
     * Saves name/author and bumps image_data_version. WhatsApp caches a pack's images by that
     * version, so without the bump an edited pack keeps showing its old stickers and icon.
     */
    suspend fun saveForExport(name: String, author: String): StickerPackEntity? {
        val pack = _state.value.pack ?: return null
        val version = (pack.imageDataVersion.toIntOrNull() ?: 1) + 1
        val updated = pack.copy(name = name, publisher = author, imageDataVersion = version.toString())
        repository.updatePack(updated)
        _state.value = _state.value.copy(pack = updated)
        return updated
    }
}
