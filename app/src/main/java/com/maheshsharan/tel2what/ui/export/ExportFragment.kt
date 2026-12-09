package com.maheshsharan.tel2what.ui.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentExportBinding
import com.maheshsharan.tel2what.provider.StickerContentProvider
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.loadStickerFile
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import kotlinx.coroutines.launch

class ExportFragment : Fragment() {

    companion object {
        private const val MIN_STICKERS = 3
        private const val MAX_STICKERS = 30
        private const val MAX_NAME_LENGTH = 128 // WhatsApp limit for pack name and publisher
    }

    private var _binding: FragmentExportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ExportViewModel

    private val whatsappLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        val view = _binding ?: return@registerForActivityResult
        view.btnExport.isEnabled = true
        if (result.resultCode == Activity.RESULT_OK) {
            Snackbar.make(view.root, R.string.export_added, Snackbar.LENGTH_SHORT).show()
            navigateSafely(R.id.action_exportFragment_to_homeFragment)
        } else {
            // WhatsApp explains rejected packs in "validation_error"; a plain cancel has none.
            val error = result.data?.getStringExtra("validation_error")
            if (error != null) showError(getString(R.string.export_rejected, error))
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
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { ExportViewModel(appContainer.repository) })[ExportViewModel::class.java]
        binding.errorBanner.btnErrorRetry.visibility = View.GONE

        collectWithLifecycle(viewModel.state) { state ->
            val pack = state.pack ?: return@collectWithLifecycle
            // Prefill once; never overwrite what the user is typing.
            if (binding.etPackName.text.isNullOrEmpty()) binding.etPackName.setText(pack.name)
            if (binding.etAuthorName.text.isNullOrEmpty()) binding.etAuthorName.setText(pack.publisher)
            if (pack.trayImageFile.isNotEmpty()) binding.imgTrayPreview.loadStickerFile(pack.trayImageFile)
            val count = state.stickerCount
            val ready = count in MIN_STICKERS..MAX_STICKERS
            binding.txtPackSummary.text = resources.getQuantityString(
                if (ready) R.plurals.export_summary_ready else R.plurals.export_summary_invalid,
                count,
                count,
                getString(if (pack.animatedStickerPack) R.string.pack_type_animated else R.string.pack_type_static)
            )
            binding.btnExport.isEnabled = ready
        }
        viewModel.load(packId)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnExport.setOnClickListener { export(packId) }
    }

    private fun export(packId: String) {
        binding.layoutPackName.error = null
        binding.layoutAuthorName.error = null
        binding.errorBanner.cardErrorBanner.visibility = View.GONE
        val name = binding.etPackName.text?.toString()?.trim().orEmpty()
        val author = binding.etAuthorName.text?.toString()?.trim().orEmpty()
        when {
            name.isEmpty() -> binding.layoutPackName.error = getString(R.string.export_name_required)
            name.length > MAX_NAME_LENGTH -> binding.layoutPackName.error = resources.getQuantityString(R.plurals.export_too_long, MAX_NAME_LENGTH, MAX_NAME_LENGTH)
            author.isEmpty() -> binding.layoutAuthorName.error = getString(R.string.export_author_required)
            author.length > MAX_NAME_LENGTH -> binding.layoutAuthorName.error = resources.getQuantityString(R.plurals.export_too_long, MAX_NAME_LENGTH, MAX_NAME_LENGTH)
            else -> {
                binding.btnExport.isEnabled = false // re-enabled when WhatsApp returns
                viewLifecycleOwner.lifecycleScope.launch {
                    val pack = viewModel.saveForExport(name, author)
                    if (pack == null) {
                        binding.btnExport.isEnabled = true
                        showError(getString(R.string.export_save_failed))
                    } else {
                        launchWhatsApp(packId, pack.name)
                    }
                }
            }
        }
    }

    private fun launchWhatsApp(packId: String, packName: String) {
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", packId)
            .putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            .putExtra("sticker_pack_name", packName)
        try {
            whatsappLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            binding.btnExport.isEnabled = true
            showError(getString(R.string.export_no_whatsapp))
        }
    }

    private fun showError(message: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
        binding.errorBanner.txtErrorMessage.text = message
    }

    override fun onDestroyView() {
        Glide.with(this).clear(binding.imgTrayPreview)
        _binding = null
        super.onDestroyView()
    }
}
