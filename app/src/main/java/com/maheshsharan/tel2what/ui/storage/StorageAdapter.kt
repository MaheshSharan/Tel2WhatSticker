package com.maheshsharan.tel2what.ui.storage

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.databinding.ItemStoragePackBinding
import com.maheshsharan.tel2what.ui.common.formatFileSize
import java.io.File

class StorageAdapter(
    private val onClearCacheClick: (String, String) -> Unit,
    private val onDeleteClick: (String, String) -> Unit
) : ListAdapter<PackStorageInfo, StorageAdapter.StorageViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StorageViewHolder {
        val binding = ItemStoragePackBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return StorageViewHolder(binding, onClearCacheClick, onDeleteClick)
    }

    override fun onBindViewHolder(holder: StorageViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: StorageViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class StorageViewHolder(
        private val binding: ItemStoragePackBinding,
        private val onClearCache: (String, String) -> Unit,
        private val onDelete: (String, String) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(info: PackStorageInfo) {
            val pack = info.pack
            if (pack.trayImageFile.isNotEmpty()) {
                Glide.with(binding.root.context)
                    .load(File(pack.trayImageFile))
                    .error(android.R.drawable.ic_menu_gallery)
                    .into(binding.imgTrayPreview)
            } else {
                clearImage()
                binding.imgTrayPreview.setImageResource(android.R.drawable.ic_menu_gallery)
            }

            binding.txtPackName.text = pack.name
            binding.txtPackDetails.text = "${info.totalStickers} Stickers • ${formatFileSize(info.sizeBytes)}"

            binding.btnClearPackCache.setOnClickListener {
                onClearCache(pack.identifier, pack.name)
            }

            binding.btnDeletePack.setOnClickListener {
                onDelete(pack.identifier, pack.name)
            }
        }

        fun clearImage() {
            Glide.with(binding.root.context).clear(binding.imgTrayPreview)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<PackStorageInfo>() {
        override fun areItemsTheSame(oldItem: PackStorageInfo, newItem: PackStorageInfo): Boolean =
            oldItem.pack.identifier == newItem.pack.identifier

        override fun areContentsTheSame(oldItem: PackStorageInfo, newItem: PackStorageInfo): Boolean =
            oldItem == newItem
    }
}
