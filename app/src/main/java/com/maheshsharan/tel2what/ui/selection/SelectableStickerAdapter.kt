package com.maheshsharan.tel2what.ui.selection

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.ItemSelectableStickerBinding
import com.maheshsharan.tel2what.ui.common.loadStickerFile

class SelectableStickerAdapter(
    private val onToggle: (Long) -> Unit
) : ListAdapter<SelectableSticker, SelectableStickerAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemSelectableStickerBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        holder.bind(item)
        holder.itemView.setOnClickListener { onToggle(item.entity.id) }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        Glide.with(holder.itemView).clear(holder.binding.imgSticker)
    }

    class ViewHolder(val binding: ItemSelectableStickerBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SelectableSticker) {
            // Grids show a still frame; dozens of animations at once stutter on mid-range phones.
            binding.imgSticker.loadStickerFile(item.entity.imageFile)
            binding.cardSticker.strokeColor =
                if (item.isSelected) MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary) else Color.TRANSPARENT
            binding.imgSelected.visibility = if (item.isSelected) View.VISIBLE else View.GONE
            binding.badgeExported.visibility = if (item.isInExportedBatch) View.VISIBLE else View.GONE
            binding.root.isSelected = item.isSelected
            binding.root.stateDescription = binding.root.context.getString(
                if (item.isSelected) R.string.state_selected else R.string.state_not_selected
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<SelectableSticker>() {
        override fun areItemsTheSame(oldItem: SelectableSticker, newItem: SelectableSticker) = oldItem.entity.id == newItem.entity.id
        override fun areContentsTheSame(oldItem: SelectableSticker, newItem: SelectableSticker) = oldItem == newItem
    }
}
