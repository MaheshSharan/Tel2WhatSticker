package com.maheshsharan.tel2what.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentHomeBinding
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory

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

        binding.cardImportTelegram.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_telegramImportFragment) }
        binding.cardManualUpload.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_manualUploadFragment) }
        binding.btnSeeAll.setOnClickListener {
            // "See all" is the My Packs tab; switching tabs keeps one back stack per tab.
            requireActivity().findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.storageManagementFragment
        }
    }

    override fun onDestroyView() {
        binding.recyclerRecentPacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
