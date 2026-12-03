package com.mindvault.app.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mindvault.domain.usecase.search.AskQuestionUseCase
import kotlinx.coroutines.launch

class QaViewModel(private val askQuestionUseCase: AskQuestionUseCase) : ViewModel() {

    private val _answer = MutableLiveData<String>()
    val answer: LiveData<String> = _answer

    private val _isLoading = MutableLiveData<Boolean>(false)
    val isLoading: LiveData<Boolean> = _isLoading

    fun askQuestion(question: String) {
        _isLoading.value = true
        viewModelScope.launch {
            try {
                val result = askQuestionUseCase.execute(question, emptyList())
                _answer.postValue(result.first)
            } catch (e: Exception) {
                _answer.postValue("Error: ${e.message}")
            } finally {
                _isLoading.postValue(false)
            }
        }
    }
}
