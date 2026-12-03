package com.mindvault.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.work.WorkInfo
import com.mindvault.app.databinding.FragmentHomeBinding
import com.mindvault.app.viewmodel.HomeViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by viewModel()
    private val insightAdapter = InsightAdapter()
    private var coachStep = 0

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.openSearchFromHomeButton.setOnClickListener {
            findNavController().navigate(com.mindvault.app.R.id.navigation_search)
        }
        binding.openChatFromHomeButton.setOnClickListener {
            findNavController().navigate(com.mindvault.app.R.id.navigation_chat)
        }
        binding.homeChipFindPhotos.setOnClickListener {
            openSearch("blue car photos")
        }
        binding.homeChipFindMessages.setOnClickListener {
            openSearch("messages from Sara")
        }
        binding.homeChipFindCalendar.setOnClickListener {
            openChat("Plan my week using my calendar and messages")
        }
        binding.homeChipFindDocs.setOnClickListener {
            openSearch("invoice PDFs")
        }
        binding.homeCoachNextButton.setOnClickListener {
            coachStep++
            if (coachStep > 2) dismissCoachCard() else renderCoachCard()
        }
        binding.homeCoachSkipButton.setOnClickListener {
            dismissCoachCard()
        }
        binding.homeCoachPrimaryButton.setOnClickListener {
            when (coachStep) {
                0 -> openSearch("blue car photos")
                1 -> openChat("What matters today from my calendar, photos, and messages?")
                else -> dismissCoachCard()
            }
        }

        // Removed manual document selection button
        // binding.selectDocumentButtonFragment.setOnClickListener {
        //     documentPickerLauncher.launch(arrayOf("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "text/plain"))
        // }

        setupInsightsRecyclerView()
        observeViewModel()
        renderCoachCard()
    }

    private fun setupInsightsRecyclerView() {
        binding.insightsRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = insightAdapter
        }
    }

    private fun observeViewModel() {
        homeViewModel.insights.observe(viewLifecycleOwner) { insights ->
            insightAdapter.submitList(insights)
            if (insights.isEmpty()) {
                binding.emptyStateHomeView.visibility = View.VISIBLE
                binding.insightsRecyclerView.visibility = View.GONE
            } else {
                binding.emptyStateHomeView.visibility = View.GONE
                binding.insightsRecyclerView.visibility = View.VISIBLE
            }
        }

        homeViewModel.documentIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Documents", workInfos)
        })
        homeViewModel.imageIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Images", workInfos)
        })
        homeViewModel.videoIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Videos", workInfos)
        })
        homeViewModel.contactIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Contacts", workInfos)
        })
        homeViewModel.smsIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("SMS", workInfos)
        })
        homeViewModel.calendarIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Calendar", workInfos)
        })
        homeViewModel.callLogIndexingStatus.observe(viewLifecycleOwner, Observer { workInfos ->
            updateStatusText("Calls", workInfos)
        })
    }

    // Removed startIndexing method

    private fun updateStatusText(contentType: String, workInfos: List<WorkInfo>) {
        val currentText = binding.indexingSummaryText.text.toString().split("\n").toMutableList()
        val existingIndex = currentText.indexOfFirst { it.startsWith("$contentType:") }

        if (workInfos.isNotEmpty()) {
            val status = workInfos.first().state.name
            val statusMessage = "$contentType: $status"
            if (existingIndex != -1) {
                currentText[existingIndex] = statusMessage
            } else {
                currentText.add(0, statusMessage) // Add to top for better visibility
            }
        } else {
            val statusMessage = "$contentType: Idle"
            if (existingIndex != -1) {
                currentText[existingIndex] = statusMessage
            } else {
                currentText.add(0, statusMessage)
            }
        }
        binding.indexingSummaryText.text = currentText.filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun openSearch(query: String) {
        val args = Bundle().apply { putString("initialQuery", query) }
        findNavController().navigate(com.mindvault.app.R.id.navigation_search, args)
    }

    private fun openChat(prompt: String) {
        val args = Bundle().apply { putString("initialPrompt", prompt) }
        findNavController().navigate(com.mindvault.app.R.id.navigation_chat, args)
    }

    private fun renderCoachCard() {
        val prefs = requireContext().getSharedPreferences("app_prefs", 0)
        if (prefs.getBoolean(KEY_HOME_COACH_DONE, false)) {
            binding.homeCoachCard.visibility = View.GONE
            return
        }
        val shouldAnimate = binding.homeCoachCard.visibility != View.VISIBLE
        binding.homeCoachCard.visibility = View.VISIBLE
        when (coachStep) {
            0 -> {
                binding.homeCoachTitle.text = "Start with Search"
                binding.homeCoachBody.text = "Use Search when you know what you want, like a photo, document, message, or person."
                binding.homeCoachPrimaryButton.text = "Open search"
                binding.homeCoachNextButton.text = "Next"
            }
            1 -> {
                binding.homeCoachTitle.text = "Use Chat for synthesis"
                binding.homeCoachBody.text = "Ask MindVault to connect your indexed data, summarize something, or help you plan around it."
                binding.homeCoachPrimaryButton.text = "Open chat"
                binding.homeCoachNextButton.text = "Next"
            }
            else -> {
                binding.homeCoachTitle.text = "Stay in control"
                binding.homeCoachBody.text = "If results ever feel weak, re-index after installing a fuller AI pack or adjust permissions in Settings."
                binding.homeCoachPrimaryButton.text = "Finish"
                binding.homeCoachNextButton.text = "Done"
            }
        }
        if (shouldAnimate) {
            binding.homeCoachCard.startAnimation(
                AnimationUtils.loadAnimation(requireContext(), com.mindvault.app.R.anim.enter_fade_up)
            )
        }
    }

    private fun dismissCoachCard() {
        requireContext().getSharedPreferences("app_prefs", 0).edit {
            putBoolean(KEY_HOME_COACH_DONE, true)
        }
        val card = binding.homeCoachCard
        card.startAnimation(AnimationUtils.loadAnimation(requireContext(), com.mindvault.app.R.anim.exit_fade_down))
        card.postDelayed({ if (_binding != null) card.visibility = View.GONE }, 180L)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val KEY_HOME_COACH_DONE = "home_coach_done"
    }
}
