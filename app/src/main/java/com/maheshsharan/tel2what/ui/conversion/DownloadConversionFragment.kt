package com.maheshsharan.tel2what.ui.conversion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.maheshsharan.tel2what.MainActivity
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentDownloadConversionBinding
import com.maheshsharan.tel2what.service.STATUS_FAILED
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.formatFileSize
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.common.stackForLargeText
import kotlinx.coroutines.flow.combine

class DownloadConversionFragment : Fragment() {

    private companion object {
        const val KEY_NOTIFICATION_ASKED = "notification_permission_asked"
        const val MIN_READY = 3
        const val BATCH = 30
    }

    private var _binding: FragmentDownloadConversionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ConversionViewModel
    private var adapter: DownloadStickerAdapter? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDownloadConversionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packName = arguments?.getString("packName")
        if (packName == null) {
            findNavController().navigateUp()
            return
        }
        val packTitle = arguments?.getString("packTitle").orEmpty().ifBlank { packName }
        val convertAll = arguments?.getBoolean("convertAll", false) ?: false
        askNotificationPermissionOnce()

        val manager = requireAppContainer().conversionManager
        viewModel = ViewModelProvider(this, simpleViewModelFactory { ConversionViewModel(manager) })[ConversionViewModel::class.java]
        adapter = DownloadStickerAdapter()
        binding.recyclerStickers.adapter = adapter
        binding.txtPackTitle.text = packTitle
        binding.actionRow.stackForLargeText()
        binding.progressRow.stackForLargeText()

        viewModel.initAndStart(packName, packTitle, convertAll = convertAll) // no-op when this pack is already loaded

        collectWithLifecycle(combine(viewModel.progressData, viewModel.stickers) { p, s -> p to s }) { (progress, stickers) ->
            adapter?.submitList(stickers)
            val failed = stickers.count { it.status == STATUS_FAILED }
            renderProgress(progress, stickers.isEmpty(), failed)
            renderActions(progress, failed)
        }

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.errorBanner.btnErrorRetry.setOnClickListener {
            viewModel.initAndStart(packName, packTitle, convertAll = convertAll, forceRestart = true)
        }
        binding.btnStop.setOnClickListener { viewModel.stopConversion() }
        binding.btnDownloadMore.setOnClickListener {
            val current = viewModel.progressData.value
            if (current.isAllFinished) { // only failed stickers are left, and a restart retries exactly those
                viewModel.initAndStart(packName, packTitle, convertAll = true, forceRestart = true)
            } else if (current.isStopped) {
                viewModel.initAndStart(packName, packTitle, convertAll = convertAll, forceRestart = true)
            } else {
                viewModel.downloadNextBatch()
            }
        }
        binding.btnContinue.setOnClickListener {
            val current = viewModel.progressData.value
            if (!current.isBatchFinished && !current.isError) {
                viewModel.stopConversion()
            }
            navigateSafely(
                R.id.action_downloadConversionFragment_to_stickerSelectionFragment,
                Bundle().apply { putString("packName", packName) }
            )
        }
    }

    private fun renderProgress(progress: ConversionProgress, noStickersYet: Boolean, failed: Int) {
        val loading = noStickersYet && !progress.isError && !progress.isBatchFinished
        binding.skeletonGrid.skeletonStickerGrid.visibility = if (loading) View.VISIBLE else View.GONE
        binding.recyclerStickers.visibility = if (noStickersYet) View.GONE else View.VISIBLE

        val total = progress.runTotal.coerceAtLeast(1)
        binding.progressBar.max = total
        binding.progressBar.progress = progress.overallCompleted
        binding.txtPercent.text = getString(R.string.percent, progress.overallCompleted * 100 / total)
        binding.txtOverallProgress.text =
            resources.getQuantityString(R.plurals.conversion_overall, progress.runTotal, progress.readyCount, progress.runTotal)
        binding.txtHeading.setText(headingOf(progress))

        binding.errorBanner.cardErrorBanner.visibility = if (progress.isError) View.VISIBLE else View.GONE
        progress.errorRes?.let { binding.errorBanner.txtErrorMessage.setText(it) }
        // TalkBack announces the result, not every tick of the countdown.
        binding.txtEtaSpeed.accessibilityLiveRegion =
            if (progress.isBatchFinished) View.ACCESSIBILITY_LIVE_REGION_POLITE else View.ACCESSIBILITY_LIVE_REGION_NONE
        binding.txtEtaSpeed.text = statusText(progress, failed)
        binding.txtDownloadSpeed.text = when {
            progress.downloadsFinished -> getString(R.string.conversion_download_finished)
            progress.downloadBytesPerSec > 0L ->
                getString(R.string.conversion_download_speed, formatFileSize(progress.downloadBytesPerSec))
            else -> getString(R.string.conversion_download_idle)
        }
        binding.txtDownloadSpeed.visibility = if (progress.isBatchFinished) View.GONE else View.VISIBLE
    }

    @StringRes
    private fun headingOf(progress: ConversionProgress): Int = when {
        progress.isError || progress.isStopped -> R.string.conversion_heading_stopped
        progress.isBatchFinished -> R.string.conversion_heading_done
        else -> R.string.conversion_heading
    }

    private fun statusText(progress: ConversionProgress, failed: Int): String = when {
        progress.isError -> getString(R.string.conversion_status_error)
        progress.isStopping -> getString(R.string.conversion_stopping)
        progress.isStopped -> getString(R.string.conversion_status_stopped)
        progress.isBatchFinished && failed > 0 -> getString(R.string.conversion_status_done_failed, progress.readyCount, failed)
        progress.isAllFinished -> resources.getQuantityString(R.plurals.conversion_status_done, progress.readyCount, progress.readyCount)
        progress.isBatchFinished ->
            resources.getQuantityString(R.plurals.conversion_status_batch_done, progress.readyCount, progress.readyCount)
        else -> progress.etaSeconds?.takeIf { progress.batchCompleted > 0 }
            ?.let { getString(R.string.conversion_status_eta, it / 60, it % 60) }
            ?: getString(R.string.conversion_status_starting)
    }

    private fun renderActions(progress: ConversionProgress, failed: Int) {
        val running = (!progress.isBatchFinished && !progress.isError) || progress.isStopping
        val remaining = progress.overallTotal - progress.overallCompleted
        val canResume = progress.isStopped && remaining > 0
        val canRetry = progress.isAllFinished && failed > 0
        val showMore = canResume || canRetry || progress.hasNextBatch

        if (binding.btnStop.isVisible != running || binding.btnDownloadMore.isVisible != showMore) {
            TransitionManager.beginDelayedTransition(binding.bottomActions)
        }
        binding.btnStop.isVisible = running
        binding.btnStop.isEnabled = !progress.isStopping
        binding.btnStop.setText(if (progress.isStopping) R.string.conversion_stopping else R.string.action_stop)
        // The longer label needs the icon's room; with both, it wraps and pushes the icon out of line.
        binding.btnStop.icon = if (progress.isStopping) null else AppCompatResources.getDrawable(requireContext(), R.drawable.ic_close)

        binding.btnDownloadMore.isVisible = showMore
        binding.btnDownloadMore.text = when {
            canRetry -> getString(R.string.conversion_retry_failed, failed)
            canResume -> getString(R.string.conversion_resume)
            else -> getString(R.string.conversion_next_batch, minOf(BATCH, remaining))
        }
        renderContinue(progress)
    }

    private fun renderContinue(progress: ConversionProgress) {
        val canChoose = progress.readyCount >= MIN_READY
        binding.btnContinue.isEnabled = canChoose
        binding.btnContinue.text = if (canChoose) {
            getString(R.string.conversion_continue_count, progress.readyCount)
        } else {
            getString(R.string.conversion_continue)
        }
        binding.txtMinHint.visibility = if (canChoose) View.GONE else View.VISIBLE
    }

    /** Asks for notifications once, so progress is visible when the user leaves the app. */
    private fun askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = requireContext().getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)) return
        prefs.edit().putBoolean(KEY_NOTIFICATION_ASKED, true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onDestroyView() {
        binding.recyclerStickers.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
