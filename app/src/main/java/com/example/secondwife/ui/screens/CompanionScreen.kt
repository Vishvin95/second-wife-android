package com.example.secondwife.ui.screens

import android.Manifest
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.SentimentNeutral
import androidx.compose.material.icons.filled.SentimentDissatisfied
import androidx.compose.material.icons.filled.SentimentVeryDissatisfied
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.models.*
import com.example.secondwife.services.SpeechRecognitionService
import com.example.secondwife.services.SpeechRecognitionState
import com.example.secondwife.services.SpeechConfig
import com.example.secondwife.ui.components.*
import com.example.secondwife.ui.theme.*
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.ui.components.RecommendationCard
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.*

/**
 * ViewModel for the AI Companion free context feature
 */
class CompanionViewModel(
    private val speechService: SpeechRecognitionService,
    private val recommendationService: com.example.secondwife.services.RecommendationService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(CompanionUiState())
    val uiState: StateFlow<CompanionUiState> = _uiState.asStateFlow()
    
    private var currentSpeechFlow: kotlinx.coroutines.Job? = null
    
    fun startListening() {
        if (_uiState.value.isListening) {
            stopListening()
            return
        }
        
        currentSpeechFlow = viewModelScope.launch {
            try {
                speechService.startListening(
                    SpeechConfig(
                        partialResults = true,
                        continuousListening = false,
                        timeoutMs = 15000L // Give more time for thoughtful context sharing
                    )
                ).collect { state ->
                    when (state) {
                        is SpeechRecognitionState.Idle -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = false,
                                currentSpeechText = ""
                            )
                        }
                        is SpeechRecognitionState.Listening -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = true,
                                isProcessing = false,
                                currentSpeechText = ""
                            )
                        }
                        is SpeechRecognitionState.Processing -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = true
                            )
                        }
                        is SpeechRecognitionState.PartialResult -> {
                            _uiState.value = _uiState.value.copy(
                                currentSpeechText = state.text
                            )
                        }
                        is SpeechRecognitionState.Result -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = false,
                                currentSpeechText = state.text,
                                speechConfidence = state.confidence
                            )
                            // Auto-save the context
                            if (state.text.isNotBlank()) {
                                saveContext(state.text, true, state.confidence)
                            }
                        }
                        is SpeechRecognitionState.Error -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = false,
                                errorMessage = state.message
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isListening = false,
                    isProcessing = false,
                    errorMessage = "Speech recognition failed: ${e.message}"
                )
            }
        }
    }
    
    fun stopListening() {
        currentSpeechFlow?.cancel()
        viewModelScope.launch {
            speechService.stopListening()
        }
    }
    
    fun saveContext(text: String, isFromSpeech: Boolean = false, confidence: Float = 0.0f) {
        if (text.isBlank()) return
        
        val newContext = FreeContext(
            id = UUID.randomUUID().toString(),
            userId = "current_user", // TODO: Get from auth service
            content = text.trim(),
            timestamp = System.currentTimeMillis(),
            category = detectCategory(text),
            confidence = confidence,
            isFromSpeech = isFromSpeech,
            sentiment = detectSentiment(text),
            tags = extractTags(text)
        )
        
        val currentContexts = _uiState.value.contextHistory.toMutableList()
        currentContexts.add(0, newContext) // Add to beginning for reverse chronological order
        
        _uiState.value = _uiState.value.copy(
            contextHistory = currentContexts,
            currentSpeechText = "",
            errorMessage = null
        )
    }
    
    fun quickAddContext(suggestion: ContextSuggestion) {
        saveContext(suggestion.text, isFromSpeech = false)
    }
    
    fun deleteContext(contextId: String) {
        val updatedHistory = _uiState.value.contextHistory.filter { it.id != contextId }
        _uiState.value = _uiState.value.copy(contextHistory = updatedHistory)
    }
    
    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
    
    fun loadRecommendations() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingRecommendation = true)
            try {
                val recommendation = recommendationService.generateRecommendations(
                    userId = "current_user",
                    groupId = "companion_group",
                    recentExpenses = emptyList() // No expense history needed for dummy data
                )
                _uiState.value = _uiState.value.copy(
                    recommendation = recommendation,
                    isLoadingRecommendation = false
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingRecommendation = false,
                    errorMessage = "Failed to load recommendations: ${e.message}"
                )
            }
        }
    }
    
    fun dismissRecommendation() {
        _uiState.value = _uiState.value.copy(showRecommendation = false)
    }
    
    // Simple category detection based on keywords
    private fun detectCategory(text: String): ContextCategory {
        val lowerText = text.lowercase()
        return when {
            lowerText.contains("travel") || lowerText.contains("trip") || lowerText.contains("vacation") || 
            lowerText.contains("out of station") || lowerText.contains("flight") -> ContextCategory.TRAVEL
            
            lowerText.contains("diet") || lowerText.contains("exercise") || lowerText.contains("workout") || 
            lowerText.contains("healthy") -> ContextCategory.LIFESTYLE
            
            lowerText.contains("work") || lowerText.contains("job") || lowerText.contains("office") || 
            lowerText.contains("meeting") -> ContextCategory.WORK
            
            lowerText.contains("money") || lowerText.contains("save") || lowerText.contains("spend") || 
            lowerText.contains("budget") || lowerText.contains("expensive") -> ContextCategory.FINANCES
            
            lowerText.contains("buy") || lowerText.contains("purchase") || lowerText.contains("shopping") || 
            lowerText.contains("need to get") -> ContextCategory.SHOPPING
            
            lowerText.contains("birthday") || lowerText.contains("anniversary") || lowerText.contains("party") || 
            lowerText.contains("celebration") -> ContextCategory.EVENTS
            
            lowerText.contains("friend") || lowerText.contains("family") || lowerText.contains("date") || 
            lowerText.contains("relationship") -> ContextCategory.RELATIONSHIPS
            
            lowerText.contains("goal") || lowerText.contains("learning") || lowerText.contains("want to") || 
            lowerText.contains("planning to") -> ContextCategory.GOALS
            
            else -> ContextCategory.GENERAL
        }
    }
    
    // Simple sentiment detection based on keywords and tone
    private fun detectSentiment(text: String): ContextSentiment {
        val lowerText = text.lowercase()
        val positiveWords = listOf("excited", "happy", "great", "awesome", "love", "amazing", "wonderful", "fantastic")
        val negativeWords = listOf("stressed", "worried", "hate", "terrible", "awful", "frustrated", "sad", "angry")
        
        val positiveCount = positiveWords.count { lowerText.contains(it) }
        val negativeCount = negativeWords.count { lowerText.contains(it) }
        
        return when {
            positiveCount > negativeCount && positiveCount > 1 -> ContextSentiment.VERY_POSITIVE
            positiveCount > negativeCount -> ContextSentiment.POSITIVE
            negativeCount > positiveCount && negativeCount > 1 -> ContextSentiment.VERY_NEGATIVE
            negativeCount > positiveCount -> ContextSentiment.NEGATIVE
            else -> ContextSentiment.NEUTRAL
        }
    }
    
    // Extract relevant tags from the context
    private fun extractTags(text: String): List<String> {
        val lowerText = text.lowercase()
        val tags = mutableListOf<String>()
        
        // Common tags based on content
        if (lowerText.contains("week") || lowerText.contains("month")) tags.add("timeframe")
        if (lowerText.contains("new") || lowerText.contains("start")) tags.add("new-beginning")
        if (lowerText.contains("plan") || lowerText.contains("going to")) tags.add("planning")
        if (lowerText.contains("trying") || lowerText.contains("attempt")) tags.add("effort")
        
        return tags.take(3) // Limit to 3 tags
    }
    
    override fun onCleared() {
        super.onCleared()
        stopListening()
    }
}

/**
 * UI State for the companion screen
 */
data class CompanionUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val currentSpeechText: String = "",
    val speechConfidence: Float = 0.0f,
    val contextHistory: List<FreeContext> = emptyList(),
    val errorMessage: String? = null,
    val selectedCategory: ContextCategory? = null,
    val recommendation: com.example.secondwife.data.RecommendationResponse? = null,
    val isLoadingRecommendation: Boolean = false,
    val showRecommendation: Boolean = true
)

/**
 * AI Companion Screen - The heart of the personal experience
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CompanionScreen(
    onBack: () -> Unit,
    speechService: SpeechRecognitionService,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    
    // Audio permission
    val audioPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    
    // ViewModel
    val viewModel: CompanionViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return CompanionViewModel(speechService, ServiceLocator.recommendationService) as T
            }
        }
    )
    
    val uiState by viewModel.uiState.collectAsState()
    var showPermissionDialog by remember { mutableStateOf(false) }
    
    // Handle permission request
    LaunchedEffect(audioPermission.status) {
        if (!audioPermission.status.isGranted) {
            showPermissionDialog = true
        }
    }
    
    // Load recommendations automatically when screen loads
    LaunchedEffect(Unit) {
        viewModel.loadRecommendations()
    }
    
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Header with back button and title
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                
                Spacer(modifier = Modifier.width(8.dp))
                
                Column {
                    Text(
                        text = "Your AI Companion",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Share what's on your mind",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                
                Spacer(modifier = Modifier.weight(1f))
                
                // Companion avatar
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(GradientStart, GradientEnd)
                            ),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "AI Companion",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
        
        // Main content area
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // AI Recommendations section (always at top)
            item {
                AnimatedVisibility(
                    visible = uiState.recommendation != null && uiState.showRecommendation,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    uiState.recommendation?.let { recommendation ->
                        RecommendationCard(
                            recommendation = recommendation,
                            onDismiss = { viewModel.dismissRecommendation() },
                            onItemClick = { item ->
                                // Could integrate with shopping lists or context
                                viewModel.saveContext("Interested in: ${item.name} - ${item.reason}")
                            }
                        )
                    }
                }
            }
            
            // Loading recommendation indicator
            item {
                AnimatedVisibility(
                    visible = uiState.isLoadingRecommendation,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    ModernCard(
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "🧠 Loading your personalized recommendations...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            
            // Welcome message or context history
            if (uiState.contextHistory.isEmpty()) {
                item {
                    CompanionWelcomeContentCard(
                        onQuickAdd = viewModel::quickAddContext
                    )
                }
            } else {
                items(uiState.contextHistory) { context ->
                    ContextCard(
                        context = context,
                        onDelete = { viewModel.deleteContext(context.id) }
                    )
                }
            }
            
            // Quick suggestions at the bottom
            item {
                QuickSuggestionsSection(
                    onSuggestionClick = viewModel::quickAddContext,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
        
        // Voice input section
        CompanionVoiceInput(
            isListening = uiState.isListening,
            isProcessing = uiState.isProcessing,
            currentText = uiState.currentSpeechText,
            onStartListening = {
                if (audioPermission.status.isGranted) {
                    viewModel.startListening()
                } else {
                    audioPermission.launchPermissionRequest()
                }
            },
            onStopListening = viewModel::stopListening,
            errorMessage = uiState.errorMessage,
            onClearError = viewModel::clearError
        )
    }
    
    // Permission dialog
    if (showPermissionDialog && !audioPermission.status.isGranted) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("Microphone Permission") },
            text = { 
                Text("To share context with your AI companion through voice, we need access to your microphone. This helps create a more personal, conversational experience.")
            },
            confirmButton = {
                TextButton(onClick = {
                    audioPermission.launchPermissionRequest()
                    showPermissionDialog = false
                }) {
                    Text("Grant Permission")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionDialog = false }) {
                    Text("Not Now")
                }
            }
        )
    }
}

/**
 * Welcome content when no context exists yet
 */
@Composable
private fun CompanionWelcomeContent(
    onQuickAdd: (ContextSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Welcome illustration
        Box(
            modifier = Modifier
                .size(120.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f)
                        )
                    ),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.RecordVoiceOver,
                contentDescription = "Voice companion",
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        
        Spacer(modifier = Modifier.height(32.dp))
        
        Text(
            text = "Welcome to your AI Companion!",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Share what's happening in your life. Whether it's travel plans, lifestyle changes, or just thoughts on your mind - I'm here to listen and remember.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.2
        )
        
        Spacer(modifier = Modifier.height(32.dp))
        
        Text(
            text = "Try these to get started:",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        // Quick suggestion chips
        QuickSuggestionsSection(onSuggestionClick = onQuickAdd)
    }
}

/**
 * Welcome content as a card for the lazy column
 */
@Composable
private fun CompanionWelcomeContentCard(
    onQuickAdd: (ContextSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    ModernCard(
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Welcome illustration
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f)
                            )
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = "Voice companion",
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "Welcome to your AI Companion!",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = "Share what's happening in your life. I'm here to listen and provide personalized recommendations!",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Voice input section at the bottom
 */
@Composable
private fun CompanionVoiceInput(
    isListening: Boolean,
    isProcessing: Boolean,
    currentText: String,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    errorMessage: String?,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Current speech text
            AnimatedVisibility(
                visible = currentText.isNotBlank(),
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                ModernCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Text(
                        text = currentText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            
            // Error message
            AnimatedVisibility(
                visible = errorMessage != null,
                enter = fadeIn() + slideInVertically(),
                exit = fadeOut() + slideOutVertically()
            ) {
                errorMessage?.let {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onClearError) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear error",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            
            // Voice button
            CompanionVoiceButton(
                isListening = isListening,
                isProcessing = isProcessing,
                onClick = if (isListening) onStopListening else onStartListening
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Status text
            Text(
                text = when {
                    isListening -> "Listening... tap to stop"
                    isProcessing -> "Processing your message..."
                    currentText.isNotBlank() -> "Context saved!"
                    else -> "Tap to share what's on your mind"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Animated voice button with pulsing effect
 */
@Composable
private fun CompanionVoiceButton(
    isListening: Boolean,
    isProcessing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice button")
    
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.1f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse scale"
    )
    
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = if (isListening) 0.7f else 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow alpha"
    )
    
    Box(
        modifier = modifier.size(80.dp),
        contentAlignment = Alignment.Center
    ) {
        // Glow effect
        Box(
            modifier = Modifier
                .size(80.dp * pulseScale)
                .background(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = glowAlpha),
                    shape = CircleShape
                )
        )
        
        // Main button
        FloatingActionButton(
            onClick = onClick,
            modifier = Modifier.size(64.dp),
            containerColor = if (isListening) MaterialTheme.colorScheme.error 
                          else MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            AnimatedContent(
                targetState = when {
                    isProcessing -> Icons.Default.Sync
                    isListening -> Icons.Default.MicOff
                    else -> Icons.Default.Mic
                },
                transitionSpec = {
                    fadeIn() togetherWith fadeOut()
                },
                label = "button icon"
            ) { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = when {
                        isProcessing -> "Processing"
                        isListening -> "Stop recording"
                        else -> "Start recording"
                    },
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

/**
 * Quick suggestion chips for common context
 */
@Composable
private fun QuickSuggestionsSection(
    onSuggestionClick: (ContextSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "Quick context",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            items(CommonContextSuggestions.suggestions.take(6)) { suggestion ->
                SuggestionChip(
                    onClick = { onSuggestionClick(suggestion) },
                    label = { 
                        Text(
                            text = suggestion.text,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                )
            }
        }
    }
}

/**
 * Individual context card in the history
 */
@Composable
private fun ContextCard(
    context: FreeContext,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryColor = getCategoryColor(context.category)
    val sentimentIcon = getSentimentIcon(context.sentiment)
    
    ModernCard(
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Header with category and timestamp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Category badge
                    Surface(
                        color = categoryColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = context.category.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = categoryColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    
                    // Sentiment icon
                    Icon(
                        imageVector = sentimentIcon,
                        contentDescription = "Sentiment: ${context.sentiment.name}",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    // Voice indicator
                    if (context.isFromSpeech) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = "From voice",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                
                // Timestamp and delete
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatContextTime(context.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Delete context",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Context content
            Text(
                text = context.content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.3
            )
            
            // Tags
            if (context.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(context.tags) { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Helper functions
private fun getCategoryColor(category: ContextCategory): Color = when (category) {
    ContextCategory.TRAVEL -> Color(0xFF4CAF50) // Green
    ContextCategory.LIFESTYLE -> Color(0xFF2196F3) // Blue  
    ContextCategory.WORK -> Color(0xFF607D8B) // Blue Grey
    ContextCategory.FINANCES -> Color(0xFFFFC107) // Amber
    ContextCategory.SHOPPING -> Color(0xFF9C27B0) // Purple
    ContextCategory.EVENTS -> Color(0xFFE91E63) // Pink
    ContextCategory.RELATIONSHIPS -> Color(0xFFFF5722) // Deep Orange
    ContextCategory.GOALS -> Color(0xFF00BCD4) // Cyan
    ContextCategory.HEALTH -> Color(0xFF8BC34A) // Light Green
    ContextCategory.FOOD -> Color(0xFFFF9800) // Orange
    ContextCategory.GENERAL -> Color(0xFF9E9E9E) // Grey
}

private fun getSentimentIcon(sentiment: ContextSentiment): ImageVector = when (sentiment) {
    ContextSentiment.VERY_POSITIVE -> Icons.Default.SentimentVerySatisfied
    ContextSentiment.POSITIVE -> Icons.Default.SentimentSatisfied
    ContextSentiment.NEUTRAL -> Icons.Default.SentimentNeutral
    ContextSentiment.NEGATIVE -> Icons.Default.SentimentDissatisfied
    ContextSentiment.VERY_NEGATIVE -> Icons.Default.SentimentVeryDissatisfied
}

private fun formatContextTime(timestamp: Long): String {
    val dateTime = LocalDateTime.ofInstant(
        java.time.Instant.ofEpochMilli(timestamp),
        java.time.ZoneId.systemDefault()
    )
    val now = LocalDateTime.now()
    
    return when {
        dateTime.toLocalDate() == now.toLocalDate() -> dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
        dateTime.toLocalDate() == now.toLocalDate().minusDays(1) -> "Yesterday"
        dateTime.year == now.year -> dateTime.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> dateTime.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    }
}