package com.maheshsharan.tel2what.ui.trayicon

import android.net.Uri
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
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentTrayIconSelectionBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.selection.TrayIconAdapter
import com.maheshsharan.tel2what.ui.selection.TrayIconEvent
import com.maheshsharan.tel2what.ui.selection.TrayIconViewModel
import com.maheshsharan.tel2what.utils.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class TrayIconSelectionFragment : Fragment() {

    private var _binding: FragmentTrayIconSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: TrayIconViewModel
    private var adapter: TrayIconAdapter? = null

    private val pickCustomImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val packName = arguments?.getString("packName") ?: return@registerForActivityResult
        if (uri != null) {
            saveCustomTrayIcon(packName, uri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTrayIconSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val packName = arguments?.getString("packName") ?: return
        val selectedIds = arguments?.getLongArray("selectedIds") ?: return

        binding.rulesBanner.txtRulesText.setText(R.string.rule_tray_limits)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { TrayIconViewModel(appContainer.repository) }
        )[TrayIconViewModel::class.java]

        adapter = TrayIconAdapter { imagePath ->
            viewModel.selectIcon(imagePath)
        }
        binding.recyclerTrayOptions.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerTrayOptions.adapter = adapter

        collectWithLifecycle(
            combine(viewModel.stickers, viewModel.selectedIconPath) { items, path -> items to path }
        ) { (items, path) ->
            adapter?.submitList(items, path)
            if (!path.isNullOrEmpty()) {
                Glide.with(this)
                    .load(File(path))
                    .into(binding.imgTrayPreview)
            }
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is TrayIconEvent.NavigateToExport -> {
                    val bundle = Bundle().apply {
                        putString("packName", packName)
                    }
                    findNavController().navigate(
                        R.id.action_trayIconSelectionFragment_to_exportFragment,
                        bundle
                    )
                }
            }
        }

        viewModel.loadSelectedStickers(packName, selectedIds)

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnSkip.setOnClickListener {
            val bundle = Bundle().apply {
                putString("packName", packName)
            }
            findNavController().navigate(
                R.id.action_trayIconSelectionFragment_to_exportFragment,
                bundle
            )
        }

        binding.btnCustomImage.setOnClickListener {
            pickCustomImage.launch("image/*")
        }

        binding.btnContinue.setOnClickListener {
            binding.btnContinue.isEnabled = false
            viewModel.saveTrayIconAndContinue()
        }
    }

    private fun saveCustomTrayIcon(packName: String, uri: Uri) {
        val appContainer = requireAppContainer()
        val appContext = appContainer.appContext
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val tempFile = File(appContext.cacheDir, "tray_${UUID.randomUUID()}")
            try {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val packDir = File(appContext.filesDir, "packs/$packName").apply { mkdirs() }
                val finalTrayFile = File(packDir, "tray.webp")
                val success = ImageProcessor.processTrayIcon(tempFile, finalTrayFile)

                if (!success) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(requireContext(), "Failed to process tray icon", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val pack = appContainer.repository.getPackById(packName)
                if (pack != null) {
                    appContainer.repository.updatePack(pack.copy(trayImageFile = finalTrayFile.absolutePath))
                }

                withContext(Dispatchers.Main) {
                    viewModel.selectIcon(finalTrayFile.absolutePath)
                    Toast.makeText(requireContext(), "Custom tray icon applied", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), "Failed to set custom tray icon", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    override fun onDestroyView() {
        binding.recyclerTrayOptions.adapter = null
        adapter = null
        Glide.with(this).clear(binding.imgTrayPreview)
        _binding = null
        super.onDestroyView()
    }
}
