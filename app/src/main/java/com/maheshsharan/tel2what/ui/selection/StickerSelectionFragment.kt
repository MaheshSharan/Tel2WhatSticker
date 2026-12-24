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
import com.maheshsharan.tel2what.ui.common.showDuck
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
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { SelectionViewModel(appContainer.repository, appContainer.preferences) }
        )[SelectionViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptySelection.txtEmptyTitle.setText(R.string.empty_selection_title)
        binding.emptySelection.txtEmptySubtitle.setText(R.string.empty_selection_subtitle)
        binding.emptySelection.showDuck()

        adapter = SelectableStickerAdapter { viewModel.toggle(it) }
        binding.recyclerStickers.adapter = adapter

        collectWithLifecycle(viewModel.state) { render(it) }
        collectWithLifecycle(viewModel.events) { handleEvent(it) }

        viewModel.load(packName)
        binding.chipSelectAll.setOnClickListener { viewModel.selectAll() }
        binding.chipUnexported.setOnClickListener { viewModel.selectUnexported() }
        binding.chipClear.setOnClickListener { viewModel.clearSelection() }
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnContinue.setOnClickListener { viewModel.proceedToExport(requireContext().filesDir) }
    }

    private fun render(state: SelectionUiState) {
        binding.skeletonGrid.skeletonStickerGrid.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        val empty = !state.isLoading && state.stickers.isEmpty()
        binding.emptySelection.stateEmptyContainer.visibility = if (empty) View.VISIBLE else View.GONE
        binding.recyclerStickers.visibility = if (state.stickers.isNotEmpty()) View.VISIBLE else View.GONE
        binding.scrollFilterActions.visibility = if (state.stickers.isNotEmpty()) View.VISIBLE else View.GONE
        adapter?.submitList(state.stickers)

        val count = state.selectedCount
        binding.txtSelectionCount.text = resources.getQuantityString(R.plurals.selection_count, count, count)
        binding.chipSelectAll.isEnabled = state.stickers.isNotEmpty()
        binding.chipClear.isEnabled = count > 0

        val showUnexported = state.exportedBatchCount > 0 && state.unexportedCount > 0
        binding.chipUnexported.visibility = if (showUnexported) View.VISIBLE else View.GONE
        if (showUnexported) binding.chipUnexported.text = getString(R.string.selection_unexported, state.unexportedCount)

        renderSummaryAndButton(state)
    }

    private fun renderSummaryAndButton(state: SelectionUiState) {
        val batchSizes = state.newBatchSizes
        when {
            batchSizes.isNotEmpty() -> {
                binding.txtBatchSummary.visibility = View.VISIBLE
                binding.txtBatchSummary.text = resources.getQuantityString(
                    R.plurals.selection_batch_summary,
                    batchSizes.size,
                    state.newSelectedCount,
                    batchSizes.joinToString(", "),
                    batchSizes.size
                )
            }
            state.newSelectedCount in 1 until SelectionViewModel.MIN_STICKERS -> {
                binding.txtBatchSummary.visibility = View.VISIBLE
                binding.txtBatchSummary.setText(R.string.selection_min_new_hint)
            }
            else -> binding.txtBatchSummary.visibility = View.GONE
        }
        binding.btnContinue.isEnabled = state.canContinue
        binding.btnContinue.text = if (state.isPreparing) {
            getString(R.string.selection_preparing_batches)
        } else {
            getString(R.string.selection_continue, state.selectedCount)
        }
    }

    private fun handleEvent(event: SelectionEvent) {
        when (event) {
            is SelectionEvent.ShowMixedPackPrompt -> showSwitchKindDialog(event)
            SelectionEvent.NoUnexportedStickers ->
                Snackbar.make(binding.root, R.string.selection_unexported_none, Snackbar.LENGTH_SHORT).show()
            SelectionEvent.PrepareFailed ->
                Snackbar.make(binding.root, R.string.selection_prepare_failed, Snackbar.LENGTH_SHORT).show()
            is SelectionEvent.BatchesPrepared ->
                navigateSafely(
                    R.id.action_stickerSelectionFragment_to_exportFragment,
                    Bundle().apply { putString("packName", event.packId) }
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
