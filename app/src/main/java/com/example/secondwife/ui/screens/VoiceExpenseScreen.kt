package com.example.secondwife.ui.screens

import android.Manifest
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.data.*
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.services.*
import com.example.secondwife.ui.components.*
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI State for Voice Expense Screen
 */
data class VoiceExpenseUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val recognizedText: String = "",
    val confidence: Float = 0.0f,
    val errorMessage: String? = null,
    val isExtracting: Boolean = false,
    val extractedExpense: VoiceExpenseResponse? = null,
    val extractionError: String? = null
)

/**
 * ViewModel for Voice Expense Screen
 */
class VoiceExpenseViewModel(
    private val speechService: SpeechRecognitionService = ServiceLocator.speechRecognitionService,
    private val invoiceService: InvoiceService = ServiceLocator.invoiceService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(VoiceExpenseUiState())
    val uiState: StateFlow<VoiceExpenseUiState> = _uiState.asStateFlow()
    
    private var currentSpeechFlow: kotlinx.coroutines.Job? = null
    
    fun startListening() {
        if (_uiState.value.isListening) {
            stopListening()
            return
        }
        
        clearError()
        
        currentSpeechFlow = viewModelScope.launch {
            try {
                speechService.startListening(
                    SpeechConfig(
                        partialResults = true,
                        continuousListening = false,
                        timeoutMs = 10000L
                    )
                ).collect { state ->
                    when (state) {
                        is SpeechRecognitionState.Idle -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = false,
                                recognizedText = ""
                            )
                        }
                        is SpeechRecognitionState.Listening -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = true,
                                isProcessing = false,
                                recognizedText = ""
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
                                recognizedText = state.text
                            )
                        }
                        is SpeechRecognitionState.Result -> {
                            _uiState.value = _uiState.value.copy(
                                isListening = false,
                                isProcessing = false,
                                recognizedText = state.text,
                                confidence = state.confidence
                            )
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
    
    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null, extractionError = null)
    }
    
    fun saveExpense(groupId: Int, userId: Int, speechText: String) {
        if (speechText.isBlank()) {
            _uiState.value = _uiState.value.copy(
                extractionError = "No speech text to process"
            )
            return
        }
        
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(
                    isExtracting = true,
                    extractionError = null
                )
                
                val result = invoiceService.createVoiceExpense(
                    userId = userId,
                    groupId = groupId,
                    speechText = speechText
                )
                
                result.fold(
                    onSuccess = { response ->
                        _uiState.value = _uiState.value.copy(
                            isExtracting = false,
                            extractedExpense = response
                        )
                    },
                    onFailure = { exception ->
                        _uiState.value = _uiState.value.copy(
                            isExtracting = false,
                            extractionError = exception.message ?: "Failed to create expense"
                        )
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isExtracting = false,
                    extractionError = "Network error: ${e.message}"
                )
            }
        }
    }
    
    fun reset() {
        _uiState.value = VoiceExpenseUiState()
        stopListening()
    }
}

/**
 * Voice Expense Screen Composable
 */
@OptIn(ExperimentalPermissionsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun VoiceExpenseScreen(
    groupId: Int,
    purchaserUserId: Int,
    onExpenseCreated: (VoiceExpenseResponse) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val audioPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    
    val viewModel: VoiceExpenseViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return VoiceExpenseViewModel() as T
            }
        }
    )
    
    val uiState by viewModel.uiState.collectAsState()
    
    // Handle successful expense creation
    LaunchedEffect(uiState.extractedExpense) {
        uiState.extractedExpense?.let { expense ->
            onExpenseCreated(expense)
        }
    }
    
    GradientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                
                Text(
                    text = "Voice Expense",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                // Placeholder for symmetry
                Spacer(modifier = Modifier.width(48.dp))
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // Main content based on state
            when {
                uiState.extractedExpense != null -> {
                    // Show extracted expense details
                    ExpenseResultCard(
                        expense = uiState.extractedExpense!!,
                        onOk = onBack
                    )
                }
                uiState.recognizedText.isNotBlank() -> {
                    // Show recognized text with action buttons
                    RecognizedTextCard(
                        text = uiState.recognizedText,
                        confidence = uiState.confidence,
                        isExtracting = uiState.isExtracting,
                        extractionError = uiState.extractionError,
                        onTryAgain = { viewModel.reset() },
                        onSaveExpense = { 
                            viewModel.saveExpense(groupId, purchaserUserId, uiState.recognizedText)
                        }
                    )
                }
                else -> {
                    // Show voice recording interface
                    VoiceRecordingInterface(
                        isListening = uiState.isListening,
                        isProcessing = uiState.isProcessing,
                        errorMessage = uiState.errorMessage,
                        audioPermission = audioPermission,
                        onStartListening = { viewModel.startListening() },
                        onStopListening = { viewModel.stopListening() },
                        onClearError = { viewModel.clearError() }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun VoiceRecordingInterface(
    isListening: Boolean,
    isProcessing: Boolean,
    errorMessage: String?,
    audioPermission: PermissionState,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onClearError: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Instruction text
        Text(
            text = when {
                isListening -> "Listening... Speak about your expense"
                isProcessing -> "Processing your speech..."
                else -> "Tap the microphone and describe your expense"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        
        Spacer(modifier = Modifier.height(48.dp))
        
        // Voice recording button
        VoiceRecordingButton(
            isListening = isListening,
            isProcessing = isProcessing,
            audioPermission = audioPermission,
            onStartListening = onStartListening,
            onStopListening = onStopListening
        )
        
        Spacer(modifier = Modifier.height(32.dp))
        
        // Examples
        ModernCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Examples:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                val examples = listOf(
                    "I spent 25 dollars on lunch at McDonald's",
                    "Bought groceries for forty-five dollars",
                    "Paid fifteen bucks for coffee at Starbucks"
                )
                
                examples.forEach { example ->
                    Text(
                        text = "• $example",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
        
        // Error message
        errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(16.dp))
            
            ModernCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                backgroundColor = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = "Error",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    
                    Spacer(modifier = Modifier.width(8.dp))
                    
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    
                    IconButton(onClick = onClearError) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear Error",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun VoiceRecordingButton(
    isListening: Boolean,
    isProcessing: Boolean,
    audioPermission: PermissionState,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit
) {
    val animatedScale by animateFloatAsState(
        targetValue = if (isListening) 1.2f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "scale"
    )
    
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(120.dp)
    ) {
        // Pulse effect when listening
        if (isListening) {
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha * 0.3f)
                    )
            )
        }
        
        // Main button
        FloatingActionButton(
            onClick = {
                if (audioPermission.status.isGranted) {
                    if (isListening) {
                        onStopListening()
                    } else {
                        onStartListening()
                    }
                } else {
                    audioPermission.launchPermissionRequest()
                }
            },
            modifier = Modifier
                .size(80.dp)
                .scale(animatedScale),
            containerColor = when {
                isProcessing -> MaterialTheme.colorScheme.secondary
                isListening -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.primary
            }
        ) {
            when {
                isProcessing -> {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                }
                isListening -> {
                    Icon(
                        Icons.Default.MicOff,
                        contentDescription = "Stop Recording",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                else -> {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = "Start Recording",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecognizedTextCard(
    text: String,
    confidence: Float,
    isExtracting: Boolean,
    extractionError: String?,
    onTryAgain: () -> Unit,
    onSaveExpense: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Recognized text card
        ModernCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Default.RecordVoiceOver,
                        contentDescription = "Speech",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    
                    Spacer(modifier = Modifier.width(8.dp))
                    
                    Text(
                        text = "You said:",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    Spacer(modifier = Modifier.weight(1f))
                    
                    // Confidence indicator
                    if (confidence > 0) {
                        Text(
                            text = "${(confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                confidence >= 0.8f -> Color(0xFF4CAF50)
                                confidence >= 0.6f -> Color(0xFFFF9800)
                                else -> Color(0xFFF44336)
                            }
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(12.dp)
                )
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Action buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            // Try Again button
            ModernButton(
                text = "Try Again",
                onClick = onTryAgain,
                variant = ButtonVariant.Secondary,
                icon = Icons.Default.Refresh,
                modifier = Modifier.weight(1f),
                enabled = !isExtracting
            )
            
            // Save Expense button
            ModernButton(
                text = if (isExtracting) "Processing..." else "Save Expense",
                onClick = onSaveExpense,
                variant = ButtonVariant.Primary,
                icon = Icons.Default.Save,
                modifier = Modifier.weight(1f),
                enabled = !isExtracting,
                isLoading = isExtracting
            )
        }
        
        // Extraction error
        extractionError?.let { error ->
            Spacer(modifier = Modifier.height(16.dp))
            
            ModernCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                backgroundColor = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = "Error",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    
                    Spacer(modifier = Modifier.width(8.dp))
                    
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpenseResultCard(
    expense: VoiceExpenseResponse,
    onOk: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Success animation or icon
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = "Success",
            tint = Color(0xFF4CAF50),
            modifier = Modifier.size(64.dp)
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Text(
            text = "Expense Created Successfully!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Expense details card
        ModernCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = "Expense Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Amount
                ExpenseDetailRow(
                    label = "Amount",
                    value = "${expense.currency} ${expense.totalAmount}",
                    icon = Icons.Default.AttachMoney
                )
                
                // Item (if available)
                expense.extractedData?.item?.let { item ->
                    ExpenseDetailRow(
                        label = "Item",
                        value = item,
                        icon = Icons.Default.ShoppingCart
                    )
                }
                
                // Merchant (if available)
                expense.extractedData?.merchant?.let { merchant ->
                    ExpenseDetailRow(
                        label = "Merchant",
                        value = merchant,
                        icon = Icons.Default.Store
                    )
                }
                
                // Date
                ExpenseDetailRow(
                    label = "Date",
                    value = expense.date.substringBefore('T'), // Show just the date part
                    icon = Icons.Default.CalendarToday
                )
                
                // Expense ID (if available)
                expense.expenseId?.let { id ->
                    ExpenseDetailRow(
                        label = "ID",
                        value = id,
                        icon = Icons.Default.Receipt
                    )
                }
            }
        }
        
        Spacer(modifier = Modifier.height(32.dp))
        
        // OK button
        ModernButton(
            text = "OK",
            onClick = onOk,
            variant = ButtonVariant.Primary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun ExpenseDetailRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        
        Spacer(modifier = Modifier.width(12.dp))
        
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier.width(80.dp)
        )
        
        Spacer(modifier = Modifier.width(8.dp))
        
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}