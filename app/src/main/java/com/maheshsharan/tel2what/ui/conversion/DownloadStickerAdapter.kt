package com.maheshsharan.tel2what.ui.conversion

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.databinding.ItemDownloadStickerBinding
import com.maheshsharan.tel2what.service.STATUS_CONVERTING
import com.maheshsharan.tel2what.service.STATUS_FAILED
import com.maheshsharan.tel2what.service.STATUS_READY
import com.maheshsharan.tel2what.service.STATUS_STOPPED
import com.maheshsharan.tel2what.ui.common.clearImage
import com.maheshsharan.tel2what.ui.common.loadStickerFile

class DownloadStickerAdapter : ListAdapter<StickerEntity, DownloadStickerAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemDownloadStickerBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.clear()
    }

    class ViewHolder(private val binding: ItemDownloadStickerBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(sticker: StickerEntity) {
            if (sticker.status == STATUS_READY && sticker.imageFile.isNotEmpty()) {
                binding.layoutStatus.visibility = View.GONE
                binding.imgSticker.loadStickerFile(sticker.imageFile)
                binding.imgSticker.contentDescription = sticker.accessibilityText
                return
            }
            clear()
            // Label and icon sit on a dark scrim in both themes, so they are always white.
            val label = when (sticker.status) {
                STATUS_CONVERTING -> R.string.status_converting
                STATUS_STOPPED -> R.string.status_stopped
                STATUS_FAILED -> R.string.status_failed
                else -> R.string.status_downloading
            }
            val failed = sticker.status == STATUS_FAILED
            val busy = !failed && sticker.status != STATUS_STOPPED
            binding.layoutStatus.visibility = View.VISIBLE
            binding.progressSticker.visibility = if (busy) View.VISIBLE else View.GONE
            binding.txtStatus.setText(label)
            binding.imgFailed.visibility = if (failed) View.VISIBLE else View.GONE
            binding.imgSticker.contentDescription = binding.root.context.getString(label)
        }

        fun clear() {
            binding.imgSticker.clearImage()
            binding.imgSticker.setImageDrawable(null)
        }
    }

    private object Diff : DiffUtil.ItemCallback<StickerEntity>() {
        override fun areItemsTheSame(oldItem: StickerEntity, newItem: StickerEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: StickerEntity, newItem: StickerEntity) = oldItem == newItem
    }
}
