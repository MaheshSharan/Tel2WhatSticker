package com.maheshsharan.tel2what.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentHomeBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: HomeViewModel
    private var adapter: RecentPacksAdapter? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { HomeViewModel(appContainer.repository) }
        )[HomeViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptyRecentPacks.txtEmptyTitle.setText(R.string.empty_recent_packs_title)
        binding.emptyRecentPacks.txtEmptySubtitle.setText(R.string.empty_recent_packs_subtitle)

        adapter = RecentPacksAdapter { pack ->
            val bundle = Bundle().apply {
                putString("packName", pack.identifier)
            }
            findNavController().navigate(R.id.stickerSelectionFragment, bundle)
        }

        binding.recyclerRecentPacks.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerRecentPacks.adapter = adapter

        collectWithLifecycle(viewModel.recentPacks) { packs ->
            adapter?.submitList(packs)
        }

        collectWithLifecycle(viewModel.uiState) { state ->
            binding.errorBanner.cardErrorBanner.visibility = View.GONE
            binding.skeletonRecentPacks.visibility = View.GONE
            binding.emptyRecentPacks.stateEmptyContainer.visibility = View.GONE
            binding.recyclerRecentPacks.visibility = View.GONE

            when (state) {
                is HomeUiState.Loading -> {
                    binding.skeletonRecentPacks.visibility = View.VISIBLE
                }
                is HomeUiState.Success -> {
                    if (state.packs.isEmpty()) {
                        binding.emptyRecentPacks.stateEmptyContainer.visibility = View.VISIBLE
                    } else {
                        binding.recyclerRecentPacks.visibility = View.VISIBLE
                    }
                }
                is HomeUiState.Error -> {
                    binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
                    binding.errorBanner.txtErrorMessage.text = state.message
                }
            }
        }

        binding.cardImportTelegram.setOnClickListener {
            findNavController().navigate(R.id.action_homeFragment_to_telegramImportFragment)
        }

        binding.cardManualUpload.setOnClickListener {
            findNavController().navigate(R.id.action_homeFragment_to_manualUploadFragment)
        }

        binding.btnStorage.setOnClickListener {
            findNavController().navigate(R.id.action_homeFragment_to_storageManagementFragment)
        }

        binding.btnSeeAll.setOnClickListener {
            findNavController().navigate(R.id.action_homeFragment_to_storageManagementFragment)
        }

        binding.bottomNavigation.selectedItemId = R.id.nav_home
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_packs -> {
                    findNavController().navigate(R.id.action_homeFragment_to_storageManagementFragment)
                    true
                }
                R.id.nav_settings -> {
                    findNavController().navigate(R.id.action_homeFragment_to_settingsFragment)
                    true
                }
                else -> false
            }
        }
    }

    override fun onDestroyView() {
        binding.recyclerRecentPacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
