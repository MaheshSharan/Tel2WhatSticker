package com.maheshsharan.tel2what.ui.export

import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.ItemExportBatchBinding
import com.maheshsharan.tel2what.ui.common.clearImage
import com.maheshsharan.tel2what.ui.common.loadStickerFile
import com.maheshsharan.tel2what.ui.common.stackForLargeText

class ExportBatchAdapter(
    /** Current (name, author) text of a batch; newer than the list item while the user types. */
    private val draftOf: (String) -> Pair<String, String>?,
    private val onTrayClick: (String) -> Unit,
    private val onNameChanged: (String, String) -> Unit,
    private val onAuthorChanged: (String, String) -> Unit,
    private val onApplyAuthorAll: (String) -> Unit,
    private val onExportClick: (String) -> Unit
) : ListAdapter<ExportBatchUi, ExportBatchAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemExportBatchBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.clearWatchers()
        holder.binding.imgTrayPreview.clearImage()
    }

    inner class ViewHolder(val binding: ItemExportBatchBinding) : RecyclerView.ViewHolder(binding.root) {
        private var boundBatchId = ""
        private var nameWatcher: TextWatcher? = null
        private var authorWatcher: TextWatcher? = null

        init {
            binding.headerRow.stackForLargeText()
        }

        fun clearWatchers() {
            nameWatcher?.let { binding.etPackName.removeTextChangedListener(it) }
            authorWatcher?.let { binding.etAuthorName.removeTextChangedListener(it) }
            nameWatcher = null
            authorWatcher = null
        }

        fun bind(item: ExportBatchUi) {
            clearWatchers()
            boundBatchId = item.pack.identifier
            val ctx = binding.root.context
            val typeLabel = ctx.getString(
                if (item.pack.animatedStickerPack) R.string.pack_type_animated else R.string.pack_type_static
            )
            binding.txtBatchHeader.text = ctx.resources.getQuantityString(
                R.plurals.export_batch_header, item.stickerCount, item.batchIndex, item.stickerCount, typeLabel
            )
            if (item.pack.trayImageFile.isNotEmpty()) binding.imgTrayPreview.loadStickerFile(item.pack.trayImageFile)

            binding.badgeAdded.visibility = if (item.pack.isExported) View.VISIBLE else View.GONE
            binding.btnBatchExport.visibility = if (item.pack.isExported) View.GONE else View.VISIBLE
            binding.btnBatchUpdate.visibility = if (item.pack.isExported) View.VISIBLE else View.GONE
            binding.btnBatchExport.isEnabled = !item.isLaunching && item.stickerCount > 0
            binding.btnBatchUpdate.isEnabled = !item.isLaunching && item.stickerCount > 0

            val (name, author) = draftOf(boundBatchId) ?: (item.draftName to item.draftAuthor)
            if (binding.etPackName.text?.toString() != name) binding.etPackName.setText(name)
            if (binding.etAuthorName.text?.toString() != author) binding.etAuthorName.setText(author)
            binding.layoutPackName.error = resolveError(ctx, item.nameErrorRes)
            binding.layoutAuthorName.error = resolveError(ctx, item.authorErrorRes)

            binding.btnApplyAuthorAll.visibility = if (item.showApplyAuthorAll) View.VISIBLE else View.GONE
            binding.cardTrayPreview.setOnClickListener { onTrayClick(boundBatchId) }
            binding.txtChangeTray.setOnClickListener { onTrayClick(boundBatchId) }
            binding.btnApplyAuthorAll.setOnClickListener { onApplyAuthorAll(boundBatchId) }
            binding.btnBatchExport.setOnClickListener { onExportClick(boundBatchId) }
            binding.btnBatchUpdate.setOnClickListener { onExportClick(boundBatchId) }

            nameWatcher = binding.etPackName.doAfterTextChanged { text ->
                binding.layoutPackName.error = null
                onNameChanged(boundBatchId, text?.toString().orEmpty())
            }
            authorWatcher = binding.etAuthorName.doAfterTextChanged { text ->
                binding.layoutAuthorName.error = null
                onAuthorChanged(boundBatchId, text?.toString().orEmpty())
            }
        }

        private fun resolveError(ctx: android.content.Context, resId: Int?): String? = when (resId) {
            null -> null
            R.plurals.export_too_long -> ctx.resources.getQuantityString(
                resId,
                ExportViewModel.MAX_NAME_LENGTH,
                ExportViewModel.MAX_NAME_LENGTH
            )
            else -> ctx.getString(resId)
        }
    }

    private object Diff : DiffUtil.ItemCallback<ExportBatchUi>() {
        override fun areItemsTheSame(oldItem: ExportBatchUi, newItem: ExportBatchUi) =
            oldItem.pack.identifier == newItem.pack.identifier

        override fun areContentsTheSame(oldItem: ExportBatchUi, newItem: ExportBatchUi) = oldItem == newItem
    }
}
