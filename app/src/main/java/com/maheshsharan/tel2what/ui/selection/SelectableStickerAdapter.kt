package com.maheshsharan.tel2what.ui.selection

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.databinding.ItemSelectableStickerBinding
import java.io.File

class SelectableStickerAdapter(
    private val onStickerToggled: (Long) -> Unit
) : ListAdapter<SelectableSticker, SelectableStickerAdapter.StickerViewHolder>(DiffCallback) {

    private val colorPrimary = Color.parseColor("#128C7E")
    private val colorTransparent = Color.TRANSPARENT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StickerViewHolder {
        val binding = ItemSelectableStickerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return StickerViewHolder(binding, onStickerToggled, colorPrimary, colorTransparent)
    }

    override fun onBindViewHolder(holder: StickerViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: StickerViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class StickerViewHolder(
        private val binding: ItemSelectableStickerBinding,
        private val onToggled: (Long) -> Unit,
        private val colorPrimary: Int,
        private val colorTransparent: Int
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SelectableSticker) {
            Glide.with(binding.root.context)
                .load(File(item.entity.imageFile))
                .into(binding.imgSticker)

            binding.imgSticker.contentDescription = item.entity.accessibilityText

            if (item.isSelected) {
                binding.cardSticker.strokeColor = colorPrimary
                binding.imgSelected.visibility = View.VISIBLE
            } else {
                binding.cardSticker.strokeColor = colorTransparent
                binding.imgSelected.visibility = View.GONE
            }

            binding.root.setOnClickListener {
                onToggled(item.entity.id)
            }
        }

        fun clearImage() {
            Glide.with(binding.root.context).clear(binding.imgSticker)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SelectableSticker>() {
        override fun areItemsTheSame(oldItem: SelectableSticker, newItem: SelectableSticker): Boolean =
            oldItem.entity.id == newItem.entity.id

        override fun areContentsTheSame(oldItem: SelectableSticker, newItem: SelectableSticker): Boolean =
            oldItem == newItem
    }
}
