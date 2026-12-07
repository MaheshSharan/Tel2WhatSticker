package com.maheshsharan.tel2what.ui.selection

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.databinding.ItemTrayIconBinding
import java.io.File

data class TrayIconRow(
    val entity: StickerEntity,
    val isSelected: Boolean
)

class TrayIconAdapter(
    private val onIconSelected: (String) -> Unit
) : ListAdapter<TrayIconRow, TrayIconAdapter.TrayIconViewHolder>(DiffCallback) {

    private val colorPrimary = Color.parseColor("#128C7E")
    private val colorTransparent = Color.TRANSPARENT

    fun submitList(newList: List<StickerEntity>, currentSelectedPath: String?) {
        submitList(newList.map { TrayIconRow(it, it.imageFile == currentSelectedPath) })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TrayIconViewHolder {
        val binding = ItemTrayIconBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TrayIconViewHolder(binding, onIconSelected, colorPrimary, colorTransparent)
    }

    override fun onBindViewHolder(holder: TrayIconViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: TrayIconViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class TrayIconViewHolder(
        private val binding: ItemTrayIconBinding,
        private val onSelected: (String) -> Unit,
        private val colorPrimary: Int,
        private val colorTransparent: Int
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(row: TrayIconRow) {
            val entity = row.entity
            Glide.with(binding.root.context)
                .load(File(entity.imageFile))
                .into(binding.imgTrayIcon)

            binding.imgTrayIcon.contentDescription = entity.accessibilityText
            binding.cardTrayIcon.strokeColor = if (row.isSelected) colorPrimary else colorTransparent

            binding.root.setOnClickListener {
                onSelected(entity.imageFile)
            }
        }

        fun clearImage() {
            Glide.with(binding.root.context).clear(binding.imgTrayIcon)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TrayIconRow>() {
        override fun areItemsTheSame(oldItem: TrayIconRow, newItem: TrayIconRow): Boolean =
            oldItem.entity.id == newItem.entity.id

        override fun areContentsTheSame(oldItem: TrayIconRow, newItem: TrayIconRow): Boolean =
            oldItem == newItem
    }
}
