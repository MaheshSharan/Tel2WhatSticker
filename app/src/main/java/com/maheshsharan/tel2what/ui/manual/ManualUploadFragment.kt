package com.maheshsharan.tel2what.ui.manual

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentManualUploadBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory

class ManualUploadFragment : Fragment() {

    private var _binding: FragmentManualUploadBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ManualUploadViewModel
    private var adapter: ManualUploadAdapter? = null

    private val selectImagesLauncher = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addFiles(uris)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentManualUploadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { ManualUploadViewModel(appContainer.repository, appContainer.appContext) }
        )[ManualUploadViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_manual_limits)
        binding.emptyManual.txtEmptyTitle.setText(R.string.empty_manual_title)
        binding.emptyManual.txtEmptySubtitle.setText(R.string.empty_manual_subtitle)

        adapter = ManualUploadAdapter { uri ->
            viewModel.removeFile(uri)
        }
        binding.recyclerManualUploads.adapter = adapter

        collectWithLifecycle(viewModel.selectedFiles) { items ->
            val processing = viewModel.isProcessing.value
            adapter?.submitList(items, processing)
            binding.txtSelectedCount.text = "${items.size}/30"
            binding.btnProcess.isEnabled = items.size in 3..30 && !processing
            binding.btnClear.isEnabled = items.isNotEmpty() && !processing
            binding.emptyManual.stateEmptyContainer.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerManualUploads.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            if (items.size in 1..2) {
                binding.rulesBanner.txtRulesText.text =
                    "Add ${3 - items.size} more image(s) — minimum 3 required"
            } else {
                binding.rulesBanner.txtRulesText.setText(R.string.rule_manual_limits)
            }
        }

        collectWithLifecycle(viewModel.isProcessing) { isProcessing ->
            adapter?.submitList(viewModel.selectedFiles.value, isProcessing)
            binding.cardAddFiles.isEnabled = !isProcessing
            binding.btnClear.isEnabled = !isProcessing
            if (isProcessing) {
                binding.btnProcess.text = "Processing..."
                binding.btnProcess.isEnabled = false
            } else {
                binding.btnProcess.text = "Process Files"
                val count = viewModel.selectedFiles.value.size
                binding.btnProcess.isEnabled = count in 3..30
            }
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is ManualUploadEvent.NavigateToSelection -> {
                    binding.errorBanner.cardErrorBanner.visibility = View.GONE
                    val bundle = Bundle().apply {
                        putString("packName", event.packId)
                    }
                    findNavController().navigate(
                        R.id.action_manualUploadFragment_to_stickerSelectionFragment,
                        bundle
                    )
                }
                is ManualUploadEvent.ShowError -> {
                    binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
                    binding.errorBanner.txtErrorMessage.text = event.message
                    binding.errorBanner.btnErrorRetry.visibility = View.GONE
                }
            }
        }

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnClear.setOnClickListener {
            viewModel.clearFiles()
        }

        binding.cardAddFiles.setOnClickListener {
            if (viewModel.selectedFiles.value.size < 30) {
                selectImagesLauncher.launch("image/*")
            } else {
                Toast.makeText(requireContext(), "You can only select up to 30 files.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnProcess.setOnClickListener {
            viewModel.processFiles()
        }
    }

    override fun onDestroyView() {
        binding.recyclerManualUploads.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
