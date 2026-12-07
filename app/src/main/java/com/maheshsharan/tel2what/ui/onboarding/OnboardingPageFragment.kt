package com.maheshsharan.tel2what.ui.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentOnboardingPageBinding

class OnboardingPageFragment : Fragment() {

    private var _binding: FragmentOnboardingPageBinding? = null
    private val binding get() = _binding!!

    companion object {
        private const val ARG_POSITION = "position"

        fun newInstance(position: Int): OnboardingPageFragment {
            return OnboardingPageFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARG_POSITION, position)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOnboardingPageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        when (arguments?.getInt(ARG_POSITION) ?: 0) {
            0 -> {
                binding.imgIllustration.setImageResource(R.drawable.onboarding1)
                binding.txtTitle.text = "Import Made Easy"
                binding.txtDescription.text = "Simply paste any Telegram sticker pack link and import your favorite stickers in seconds"
            }
            1 -> {
                binding.imgIllustration.setImageResource(R.drawable.onboarding2)
                binding.txtTitle.text = "Fast & Offline"
                binding.txtDescription.text = "All processing happens on your device. No internet required after download. Your privacy matters"
            }
            2 -> {
                binding.imgIllustration.setImageResource(R.drawable.onboarding3)
                binding.txtTitle.text = "WhatsApp Ready"
                binding.txtDescription.text = "Select up to 30 stickers, customize your pack, and export directly to WhatsApp with one tap"
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
