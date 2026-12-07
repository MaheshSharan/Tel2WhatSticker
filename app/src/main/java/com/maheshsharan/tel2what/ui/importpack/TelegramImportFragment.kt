package com.maheshsharan.tel2what.ui.importpack

import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentTelegramImportBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.ui.common.simpleViewModelFactory
import com.maheshsharan.tel2what.ui.custom.ShimmerDrawable
import java.io.File

class TelegramImportFragment : Fragment() {

    private var _binding: FragmentTelegramImportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: TelegramImportViewModel
    private var activeShimmer: ShimmerDrawable? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTelegramImportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { TelegramImportViewModel(appContainer.repository) }
        )[TelegramImportViewModel::class.java]

        binding.cardPreview.visibility = View.GONE
        binding.rulesBanner.txtRulesText.setText(R.string.rule_telegram_batch)

        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.layoutStickerLink.setEndIconOnClickListener {
            val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = clipboard.primaryClip
            val pasteData = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0)?.text?.toString()
            } else {
                null
            }

            if (!pasteData.isNullOrBlank()) {
                binding.etStickerLink.setText(pasteData)
                binding.layoutStickerLink.error = null
                viewModel.fetchPackMetadata(pasteData)
            } else {
                Toast.makeText(requireContext(), "Clipboard is empty", Toast.LENGTH_SHORT).show()
            }
        }

        binding.etStickerLink.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val text = binding.etStickerLink.text?.toString().orEmpty()
                if (text.isNotBlank()) {
                    viewModel.fetchPackMetadata(text)
                }
            }
        }

        val fetchClickListener = View.OnClickListener {
            val text = binding.etStickerLink.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                binding.layoutStickerLink.error = null
                viewModel.fetchPackMetadata(text)
            } else {
                binding.layoutStickerLink.error = "Please enter a valid Telegram link"
            }
        }
        binding.btnAction.setOnClickListener(fetchClickListener)
        binding.errorBanner.btnErrorRetry.setOnClickListener(fetchClickListener)

        collectWithLifecycle(viewModel.importState) { state ->
            binding.progressLoading.visibility = View.GONE
            binding.cardPreviewSkeleton.visibility = View.GONE
            binding.errorBanner.cardErrorBanner.visibility = View.GONE
            binding.btnAction.isEnabled = true
            binding.btnAction.alpha = 1f
            binding.layoutStickerLink.error = null

            when (state) {
                is ImportState.Idle -> {
                    stopShimmer()
                    binding.cardPreview.visibility = View.GONE
                    binding.btnAction.text = "Fetch Details"
                    binding.btnAction.setOnClickListener(fetchClickListener)
                }
                is ImportState.Loading -> {
                    stopShimmer()
                    binding.cardPreview.visibility = View.GONE
                    binding.cardPreviewSkeleton.visibility = View.VISIBLE
                    binding.btnAction.text = ""
                    binding.btnAction.isEnabled = false
                    binding.btnAction.alpha = 0.5f
                    binding.progressLoading.visibility = View.VISIBLE
                }
                is ImportState.Success -> {
                    binding.cardPreview.visibility = View.VISIBLE
                    binding.btnAction.text = "Download First 30 (${state.stickerSet.stickers.size} total)"
                    binding.txtPackTitle.text = state.stickerSet.title
                    binding.txtPackStickerCount.text = "${state.stickerSet.stickers.size} Stickers total"

                    val shimmer = getOrStartShimmer()
                    val previewUrl = state.previewUrl
                    if (!previewUrl.isNullOrEmpty()) {
                        Glide.with(this)
                            .load(previewUrl)
                            .placeholder(shimmer)
                            .error(android.R.drawable.ic_menu_gallery)
                            .centerCrop()
                            .into(binding.imgPreviewThumb)
                    } else {
                        binding.imgPreviewThumb.setImageDrawable(shimmer)
                    }

                    binding.btnAction.setOnClickListener {
                        val bundle = Bundle().apply {
                            putString("packName", state.stickerSet.name)
                            putString("packTitle", state.stickerSet.title)
                            putInt("totalStickers", state.stickerSet.stickers.size)
                        }
                        findNavController().navigate(
                            R.id.action_telegramImportFragment_to_downloadConversionFragment,
                            bundle
                        )
                    }
                }
                is ImportState.AlreadyDownloaded -> {
                    binding.cardPreview.visibility = View.VISIBLE
                    binding.btnAction.text = "Open Pack"
                    binding.txtPackTitle.text = state.packTitle
                    binding.txtPackStickerCount.text = "${state.stickerCount} Stickers saved"

                    if (state.trayImageFile.isNotEmpty()) {
                        val shimmer = getOrStartShimmer()
                        Glide.with(this)
                            .load(File(state.trayImageFile))
                            .placeholder(shimmer)
                            .error(android.R.drawable.ic_menu_gallery)
                            .centerCrop()
                            .into(binding.imgPreviewThumb)
                    } else {
                        stopShimmer()
                        binding.imgPreviewThumb.setImageResource(android.R.drawable.ic_menu_gallery)
                    }

                    binding.btnAction.setOnClickListener {
                        val bundle = Bundle().apply {
                            putString("packName", state.packId)
                        }
                        findNavController().navigate(R.id.stickerSelectionFragment, bundle)
                    }
                }
                is ImportState.Error -> {
                    stopShimmer()
                    binding.cardPreview.visibility = View.GONE
                    binding.btnAction.text = "Fetch Details"
                    binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
                    binding.errorBanner.txtErrorMessage.text = state.message
                    binding.btnAction.setOnClickListener(fetchClickListener)
                }
            }
        }
    }

    private fun getOrStartShimmer(): ShimmerDrawable {
        val current = activeShimmer
        if (current != null) return current
        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val base = if (isDark) Color.parseColor("#1C1C1C") else Color.parseColor("#E0E0E0")
        val highlight = if (isDark) Color.parseColor("#2D2D2D") else Color.parseColor("#F5F5F5")
        return ShimmerDrawable().apply {
            setColors(base, highlight)
            start()
        }.also { activeShimmer = it }
    }

    private fun stopShimmer() {
        activeShimmer?.stop()
        activeShimmer = null
    }

    override fun onDestroyView() {
        stopShimmer()
        Glide.with(this).clear(binding.imgPreviewThumb)
        _binding = null
        super.onDestroyView()
    }
}
