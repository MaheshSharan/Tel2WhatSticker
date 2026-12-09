package com.maheshsharan.tel2what.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentSettingsBinding

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.txtVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        binding.cardGithub.setOnClickListener {
            openUrl("https://github.com/MaheshSharan/Tel2WhatSticker")
        }

        binding.cardPrivacyPolicy.setOnClickListener {
            openUrl("https://maheshsharan.github.io/Tel2WhatSticker/privacy-policy.html")
        }

        binding.cardTerms.setOnClickListener {
            openUrl("https://maheshsharan.github.io/Tel2WhatSticker/terms-of-service.html")
        }

        binding.cardLicenses.setOnClickListener {
            openUrl("https://maheshsharan.github.io/Tel2WhatSticker/open-source-licenses.html")
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.settings_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
