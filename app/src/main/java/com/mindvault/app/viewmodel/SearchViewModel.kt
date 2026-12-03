package com.mindvault.app.viewmodel

import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mindvault.domain.model.SearchResult
import com.mindvault.domain.repository.PreferenceRepository
import com.mindvault.domain.usecase.search.SemanticSearchUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SearchViewModel(
    private val semanticSearchUseCase: SemanticSearchUseCase,
    private val preferenceRepository: PreferenceRepository
) : ViewModel() {

    private val _searchResults = MutableLiveData<List<SearchResult>>()
    val searchResults: LiveData<List<SearchResult>> = _searchResults

    private val _searchError = MutableLiveData<String?>(null)
    val searchError: LiveData<String?> = _searchError

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _savedSearches = MutableStateFlow<List<String>>(emptyList())
    val savedSearches: StateFlow<List<String>> = _savedSearches.asStateFlow()

    init {
        refreshSavedSearches()
    }

    fun search(query: String) {
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            return
        }
        viewModelScope.launch {
            _searchError.value = null
            _isLoading.value = true
            try {
                val results = semanticSearchUseCase.execute(query)
                _searchResults.postValue(results)
                if (results.isEmpty()) {
                    _searchError.postValue("No results found. Try different keywords or add more content to index.")
                }
            } catch (e: Exception) {
                _searchResults.postValue(emptyList())
                _searchError.postValue("Search failed: ${e.message ?: "Please try again."}")
            } finally {
                _isLoading.postValue(false)
            }
        }
    }

    fun search(imageUri: Uri) {
        viewModelScope.launch {
            _searchError.value = null
            _isLoading.value = true
            try {
                val results = semanticSearchUseCase.execute(imageUri)
                _searchResults.postValue(results)
                if (results.isEmpty()) {
                    _searchError.postValue("No matching images or content found.")
                }
            } catch (e: Exception) {
                _searchResults.postValue(emptyList())
                _searchError.postValue("Image search failed: ${e.message ?: "Please try again."}")
            } finally {
                _isLoading.postValue(false)
            }
        }
    }

    fun clearError() {
        _searchError.value = null
    }

    fun saveSearch(query: String) {
        viewModelScope.launch {
            preferenceRepository.addSavedSearch(query)
            refreshSavedSearches()
        }
    }

    fun removeSavedSearch(query: String) {
        viewModelScope.launch {
            preferenceRepository.removeSavedSearch(query)
            refreshSavedSearches()
        }
    }

    fun refreshSavedSearches() {
        viewModelScope.launch {
            _savedSearches.value = preferenceRepository.getSavedSearches()
        }
    }
}
