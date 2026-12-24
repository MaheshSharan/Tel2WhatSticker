package com.maheshsharan.tel2what.ui.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ColorRes
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.databinding.FragmentOnboardingPageBinding
import com.maheshsharan.tel2what.ui.common.showDuck

class OnboardingPageFragment : Fragment() {

    private class Page(
        @RawRes val art: Int,
        @ColorRes val stage: Int,
        @StringRes val title: Int,
        @StringRes val body: Int,
        val idleFrom: Int = 0
    )

    private var _binding: FragmentOnboardingPageBinding? = null
    private val binding get() = _binding!!

    companion object {
        private const val ARG_POSITION = "position"
        private const val SENT_IDLE_FRAME = 78 // the sticker has landed in the chat

        private val PAGES = listOf(
            Page(R.raw.duck_fly, R.color.duck_stage_import, R.string.onboarding_title_1, R.string.onboarding_body_1),
            Page(R.raw.duck_guard, R.color.duck_stage_private, R.string.onboarding_title_2, R.string.onboarding_body_2),
            Page(R.raw.duck_sent, R.color.duck_stage_ready, R.string.onboarding_title_3, R.string.onboarding_body_3, SENT_IDLE_FRAME)
        )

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

        val page = PAGES[arguments?.getInt(ARG_POSITION) ?: 0]
        binding.cardStage.setCardBackgroundColor(ContextCompat.getColor(requireContext(), page.stage))
        binding.txtTitle.setText(page.title)
        binding.txtDescription.setText(page.body)
    }

    // The pager resumes only the visible page, so each story starts when its page is shown.
    override fun onResume() {
        super.onResume()
        val page = PAGES[arguments?.getInt(ARG_POSITION) ?: 0]
        binding.animArt.showDuck(page.art, page.idleFrom)
        binding.animArt.resumeAnimation()
    }

    override fun onPause() {
        binding.animArt.pauseAnimation()
        super.onPause()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
