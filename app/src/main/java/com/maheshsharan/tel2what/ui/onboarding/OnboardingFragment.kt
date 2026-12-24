package com.maheshsharan.tel2what.ui.onboarding

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import com.maheshsharan.tel2what.MainActivity
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentOnboardingBinding
import com.maheshsharan.tel2what.ui.common.navigateSafely

class OnboardingFragment : Fragment() {

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            super.onPageSelected(position)
            backToPreviousPage.isEnabled = position > 0
            updateUI(position)
        }
    }

    private val backToPreviousPage = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            binding.viewPager.currentItem -= 1
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.viewPager.adapter = OnboardingPagerAdapter(this)
        binding.viewPager.registerOnPageChangeCallback(pageChangeCallback)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToPreviousPage)

        binding.btnNext.setOnClickListener {
            if (binding.viewPager.currentItem < 2) {
                binding.viewPager.currentItem += 1
            } else {
                completeOnboarding()
            }
        }

        binding.btnSkip.setOnClickListener {
            completeOnboarding()
        }

        updateUI(0)
    }

    private fun updateUI(position: Int) {
        val dots = listOf(binding.dot0, binding.dot1, binding.dot2)
        val activeColor = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
        val inactiveColor = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOutline)
        val density = resources.displayMetrics.density

        TransitionManager.beginDelayedTransition(binding.pageIndicator)
        dots.forEachIndexed { index, dot ->
            val isActive = index == position
            dot.layoutParams = dot.layoutParams.apply {
                width = ((if (isActive) 28 else 8) * density).toInt()
            }
            dot.backgroundTintList = ColorStateList.valueOf(if (isActive) activeColor else inactiveColor)
        }

        when (position) {
            0, 1 -> {
                binding.btnNext.setText(R.string.action_next)
                binding.btnSkip.visibility = View.VISIBLE
            }
            2 -> {
                binding.btnNext.setText(R.string.action_get_started)
                binding.btnSkip.visibility = View.INVISIBLE
            }
        }
    }

    private fun completeOnboarding() {
        requireContext().getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
            .edit { putBoolean(MainActivity.KEY_ONBOARDING_DONE, true) }
        navigateSafely(R.id.action_onboardingFragment_to_homeFragment)
    }

    override fun onDestroyView() {
        binding.viewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        binding.viewPager.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
