package com.maheshsharan.tel2what.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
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
            if (state is HomeUiState.Error) {
                Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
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
