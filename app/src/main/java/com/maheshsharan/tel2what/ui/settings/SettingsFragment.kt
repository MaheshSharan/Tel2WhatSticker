package com.maheshsharan.tel2what.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.net.toUri
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.databinding.FragmentSettingsBinding
import com.maheshsharan.tel2what.ui.common.requireAppContainer

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val prefs = requireAppContainer().preferences

        setupPreferences(prefs)
        binding.txtVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        binding.cardGithub.setOnClickListener { openUrl("https://github.com/MaheshSharan/Tel2WhatSticker") }
        binding.cardPrivacyPolicy.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/privacy-policy.html") }
        binding.cardTerms.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/terms-of-service.html") }
        binding.cardLicenses.setOnClickListener { openUrl("https://maheshsharan.github.io/Tel2WhatSticker/open-source-licenses.html") }
    }

    private fun setupPreferences(prefs: AppPreferences) {
        binding.etDefaultAuthor.setText(prefs.defaultAuthor)
        binding.etDefaultAuthor.doAfterTextChanged { text ->
            prefs.defaultAuthor = text?.toString().orEmpty()
        }

        renderThemeLabel(prefs.themeMode)
        binding.rowTheme.setOnClickListener { showThemeDialog(prefs) }

        binding.switchPreferUnexported.isChecked = prefs.preferUnexportedSelection
        binding.switchPreferUnexported.setOnCheckedChangeListener { _, checked ->
            prefs.preferUnexportedSelection = checked
        }
        binding.rowPreferUnexported.setOnClickListener { binding.switchPreferUnexported.toggle() }

        binding.switchDefaultFirst30.isChecked = prefs.defaultConvertFirst30
        binding.switchDefaultFirst30.setOnCheckedChangeListener { _, checked ->
            prefs.defaultConvertFirst30 = checked
        }
        binding.rowDefaultFirst30.setOnClickListener { binding.switchDefaultFirst30.toggle() }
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
