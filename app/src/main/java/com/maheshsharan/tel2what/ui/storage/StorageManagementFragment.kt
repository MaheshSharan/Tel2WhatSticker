package com.maheshsharan.tel2what.ui.storage

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentStorageManagementBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.formatFileSize
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.showDuck
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.common.stackForLargeText

class StorageManagementFragment : Fragment() {

    private var _binding: FragmentStorageManagementBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: StorageViewModel
    private var adapter: StorageAdapter? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStorageManagementBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { StorageViewModel(appContainer.repository, appContainer.conversionManager, appContainer.appContext) }
        )[StorageViewModel::class.java]

        adapter = StorageAdapter(
            onPackClick = { info ->
                navigateSafely(
                    R.id.action_storageManagementFragment_to_stickerSelectionFragment,
                    Bundle().apply { putString("packName", info.pack.identifier) }
                )
            },
            onDeleteClick = { info ->
                confirm(getString(R.string.storage_delete_pack_title, info.pack.name), getString(R.string.storage_delete_pack_message)) {
                    viewModel.deletePack(info.pack.identifier)
                }
            }
        )
        binding.recyclerStoragePacks.adapter = adapter
        binding.emptyStorage.txtEmptyTitle.setText(R.string.empty_storage_title)
        binding.emptyStorage.txtEmptySubtitle.setText(R.string.empty_storage_subtitle)
        binding.emptyStorage.showDuck()
        binding.emptyStorage.btnEmptyAction.visibility = View.VISIBLE
        binding.emptyStorage.btnEmptyAction.setText(R.string.home_import_title)
        binding.emptyStorage.btnEmptyAction.setOnClickListener { navigateSafely(R.id.action_global_telegramImportFragment) }
        binding.storageActions.stackForLargeText()

        collectWithLifecycle(viewModel.state) { state ->
            binding.skeletonStorage.visibility = if (state.isLoading) View.VISIBLE else View.GONE
            val empty = !state.isLoading && state.packs.isEmpty()
            binding.emptyStorage.stateEmptyContainer.visibility = if (empty) View.VISIBLE else View.GONE
            binding.recyclerStoragePacks.visibility = if (state.packs.isNotEmpty()) View.VISIBLE else View.GONE
            binding.txtTotalSize.text = formatFileSize(state.totalBytes)
            binding.txtCacheSize.text = getString(R.string.storage_cache_pill, formatFileSize(state.cacheBytes))
            val packCount = state.packs.size
            binding.txtPackCount.text = if (packCount > 0) {
                resources.getQuantityString(R.plurals.storage_pack_count, packCount, packCount)
            } else {
                ""
            }
            binding.btnDeleteAll.isEnabled = state.packs.isNotEmpty()
            binding.btnClearCache.isEnabled = state.cacheBytes > 0
            adapter?.submitList(state.packs)
        }

        binding.btnClearCache.setOnClickListener {
            val size = formatFileSize(viewModel.state.value.cacheBytes)
            confirm(getString(R.string.storage_clear_cache_title), getString(R.string.storage_clear_cache_message, size), R.string.storage_clear_cache) {
                viewModel.clearCache()
                Snackbar.make(binding.root, R.string.storage_cache_cleared, Snackbar.LENGTH_SHORT).show()
            }
        }
        binding.btnDeleteAll.setOnClickListener {
            confirm(getString(R.string.storage_delete_all_title), getString(R.string.storage_delete_all_message)) {
                viewModel.deleteAll()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.load() // packs change on other screens; refresh whenever the tab is shown
    }

    private fun confirm(title: String, message: String, positive: Int = R.string.action_delete, onConfirm: () -> Unit) {
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(positive) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        if (positive == R.string.action_delete) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorError))
        }
    }

    override fun onDestroyView() {
        binding.recyclerStoragePacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
