package com.maheshsharan.tel2what.ui.conversion

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentDownloadConversionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import java.util.Locale

class DownloadConversionFragment : Fragment() {

    private var _binding: FragmentDownloadConversionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ConversionViewModel
    private var adapter: DownloadStickerAdapter? = null

    private val requestNotificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDownloadConversionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    requireContext(),
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            requireActivity(),
            simpleViewModelFactory { ConversionViewModel(appContainer.conversionManager) }
        )[ConversionViewModel::class.java]

        adapter = DownloadStickerAdapter()
        binding.recyclerStickers.adapter = adapter

        val packName = arguments?.getString("packName") ?: "Unknown"
        val packTitle = arguments?.getString("packTitle") ?: "Sticker Pack"
        binding.txtPackTitle.text = packTitle
        binding.errorBanner.btnErrorRetry.setOnClickListener {
            viewModel.initAndStart(packName, packTitle, forceRestart = true)
        }

        viewModel.initAndStart(packName, packTitle)

        collectWithLifecycle(viewModel.progressData) { progress ->
            val batchTotal = progress.batchTotal.coerceAtLeast(1)
            val batchCompleted = progress.batchCompleted.coerceIn(0, batchTotal)

            binding.progressBar.max = batchTotal
            binding.progressBar.progress = batchCompleted

            val percent = (batchCompleted * 100) / batchTotal
            binding.txtPercent.text = "$percent%"

            if (progress.isError) {
                binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
                binding.errorBanner.txtErrorMessage.text =
                    progress.errorMessage.ifBlank { "Conversion failed. Please try again." }
            } else {
                binding.errorBanner.cardErrorBanner.visibility = View.GONE
            }

            binding.txtEtaSpeed.text = when {
                progress.isError -> "Conversion paused"
                progress.isStopped -> "Conversion stopped by user"
                progress.isBatchFinished -> if (progress.isAllFinished) {
                    "All stickers downloaded (${progress.readyCount} ready)"
                } else {
                    "Batch ready (${progress.readyCount} ready). Continue or download more."
                }
                progress.batchCompleted == 0 && progress.batchTotal > 0 -> "Starting conversion..."
                else -> "${formatSpeed(progress.speedStickersPerSec)} • ETA ${formatEta(progress.etaSeconds)}"
            }

            binding.txtOverallProgress.text =
                "Overall: ${progress.overallCompleted} / ${progress.overallTotal}"

            val isConverting = !progress.isBatchFinished && !progress.isStopped && !progress.isError
            binding.btnStop.visibility = if (isConverting) View.VISIBLE else View.GONE

            binding.btnDownloadMore.isEnabled =
                progress.isBatchFinished && !progress.isAllFinished && !progress.isError && !progress.isStopped

            // Unified WhatsApp minimum: 3 stickers
            binding.btnContinue.isEnabled =
                progress.readyCount >= 3 && !progress.isError && (progress.isBatchFinished || progress.isStopped)
        }

        collectWithLifecycle(viewModel.stickers) { list ->
            val showSkeleton = list.isEmpty() && !viewModel.progressData.value.isError
            binding.skeletonGrid.skeletonStickerGrid.visibility = if (showSkeleton) View.VISIBLE else View.GONE
            binding.recyclerStickers.visibility = if (showSkeleton) View.GONE else View.VISIBLE
            adapter?.submitList(list)
        }

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnDownloadMore.setOnClickListener {
            viewModel.downloadNextBatch()
        }

        binding.btnStop.setOnClickListener {
            viewModel.stopConversion()
        }

        binding.btnContinue.setOnClickListener {
            val bundle = Bundle().apply {
                putString("packName", packName)
            }
            findNavController().navigate(
                R.id.action_downloadConversionFragment_to_stickerSelectionFragment,
                bundle
            )
        }
    }

    private fun formatEta(seconds: Long?): String {
        if (seconds == null) return "--:--"
        val s = seconds.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun formatSpeed(speed: Double): String {
        if (!speed.isFinite() || speed <= 0.0) return "Speed --"
        return String.format(Locale.US, "Speed %.1f st/s", speed)
    }

    override fun onDestroyView() {
        binding.recyclerStickers.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
