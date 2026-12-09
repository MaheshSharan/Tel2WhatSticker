package com.maheshsharan.tel2what.ui.selection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import com.maheshsharan.tel2what.service.STATUS_READY
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed class SelectionEvent {
    data class ShowMixedPackPrompt(val stickerId: Long, val targetIsAnimated: Boolean) : SelectionEvent()
    object LimitReached : SelectionEvent()
}

data class SelectableSticker(val entity: StickerEntity, val isSelected: Boolean)

data class SelectionUiState(
    val isLoading: Boolean = true,
    val stickers: List<SelectableSticker> = emptyList()
) {
    val selectedCount: Int get() = stickers.count { it.isSelected }
}

/**
 * WhatsApp packs hold 3-30 stickers of one kind (all static or all animated).
 * The selection lives in the DB so it survives restarts and is what the provider exports.
 */
class SelectionViewModel(private val repository: StickerRepository) : ViewModel() {

    companion object {
        const val MAX_STICKERS = 30
        const val MIN_STICKERS = 3
    }

    private val _state = MutableStateFlow(SelectionUiState())
    val state: StateFlow<SelectionUiState> = _state.asStateFlow()

    // Channel, not SharedFlow: an event sent while the screen is stopped waits instead of being lost.
    private val _events = Channel<SelectionEvent>(Channel.BUFFERED)
    val events: Flow<SelectionEvent> = _events.receiveAsFlow()

    private var packId: String? = null
    private val writeLock = Mutex() // FIFO: rapid taps are written in the order they happened

    fun load(packId: String) {
        if (this.packId == packId) return
        this.packId = packId
        viewModelScope.launch {
            val ready = repository.getStickersForPackSync(packId).filter { it.status == STATUS_READY }
            val saved = ready.filter { it.isSelected }.map { it.id }
            // Keep the user's earlier choice; only pick defaults for a pack never opened here.
            val selected = if (saved.isNotEmpty()) saved.toSet() else defaultSelection(ready)
            if (saved.isEmpty() && selected.isNotEmpty()) repository.setSelection(packId, selected.toList())
            _state.value = SelectionUiState(false, ready.map { SelectableSticker(it, it.id in selected) })
        }
    }

    fun toggle(stickerId: Long) {
        val list = _state.value.stickers
        val item = list.firstOrNull { it.entity.id == stickerId } ?: return
        when {
            item.isSelected -> apply(list.map { if (it.entity.id == stickerId) it.copy(isSelected = false) else it })
            _state.value.selectedCount >= MAX_STICKERS -> _events.trySend(SelectionEvent.LimitReached)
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

    fun toggleSelectAll() {
        val list = _state.value.stickers
        if (_state.value.selectedCount > 0) {
            apply(list.map { it.copy(isSelected = false) })
        } else {
            val picks = defaultSelection(list.map { it.entity })
            apply(list.map { it.copy(isSelected = it.entity.id in picks) })
        }
    }

    fun selectedIds(): LongArray = _state.value.stickers.filter { it.isSelected }.map { it.entity.id }.toLongArray()

    private fun apply(newList: List<SelectableSticker>) {
        _state.value = _state.value.copy(stickers = newList)
        val pack = packId ?: return
        val ids = newList.filter { it.isSelected }.map { it.entity.id }
        viewModelScope.launch { writeLock.withLock { repository.setSelection(pack, ids) } }
    }

    private fun defaultSelection(ready: List<StickerEntity>): Set<Long> {
        val animated = ready.filter { it.isAnimated }
        val pool = if (animated.size >= MIN_STICKERS) animated else ready.filter { !it.isAnimated }.ifEmpty { animated }
        return pool.take(MAX_STICKERS).map { it.id }.toSet()
    }
}
