package com.maheshsharan.tel2what.ui.selection

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class TrayIconEvent {
    object NavigateToExport : TrayIconEvent()
    data class ShowMessage(val messageRes: Int) : TrayIconEvent()
}

/** Picks the 96x96 tray icon WhatsApp shows in its sticker tab: one of the stickers or any image. */
class TrayIconViewModel(
    private val repository: StickerRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    private val _stickers = MutableStateFlow<List<StickerEntity>>(emptyList())
    val stickers: StateFlow<List<StickerEntity>> = _stickers.asStateFlow()

    /** Source image for the icon: a sticker file or a processed custom tray file. */
    private val _selectedPath = MutableStateFlow<String?>(null)
    val selectedPath: StateFlow<String?> = _selectedPath.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _events = Channel<TrayIconEvent>(Channel.BUFFERED)
    val events: Flow<TrayIconEvent> = _events.receiveAsFlow()

    private var packId = ""

    fun load(packId: String, selectedIds: LongArray) {
        if (this.packId == packId) return
        this.packId = packId
        viewModelScope.launch {
            val ids = selectedIds.toSet()
            val chosen = repository.getStickersForPackSync(packId).filter { it.id in ids }
            _stickers.value = chosen
            if (_selectedPath.value == null) _selectedPath.value = chosen.firstOrNull()?.imageFile
        }
    }

    fun select(path: String) {
        _selectedPath.value = path
    }

    fun useCustomImage(uri: Uri) {
        viewModelScope.launch {
            val out = File(appContext.filesDir, "packs/$packId/tray_custom.webp")
            val ok = withContext(Dispatchers.IO) {
                val temp = File.createTempFile("tray", null, appContext.cacheDir)
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
                    ImageProcessor.processTrayIcon(temp, out)
                } catch (e: Exception) {
                    false
                } finally {
                    temp.delete()
                }
            }
            if (ok) _selectedPath.value = out.absolutePath
            else _events.send(TrayIconEvent.ShowMessage(R.string.tray_custom_failed))
        }
    }

    fun saveAndContinue() {
        val source = _selectedPath.value
        if (_isSaving.value) return
        _isSaving.value = true
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (source == null) return@withContext true
                val tray = File(appContext.filesDir, "packs/$packId/tray.webp")
                val pack = repository.getPackById(packId) ?: return@withContext false
                // Write to a temp file first: the source may be tray.webp itself.
                val temp = File(tray.parentFile, "tray.tmp")
                val processed = ImageProcessor.processTrayIcon(File(source), temp) && temp.renameTo(tray)
                if (processed) repository.updatePack(pack.copy(trayImageFile = tray.absolutePath))
                processed
            }
            _isSaving.value = false
            _events.send(if (ok) TrayIconEvent.NavigateToExport else TrayIconEvent.ShowMessage(R.string.tray_save_failed))
        }
    }
}
