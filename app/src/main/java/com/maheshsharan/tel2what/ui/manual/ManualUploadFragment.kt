package com.maheshsharan.tel2what.ui.manual

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentManualUploadBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import kotlinx.coroutines.flow.combine

class ManualUploadFragment : Fragment() {

    private var _binding: FragmentManualUploadBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ManualUploadViewModel
    private var adapter: ManualUploadAdapter? = null

    // System photo picker: no storage permission, and GIFs are included with images.
    private val pickImages = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PICK)) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(uris)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentManualUploadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory {
                ManualUploadViewModel(appContainer.repository, appContainer.conversionEngine, appContainer.preferences, appContainer.appContext)
            }
        )[ManualUploadViewModel::class.java]

        binding.emptyManual.txtEmptyTitle.setText(R.string.empty_manual_title)
        binding.emptyManual.txtEmptySubtitle.setText(R.string.empty_manual_subtitle)

        adapter = ManualUploadAdapter { viewModel.removeFile(it) }
        binding.recyclerManualUploads.adapter = adapter

        collectWithLifecycle(combine(viewModel.items, viewModel.isProcessing) { items, busy -> items to busy }) { (items, busy) ->
            adapter?.submitList(items, busy)
            val count = items.size
            binding.txtSelectedCount.text = getString(R.string.manual_count, count, viewModel.maxItems)
            binding.emptyManual.stateEmptyContainer.visibility = if (count == 0) View.VISIBLE else View.GONE
            binding.recyclerManualUploads.visibility = if (count == 0) View.GONE else View.VISIBLE
            binding.cardAddFiles.isEnabled = !busy && count < viewModel.maxItems
            binding.btnClear.isEnabled = !busy && count > 0
            binding.btnProcess.isEnabled = !busy && count in viewModel.minItems..viewModel.maxItems
            binding.btnProcess.setText(if (busy) R.string.manual_processing else R.string.manual_create_pack)
            val missing = viewModel.minItems - count
            if (count in 1 until viewModel.minItems) {
                binding.rulesBanner.txtRulesText.text = resources.getQuantityString(R.plurals.manual_add_more, missing, missing)
            } else {
                binding.rulesBanner.txtRulesText.setText(R.string.rule_manual_limits)
            }
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is ManualUploadEvent.NavigateToSelection -> {
                    if (event.skipped > 0) {
                        val message = resources.getQuantityString(R.plurals.manual_skipped, event.skipped, event.skipped)
                        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show() // outlives this screen
                    }
                    navigateSafely(
                        R.id.action_manualUploadFragment_to_stickerSelectionFragment,
                        Bundle().apply { putString("packName", event.packId) }
                    )
                }
                is ManualUploadEvent.ShowMessage ->
                    Snackbar.make(binding.root, getString(event.messageRes, event.arg), Snackbar.LENGTH_LONG).show()
                is ManualUploadEvent.NotEnoughConverted -> Snackbar.make(
                    binding.root,
                    resources.getQuantityString(R.plurals.manual_not_enough, event.converted, event.converted),
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnClear.setOnClickListener { viewModel.clearFiles() }
        binding.cardAddFiles.setOnClickListener {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnProcess.setOnClickListener { viewModel.processFiles() }
    }

    override fun onDestroyView() {
        binding.recyclerManualUploads.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val MAX_PICK = 30
    }
}
