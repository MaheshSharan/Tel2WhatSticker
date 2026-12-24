package com.maheshsharan.tel2what.ui.selection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.engine.BatchPartitioner
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

sealed class SelectionEvent {
    data class ShowMixedPackPrompt(val stickerId: Long, val targetIsAnimated: Boolean) : SelectionEvent()
    object NoUnexportedStickers : SelectionEvent()
    data class BatchesPrepared(val packId: String) : SelectionEvent()
    object PrepareFailed : SelectionEvent()
}

data class SelectableSticker(
    val entity: StickerEntity,
    val isSelected: Boolean,
    val isInExportedBatch: Boolean = false
)

data class SelectionUiState(
    val isLoading: Boolean = true,
    val isPreparing: Boolean = false,
    val stickers: List<SelectableSticker> = emptyList(),
    val exportedBatchCount: Int = 0
) {
    val selectedCount: Int get() = stickers.count { it.isSelected }
    val newSelectedCount: Int get() = stickers.count { it.isSelected && !it.isInExportedBatch }
    val unexportedCount: Int get() = stickers.count { !it.isInExportedBatch }
    val newBatchSizes: List<Int>
        get() = BatchPartitioner.partition(stickers.filter { it.isSelected && !it.isInExportedBatch }).map { it.size }
    val canContinue: Boolean
        get() = !isPreparing && (newSelectedCount >= BatchPartitioner.MIN_STICKERS || (newSelectedCount == 0 && exportedBatchCount > 0))
}

class SelectionViewModel(
    private val repository: StickerRepository,
    private val preferences: AppPreferences
) : ViewModel() {

    companion object {
        const val MIN_STICKERS = BatchPartitioner.MIN_STICKERS
        private const val STATUS_READY = "READY"
    }

    private val _state = MutableStateFlow(SelectionUiState())
    val state: StateFlow<SelectionUiState> = _state.asStateFlow()

    // Channel, not SharedFlow: an event sent while the screen is stopped waits instead of being lost.
    private val _events = Channel<SelectionEvent>(Channel.BUFFERED)
    val events: Flow<SelectionEvent> = _events.receiveAsFlow()

    private var packId: String? = null
    private val writeLock = Mutex() // FIFO: rapid taps are written in the order they happened

    fun load(packId: String) {
        val firstLoad = this.packId != packId
        this.packId = packId
        if (firstLoad) _state.value = SelectionUiState(isLoading = true)
        viewModelScope.launch {
            val ready = repository.getStickersForPackSync(packId).filter { it.status == STATUS_READY }
            val exportedIds = repository.getChildPacksSync(packId)
                .filter { it.isExported }
                .map { it.identifier }
                .toSet()
            val saved = ready.filter { it.isSelected }.map { it.id }
            val unexported = ready.filter { it.exportPackId !in exportedIds }
            val selected = when {
                firstLoad && exportedIds.isNotEmpty() && preferences.preferUnexportedSelection && unexported.size >= MIN_STICKERS ->
                    defaultSelection(unexported)
                saved.isNotEmpty() -> saved.toSet()
                else -> defaultSelection(ready)
            }
            if ((saved.isEmpty() || selected.toList() != saved) && selected.isNotEmpty()) {
                writeLock.withLock { repository.setSelection(packId, selected.toList()) }
            }
            _state.value = SelectionUiState(
                isLoading = false,
                stickers = ready.map { SelectableSticker(it, it.id in selected, it.exportPackId in exportedIds) },
                exportedBatchCount = exportedIds.size
            )
        }
    }

    fun toggle(stickerId: Long) {
        val list = _state.value.stickers
        val item = list.firstOrNull { it.entity.id == stickerId } ?: return
        when {
            item.isSelected -> apply(list.map { if (it.entity.id == stickerId) it.copy(isSelected = false) else it })
            list.any { it.isSelected && it.entity.isAnimated != item.entity.isAnimated } ->
                _events.trySend(SelectionEvent.ShowMixedPackPrompt(stickerId, item.entity.isAnimated))
            else -> apply(list.map { if (it.entity.id == stickerId) it.copy(isSelected = true) else it })
        }
    }

    /** Switches the pack to the other kind: drops the other kind's picks and selects [stickerId]. */
    fun switchKindAndSelect(stickerId: Long, isAnimated: Boolean) {
        apply(_state.value.stickers.map {
            when {
                it.entity.id == stickerId -> it.copy(isSelected = true)
                it.entity.isAnimated != isAnimated -> it.copy(isSelected = false)
                else -> it
            }
        })
    }

    fun selectAll() {
        val list = _state.value.stickers
        if (list.isEmpty()) return
        val targetAnimated = preferredKind(list)
        apply(list.map { it.copy(isSelected = it.entity.isAnimated == targetAnimated) })
    }

    fun selectUnexported() {
        val list = _state.value.stickers
        val targetAnimated = preferredKind(list)
        val picks = list.filter { !it.isInExportedBatch && it.entity.isAnimated == targetAnimated }
        if (picks.isEmpty()) {
            _events.trySend(SelectionEvent.NoUnexportedStickers)
            return
        }
        val pickIds = picks.map { it.entity.id }.toSet()
        apply(list.map { it.copy(isSelected = it.entity.id in pickIds) })
    }

    fun clearSelection() {
        apply(_state.value.stickers.map { it.copy(isSelected = false) })
    }

    fun proceedToExport(appFilesDir: File) {
        val pack = packId ?: return
        if (_state.value.isPreparing) return
        _state.value = _state.value.copy(isPreparing = true)
        viewModelScope.launch {
            try {
                writeLock.withLock { repository.prepareExportBatches(pack, appFilesDir) }
                _state.value = _state.value.copy(isPreparing = false)
                _events.send(SelectionEvent.BatchesPrepared(pack))
            } catch (_: Exception) {
                _state.value = _state.value.copy(isPreparing = false)
                _events.send(SelectionEvent.PrepareFailed)
                load(pack) // stickers that turned out unusable leave the list
            }
        }
    }

    private fun preferredKind(list: List<SelectableSticker>): Boolean {
        val current = list.firstOrNull { it.isSelected }?.entity?.isAnimated
        if (current != null) return current
        val animatedCount = list.count { it.entity.isAnimated }
        return animatedCount >= MIN_STICKERS || animatedCount == list.size
    }

    private fun apply(newList: List<SelectableSticker>) {
        _state.value = _state.value.copy(stickers = newList)
        val pack = packId ?: return
        val ids = newList.filter { it.isSelected }.map { it.entity.id }
        viewModelScope.launch { writeLock.withLock { repository.setSelection(pack, ids) } }
    }

    private fun defaultSelection(ready: List<StickerEntity>): Set<Long> {
        val animated = ready.filter { it.isAnimated }
        val pool = if (animated.size >= MIN_STICKERS) animated else ready.filter { !it.isAnimated }.ifEmpty { animated }
        return pool.map { it.id }.toSet()
    }
}
