package com.maheshsharan.tel2what.ui.home

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.data.repository.StickerRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed class HomeUiState {
    object Loading : HomeUiState()
    data class Success(val packs: List<StickerPackEntity>) : HomeUiState()
    object Error : HomeUiState()
}

class HomeViewModel(repository: StickerRepository) : ViewModel() {

    private val reload = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HomeUiState> = reload
        .flatMapLatest {
            repository.getAllPacks()
                .map<List<StickerPackEntity>, HomeUiState> { packs -> HomeUiState.Success(packs.sortedByDescending { it.dateAdded }) }
                .catch { e ->
                    Log.e("Tel2What:Home", "Error loading packs", e)
                    emit(HomeUiState.Error)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)

    fun retry() {
        reload.value++
    }
}
