package com.maheshsharan.tel2what.ui.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExportBatchUi(
    val batchIndex: Int,
    val pack: StickerPackEntity,
    val stickerCount: Int,
    val draftName: String,
    val draftAuthor: String,
    val nameErrorRes: Int? = null,
    val authorErrorRes: Int? = null,
    val showApplyAuthorAll: Boolean = false,
    val isLaunching: Boolean = false
)

data class ExportUiState(
    val isLoading: Boolean = true,
    val batches: List<ExportBatchUi> = emptyList()
)

class ExportViewModel(
    private val repository: StickerRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    companion object {
        const val MAX_NAME_LENGTH = 128 // WhatsApp limit for pack name and publisher
    }

    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    // Draft text kept outside StateFlow emissions so typing inside RecyclerView never steals focus.
    private val drafts = mutableMapOf<String, Pair<String, String>>()

    private var loadJob: Job? = null

    fun draft(batchId: String): Pair<String, String>? = drafts[batchId]

    fun load(parentPackId: String) {
        loadJob = viewModelScope.launch {
            val raw = repository.getChildPacksSync(parentPackId)
                .ifEmpty { listOfNotNull(repository.getPackById(parentPackId)) }
            val multi = raw.size > 1
            val items = raw.mapIndexed { index, pack ->
                val count = repository.getReadyStickersForExportPackSync(pack.identifier)
                    .ifEmpty { repository.getStickersForPackSync(pack.identifier).filter { it.status == "READY" && it.isSelected } }
                    .size
                val defaultAuthor = preferences.defaultAuthor
                val resolvedPublisher = if (pack.publisher.isBlank() || pack.publisher == "Telegram" || pack.publisher == "Me") {
                    defaultAuthor.ifBlank { pack.publisher }
                } else {
                    pack.publisher
                }
                val draft = drafts.getOrPut(pack.identifier) { pack.name to resolvedPublisher }
                ExportBatchUi(
                    batchIndex = index + 1,
                    pack = pack,
                    stickerCount = count,
                    draftName = draft.first,
                    draftAuthor = draft.second,
                    showApplyAuthorAll = multi
                )
            }
            _state.value = ExportUiState(isLoading = false, batches = items)
        }
    }

    fun updateDraftName(batchId: String, name: String) {
        val current = drafts[batchId] ?: ("" to "")
        drafts[batchId] = name to current.second
    }

    fun updateDraftAuthor(batchId: String, author: String) {
        val current = drafts[batchId] ?: ("" to "")
        drafts[batchId] = current.first to author
    }

    fun applyAuthorToAll(batchId: String) {
        val sourceAuthor = drafts[batchId]?.second?.trim().orEmpty()
        val updated = _state.value.batches.map { item ->
            val currentName = drafts[item.pack.identifier]?.first ?: item.draftName
            drafts[item.pack.identifier] = currentName to sourceAuthor
            item.copy(draftName = currentName, draftAuthor = sourceAuthor, authorErrorRes = null)
        }
        _state.value = _state.value.copy(batches = updated)
        viewModelScope.launch {
            updated.forEach { item ->
                repository.updatePackInfo(item.pack.identifier, item.draftName.trim().ifEmpty { item.pack.name }, sourceAuthor)
            }
        }
    }

    /** Keeps typed names and authors when the screen goes away. */
    fun saveDrafts() {
        viewModelScope.launch {
            withContext(NonCancellable) { // Back clears this ViewModel right after onStop
                _state.value.batches.forEach { item ->
                    val draft = drafts[item.pack.identifier] ?: return@forEach
                    val name = draft.first.trim().ifEmpty { item.pack.name }.take(MAX_NAME_LENGTH)
                    val author = draft.second.trim().ifEmpty { item.pack.publisher }.take(MAX_NAME_LENGTH)
                    repository.updatePackInfo(item.pack.identifier, name, author)
                }
            }
        }
    }

    /**
     * Validates drafts, saves metadata, and bumps image_data_version before launching WhatsApp
     * so edited packs refresh their cached images on WhatsApp's side.
     */
    suspend fun saveForExport(batchId: String): StickerPackEntity? {
        val item = _state.value.batches.firstOrNull { it.pack.identifier == batchId } ?: return null
        val draft = drafts[batchId] ?: (item.pack.name to item.pack.publisher)
        val name = draft.first.trim()
        val author = draft.second.trim()

        val nameErr = validateField(name, R.string.export_name_required)
        val authorErr = validateField(author, R.string.export_author_required)
        if (nameErr != null || authorErr != null) {
            updateBatch(batchId) {
                it.copy(draftName = draft.first, draftAuthor = draft.second, nameErrorRes = nameErr, authorErrorRes = authorErr)
            }
            return null
        }

        updateBatch(batchId) { it.copy(nameErrorRes = null, authorErrorRes = null, isLaunching = true) }
        val version = ((item.pack.imageDataVersion.toIntOrNull() ?: 1) + 1).toString()
        val saved = item.pack.copy(name = name, publisher = author, imageDataVersion = version)
        repository.updatePack(saved)
        drafts[batchId] = name to author
        updateBatch(batchId) { it.copy(pack = saved, draftName = name, draftAuthor = author) }
        return saved
    }

    fun markExported(batchId: String) {
        viewModelScope.launch {
            // By id, not from the list: after a process restart the result arrives before the list has loaded.
            repository.markPackExported(batchId)
            loadJob?.join()
            updateBatch(batchId) { it.copy(pack = it.pack.copy(isExported = true), isLaunching = false) }
        }
    }

    fun clearLaunching(batchId: String) {
        updateBatch(batchId) { it.copy(isLaunching = false) }
    }

    private fun validateField(value: String, emptyErrRes: Int): Int? = when {
        value.isEmpty() -> emptyErrRes
        value.length > MAX_NAME_LENGTH -> R.plurals.export_too_long
        else -> null
    }

    private fun updateBatch(batchId: String, transform: (ExportBatchUi) -> ExportBatchUi) {
        _state.value = _state.value.copy(
            batches = _state.value.batches.map { if (it.pack.identifier == batchId) transform(it) else it }
        )
    }
}
