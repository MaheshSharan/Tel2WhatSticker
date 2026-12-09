package com.maheshsharan.tel2what.ui.onboarding

import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.viewpager2.widget.ViewPager2
import com.maheshsharan.tel2what.MainActivity
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.ui.common.navigateSafely
import com.maheshsharan.tel2what.databinding.FragmentOnboardingBinding

class OnboardingFragment : Fragment() {

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            super.onPageSelected(position)
            updateUI(position)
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
        val activeColor = ContextCompat.getColor(requireContext(), R.color.primary)
        val typedValue = TypedValue()
        requireContext().theme.resolveAttribute(com.google.android.material.R.attr.colorOutline, typedValue, true)
        val inactiveColor = typedValue.data
        val density = resources.displayMetrics.density

        dots.forEachIndexed { index, dot ->
            val isActive = index == position
            dot.layoutParams = dot.layoutParams.apply {
                width = ((if (isActive) 24 else 8) * density).toInt()
            }
            dot.backgroundTintList = android.content.res.ColorStateList.valueOf(
                if (isActive) activeColor else inactiveColor
            )
        }

        when (position) {
            0, 1 -> {
                binding.btnNext.setText(R.string.action_next)
                binding.btnSkip.visibility = View.VISIBLE
            }
            2 -> {
                binding.btnNext.setText(R.string.action_get_started)
                binding.btnSkip.visibility = View.GONE
            }
        }
    }

    private fun completeOnboarding() {
        requireContext().getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(MainActivity.KEY_ONBOARDING_DONE, true).apply()
        navigateSafely(R.id.action_onboardingFragment_to_homeFragment)
    }

    override fun onDestroyView() {
        binding.viewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        binding.viewPager.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
