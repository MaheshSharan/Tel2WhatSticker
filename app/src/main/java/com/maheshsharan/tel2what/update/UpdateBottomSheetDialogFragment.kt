package com.maheshsharan.tel2what.update

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.color.MaterialColors
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.DialogAppUpdateBinding
import com.maheshsharan.tel2what.ui.common.collectWithLifecycle
import com.maheshsharan.tel2what.ui.common.formatFileSize
import com.maheshsharan.tel2what.ui.common.requireAppContainer

class UpdateBottomSheetDialogFragment : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "Tel2What:UpdateSheet"
        private const val ARG_MANUAL = "arg_manual"
        private const val KEY_PENDING_PERMISSION = "pending_install_permission"
        private const val KEY_AUTO_LAUNCHED = "auto_launched_installer"

        fun newInstance(manualCheck: Boolean = false): UpdateBottomSheetDialogFragment =
            UpdateBottomSheetDialogFragment().apply {
                arguments = Bundle().apply { putBoolean(ARG_MANUAL, manualCheck) }
            }
    }

    private var _binding: DialogAppUpdateBinding? = null
    private val binding get() = _binding!!

    private lateinit var updateManager: AppUpdateManager
    private var pendingAutoDownload = false
    private var autoLaunchedInstaller = false
    private var permissionDeniedHint = false

    private val unknownSourcesLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val release = updateManager.availableRelease.value
            val granted = context?.packageManager?.canRequestPackageInstalls() == true
            if (pendingAutoDownload && granted && release != null) {
                pendingAutoDownload = false
                permissionDeniedHint = false
                updateManager.startDownload(release)
            } else {
                pendingAutoDownload = false
                permissionDeniedHint = !granted
                render(updateManager.downloadState.value, release)
            }
        }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogAppUpdateBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        pendingAutoDownload = savedInstanceState?.getBoolean(KEY_PENDING_PERMISSION) == true
        autoLaunchedInstaller = savedInstanceState?.getBoolean(KEY_AUTO_LAUNCHED) == true
        updateManager = requireAppContainer().updateManager

        val initial = updateManager.availableRelease.value
        if (initial == null) {
            dismissAllowingStateLoss()
            return
        }
        bindHeader(initial)

        collectWithLifecycle(updateManager.downloadState) { state ->
            render(state, updateManager.availableRelease.value)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PENDING_PERMISSION, pendingAutoDownload)
        outState.putBoolean(KEY_AUTO_LAUNCHED, autoLaunchedInstaller)
    }

    private fun bindHeader(release: AppRelease) {
        binding.txtVersionMeta.text = getString(
            R.string.update_version_transition,
            BuildConfig.VERSION_NAME,
            release.versionName,
            formatFileSize(release.sizeBytes)
        )
        binding.txtReleaseNotes.text = release.notes.ifBlank { getString(R.string.update_no_notes) }
        binding.btnSkipVersion.text = getString(R.string.update_skip_version, release.versionName)
    }

    private fun render(state: UpdateDownloadState, release: AppRelease?) {
        if (release == null) {
            dismissAllowingStateLoss()
            return
        }
        val manual = arguments?.getBoolean(ARG_MANUAL) == true
        val canInstall = requireContext().packageManager.canRequestPackageInstalls()

        when (state) {
            UpdateDownloadState.Idle -> renderIdle(release, canInstall, manual)
            is UpdateDownloadState.Downloading -> renderDownloading(state)
            UpdateDownloadState.Verifying -> renderVerifying()
            is UpdateDownloadState.ReadyToInstall -> renderReady(state)
            is UpdateDownloadState.Error -> renderError(state, release, canInstall, manual)
        }
    }

    private fun renderIdle(release: AppRelease, canInstall: Boolean, manual: Boolean) {
        isCancelable = true
        binding.progressContainer.isVisible = false
        binding.btnPrimaryAction.isVisible = true
        binding.btnPrimaryAction.setText(if (canInstall) R.string.update_download else R.string.update_allow_and_download)
        binding.btnPrimaryAction.setOnClickListener { requestPermissionThenDownload(release) }

        binding.btnSecondary.setText(R.string.update_later)
        binding.btnSecondary.setOnClickListener { dismiss() }
        binding.btnSkipVersion.isVisible = !manual
        binding.btnSkipVersion.setOnClickListener {
            updateManager.skipVersion(release.versionName)
            dismiss()
        }

        val hintRes = when {
            permissionDeniedHint -> R.string.update_permission_denied
            !canInstall -> R.string.update_permission_hint
            else -> null
        }
        setStatusText(hintRes, isError = permissionDeniedHint)
    }

    private fun renderDownloading(state: UpdateDownloadState.Downloading) {
        isCancelable = false
        binding.btnPrimaryAction.isVisible = false
        binding.btnSkipVersion.isVisible = false
        binding.progressContainer.isVisible = true
        setStatusText(null, isError = false)

        if (state.totalBytes > 0L) {
            binding.progressDownload.isIndeterminate = false
            val pct = ((state.downloadedBytes * 100) / state.totalBytes).toInt().coerceIn(0, 100)
            binding.progressDownload.setProgressCompat(pct, true)
            binding.txtProgressDetails.text = getString(
                R.string.update_downloading_progress,
                formatFileSize(state.downloadedBytes),
                formatFileSize(state.totalBytes),
                formatFileSize(state.bytesPerSec)
            )
        } else {
            binding.progressDownload.isIndeterminate = true
            binding.txtProgressDetails.text = getString(
                R.string.update_downloading_unknown,
                formatFileSize(state.downloadedBytes),
                formatFileSize(state.bytesPerSec)
            )
        }

        binding.btnSecondary.setText(R.string.action_cancel)
        binding.btnSecondary.setOnClickListener { updateManager.cancelDownload() }
    }

    private fun renderVerifying() {
        isCancelable = false
        binding.btnPrimaryAction.isVisible = false
        binding.btnSkipVersion.isVisible = false
        binding.progressContainer.isVisible = true
        binding.progressDownload.isIndeterminate = true
        binding.txtProgressDetails.setText(R.string.update_verifying)
        setStatusText(null, isError = false)
        binding.btnSecondary.setText(R.string.action_cancel)
        binding.btnSecondary.setOnClickListener { updateManager.cancelDownload() }
    }

    private fun renderReady(state: UpdateDownloadState.ReadyToInstall) {
        isCancelable = true
        binding.progressContainer.isVisible = false
        binding.btnSkipVersion.isVisible = false
        binding.btnPrimaryAction.isVisible = true
        binding.btnPrimaryAction.setText(R.string.update_install_now)
        binding.btnPrimaryAction.setOnClickListener { triggerInstall(state.apkFile) }
        binding.btnSecondary.setText(R.string.update_later)
        binding.btnSecondary.setOnClickListener { dismiss() }
        setStatusText(R.string.update_ready_hint, isError = false)

        if (!autoLaunchedInstaller) {
            autoLaunchedInstaller = true
            triggerInstall(state.apkFile)
        }
    }

    private fun renderError(state: UpdateDownloadState.Error, release: AppRelease, canInstall: Boolean, manual: Boolean) {
        isCancelable = true
        binding.progressContainer.isVisible = false
        binding.btnPrimaryAction.isVisible = true
        binding.btnPrimaryAction.setText(if (canInstall) R.string.action_retry else R.string.update_allow_and_download)
        binding.btnPrimaryAction.setOnClickListener { requestPermissionThenDownload(release) }
        binding.btnSecondary.setText(R.string.update_later)
        binding.btnSecondary.setOnClickListener { dismiss() }
        binding.btnSkipVersion.isVisible = !manual
        binding.btnSkipVersion.setOnClickListener {
            updateManager.skipVersion(release.versionName)
            dismiss()
        }
        setStatusText(state.messageRes, isError = true)
    }

    private fun requestPermissionThenDownload(release: AppRelease) {
        if (requireContext().packageManager.canRequestPackageInstalls()) {
            permissionDeniedHint = false
            updateManager.startDownload(release)
        } else {
            pendingAutoDownload = true
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                .setData("package:${requireContext().packageName}".toUri())
            unknownSourcesLauncher.launch(intent)
        }
    }

    private fun triggerInstall(apkFile: java.io.File) {
        if (!updateManager.launchInstaller(requireContext(), apkFile)) {
            setStatusText(R.string.update_installer_unavailable, isError = true)
        }
    }

    private fun setStatusText(resId: Int?, isError: Boolean) {
        if (resId == null) {
            binding.txtStatusNote.isVisible = false
            return
        }
        binding.txtStatusNote.isVisible = true
        binding.txtStatusNote.setText(resId)
        val colorAttr = if (isError) androidx.appcompat.R.attr.colorError else com.google.android.material.R.attr.colorOnSurfaceVariant
        binding.txtStatusNote.setTextColor(MaterialColors.getColor(binding.root, colorAttr))
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
