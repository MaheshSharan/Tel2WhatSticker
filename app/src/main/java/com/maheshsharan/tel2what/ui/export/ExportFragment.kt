package com.maheshsharan.tel2what.ui.export

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentExportBinding
import com.maheshsharan.tel2what.provider.StickerContentProvider
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import kotlinx.coroutines.launch

class ExportFragment : Fragment() {

    companion object {
        private const val KEY_PENDING_BATCH = "pending_export_batch_id"
    }

    private var _binding: FragmentExportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ExportViewModel
    private var adapter: ExportBatchAdapter? = null
    private var pendingExportBatchId: String? = null

    private val whatsappLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val batchId = pendingExportBatchId
        pendingExportBatchId = null
        if (batchId != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                viewModel.markExported(batchId)
                _binding?.let {
                    Snackbar.make(it.root, R.string.export_added, Snackbar.LENGTH_SHORT).show()
                    it.animAdded.visibility = View.VISIBLE // plays once over the list; taps go through
                    it.animAdded.playAnimation()
                }
            } else {
                viewModel.clearLaunching(batchId)
                // WhatsApp explains rejected packs in "validation_error"; a plain cancel has none.
                val error = result.data?.getStringExtra("validation_error")
                if (error != null && _binding != null) showError(getString(R.string.export_rejected, error))
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packId = arguments?.getString("packName")
        if (packId == null) {
            findNavController().navigateUp()
            return
        }
        pendingExportBatchId = savedInstanceState?.getString(KEY_PENDING_BATCH)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { ExportViewModel(appContainer.repository, appContainer.preferences) }
        )[ExportViewModel::class.java]
        binding.errorBanner.btnErrorRetry.visibility = View.GONE

        adapter = ExportBatchAdapter(
            draftOf = { viewModel.draft(it) },
            onTrayClick = { openTrayPicker(it) },
            onNameChanged = { batchId, name -> viewModel.updateDraftName(batchId, name) },
            onAuthorChanged = { batchId, author -> viewModel.updateDraftAuthor(batchId, author) },
            onApplyAuthorAll = { viewModel.applyAuthorToAll(it) },
            onExportClick = { exportBatch(it) }
        )
        binding.recyclerBatches.adapter = adapter
        binding.animAdded.addAnimatorListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                _binding?.animAdded?.visibility = View.GONE
            }
        })

        collectWithLifecycle(viewModel.state) { render(it) }
        viewModel.load(packId)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnDone.setOnClickListener { navigateSafely(R.id.action_exportFragment_to_homeFragment) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_BATCH, pendingExportBatchId)
    }

    private fun render(state: ExportUiState) {
        if (state.isLoading) return
        adapter?.submitList(state.batches)
        val count = state.batches.size
        binding.txtHubSubtitle.text = resources.getQuantityString(R.plurals.export_hub_subtitle, count, count)
    }

    override fun onStop() {
        if (::viewModel.isInitialized) viewModel.saveDrafts() // every way out: Back, Done, the icon picker, WhatsApp or the app switcher
        super.onStop()
    }

    private fun openTrayPicker(batchId: String) {
        navigateSafely(
            R.id.action_exportFragment_to_trayIconSelectionFragment,
            Bundle().apply { putString("packName", batchId) }
        )
    }

    private fun exportBatch(batchId: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            val pack = viewModel.saveForExport(batchId) ?: return@launch
            launchWhatsApp(pack.identifier, pack.name)
        }
    }

    private fun launchWhatsApp(packId: String, packName: String) {
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", packId)
            .putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            .putExtra("sticker_pack_name", packName)
        pendingExportBatchId = packId
        try {
            whatsappLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            pendingExportBatchId = null
            viewModel.clearLaunching(packId)
            showError(getString(R.string.export_no_whatsapp))
        }
    }

    private fun showError(message: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
        binding.errorBanner.txtErrorMessage.text = message
    }

    override fun onDestroyView() {
        binding.recyclerBatches.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
