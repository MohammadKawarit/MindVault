package com.mindvault.app.ui.search

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.SearchView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.mindvault.app.R
import com.mindvault.app.databinding.FragmentSearchBinding
import com.mindvault.app.viewmodel.SearchViewModel
import com.mindvault.domain.model.SearchResult
import com.google.android.material.chip.Chip
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel

class SearchFragment : Fragment() {

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!

    private val searchViewModel: SearchViewModel by viewModel()
    private val searchResultAdapter = SearchResultAdapter()

    private var selectedImageUri: Uri? = null
    private var currentFilter: SearchFilter = SearchFilter.ALL
    private var latestResults: List<SearchResult> = emptyList()

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            selectedImageUri = it
            binding.imageQueryPreview.visibility = View.VISIBLE
            binding.imageQueryStatusText.visibility = View.VISIBLE
            binding.imageQueryStatusText.text = "Visual search is active. MindVault is looking for similar moments."
            binding.searchStatusText.text = "Searching for similar photos..."
            Glide.with(this).load(it).into(binding.imageQueryPreview)
            searchViewModel.search(it)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupSearchView()
        setupImageQueryButton()
        setupSaveSearchButton()
        setupQuickQueryChips()
        setupResultFilterChips()
        observeViewModel()
        setupItemClickListener()
        setupFirstOpenTip()

        val initialQuery = arguments?.getString("initialQuery").orEmpty().trim()
        if (initialQuery.isNotBlank()) {
            selectedImageUri = null
            binding.imageQueryPreview.visibility = View.GONE
            binding.searchViewFragment.setQuery(initialQuery, true)
            arguments?.putString("initialQuery", "")
        }
    }

    private fun setupFirstOpenTip() {
        val prefs = requireContext().getSharedPreferences("app_prefs", 0)
        val showTip = !prefs.getBoolean(KEY_SEARCH_TIP_DONE, false)
        if (showTip) {
            binding.searchTipCard.visibility = View.VISIBLE
            binding.searchTipCard.startAnimation(
                AnimationUtils.loadAnimation(requireContext(), R.anim.enter_fade_up)
            )
        } else {
            binding.searchTipCard.visibility = View.GONE
        }
        binding.dismissSearchTipButton.setOnClickListener {
            prefs.edit { putBoolean(KEY_SEARCH_TIP_DONE, true) }
            val card = binding.searchTipCard
            card.startAnimation(AnimationUtils.loadAnimation(requireContext(), R.anim.exit_fade_down))
            card.postDelayed({ if (_binding != null) card.visibility = View.GONE }, 180L)
        }
    }

    private fun setupRecyclerView() {
        binding.searchResultsRecyclerViewFragment.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = searchResultAdapter
        }
    }

    private fun setupSearchView() {
        binding.searchViewFragment.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                query?.let {
                    selectedImageUri = null // Clear image query if text search is performed
                    binding.imageQueryPreview.visibility = View.GONE
                    binding.imageQueryStatusText.visibility = View.GONE
                    binding.searchStatusText.text = "Searching for \"$it\"..."
                    searchViewModel.search(it)
                }
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                if (newText.isNullOrBlank() && selectedImageUri == null) {
                    searchResultAdapter.submitList(emptyList()) // Clear results if query is empty
                    binding.searchStatusText.text = "Ready to search."
                    showEmptyState("No search results yet. Type a query or select an image to search.")
                } else if (!newText.isNullOrBlank() && selectedImageUri == null) {
                    binding.searchStatusText.text = "Press search to run \"$newText\"."
                }
                return false
            }
        })
    }

    private fun setupImageQueryButton() {
        binding.imageQueryButton.setOnClickListener {
            imagePickerLauncher.launch("image/*")
        }
    }

    private fun setupSaveSearchButton() {
        binding.saveSearchButton.setOnClickListener {
            val query = binding.searchViewFragment.query?.toString().orEmpty().trim()
            if (query.isBlank()) {
                Toast.makeText(requireContext(), "Type a query first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            searchViewModel.saveSearch(query)
            Toast.makeText(requireContext(), "Saved search: $query", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupQuickQueryChips() {
        val quickQueries = mapOf(
            binding.chipQuickPhotos to "photos",
            binding.chipQuickMessages to "messages",
            binding.chipQuickDocs to "documents",
            binding.chipQuickCalendar to "calendar",
            binding.chipQuickRecent to "recent",
            binding.chipQuickVideos to "videos"
        )
        quickQueries.forEach { (chip, query) ->
            chip.setOnClickListener {
                selectedImageUri = null
                binding.imageQueryPreview.visibility = View.GONE
                binding.searchViewFragment.setQuery(query, true)
                chip.isChecked = false
            }
        }
    }

    private fun setupResultFilterChips() {
        binding.resultFilterChipGroup.setOnCheckedStateChangeListener { group, _ ->
            val checkedChipId = group.checkedChipId
            currentFilter = when (checkedChipId) {
                R.id.chip_filter_photos -> SearchFilter.PHOTOS
                R.id.chip_filter_messages -> SearchFilter.MESSAGES
                R.id.chip_filter_documents -> SearchFilter.DOCUMENTS
                R.id.chip_filter_videos -> SearchFilter.VIDEOS
                R.id.chip_filter_calendar -> SearchFilter.CALENDAR
                else -> SearchFilter.ALL
            }
            applyFilterAndRender(latestResults)
        }
    }

    private fun observeViewModel() {
        searchViewModel.searchResults.observe(viewLifecycleOwner) { results ->
            latestResults = results
            applyFilterAndRender(results)
            val visibleResults = filterResults(results)
            if (visibleResults.isEmpty()) {
                val currentQuery = binding.searchViewFragment.query
                if (currentQuery.isNullOrBlank() && selectedImageUri == null) {
                    showEmptyState("No search results yet. Type a query or select an image to search.")
                    binding.searchStatusText.text = "Ready to search."
                } else if (!currentQuery.isNullOrBlank()) {
                    binding.searchStatusText.text = "No exact matches yet."
                    val suffix = if (currentFilter == SearchFilter.ALL) "" else " in ${currentFilter.label.lowercase()}."
                    showEmptyState(buildActionableEmptyState(currentQuery.toString(), suffix))
                } else {
                    binding.searchStatusText.text = "No visual matches yet."
                    showEmptyState("No results found for the selected image.")
                }
            } else {
                binding.searchStatusText.text = buildStatusSummary(visibleResults)
                hideEmptyState()
            }
        }
        searchViewModel.searchError.observe(viewLifecycleOwner) { message ->
            message?.let {
                Toast.makeText(requireContext(), it, Toast.LENGTH_LONG).show()
                searchViewModel.clearError()
            }
        }
        searchViewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            binding.searchLoadingIndicator.visibility = if (isLoading) View.VISIBLE else View.GONE
            if (isLoading && selectedImageUri != null) {
                binding.searchStatusText.text = "Searching for similar photos..."
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            searchViewModel.savedSearches.collectLatest { saved ->
                renderSavedSearchChips(saved)
            }
        }
    }

    private fun setupItemClickListener() {
        searchResultAdapter.onItemClickListener = { searchResult ->
            when (searchResult) {
                is SearchResult.TextResult -> openUri(searchResult.documentUri, searchResult.documentMimeType)
                is SearchResult.ImageResult -> openUri(searchResult.documentUri, searchResult.documentMimeType)
                is SearchResult.ContactResult -> openUri(searchResult.contactUri)
                is SearchResult.SmsResult -> openUri(Uri.parse("sms:${searchResult.fromAddress}"))
                is SearchResult.CalendarResult -> openUri(searchResult.eventUri)
                is SearchResult.CallLogResult -> openUri(Uri.parse("tel:${searchResult.callDetails.substringAfter("with ").substringBefore(" (")}"))
            }
        }
    }

    private fun applyFilterAndRender(results: List<SearchResult>) {
        searchResultAdapter.submitList(filterResults(results))
    }

    private fun renderSavedSearchChips(saved: List<String>) {
        val group = binding.savedSearchChipGroup
        group.removeAllViews()
        saved.take(8).forEach { query ->
            val chip = Chip(requireContext()).apply {
                text = query
                isCloseIconVisible = true
                setOnClickListener {
                    selectedImageUri = null
                    binding.imageQueryPreview.visibility = View.GONE
                    binding.searchViewFragment.setQuery(query, true)
                }
                setOnCloseIconClickListener {
                    searchViewModel.removeSavedSearch(query)
                }
            }
            group.addView(chip)
        }
    }

    private fun filterResults(results: List<SearchResult>): List<SearchResult> {
        return when (currentFilter) {
            SearchFilter.ALL -> results
            SearchFilter.PHOTOS -> results.filter { it is SearchResult.ImageResult }
            SearchFilter.MESSAGES -> results.filter { it is SearchResult.SmsResult || it is SearchResult.CallLogResult || it is SearchResult.ContactResult }
            SearchFilter.DOCUMENTS -> results.filter {
                it is SearchResult.TextResult && !it.documentMimeType.startsWith("video/", ignoreCase = true)
            }
            SearchFilter.VIDEOS -> results.filter { it is SearchResult.TextResult && it.documentMimeType.startsWith("video/", ignoreCase = true) }
            SearchFilter.CALENDAR -> results.filter { it is SearchResult.CalendarResult }
        }
    }

    private fun showEmptyState(message: String) {
        binding.searchResultsRecyclerViewFragment.visibility = View.GONE
        binding.emptyStateView.visibility = View.VISIBLE
        binding.emptyStateMessage.text = message
        binding.emptyStateIcon.setImageResource(if (selectedImageUri != null) R.drawable.ic_image else R.drawable.ic_search)
    }

    private fun hideEmptyState() {
        binding.searchResultsRecyclerViewFragment.visibility = View.VISIBLE
        binding.emptyStateView.visibility = View.GONE
    }

    private fun openUri(uri: Uri, type: String? = null) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Cannot open item: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildActionableEmptyState(query: String, filterSuffix: String): String {
        val q = query.lowercase()
        val tip = when {
            q.contains("video") -> "Tip: enable 'Index Videos' in Settings and run re-index."
            q.contains("photo") || q.contains("image") || q.contains("cat") || q.contains("tree") -> "Tip: re-index photos after the AI pack installs, then try a place, month, color, or person clue."
            q.contains("message") || q.contains("sms") -> "Tip: enable SMS indexing and grant SMS permissions."
            q.contains("calendar") || q.contains("event") -> "Tip: enable calendar indexing and grant calendar permissions."
            else -> "Tip: check indexing toggles in Settings and re-index all data."
        }
        return "No results found for '$query'$filterSuffix\n$tip"
    }

    private fun buildStatusSummary(results: List<SearchResult>): String {
        if (results.isEmpty()) return "Ready to search."
        val byType = results.groupingBy { resultTypeLabel(it) }.eachCount().entries.sortedByDescending { it.value }
        val topTypes = byType.take(2).joinToString(" and ") { (label, count) -> "$count $label" }
        val lead = results.first()
        val confidence = when {
            leadScore(lead) >= 0.92f -> "Best match ready"
            leadScore(lead) >= 0.78f -> "Strong matches ready"
            else -> "Closest matches ready"
        }
        return "$confidence: $topTypes"
    }

    private fun resultTypeLabel(result: SearchResult): String {
        return when (result) {
            is SearchResult.ImageResult -> "photos"
            is SearchResult.SmsResult -> "messages"
            is SearchResult.ContactResult -> "contacts"
            is SearchResult.CalendarResult -> "events"
            is SearchResult.CallLogResult -> "calls"
            is SearchResult.TextResult -> {
                if (result.documentMimeType.startsWith("video/", ignoreCase = true)) "videos" else "documents"
            }
        }
    }

    private fun leadScore(result: SearchResult): Float {
        return when (result) {
            is SearchResult.TextResult -> result.relevanceScore
            is SearchResult.ImageResult -> result.relevanceScore
            is SearchResult.ContactResult -> result.relevanceScore
            is SearchResult.SmsResult -> result.relevanceScore
            is SearchResult.CalendarResult -> result.relevanceScore
            is SearchResult.CallLogResult -> result.relevanceScore
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onResume() {
        super.onResume()
        searchViewModel.refreshSavedSearches()
        binding.searchStatusText.text = if (latestResults.isEmpty()) "Ready to search." else buildStatusSummary(filterResults(latestResults))
    }

    companion object {
        private const val KEY_SEARCH_TIP_DONE = "search_tip_done"
    }

    private enum class SearchFilter(val label: String) {
        ALL("All"),
        PHOTOS("Photos"),
        MESSAGES("Messages"),
        DOCUMENTS("Documents"),
        VIDEOS("Videos"),
        CALENDAR("Calendar")
    }
}
