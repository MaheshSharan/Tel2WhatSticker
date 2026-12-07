package com.maheshsharan.tel2what.ui.manual

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.ConversionConfig
import com.maheshsharan.tel2what.engine.StaticStickerConverter
import com.maheshsharan.tel2what.engine.StickerConversionResult
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ManualUploadItem(
    val uri: Uri,
    val status: String = "IDLE", // IDLE, PROCESSING, READY, FAILED
    val finalPath: String = ""
)

sealed class ManualUploadEvent {
    data class NavigateToSelection(val packId: String) : ManualUploadEvent()
    data class ShowError(val message: String) : ManualUploadEvent()
}

class ManualUploadViewModel(
    private val repository: StickerRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val staticConverter = StaticStickerConverter()
    private val config = ConversionConfig()
    private val stateMutex = Mutex()

    private val _selectedFiles = MutableStateFlow<List<ManualUploadItem>>(emptyList())
    val selectedFiles: StateFlow<List<ManualUploadItem>> = _selectedFiles.asStateFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private val _events = MutableSharedFlow<ManualUploadEvent>()
    val events: SharedFlow<ManualUploadEvent> = _events.asSharedFlow()

    fun addFiles(uris: List<Uri>) {
        _selectedFiles.update { current ->
            val remaining = (config.maxPackStickers - current.size).coerceAtLeast(0)
            val existingUris = current.map { it.uri }.toSet()
            val itemsToAdd = uris
                .filterNot { it in existingUris }
                .take(remaining)
                .map { ManualUploadItem(it) }
            current + itemsToAdd
        }
    }

    fun removeFile(uri: Uri) {
        _selectedFiles.update { list -> list.filterNot { it.uri == uri } }
    }

    fun clearFiles() {
        _selectedFiles.value = emptyList()
    }

    fun processFiles() {
        val items = _selectedFiles.value
        if (items.isEmpty() || _isProcessing.value) return

        _isProcessing.value = true

        viewModelScope.launch(Dispatchers.IO) {
            val packId = "custom_${System.currentTimeMillis()}"
            val packDir = File(appContext.filesDir, "packs/$packId").apply { mkdirs() }
            val semaphore = Semaphore(4)

            try {
                val deferreds = items.mapIndexed { index, item ->
                    async {
                        semaphore.withPermit {
                            updateStatus(item.uri, "PROCESSING")
                            val tempFile = File(appContext.cacheDir, "temp_${UUID.randomUUID()}")
                            try {
                                val copied = appContext.contentResolver.openInputStream(item.uri)?.use { input ->
                                    FileOutputStream(tempFile).use { output ->
                                        input.copyTo(output)
                                    }
                                    true
                                } ?: false

                                if (!copied) {
                                    updateStatus(item.uri, "FAILED")
                                    return@withPermit
                                }

                                val finalFile = File(packDir, "custom_$index.webp")
                                val result = staticConverter.convert(tempFile, finalFile, config)
                                if (result is StickerConversionResult.Success) {
                                    updateStatus(item.uri, "READY", finalFile.absolutePath)
                                } else {
                                    updateStatus(item.uri, "FAILED")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                updateStatus(item.uri, "FAILED")
                            } finally {
                                if (tempFile.exists()) tempFile.delete()
                            }
                        }
                    }
                }

                deferreds.awaitAll()

                val successItems = _selectedFiles.value.filter { it.status == "READY" }
                if (successItems.size >= config.minPackStickers) {
                    val firstFile = File(successItems.first().finalPath)
                    val trayFile = File(packDir, "tray.webp")
                    ImageProcessor.processTrayIcon(firstFile, trayFile)

                    val totalSizeBytes = packDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
                    val packEntity = StickerPackEntity(
                        identifier = packId,
                        name = "Custom Pack",
                        publisher = "Me",
                        trayImageFile = trayFile.absolutePath,
                        publisherEmail = "",
                        publisherWebsite = "",
                        privacyPolicyWebsite = "",
                        licenseAgreementWebsite = "",
                        animatedStickerPack = false,
                        imageDataVersion = "1",
                        avoidCache = false,
                        sizeBytes = totalSizeBytes,
                        dateAdded = System.currentTimeMillis()
                    )
                    repository.insertPack(packEntity)

                    val entities = successItems.map { item ->
                        StickerEntity(
                            packId = packId,
                            imageFile = item.finalPath,
                            emojis = "😀",
                            accessibilityText = "Sticker",
                            status = "READY",
                            isAnimated = false
                        )
                    }
                    repository.insertStickers(entities)

                    _isProcessing.value = false
                    _events.emit(ManualUploadEvent.NavigateToSelection(packId))
                } else {
                    packDir.deleteRecursively()
                    _isProcessing.value = false
                    _events.emit(
                        ManualUploadEvent.ShowError(
                            "Only ${successItems.size} image(s) converted successfully. WhatsApp requires at least ${config.minPackStickers} stickers."
                        )
                    )
                }
            } catch (e: CancellationException) {
                packDir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                packDir.deleteRecursively()
                _isProcessing.value = false
                _events.emit(ManualUploadEvent.ShowError(e.message ?: "Failed to process selected images."))
            }
        }
    }

    private suspend fun updateStatus(uri: Uri, status: String, finalPath: String = "") {
        stateMutex.withLock {
            _selectedFiles.update { current ->
                current.map { item ->
                    if (item.uri == uri) item.copy(status = status, finalPath = finalPath) else item
                }
            }
        }
    }
}

class ManualUploadViewModelFactory(
    private val repository: StickerRepository,
    private val context: Context
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ManualUploadViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ManualUploadViewModel(repository, context) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
