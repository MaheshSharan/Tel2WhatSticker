package com.maheshsharan.tel2what.ui.importpack

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import com.maheshsharan.tel2what.R
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.network.model.TelegramStickerSet
import com.maheshsharan.tel2what.data.network.model.previewFileId
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.ui.common.userMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class ImportState {
    object Idle : ImportState()
    object Loading : ImportState()
    data class Ready(val stickerSet: TelegramStickerSet, val previewUrl: String?) : ImportState()

    /** Pack already in the library. [total] is null when Telegram could not be reached. */
    data class Existing(
        val packId: String,
        val title: String,
        val readyCount: Int,
        val total: Int?,
        val trayImageFile: String
    ) : ImportState() {
        val isComplete: Boolean get() = total == null || readyCount >= total
    }

    data class Error(@StringRes val messageRes: Int) : ImportState()
}

class TelegramImportViewModel(private val repository: StickerRepository) : ViewModel() {

    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private var job: Job? = null
    private var lastPackName: String? = null

    fun fetch(input: String) {
        val packName = TelegramLink.packName(input)
        if (packName == null) {
            _state.value = ImportState.Error(R.string.error_invalid_link)
            return
        }
        if (packName == lastPackName && _state.value !is ImportState.Error && _state.value !is ImportState.Idle) return
        lastPackName = packName
        job?.cancel() // only the latest request may update the screen
        _state.value = ImportState.Loading
        job = viewModelScope.launch {
            val existing = repository.getPackById(packName)
            val remote = repository.fetchTelegramPackMetadata(packName)
            val set = remote.getOrNull()
            _state.value = when {
                existing != null -> ImportState.Existing(
                    packId = packName,
                    title = existing.name,
                    readyCount = repository.getReadyStickerCount(packName),
                    total = set?.stickers?.size,
                    trayImageFile = existing.trayImageFile
                )
                set == null -> ImportState.Error(remote.exceptionOrNull().userMessage())
                set.stickers.isEmpty() -> ImportState.Error(R.string.error_empty_pack)
                else -> ImportState.Ready(set, previewUrl(set))
            }
        }
    }

    /** Called when the link text changes: the shown pack no longer matches the input. */
    fun reset() {
        if (_state.value is ImportState.Loading) return
        job?.cancel()
        lastPackName = null
        _state.value = ImportState.Idle
    }

    private suspend fun previewUrl(set: TelegramStickerSet): String? =
        set.previewFileId?.let { repository.fetchFilePath(it) }?.let { repository.getDownloadUrl(it) }
}

/** Parses Telegram sticker pack links and bare pack names. */
object TelegramLink {
    private val PACK_NAME = Regex("^[A-Za-z0-9_]{1,64}$")
    private val LINK = Regex("(?:https?://)?(?:www\\.)?(?:t|telegram)\\.me/addstickers/([A-Za-z0-9_]{1,64})", RegexOption.IGNORE_CASE)
    private val TG_SCHEME = Regex("tg://addstickers\\?set=([A-Za-z0-9_]{1,64})", RegexOption.IGNORE_CASE)

    /** Finds a pack name in a link, in shared text that contains a link, or in a bare name. */
    fun packName(input: String): String? {
        val text = input.trim()
        LINK.find(text)?.let { return it.groupValues[1] }
        TG_SCHEME.find(text)?.let { return it.groupValues[1] }
        return text.takeIf { PACK_NAME.matches(it) }
    }
}
