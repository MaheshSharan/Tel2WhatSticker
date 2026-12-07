package com.maheshsharan.tel2what.ui.splash

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.maheshsharan.tel2what.BuildConfig
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentSplashBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SplashFragment : Fragment() {

    private var _binding: FragmentSplashBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSplashBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.splashVersion.text = "v${BuildConfig.VERSION_NAME} • Crafted by Mahesh Sharan"

        binding.splashLogo.alpha = 0f
        binding.splashTitle.alpha = 0f
        binding.splashSubtitle.alpha = 0f
        binding.splashVersion.alpha = 0f

        val interpolator = DecelerateInterpolator()

        binding.splashLogo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(600)
            .setInterpolator(interpolator)
            .start()

        binding.splashTitle.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(200)
            .setDuration(500)
            .setInterpolator(interpolator)
            .start()

        binding.splashSubtitle.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(300)
            .setDuration(500)
            .setInterpolator(interpolator)
            .start()

        binding.splashVersion.animate()
            .alpha(0.8f)
            .setStartDelay(500)
            .setDuration(400)
            .start()

        viewLifecycleOwner.lifecycleScope.launch {
            delay(1500)
            val prefs = requireContext().getSharedPreferences("tel2what_prefs", Context.MODE_PRIVATE)
            val isFirstLaunch = !prefs.getBoolean("onboarding_complete", false)

            if (isFirstLaunch) {
                findNavController().navigate(R.id.action_splashFragment_to_onboardingFragment)
            } else {
                findNavController().navigate(R.id.action_splashFragment_to_homeFragment)
            }
        }
    }

    override fun onDestroyView() {
        binding.splashLogo.animate().cancel()
        binding.splashTitle.animate().cancel()
        binding.splashSubtitle.animate().cancel()
        binding.splashVersion.animate().cancel()
        _binding = null
        super.onDestroyView()
    }
}
