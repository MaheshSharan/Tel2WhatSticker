package com.maheshsharan.tel2what.ui.selection

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.databinding.ItemTrayIconBinding
import com.maheshsharan.tel2what.ui.common.clearImage
import com.maheshsharan.tel2what.ui.common.loadStickerFile

data class TrayIconRow(val entity: StickerEntity, val isSelected: Boolean)

class TrayIconAdapter(
    private val onIconSelected: (String) -> Unit
) : ListAdapter<TrayIconRow, TrayIconAdapter.ViewHolder>(Diff) {

    fun submitList(stickers: List<StickerEntity>, selectedPath: String?) {
        submitList(stickers.map { TrayIconRow(it, it.imageFile == selectedPath) })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemTrayIconBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val row = getItem(position)
        holder.bind(row)
        holder.itemView.setOnClickListener { onIconSelected(row.entity.imageFile) }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.imgTrayIcon.clearImage()
    }

    class ViewHolder(val binding: ItemTrayIconBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: TrayIconRow) {
            binding.imgTrayIcon.loadStickerFile(row.entity.imageFile)
            binding.cardTrayIcon.strokeColor =
                if (row.isSelected) MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary) else Color.TRANSPARENT
            binding.root.isSelected = row.isSelected
            binding.root.contentDescription =
                binding.root.context.getString(R.string.cd_sticker_emoji, bindingAdapterPosition + 1, row.entity.emojis)
            binding.root.stateDescription = binding.root.context.getString(
                if (row.isSelected) R.string.state_selected else R.string.state_not_selected
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<TrayIconRow>() {
        override fun areItemsTheSame(oldItem: TrayIconRow, newItem: TrayIconRow) = oldItem.entity.id == newItem.entity.id
        override fun areContentsTheSame(oldItem: TrayIconRow, newItem: TrayIconRow) = oldItem == newItem
    }
}
