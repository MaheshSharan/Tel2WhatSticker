package com.maheshsharan.tel2what.ui.manual

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.ConversionConfig
import com.maheshsharan.tel2what.engine.StickerConversionEngine
import com.maheshsharan.tel2what.engine.StickerConversionResult
import com.maheshsharan.tel2what.service.STATUS_READY
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class UploadStatus { IDLE, PROCESSING, READY, FAILED }

data class ManualUploadItem(
    val uri: Uri,
    val status: UploadStatus = UploadStatus.IDLE,
    val finalPath: String = ""
)

sealed class ManualUploadEvent {
    data class NavigateToSelection(val packId: String, val skipped: Int) : ManualUploadEvent()
    data class ShowMessage(@StringRes val messageRes: Int, val arg: Int = 0) : ManualUploadEvent()
    data class NotEnoughConverted(val converted: Int) : ManualUploadEvent()
}

class ManualUploadViewModel(
    private val repository: StickerRepository,
    private val engine: StickerConversionEngine,
    private val preferences: AppPreferences,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val config = ConversionConfig()

    private val _items = MutableStateFlow<List<ManualUploadItem>>(emptyList())
    val items: StateFlow<List<ManualUploadItem>> = _items.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _events = Channel<ManualUploadEvent>(Channel.BUFFERED)
    val events: Flow<ManualUploadEvent> = _events.receiveAsFlow()

    val maxItems: Int get() = config.maxPackStickers
    val minItems: Int get() = config.minPackStickers

    fun addFiles(uris: List<Uri>) {
        var dropped = 0
        _items.update { current ->
            val known = current.map { it.uri }.toSet()
            val fresh = uris.filterNot { it in known }
            val room = (config.maxPackStickers - current.size).coerceAtLeast(0)
            dropped = (fresh.size - room).coerceAtLeast(0)
            current + fresh.take(room).map { ManualUploadItem(it) }
        }
        if (dropped > 0) _events.trySend(ManualUploadEvent.ShowMessage(R.string.manual_limit_reached, config.maxPackStickers))
    }

    fun removeFile(uri: Uri) = _items.update { list -> list.filterNot { it.uri == uri } }

    fun clearFiles() {
        _items.value = emptyList()
    }

    fun processFiles() {
        val items = _items.value
        if (items.size < config.minPackStickers || _isProcessing.value) return
        _isProcessing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val packId = "custom_${System.currentTimeMillis()}"
            val packDir = File(appContext.filesDir, "packs/$packId").apply { mkdirs() }
            val workDir = File(appContext.cacheDir, "manual_$packId").apply { mkdirs() }
            try {
                items.forEach { setStatus(it.uri, UploadStatus.PROCESSING) }
                val inputs = items.mapIndexed { i, item -> item to copyToCache(item.uri, File(workDir, "input_$i")) }
                // One animated source (a GIF) makes the whole pack animated: WhatsApp forbids mixing.
                val animatedPack = inputs.any { (_, file) -> file != null && engine.isAnimatedSource(file) }
                coroutineScope {
                    inputs.mapIndexed { i, (item, file) ->
                        async {
                            val out = File(packDir, "sticker_$i.webp")
                            val ok = file != null && engine.convertSticker(file, out, animatedPack) is StickerConversionResult.Success
                            setStatus(item.uri, if (ok) UploadStatus.READY else UploadStatus.FAILED, if (ok) out.absolutePath else "")
                        }
                    }.awaitAll()
                }

                val done = _items.value.filter { it.status == UploadStatus.READY }
                if (done.size < config.minPackStickers) {
                    packDir.deleteRecursively()
                    _events.send(ManualUploadEvent.NotEnoughConverted(done.size))
                    return@launch
                }
                savePack(packId, packDir, done, animatedPack)
                _events.send(ManualUploadEvent.NavigateToSelection(packId, skipped = items.size - done.size))
            } catch (e: CancellationException) {
                packDir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                Log.e("Tel2What:Manual", "Processing failed", e)
                packDir.deleteRecursively()
                _events.send(ManualUploadEvent.ShowMessage(R.string.manual_failed))
            } finally {
                workDir.deleteRecursively()
                // Failed images keep their mark; the others can be removed or converted again.
                _items.update { list -> list.map { if (it.status == UploadStatus.FAILED) it else it.copy(status = UploadStatus.IDLE) } }
                _isProcessing.value = false
            }
        }
    }

    /** Writes the pack and its stickers to the database; the tray icon comes from the first sticker that works. */
    private suspend fun savePack(packId: String, packDir: File, done: List<ManualUploadItem>, animatedPack: Boolean) {
        val trayFile = File(packDir, "tray.webp")
        val trayOk = done.any { ImageProcessor.processTrayIcon(File(it.finalPath), trayFile) }
        val packNumber = repository.getAllPacksSync().count { it.identifier.startsWith("custom_") } + 1
        repository.insertPack(
            StickerPackEntity(
                identifier = packId,
                name = appContext.getString(R.string.manual_pack_name, packNumber),
                publisher = preferences.defaultAuthor.ifBlank { appContext.getString(R.string.manual_pack_publisher) },
                trayImageFile = if (trayOk) trayFile.absolutePath else "",
                publisherEmail = "",
                publisherWebsite = "",
                privacyPolicyWebsite = "",
                licenseAgreementWebsite = "",
                animatedStickerPack = animatedPack,
                imageDataVersion = "1",
                avoidCache = false,
                sizeBytes = packDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                dateAdded = System.currentTimeMillis()
            )
        )
        repository.insertStickers(done.mapIndexed { i, item ->
            StickerEntity(
                packId = packId,
                imageFile = item.finalPath,
                emojis = DEFAULT_EMOJI,
                accessibilityText = appContext.getString(R.string.cd_sticker_number, i + 1),
                status = STATUS_READY,
                isSelected = true,
                isAnimated = animatedPack
            )
        })
    }

    private fun copyToCache(uri: Uri, target: File): File? = try {
        appContext.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
        target.takeIf { it.length() > 0 }
    } catch (e: Exception) {
        Log.w("Tel2What:Manual", "Cannot read $uri", e)
        null
    }

    private fun setStatus(uri: Uri, status: UploadStatus, path: String = "") =
        _items.update { list -> list.map { if (it.uri == uri) it.copy(status = status, finalPath = path) else it } }

    private companion object {
        const val DEFAULT_EMOJI = "😀"
    }
}
