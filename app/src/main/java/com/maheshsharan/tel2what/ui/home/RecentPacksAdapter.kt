package com.maheshsharan.tel2what.ui.home

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.entity.StickerPackEntity
import com.maheshsharan.tel2what.databinding.ItemRecentPackBinding
import com.maheshsharan.tel2what.ui.common.loadStickerFile

class RecentPacksAdapter(
    private val onPackClicked: (StickerPackEntity) -> Unit
) : ListAdapter<StickerPackEntity, RecentPacksAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemRecentPackBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val pack = getItem(position)
        holder.bind(pack)
        holder.itemView.setOnClickListener { onPackClicked(pack) }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        Glide.with(holder.itemView).clear(holder.binding.imgTrayIcon)
    }

    class ViewHolder(val binding: ItemRecentPackBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(pack: StickerPackEntity) {
            val context = binding.root.context
            binding.txtPackName.text = pack.name
            binding.txtStickerCount.setText(if (pack.animatedStickerPack) R.string.pack_type_animated else R.string.pack_type_static)
            if (pack.trayImageFile.isNotEmpty()) {
                binding.imgTrayIcon.loadStickerFile(pack.trayImageFile)
            } else {
                binding.imgTrayIcon.setImageResource(R.drawable.ic_empty_packs)
            }
            binding.imgTrayIcon.contentDescription = context.getString(R.string.cd_pack_named, pack.name)
        }
    }

    private object Diff : DiffUtil.ItemCallback<StickerPackEntity>() {
        override fun areItemsTheSame(oldItem: StickerPackEntity, newItem: StickerPackEntity) = oldItem.identifier == newItem.identifier
        override fun areContentsTheSame(oldItem: StickerPackEntity, newItem: StickerPackEntity) = oldItem == newItem
    }
}
