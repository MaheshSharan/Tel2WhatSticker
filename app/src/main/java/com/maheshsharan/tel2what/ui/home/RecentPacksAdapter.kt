package com.maheshsharan.tel2what.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.databinding.ItemRecentPackBinding
import com.maheshsharan.tel2what.ui.common.formatFileSize
import java.io.File

class RecentPacksAdapter(
    private val onPackClicked: (StickerPackEntity) -> Unit
) : ListAdapter<StickerPackEntity, RecentPacksAdapter.PackViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PackViewHolder {
        val binding = ItemRecentPackBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return PackViewHolder(binding, onPackClicked)
    }

    override fun onBindViewHolder(holder: PackViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: PackViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class PackViewHolder(
        private val binding: ItemRecentPackBinding,
        private val onPackClicked: (StickerPackEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(pack: StickerPackEntity) {
            binding.txtPackName.text = pack.name
            val typeLabel = if (pack.animatedStickerPack) "Animated" else "Static"
            binding.txtStickerCount.text = if (pack.sizeBytes > 0L) {
                "$typeLabel • ${formatFileSize(pack.sizeBytes)}"
            } else {
                "$typeLabel Pack"
            }

            if (pack.trayImageFile.isNotEmpty()) {
                Glide.with(binding.root.context)
                    .load(File(pack.trayImageFile))
                    .error(android.R.drawable.ic_menu_gallery)
                    .into(binding.imgTrayIcon)
            } else {
                Glide.with(binding.root.context).clear(binding.imgTrayIcon)
                binding.imgTrayIcon.setImageResource(android.R.drawable.ic_menu_gallery)
            }

            binding.imgTrayIcon.contentDescription = "${pack.name} sticker pack icon"
            binding.root.setOnClickListener { onPackClicked(pack) }
        }

        fun clearImage() {
            Glide.with(binding.root.context).clear(binding.imgTrayIcon)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<StickerPackEntity>() {
        override fun areItemsTheSame(oldItem: StickerPackEntity, newItem: StickerPackEntity): Boolean =
            oldItem.identifier == newItem.identifier

        override fun areContentsTheSame(oldItem: StickerPackEntity, newItem: StickerPackEntity): Boolean =
            oldItem == newItem
    }
}
