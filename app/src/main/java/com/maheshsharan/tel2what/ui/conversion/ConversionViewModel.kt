package com.maheshsharan.tel2what.ui.conversion

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.service.ConversionManager
import kotlinx.coroutines.flow.StateFlow

data class ConversionProgress(
    val packName: String = "",
    val packTitle: String = "",
    val overallCompleted: Int = 0,
    val overallTotal: Int = 0,
    val batchCompleted: Int = 0,
    val batchTotal: Int = 0,
    val readyCount: Int = 0,
    val downloadBytesPerSec: Long = 0L,
    /** Every download of this batch has ended; only conversion is left. */
    val downloadsFinished: Boolean = false,
    val etaSeconds: Long? = null,
    val isBatchFinished: Boolean = false,
    val isAllFinished: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val isStopping: Boolean = false,
    val isStopped: Boolean = false
) {
    val isError: Boolean get() = errorRes != null
    val hasNextBatch: Boolean get() = isBatchFinished && !isAllFinished && !isError && !isStopped
    val isRunning: Boolean get() = packName.isNotEmpty() && !isBatchFinished && !isError
    /** Stickers done once this run ends: "Convert first 30" ends at 30, even in a pack of 104. */
    val runTotal: Int get() = if (batchTotal > 0) overallCompleted - batchCompleted + batchTotal else maxOf(overallTotal, overallCompleted)
}

/** Screen-facing view of the app-scoped [ConversionManager]; the work outlives this ViewModel. */
class ConversionViewModel(private val manager: ConversionManager) : ViewModel() {

    val progressData: StateFlow<ConversionProgress> = manager.progressData
    val stickers: StateFlow<List<StickerEntity>> = manager.stickers

    fun initAndStart(
        packName: String,
        packTitle: String,
        convertAll: Boolean = false,
        forceRestart: Boolean = false
    ) = manager.initAndStart(packName, packTitle, convertAll, forceRestart)

    fun downloadNextBatch() = manager.downloadNextBatch()

    fun stopConversion() = manager.stopConversion()
}
