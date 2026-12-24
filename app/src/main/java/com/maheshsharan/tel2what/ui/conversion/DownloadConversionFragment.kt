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
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.maheshsharan.tel2what.MainActivity
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentDownloadConversionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.formatFileSize
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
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

        viewModel.initAndStart(packName, packTitle, convertAll = convertAll) // no-op when this pack is already loaded

        collectWithLifecycle(combine(viewModel.progressData, viewModel.stickers) { p, s -> p to s }) { (progress, stickers) ->
            adapter?.submitList(stickers)
            renderProgress(progress, stickers.isEmpty())
            renderActions(progress)
        }

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.errorBanner.btnErrorRetry.setOnClickListener {
            viewModel.initAndStart(packName, packTitle, convertAll = convertAll, forceRestart = true)
        }
        binding.btnStop.setOnClickListener { viewModel.stopConversion() }
        binding.btnDownloadMore.setOnClickListener {
            if (viewModel.progressData.value.isStopped) {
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

    private fun renderProgress(progress: ConversionProgress, noStickersYet: Boolean) {
        val loading = noStickersYet && !progress.isError && !progress.isBatchFinished
        binding.skeletonGrid.skeletonStickerGrid.visibility = if (loading) View.VISIBLE else View.GONE
        binding.recyclerStickers.visibility = if (noStickersYet) View.GONE else View.VISIBLE

        val batchTotal = progress.batchTotal.coerceAtLeast(1)
        val batchDone = progress.batchCompleted.coerceIn(0, batchTotal)
        binding.progressBar.max = batchTotal
        binding.progressBar.progress = batchDone
        binding.txtPercent.text = getString(R.string.percent, batchDone * 100 / batchTotal)
        binding.txtOverallProgress.text =
            resources.getQuantityString(R.plurals.conversion_overall, progress.overallTotal, progress.readyCount, progress.overallTotal)

        binding.errorBanner.cardErrorBanner.visibility = if (progress.isError) View.VISIBLE else View.GONE
        progress.errorRes?.let { binding.errorBanner.txtErrorMessage.setText(it) }
        binding.txtEtaSpeed.text = statusText(progress)
        binding.txtDownloadSpeed.text = when {
            progress.downloadsFinished -> getString(R.string.conversion_download_finished)
            progress.downloadBytesPerSec > 0L ->
                getString(R.string.conversion_download_speed, formatFileSize(progress.downloadBytesPerSec))
            else -> getString(R.string.conversion_download_idle)
        }
        binding.txtDownloadSpeed.visibility = if (progress.isBatchFinished) View.GONE else View.VISIBLE
    }

    private fun statusText(progress: ConversionProgress): String = when {
        progress.isError -> getString(R.string.conversion_status_error)
        progress.isStopping -> getString(R.string.conversion_stopping)
        progress.isStopped -> getString(R.string.conversion_status_stopped)
        progress.isAllFinished -> resources.getQuantityString(R.plurals.conversion_status_done, progress.readyCount, progress.readyCount)
        progress.isBatchFinished ->
            resources.getQuantityString(R.plurals.conversion_status_batch_done, progress.readyCount, progress.readyCount)
        else -> progress.etaSeconds?.takeIf { progress.batchCompleted > 0 }
            ?.let { getString(R.string.conversion_status_eta, it / 60, it % 60) }
            ?: getString(R.string.conversion_status_starting)
    }

    private fun renderActions(progress: ConversionProgress) {
        val running = (!progress.isBatchFinished && !progress.isError) || progress.isStopping
        TransitionManager.beginDelayedTransition(binding.bottomActions)
        binding.btnStop.visibility = if (running) View.VISIBLE else View.GONE
        binding.btnStop.isEnabled = !progress.isStopping
        binding.btnStop.setText(if (progress.isStopping) R.string.conversion_stopping else R.string.action_stop)

        val remaining = progress.overallTotal - progress.overallCompleted
        val canResume = progress.isStopped && remaining > 0
        val canContinueBatch = progress.isBatchFinished && !progress.isAllFinished && !progress.isError && !progress.isStopped
        binding.btnDownloadMore.visibility = if (canResume || canContinueBatch) View.VISIBLE else View.GONE
        binding.btnDownloadMore.text =
            if (canResume) getString(R.string.conversion_resume) else getString(R.string.conversion_next_batch, minOf(BATCH, remaining))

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
