package com.maheshsharan.tel2what.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.Toast
import androidx.core.net.toUri
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.databinding.FragmentSettingsBinding
import com.maheshsharan.tel2what.ui.common.requireAppContainer
import com.maheshsharan.tel2what.update.UpdateBottomSheetDialogFragment
import com.maheshsharan.tel2what.update.UpdateCheckResult
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private var checkingUpdates = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()

        setupPreferences(appContainer.preferences)
        binding.txtVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        binding.rowCheckUpdates.setOnClickListener { checkForUpdatesManually() }
        binding.cardGithub.setOnClickListener { openUrl("https://github.com/MaheshSharan/Tel2WhatSticker") }
        binding.cardPrivacyPolicy.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/privacy-policy.html") }
        binding.cardTerms.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/terms-of-service.html") }
        binding.cardLicenses.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/open-source-licenses.html") }
    }

    private fun checkForUpdatesManually() {
        if (checkingUpdates) return
        checkingUpdates = true
        setCheckingUi(true)
        val manager = requireAppContainer().updateManager
        viewLifecycleOwner.lifecycleScope.launch {
            val result = manager.checkForUpdate(force = true)
            if (_binding == null) return@launch
            checkingUpdates = false
            setCheckingUi(false)
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    if (!parentFragmentManager.isStateSaved &&
                        parentFragmentManager.findFragmentByTag(UpdateBottomSheetDialogFragment.TAG) == null
                    ) {
                        UpdateBottomSheetDialogFragment.newInstance(manualCheck = true)
                            .show(parentFragmentManager, UpdateBottomSheetDialogFragment.TAG)
                    }
                }
                UpdateCheckResult.UpToDate ->
                    Snackbar.make(binding.root, R.string.update_up_to_date, Snackbar.LENGTH_SHORT).show()
                UpdateCheckResult.RateLimited, UpdateCheckResult.NetworkError ->
                    Snackbar.make(binding.root, R.string.update_check_failed, Snackbar.LENGTH_SHORT).show()
            }
        }
    }

    private fun setCheckingUi(busy: Boolean) {
        binding.rowCheckUpdates.isEnabled = !busy
        binding.progressCheckUpdates.isVisible = busy
        binding.imgCheckUpdatesChevron.isVisible = !busy
        binding.txtCheckUpdates.setText(if (busy) R.string.settings_checking_updates else R.string.settings_check_updates)
    }

    private fun setupPreferences(prefs: AppPreferences) {
        binding.etDefaultAuthor.setText(prefs.defaultAuthor)
        binding.etDefaultAuthor.doAfterTextChanged { text ->
            prefs.defaultAuthor = text?.toString().orEmpty()
        }

        renderThemeLabel(prefs.themeMode)
        binding.rowTheme.setOnClickListener { showThemeDialog(prefs) }

        bindSwitchRow(binding.rowPreferUnexported, binding.switchPreferUnexported, prefs.preferUnexportedSelection) {
            prefs.preferUnexportedSelection = it
        }
        bindSwitchRow(binding.rowDefaultFirst30, binding.switchDefaultFirst30, prefs.defaultConvertFirst30) {
            prefs.defaultConvertFirst30 = it
        }
    }

    /** The whole row acts as the switch, for touch and for TalkBack. */
    private fun bindSwitchRow(row: View, switch: MaterialSwitch, checked: Boolean, onChange: (Boolean) -> Unit) {
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.setOnClickListener { switch.toggle() }
        ViewCompat.setAccessibilityDelegate(row, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = switch.isChecked
            }
        })
    }

    private fun renderThemeLabel(mode: Int) {
        val labelRes = when (mode) {
            AppPreferences.THEME_LIGHT -> R.string.settings_theme_light
            AppPreferences.THEME_DARK -> R.string.settings_theme_dark
            else -> R.string.settings_theme_system
        }
        binding.txtThemeValue.setText(labelRes)
    }

    private fun showThemeDialog(prefs: AppPreferences) {
        val modes = intArrayOf(AppPreferences.THEME_SYSTEM, AppPreferences.THEME_LIGHT, AppPreferences.THEME_DARK)
        val labels = arrayOf(
            getString(R.string.settings_theme_system),
            getString(R.string.settings_theme_light),
            getString(R.string.settings_theme_dark)
        )
        val currentIdx = modes.indexOf(prefs.themeMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_theme)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val selected = modes[which]
                prefs.themeMode = selected
                renderThemeLabel(selected)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.settings_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
