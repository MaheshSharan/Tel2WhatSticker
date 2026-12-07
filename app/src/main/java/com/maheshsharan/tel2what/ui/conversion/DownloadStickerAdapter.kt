package com.maheshsharan.tel2what.ui.conversion

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.data.local.entity.StickerEntity
import com.maheshsharan.tel2what.databinding.ItemDownloadStickerBinding
import java.io.File

class DownloadStickerAdapter :
    ListAdapter<StickerEntity, DownloadStickerAdapter.StickerViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StickerViewHolder {
        val binding = ItemDownloadStickerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return StickerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StickerViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: StickerViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class StickerViewHolder(
        private val binding: ItemDownloadStickerBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(sticker: StickerEntity) {
            val context = binding.root.context
            when (sticker.status) {
                "DOWNLOADING" -> {
                    binding.layoutStatus.visibility = View.VISIBLE
                    binding.progressSticker.visibility = View.VISIBLE
                    binding.txtStatus.text = "Downloading"
                    binding.txtStatus.setTextColor(context.getColor(android.R.color.white))
                    clearImage()
                    binding.imgSticker.contentDescription = "Sticker downloading"
                }
                "CONVERTING" -> {
                    binding.layoutStatus.visibility = View.VISIBLE
                    binding.progressSticker.visibility = View.VISIBLE
                    binding.txtStatus.text = "Converting"
                    binding.txtStatus.setTextColor(context.getColor(android.R.color.white))
                    clearImage()
                    binding.imgSticker.contentDescription = "Sticker converting"
                }
                "STOPPED" -> {
                    binding.layoutStatus.visibility = View.VISIBLE
                    binding.progressSticker.visibility = View.GONE
                    binding.txtStatus.text = "Stopped"
                    binding.txtStatus.setTextColor(context.getColor(android.R.color.holo_orange_light))
                    clearImage()
                    binding.imgSticker.contentDescription = "Sticker download stopped"
                }
                "READY" -> {
                    binding.layoutStatus.visibility = View.GONE
                    if (sticker.imageFile.isNotEmpty()) {
                        Glide.with(context)
                            .load(File(sticker.imageFile))
                            .into(binding.imgSticker)
                    } else {
                        clearImage()
                    }
                    binding.imgSticker.contentDescription = sticker.accessibilityText
                }
                "FAILED" -> {
                    binding.layoutStatus.visibility = View.VISIBLE
                    binding.progressSticker.visibility = View.GONE
                    binding.txtStatus.text = "Failed"
                    binding.txtStatus.setTextColor(context.getColor(android.R.color.holo_red_light))
                    clearImage()
                    binding.imgSticker.contentDescription = "Sticker download failed"
                }
            }
        }

        fun clearImage() {
            Glide.with(binding.root.context).clear(binding.imgSticker)
            binding.imgSticker.setImageDrawable(null)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<StickerEntity>() {
        override fun areItemsTheSame(oldItem: StickerEntity, newItem: StickerEntity): Boolean {
            return if (oldItem.id > 0L && newItem.id > 0L) {
                oldItem.id == newItem.id
            } else {
                oldItem === newItem
            }
        }

        override fun areContentsTheSame(oldItem: StickerEntity, newItem: StickerEntity): Boolean =
            oldItem == newItem
    }
}
