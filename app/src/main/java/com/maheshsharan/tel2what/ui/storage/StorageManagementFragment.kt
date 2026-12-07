package com.maheshsharan.tel2what.ui.storage

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.databinding.FragmentStorageManagementBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.formatFileSize
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StorageManagementFragment : Fragment() {

    private var _binding: FragmentStorageManagementBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: StorageViewModel
    private var adapter: StorageAdapter? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStorageManagementBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { StorageViewModel(appContainer.repository, appContainer.appContext) }
        )[StorageViewModel::class.java]

        adapter = StorageAdapter(
            onClearCacheClick = { packId, packName ->
                showConfirmationDialog(
                    title = "Clear Cache",
                    message = "Clear temporary cache for '$packName'?"
                ) {
                    viewModel.clearPackCache(packId)
                }
            },
            onDeleteClick = { packId, packName ->
                showConfirmationDialog(
                    title = "Confirm Deletion",
                    message = "Delete '$packName'? This removes the converted pack from storage."
                ) {
                    viewModel.deletePack(packId)
                }
            }
        )
        binding.recyclerStoragePacks.adapter = adapter

        binding.emptyStorage.txtEmptyTitle.setText(com.maheshsharan.tel2what.R.string.empty_storage_title)
        binding.emptyStorage.txtEmptySubtitle.setText(com.maheshsharan.tel2what.R.string.empty_storage_subtitle)

        collectWithLifecycle(viewModel.isLoading) { loading ->
            binding.skeletonStorage.skeletonStickerGrid.visibility = if (loading) View.VISIBLE else View.GONE
            if (loading) {
                binding.emptyStorage.stateEmptyContainer.visibility = View.GONE
                binding.recyclerStoragePacks.visibility = View.GONE
            }
        }

        collectWithLifecycle(viewModel.storageInfo) { infos ->
            adapter?.submitList(infos)
            binding.btnDeleteAll.isEnabled = infos.isNotEmpty()
            if (!viewModel.isLoading.value) {
                binding.emptyStorage.stateEmptyContainer.visibility = if (infos.isEmpty()) View.VISIBLE else View.GONE
                binding.recyclerStoragePacks.visibility = if (infos.isEmpty()) View.GONE else View.VISIBLE
            }
        }

        collectWithLifecycle(viewModel.totalUsageBytes) { bytes ->
            binding.txtTotalSize.text = formatFileSize(bytes)
        }

        viewModel.loadStorageData()

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnClearCache.setOnClickListener {
            showConfirmationDialog(
                title = "Clear Cache",
                message = "Clear all app cache?"
            ) {
                val appContext = appContainer.appContext
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        appContext.cacheDir.deleteRecursively()
                        Glide.get(appContext).clearDiskCache()
                    }
                    Glide.get(appContext).clearMemory()
                    if (isAdded) {
                        AlertDialog.Builder(requireContext())
                            .setMessage("Cache cleared successfully.")
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }

        binding.btnDeleteAll.setOnClickListener {
            showConfirmationDialog(
                title = "Confirm Deletion",
                message = "Delete all sticker packs? This action cannot be undone."
            ) {
                viewModel.deleteAll()
            }
        }
    }

    private fun showConfirmationDialog(title: String, message: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK") { _, _ -> onConfirm() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        binding.recyclerStoragePacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
