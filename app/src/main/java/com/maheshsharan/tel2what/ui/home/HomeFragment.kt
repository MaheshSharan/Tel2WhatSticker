package com.maheshsharan.tel2what.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentHomeBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.conversion.ConversionProgress

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: HomeViewModel
    private var adapter: RecentPacksAdapter? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { HomeViewModel(appContainer.repository) })[HomeViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptyRecentPacks.txtEmptyTitle.setText(R.string.empty_recent_packs_title)
        binding.emptyRecentPacks.txtEmptySubtitle.setText(R.string.empty_recent_packs_subtitle)
        binding.errorBanner.txtErrorMessage.setText(R.string.error_load_packs)
        binding.errorBanner.btnErrorRetry.setOnClickListener { viewModel.retry() }

        adapter = RecentPacksAdapter { pack ->
            navigateSafely(R.id.action_homeFragment_to_stickerSelectionFragment, Bundle().apply { putString("packName", pack.identifier) })
        }
        binding.recyclerRecentPacks.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerRecentPacks.adapter = adapter

        collectWithLifecycle(viewModel.uiState) { state ->
            binding.errorBanner.cardErrorBanner.visibility = if (state is HomeUiState.Error) View.VISIBLE else View.GONE
            binding.skeletonRecentPacks.visibility = if (state is HomeUiState.Loading) View.VISIBLE else View.GONE
            val packs = (state as? HomeUiState.Success)?.packs.orEmpty()
            binding.emptyRecentPacks.stateEmptyContainer.visibility =
                if (state is HomeUiState.Success && packs.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerRecentPacks.visibility = if (packs.isNotEmpty()) View.VISIBLE else View.GONE
            binding.btnSeeAll.visibility = if (packs.isNotEmpty()) View.VISIBLE else View.GONE
            adapter?.submitList(packs)
        }

        val manager = appContainer.conversionManager
        val conversion = manager.progressData
        collectWithLifecycle(conversion) { renderActiveConversion(it) }
        binding.cardActiveConversion.setOnClickListener {
            val running = conversion.value
            navigateSafely(
                R.id.action_homeFragment_to_downloadConversionFragment,
                Bundle().apply {
                    putString("packName", running.packName)
                    putString("packTitle", running.packTitle)
                    putBoolean("convertAll", manager.autoContinueAll)
                }
            )
        }

        binding.cardImportTelegram.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_telegramImportFragment) }
        binding.cardManualUpload.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_manualUploadFragment) }
        binding.btnSeeAll.setOnClickListener {
            // "See all" is the My Packs tab; switching tabs keeps one back stack per tab.
            requireActivity().findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.storageManagementFragment
        }
    }

    /** The way back to a conversion that keeps running after its screen was left. */
    private fun renderActiveConversion(progress: ConversionProgress) {
        binding.cardActiveConversion.isVisible = progress.isRunning
        if (!progress.isRunning) return
        binding.txtActiveTitle.text = getString(R.string.notification_converting_title, progress.packTitle)
        binding.txtActiveProgress.text = if (progress.overallTotal > 0) {
            resources.getQuantityString(R.plurals.conversion_overall, progress.overallTotal, progress.readyCount, progress.overallTotal)
        } else {
            getString(R.string.conversion_status_starting)
        }
        binding.progressActive.max = progress.overallTotal.coerceAtLeast(1)
        binding.progressActive.progress = progress.overallCompleted
    }

    override fun onDestroyView() {
        binding.recyclerRecentPacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
