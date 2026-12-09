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
                binding.imgIllustration.setImageResource(R.drawable.ic_onboard_import)
                binding.txtTitle.setText(R.string.onboarding_title_1)
                binding.txtDescription.setText(R.string.onboarding_body_1)
            }
            1 -> {
                binding.imgIllustration.setImageResource(R.drawable.ic_onboard_convert)
                binding.txtTitle.setText(R.string.onboarding_title_2)
                binding.txtDescription.setText(R.string.onboarding_body_2)
            }
            2 -> {
                binding.imgIllustration.setImageResource(R.drawable.ic_onboard_export)
                binding.txtTitle.setText(R.string.onboarding_title_3)
                binding.txtDescription.setText(R.string.onboarding_body_3)
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
