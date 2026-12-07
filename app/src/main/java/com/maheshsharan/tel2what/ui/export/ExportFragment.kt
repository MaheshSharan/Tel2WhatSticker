package com.maheshsharan.tel2what.ui.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentExportBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import kotlinx.coroutines.launch
import java.io.File

class ExportFragment : Fragment() {

    private var _binding: FragmentExportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ExportViewModel

    private val whatsappLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(requireContext(), "Sticker pack added to WhatsApp!", Toast.LENGTH_SHORT).show()
            findNavController().navigate(R.id.action_exportFragment_to_homeFragment)
        } else {
            val validationError = result.data?.getStringExtra("validation_error")
            val msg = validationError ?: "WhatsApp export cancelled or did not complete."
            binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
            binding.errorBanner.txtErrorMessage.text = msg
            binding.errorBanner.btnErrorRetry.visibility = View.GONE
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentExportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val packName = arguments?.getString("packName") ?: return
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { ExportViewModel(appContainer.repository) }
        )[ExportViewModel::class.java]

        collectWithLifecycle(viewModel.pack) { pack ->
            if (pack != null) {
                if (binding.etPackName.text.isNullOrEmpty()) {
                    binding.etPackName.setText(pack.name)
                }
                if (pack.trayImageFile.isNotEmpty()) {
                    Glide.with(this)
                        .load(File(pack.trayImageFile))
                        .into(binding.imgTrayPreview)
                }
                val count = viewModel.stickersCount.value
                val typeLabel = if (pack.animatedStickerPack) "Animated" else "Static"
                binding.txtPackSummary.text = "$count Stickers • $typeLabel • WhatsApp Ready"
            }
        }

        collectWithLifecycle(viewModel.stickersCount) { count ->
            binding.btnExport.isEnabled = count in 3..30
            val pack = viewModel.pack.value
            val typeLabel = if (pack?.animatedStickerPack == true) "Animated" else "Static"
            binding.txtPackSummary.text = "$count Stickers • $typeLabel • WhatsApp Ready"
        }

        viewModel.loadPackDetails(packName)

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnExport.setOnClickListener {
            binding.layoutPackName.error = null
            binding.layoutAuthorName.error = null
            binding.errorBanner.cardErrorBanner.visibility = View.GONE

            val name = binding.etPackName.text?.toString()?.trim().orEmpty()
            val author = binding.etAuthorName.text?.toString()?.trim().orEmpty()

            if (name.isEmpty()) {
                binding.layoutPackName.error = "Pack name is required"
                binding.etPackName.requestFocus()
                return@setOnClickListener
            }
            if (author.isEmpty()) {
                binding.layoutAuthorName.error = "Author name is required"
                binding.etAuthorName.requestFocus()
                return@setOnClickListener
            }

            viewLifecycleOwner.lifecycleScope.launch {
                val success = viewModel.updatePackDetailsAndSave(name, author)
                if (success) {
                    addStickerPackToWhatsApp(packName, name)
                } else {
                    Toast.makeText(requireContext(), "Error saving details", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun addStickerPackToWhatsApp(identifier: String, stickerPackName: String) {
        val intent = Intent().apply {
            action = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
            putExtra("sticker_pack_id", identifier)
            putExtra("sticker_pack_authority", "com.maheshsharan.tel2what.provider")
            putExtra("sticker_pack_name", stickerPackName)
        }

        try {
            whatsappLauncher.launch(intent)
            Toast.makeText(requireContext(), "Opening WhatsApp...", Toast.LENGTH_SHORT).show()
        } catch (e: ActivityNotFoundException) {
            binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
            binding.errorBanner.txtErrorMessage.text = "WhatsApp is not installed on this device."
            binding.errorBanner.btnErrorRetry.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        Glide.with(this).clear(binding.imgTrayPreview)
        _binding = null
        super.onDestroyView()
    }
}
