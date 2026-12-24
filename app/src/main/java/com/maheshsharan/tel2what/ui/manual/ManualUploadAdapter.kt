package com.maheshsharan.tel2what.ui.manual

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.ItemManualUploadBinding
import com.maheshsharan.tel2what.ui.common.clearImage

data class ManualUploadRow(
    val item: ManualUploadItem,
    val isProcessingGlobal: Boolean
)

class ManualUploadAdapter(
    private val onRemoveClick: (Uri) -> Unit
) : ListAdapter<ManualUploadRow, ManualUploadAdapter.UploadViewHolder>(DiffCallback) {

    fun submitList(newList: List<ManualUploadItem>, processing: Boolean) {
        submitList(newList.map { ManualUploadRow(it, processing) })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UploadViewHolder {
        val binding = ItemManualUploadBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return UploadViewHolder(binding, onRemoveClick)
    }

    override fun onBindViewHolder(holder: UploadViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: UploadViewHolder) {
        super.onViewRecycled(holder)
        holder.clearImage()
    }

    class UploadViewHolder(
        private val binding: ItemManualUploadBinding,
        private val onRemove: (Uri) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(row: ManualUploadRow) {
            val item = row.item
            Glide.with(binding.root).load(item.uri).dontAnimate().into(binding.imgUploadSticker)
            binding.imgUploadSticker.contentDescription =
                binding.root.context.getString(R.string.cd_sticker_number, bindingAdapterPosition + 1)

            when (item.status) {
                UploadStatus.IDLE -> {
                    binding.layoutProcessing.visibility = View.GONE
                    binding.imgSuccess.visibility = View.GONE
                    binding.btnRemove.visibility = if (row.isProcessingGlobal) View.GONE else View.VISIBLE
                }
                UploadStatus.PROCESSING -> {
                    binding.layoutProcessing.visibility = View.VISIBLE
                    binding.imgSuccess.visibility = View.GONE
                    binding.btnRemove.visibility = View.GONE
                }
                UploadStatus.READY -> {
                    binding.layoutProcessing.visibility = View.GONE
                    binding.imgSuccess.visibility = View.VISIBLE
                    binding.btnRemove.visibility = View.GONE
                }
                UploadStatus.FAILED -> {
                    binding.layoutProcessing.visibility = View.GONE
                    binding.imgSuccess.visibility = View.GONE
                    binding.btnRemove.visibility = if (row.isProcessingGlobal) View.GONE else View.VISIBLE
                }
            }

            binding.btnRemove.setOnClickListener {
                onRemove(item.uri)
            }
        }

        fun clearImage() {
            binding.imgUploadSticker.clearImage()
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ManualUploadRow>() {
        override fun areItemsTheSame(oldItem: ManualUploadRow, newItem: ManualUploadRow): Boolean =
            oldItem.item.uri == newItem.item.uri

        override fun areContentsTheSame(oldItem: ManualUploadRow, newItem: ManualUploadRow): Boolean =
            oldItem == newItem
    }
}
