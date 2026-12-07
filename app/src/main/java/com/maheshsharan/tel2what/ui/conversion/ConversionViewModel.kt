package com.maheshsharan.tel2what.ui.conversion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.service.ConversionManager
import kotlinx.coroutines.flow.StateFlow

data class ConversionProgress(
    val overallCompleted: Int = 0,
    val overallTotal: Int = 0,
    val batchCompleted: Int = 0,
    val batchTotal: Int = 0,
    val readyCount: Int = 0,
    val speedStickersPerSec: Double = 0.0,
    val etaSeconds: Long? = null,
    val isBatchFinished: Boolean = false,
    val isAllFinished: Boolean = false,
    val isError: Boolean = false,
    val errorMessage: String = "",
    val isStopped: Boolean = false
)

class ConversionViewModel(
    private val conversionManager: ConversionManager
) : ViewModel() {

    val progressData: StateFlow<ConversionProgress> = conversionManager.progressData
    val stickers: StateFlow<List<StickerEntity>> = conversionManager.stickers

    fun initAndStart(packName: String, packTitle: String, forceRestart: Boolean = false) {
        conversionManager.initAndStart(packName, packTitle, forceRestart)
    }

    fun downloadNextBatch() {
        conversionManager.downloadNextBatch()
    }

    fun stopConversion() {
        conversionManager.stopConversion()
    }
}

class ConversionViewModelFactory(
    private val conversionManager: ConversionManager
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ConversionViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ConversionViewModel(conversionManager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
