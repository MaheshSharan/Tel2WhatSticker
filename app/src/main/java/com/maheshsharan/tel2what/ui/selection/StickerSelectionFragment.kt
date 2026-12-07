package com.maheshsharan.tel2what.ui.selection

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentStickerSelectionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory

class StickerSelectionFragment : Fragment() {

    private var _binding: FragmentStickerSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: SelectionViewModel
    private var adapter: SelectableStickerAdapter? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStickerSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val packName = arguments?.getString("packName") ?: return
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { SelectionViewModel(appContainer.repository) }
        )[SelectionViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptySelection.txtEmptyTitle.setText(R.string.empty_selection_title)
        binding.emptySelection.txtEmptySubtitle.setText(R.string.empty_selection_subtitle)
        binding.skeletonGrid.skeletonStickerGrid.visibility = View.VISIBLE
        binding.recyclerStickers.visibility = View.GONE

        adapter = SelectableStickerAdapter { stickerId ->
            viewModel.toggleSelection(stickerId)
        }
        binding.recyclerStickers.adapter = adapter

        collectWithLifecycle(viewModel.stickers) { items ->
            binding.skeletonGrid.skeletonStickerGrid.visibility = View.GONE
            binding.emptySelection.stateEmptyContainer.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerStickers.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            adapter?.submitList(items)
        }

        collectWithLifecycle(viewModel.selectedCount) { count ->
            binding.txtSelectionCount.text = "$count / 30 selected"
            binding.btnContinue.text = "Continue ($count)"
            binding.btnContinue.isEnabled = count in 3..30
            binding.btnSelectAll.text = if (count > 0) "Deselect All" else "Select All"
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is SelectionEvent.ShowMixedPackPrompt -> {
                    val message = if (event.targetIsAnimated) {
                        "Selecting this animated sticker will deselect all currently selected static stickers. Proceed?"
                    } else {
                        "Selecting this static sticker will deselect all currently selected animated stickers. Proceed?"
                    }
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Select one category only")
                        .setMessage(message)
                        .setPositiveButton("Yes") { _, _ ->
                            viewModel.forceToggleSelection(event.stickerId, event.targetIsAnimated)
                        }
                        .setNegativeButton("No", null)
                        .show()
                }
            }
        }

        viewModel.loadStickers(packName)

        binding.btnSelectAll.setOnClickListener {
            viewModel.toggleSelectAllOrNone()
        }

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnContinue.setOnClickListener {
            val selectedIds = viewModel.getSelectedStickerIds()
            if (selectedIds.size in 3..30) {
                val bundle = Bundle().apply {
                    putString("packName", packName)
                    putLongArray("selectedIds", selectedIds.toLongArray())
                }
                findNavController().navigate(
                    R.id.action_stickerSelectionFragment_to_trayIconSelectionFragment,
                    bundle
                )
            } else {
                Toast.makeText(
                    requireContext(),
                    "You must select between 3 and 30 stickers",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroyView() {
        binding.recyclerStickers.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
