package com.example.secondwife.services

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import java.util.*

// Speech recognition states
sealed class SpeechRecognitionState {
    object Idle : SpeechRecognitionState()
    object Listening : SpeechRecognitionState()
    object Processing : SpeechRecognitionState()
    data class PartialResult(val text: String) : SpeechRecognitionState()
    data class Result(val text: String, val confidence: Float = 0.0f) : SpeechRecognitionState()
    data class Error(val message: String, val errorCode: Int = -1) : SpeechRecognitionState()
}

// Speech recognition configuration
data class SpeechConfig(
    val language: String = "en-US",
    val maxResults: Int = 1,
    val partialResults: Boolean = true,
    val continuousListening: Boolean = false,
    val timeoutMs: Long = 10000L
)

// Abstract speech recognition service interface
interface SpeechRecognitionService {
    suspend fun startListening(config: SpeechConfig = SpeechConfig()): Flow<SpeechRecognitionState>
    suspend fun stopListening()
    fun isListening(): Boolean
    fun isAvailable(): Boolean
}

// Android SpeechRecognizer implementation
class AndroidSpeechRecognitionService(
    private val context: Context
) : SpeechRecognitionService {
    
    private var speechRecognizer: SpeechRecognizer? = null
    private var isCurrentlyListening = false
    
    override suspend fun startListening(config: SpeechConfig): Flow<SpeechRecognitionState> = callbackFlow {
        if (!isAvailable()) {
            trySend(SpeechRecognitionState.Error("Speech recognition not available on this device"))
            close()
            return@callbackFlow
        }
        
        if (isCurrentlyListening) {
            stopListening()
        }
        
        try {
            val recognitionListener = object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    trySend(SpeechRecognitionState.Listening)
                }
                
                override fun onBeginningOfSpeech() {
                    trySend(SpeechRecognitionState.Listening)
                }
                
                override fun onRmsChanged(rmsdB: Float) {
                    // Could be used for voice level visualization
                }
                
                override fun onBufferReceived(buffer: ByteArray?) {
                    // Raw audio buffer - not needed for basic implementation
                }
                
                override fun onEndOfSpeech() {
                    trySend(SpeechRecognitionState.Processing)
                }
                
                override fun onError(error: Int) {
                    isCurrentlyListening = false
                    val errorMessage = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
                        SpeechRecognizer.ERROR_NETWORK -> "Network error"
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech input detected"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
                        SpeechRecognizer.ERROR_SERVER -> "Server error"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input timeout"
                        else -> "Unknown error occurred"
                    }
                    trySend(SpeechRecognitionState.Error(errorMessage, error))
                    close()
                }
                
                override fun onResults(results: Bundle?) {
                    isCurrentlyListening = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    
                    if (!matches.isNullOrEmpty()) {
                        val bestMatch = matches[0]
                        val confidence = confidences?.get(0) ?: 0.0f
                        trySend(SpeechRecognitionState.Result(bestMatch, confidence))
                    } else {
                        trySend(SpeechRecognitionState.Error("No speech recognized"))
                    }
                    close()
                }
                
                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) {
                        val partialText = matches[0]
                        trySend(SpeechRecognitionState.PartialResult(partialText))
                    }
                }
                
                override fun onEvent(eventType: Int, params: Bundle?) {
                    // Handle special events if needed
                }
            }
            
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(recognitionListener)
            }
            
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, config.language)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, config.maxResults)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, config.partialResults)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, config.timeoutMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, config.timeoutMs / 2)
            }
            
            isCurrentlyListening = true
            speechRecognizer?.startListening(intent)
            
            // Handle cleanup when the flow is canceled
            awaitClose {
                isCurrentlyListening = false
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
                speechRecognizer = null
            }
            
        } catch (e: Exception) {
            trySend(SpeechRecognitionState.Error("Failed to start speech recognition: ${e.message}"))
            close(e)
        }
    }
    
    override suspend fun stopListening() {
        isCurrentlyListening = false
        speechRecognizer?.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
    
    override fun isListening(): Boolean = isCurrentlyListening
    
    override fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)
}

// Azure Speech Service implementation
class AzureSpeechRecognitionService(
    private val context: Context,
    private val subscriptionKey: String = "",
    private val region: String = "eastus"
) : SpeechRecognitionService {
    
    private var isCurrentlyListening = false
    
    override suspend fun startListening(config: SpeechConfig): Flow<SpeechRecognitionState> = flow {
        if (subscriptionKey.isEmpty()) {
            emit(SpeechRecognitionState.Error("Azure Speech Service not configured"))
            return@flow
        }
        
        try {
            isCurrentlyListening = true
            emit(SpeechRecognitionState.Listening)
            
            // TODO: Implement Azure Speech SDK integration
            // This is a placeholder implementation that simulates Azure Speech Service
            
            kotlinx.coroutines.delay(2000) // Simulate processing time
            emit(SpeechRecognitionState.Processing)
            
            kotlinx.coroutines.delay(1000)
            
            // Mock result for now - replace with actual Azure Speech SDK calls
            emit(SpeechRecognitionState.Result(
                text = "Azure Speech Service: This is a mock transcription result",
                confidence = 0.95f
            ))
            
        } catch (e: Exception) {
            emit(SpeechRecognitionState.Error("Azure Speech error: ${e.message}"))
        } finally {
            isCurrentlyListening = false
        }
    }
    
    override suspend fun stopListening() {
        isCurrentlyListening = false
        // TODO: Stop Azure Speech SDK recognition
    }
    
    override fun isListening(): Boolean = isCurrentlyListening
    
    override fun isAvailable(): Boolean {
        // Check if Azure Speech Service is configured and available
        return subscriptionKey.isNotEmpty()
    }
}

// Mock speech service for testing
class MockSpeechRecognitionService : SpeechRecognitionService {
    
    private var isCurrentlyListening = false
    
    override suspend fun startListening(config: SpeechConfig): Flow<SpeechRecognitionState> = flow {
        isCurrentlyListening = true
        
        emit(SpeechRecognitionState.Listening)
        kotlinx.coroutines.delay(1000)
        
        emit(SpeechRecognitionState.Processing)
        kotlinx.coroutines.delay(1500)
        
        // Mock different types of expense-related transcriptions
        val mockTranscriptions = listOf(
            "I spent twenty five dollars on lunch at the restaurant",
            "Bought groceries for forty two dollars and thirty cents",
            "Paid fifteen dollars for coffee and snacks",
            "Transportation cost was eight dollars fifty",
            "Movie tickets cost thirty dollars for two people"
        )
        
        val randomTranscription = mockTranscriptions.random()
        emit(SpeechRecognitionState.Result(randomTranscription, 0.92f))
        
        isCurrentlyListening = false
    }
    
    override suspend fun stopListening() {
        isCurrentlyListening = false
    }
    
    override fun isListening(): Boolean = isCurrentlyListening
    
    override fun isAvailable(): Boolean = true
}