package com.example.secondwife.feature.addexpense

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.secondwife.data.Expense
import com.example.secondwife.data.ExpenseItem
import com.example.secondwife.data.ExpenseRepository
import com.example.secondwife.data.RecommendationResponse
import com.example.secondwife.services.AzureDocumentIntelligenceService
import com.example.secondwife.services.TranscriptionService
import com.example.secondwife.services.RecommendationService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class AddExpenseUiState(
    val expense: Expense? = null,
    val imagePath: String? = null,
    val audioPath: String? = null,
    val liveTranscript: String = "",
    val isListening: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val saved: Boolean = false,
    val recommendation: RecommendationResponse? = null,
    val showRecommendation: Boolean = false,
    val isLoadingRecommendation: Boolean = false
)

class AddExpenseViewModel(
    private val repo: ExpenseRepository,
    private val docService: AzureDocumentIntelligenceService,
    private val asr: TranscriptionService,
    private val recommendationService: RecommendationService
) : ViewModel() {

    private val _state = MutableStateFlow(AddExpenseUiState())
    val state: StateFlow<AddExpenseUiState> = _state

    fun onImageCaptured(path: String) { _state.value = _state.value.copy(imagePath = path) }
    fun onAudioRecorded(path: String) { _state.value = _state.value.copy(audioPath = path) }
    fun onTranscriptUpdated(text: String) { _state.value = _state.value.copy(liveTranscript = text) }
    fun setListening(listening: Boolean) { _state.value = _state.value.copy(isListening = listening) }

    fun extractFromImage(groupId: String, purchaserUserId: String) {
        val image = _state.value.imagePath ?: return
        viewModelScope.launch {
            try {
                val extracted = docService.extractFromImage(image)
                val expense = extracted.copy(
                    id = UUID.randomUUID().toString(),
                    groupId = groupId,
                    purchaserUserId = purchaserUserId,
                    receiptImageUrl = image,
                    voiceNoteUrl = _state.value.audioPath
                )
                _state.value = _state.value.copy(expense = expense)
            } catch (t: Throwable) {
                _state.value = _state.value.copy(errorMessage = t.message)
            }
        }
    }

    fun startLiveTranscription() {
        setListening(true)
        asr.startLive { partial -> onTranscriptUpdated(partial) }
    }

    fun acceptVoiceTranscript(groupId: String, purchaserUserId: String) {
        viewModelScope.launch {
            try {
                val final = asr.stopAndFinalize()
                onTranscriptUpdated(final)
                val items = listOf(ExpenseItem(name = final.ifBlank { "Voice Note" }, quantity = 1, unitPrice = 0.0))
                val expense = Expense(
                    id = UUID.randomUUID().toString(),
                    groupId = groupId,
                    purchaserUserId = purchaserUserId,
                    dateEpochMs = System.currentTimeMillis(),
                    currency = "USD",
                    items = items,
                    total = 0.0,
                    receiptImageUrl = _state.value.imagePath,
                    voiceNoteUrl = _state.value.audioPath
                )
                _state.value = _state.value.copy(expense = expense, isListening = false)
            } catch (t: Throwable) {
                _state.value = _state.value.copy(errorMessage = t.message, isListening = false)
            }
        }
    }

    fun saveExpense(groupId: String, purchaserUserId: String) {
        viewModelScope.launch {
            try {
                _state.value = _state.value.copy(isSaving = true)
                val current = _state.value.expense ?: Expense(
                    id = UUID.randomUUID().toString(),
                    groupId = groupId,
                    purchaserUserId = purchaserUserId,
                    dateEpochMs = System.currentTimeMillis(),
                    currency = "USD",
                    items = listOf(ExpenseItem(name = _state.value.liveTranscript.ifBlank { "Item" }, quantity = 1, unitPrice = 0.0)),
                    total = 0.0,
                    receiptImageUrl = _state.value.imagePath,
                    voiceNoteUrl = _state.value.audioPath
                )
                repo.addExpense(current)
                _state.value = _state.value.copy(isSaving = false, saved = true)
                
                // Generate AI recommendations after saving expense
                generateRecommendations(groupId, purchaserUserId, current.id)
            } catch (t: Throwable) {
                _state.value = _state.value.copy(isSaving = false, errorMessage = t.message)
            }
        }
    }
    
    private fun generateRecommendations(groupId: String, purchaserUserId: String, lastExpenseId: String) {
        viewModelScope.launch {
            try {
                _state.value = _state.value.copy(isLoadingRecommendation = true)
                
                // Get recent expenses for analysis
                val recentExpenses = repo.getExpenses(groupId).getOrElse { emptyList() }
                
                // Generate recommendations
                val recommendation = recommendationService.generateRecommendations(
                    userId = purchaserUserId,
                    groupId = groupId,
                    recentExpenses = recentExpenses,
                    lastExpenseId = lastExpenseId
                )
                
                _state.value = _state.value.copy(
                    recommendation = recommendation,
                    showRecommendation = true,
                    isLoadingRecommendation = false
                )
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    isLoadingRecommendation = false,
                    errorMessage = "Failed to generate recommendations: ${t.message}"
                )
            }
        }
    }
    
    fun dismissRecommendation() {
        _state.value = _state.value.copy(showRecommendation = false, recommendation = null)
    }
    
    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }
}


