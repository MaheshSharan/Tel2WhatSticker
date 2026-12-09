package com.maheshsharan.tel2what.ui.selection

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentStickerSelectionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory

class StickerSelectionFragment : Fragment() {

    private var _binding: FragmentStickerSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: SelectionViewModel
    private var adapter: SelectableStickerAdapter? = null
    private var dialog: AlertDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStickerSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packName = arguments?.getString("packName")
        if (packName == null) {
            findNavController().navigateUp()
            return
        }
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { SelectionViewModel(appContainer.repository) })[SelectionViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptySelection.txtEmptyTitle.setText(R.string.empty_selection_title)
        binding.emptySelection.txtEmptySubtitle.setText(R.string.empty_selection_subtitle)

        adapter = SelectableStickerAdapter { viewModel.toggle(it) }
        binding.recyclerStickers.adapter = adapter

        collectWithLifecycle(viewModel.state) { state ->
            binding.skeletonGrid.skeletonStickerGrid.visibility = if (state.isLoading) View.VISIBLE else View.GONE
            val empty = !state.isLoading && state.stickers.isEmpty()
            binding.emptySelection.stateEmptyContainer.visibility = if (empty) View.VISIBLE else View.GONE
            binding.recyclerStickers.visibility = if (state.stickers.isNotEmpty()) View.VISIBLE else View.GONE
            adapter?.submitList(state.stickers)

            val count = state.selectedCount
            binding.txtSelectionCount.text = getString(R.string.selection_count, count, SelectionViewModel.MAX_STICKERS)
            binding.btnContinue.text = getString(R.string.selection_continue, count)
            binding.btnContinue.isEnabled = count in SelectionViewModel.MIN_STICKERS..SelectionViewModel.MAX_STICKERS
            binding.btnSelectAll.isEnabled = state.stickers.isNotEmpty()
            binding.btnSelectAll.setText(if (count > 0) R.string.selection_clear else R.string.selection_select_all)
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is SelectionEvent.ShowMixedPackPrompt -> showSwitchKindDialog(event)
                SelectionEvent.LimitReached ->
                    Snackbar.make(binding.root, getString(R.string.selection_limit, SelectionViewModel.MAX_STICKERS), Snackbar.LENGTH_SHORT).show()
            }
        }

        viewModel.load(packName)
        binding.btnSelectAll.setOnClickListener { viewModel.toggleSelectAll() }
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnContinue.setOnClickListener {
            navigateSafely(
                R.id.action_stickerSelectionFragment_to_trayIconSelectionFragment,
                Bundle().apply {
                    putString("packName", packName)
                    putLongArray("selectedIds", viewModel.selectedIds())
                }
            )
        }
    }

    private fun showSwitchKindDialog(event: SelectionEvent.ShowMixedPackPrompt) {
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.selection_kind_title)
            .setMessage(if (event.targetIsAnimated) R.string.selection_kind_to_animated else R.string.selection_kind_to_static)
            .setPositiveButton(R.string.selection_kind_switch) { _, _ -> viewModel.switchKindAndSelect(event.stickerId, event.targetIsAnimated) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        binding.recyclerStickers.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
