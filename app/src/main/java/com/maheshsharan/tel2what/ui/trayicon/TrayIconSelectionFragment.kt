package com.maheshsharan.tel2what.ui.trayicon

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentTrayIconSelectionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.loadStickerFile
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.selection.TrayIconAdapter
import com.maheshsharan.tel2what.ui.selection.TrayIconEvent
import com.maheshsharan.tel2what.ui.selection.TrayIconViewModel
import kotlinx.coroutines.flow.combine

class TrayIconSelectionFragment : Fragment() {

    private var _binding: FragmentTrayIconSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: TrayIconViewModel
    private var adapter: TrayIconAdapter? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.useCustomImage(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTrayIconSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packName = arguments?.getString("packName")
        val selectedIds = arguments?.getLongArray("selectedIds")
        if (packName == null || selectedIds == null) {
            findNavController().navigateUp()
            return
        }
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { TrayIconViewModel(appContainer.repository, appContainer.appContext) }
        )[TrayIconViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_tray_limits)
        adapter = TrayIconAdapter { viewModel.select(it) }
        binding.recyclerTrayOptions.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerTrayOptions.adapter = adapter

        collectWithLifecycle(combine(viewModel.stickers, viewModel.selectedPath) { items, path -> items to path }) { (items, path) ->
            adapter?.submitList(items, path)
            if (path != null) binding.imgTrayPreview.loadStickerFile(path)
        }
        collectWithLifecycle(viewModel.isSaving) { saving ->
            binding.btnContinue.isEnabled = !saving
            binding.btnSkip.isEnabled = !saving
        }
        val exportArgs = Bundle().apply { putString("packName", packName) }
        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                TrayIconEvent.NavigateToExport -> navigateSafely(R.id.action_trayIconSelectionFragment_to_exportFragment, exportArgs)
                is TrayIconEvent.ShowMessage -> Snackbar.make(binding.root, event.messageRes, Snackbar.LENGTH_LONG).show()
            }
        }

        viewModel.load(packName, selectedIds)
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        // Skip keeps the icon generated automatically from the first converted sticker.
        binding.btnSkip.setOnClickListener { navigateSafely(R.id.action_trayIconSelectionFragment_to_exportFragment, exportArgs) }
        binding.btnCustomImage.setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnContinue.setOnClickListener { viewModel.saveAndContinue() }
    }

    override fun onDestroyView() {
        binding.recyclerTrayOptions.adapter = null
        adapter = null
        Glide.with(this).clear(binding.imgTrayPreview)
        _binding = null
        super.onDestroyView()
    }
}
