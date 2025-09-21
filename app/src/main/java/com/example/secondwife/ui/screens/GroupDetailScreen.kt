package com.example.secondwife.ui.screens

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.data.GroupSummaryResponse
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.feature.addexpense.AddExpenseViewModel
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.ui.components.ActionCard
import com.example.secondwife.ui.components.ButtonVariant
import com.example.secondwife.ui.components.GradientBackground
import com.example.secondwife.ui.components.LoadingState
import com.example.secondwife.ui.components.ModernButton
import com.example.secondwife.ui.components.ModernCard
import com.example.secondwife.ui.components.RecommendationCard
import com.example.secondwife.ui.components.AIRecommendationDialog
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class GroupDetailUiState(
    val isLoading: Boolean = false,
    val groupSummary: GroupSummaryResponse? = null,
    val errorMessage: String? = null
)

class GroupDetailViewModel(
    private val invoiceService: InvoiceService = ServiceLocator.invoiceService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(GroupDetailUiState())
    val uiState: StateFlow<GroupDetailUiState> = _uiState.asStateFlow()
    
    fun loadGroupSummary(groupId: Int) {
        if (_uiState.value.isLoading) return // Prevent multiple concurrent calls
        
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        
        viewModelScope.launch {
            try {
                val result = invoiceService.getGroupSummary(groupId)
                result.fold(
                    onSuccess = { summary ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            groupSummary = summary,
                            errorMessage = null
                        )
                    },
                    onFailure = { exception ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            groupSummary = null,
                            errorMessage = exception.message ?: "Failed to load group summary"
                        )
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    groupSummary = null,
                    errorMessage = e.message ?: "An unexpected error occurred"
                )
            }
        }
    }
    
    fun retry(groupId: Int) {
        loadGroupSummary(groupId)
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun GroupDetailScreen(
    groupId: Int,
    groupName: String,
    onManual: () -> Unit,
    onInvoiceUpload: () -> Unit = {},
    onCameraCapture: () -> Unit = {},
    onVoiceExpense: () -> Unit = {},
    onAddMember: () -> Unit = {}
) {
    val context = LocalContext.current
    
    // Remember the toast callback to avoid composable invocation issues
    val showToast = remember { { message: String ->
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    } }
    
    // ViewModel for handling expense operations
    val vm: AddExpenseViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return AddExpenseViewModel(
                repo = ServiceLocator.expenseRepository,
                docService = ServiceLocator.documentIntelligence,
                asr = ServiceLocator.transcriptionService,
                recommendationService = ServiceLocator.recommendationService
            ) as T
        }
    })
    
    // ViewModel for handling group summary
    val groupViewModel: GroupDetailViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return GroupDetailViewModel(ServiceLocator.invoiceService) as T
        }
    })
    
    val groupUiState by groupViewModel.uiState.collectAsState()
    
    // Load group summary when screen is first displayed
    LaunchedEffect(groupId) {
        groupViewModel.loadGroupSummary(groupId)
    }
    
    // Permission states
    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    val audioPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    val storagePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberPermissionState(Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        rememberPermissionState(Manifest.permission.READ_EXTERNAL_STORAGE)
    }



    // Navigate to invoice upload screen
    fun navigateToInvoiceUpload() {
        onInvoiceUpload()
    }
    
    // Navigate to camera receipt screen
    fun navigateToCameraCapture() {
        onCameraCapture()
    }
    
    // Voice recording function
    fun startVoiceRecording() {
        if (!audioPermission.status.isGranted) {
            audioPermission.launchPermissionRequest()
            return
        }
        vm.onAudioRecorded("mic://live")
        vm.startLiveTranscription()
        Toast.makeText(context, "Voice recording started...", Toast.LENGTH_SHORT).show()
    }
    val state by vm.state.collectAsState()
    val scrollState = rememberScrollState()
    
    GradientBackground(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            // Header section
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Group icon
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = androidx.compose.ui.graphics.Color.White
                    )
                }
                
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color.White
                )
                
                // Group Summary Stats Card
                AnimatedVisibility(
                    visible = true,
                    enter = slideInVertically() + fadeIn()
                ) {
                    GroupSummaryCard(
                        uiState = groupUiState,
                        onRetry = { groupViewModel.retry(groupId) }
                    )
                }
                
                Spacer(modifier = Modifier.height(8.dp))
                
                Text(
                    text = "How would you like to track this expense?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f)
                )
            }
            
            // Content area with cards
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Quick actions section
                Text(
                    text = "Quick Actions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                
                // Camera capture card
                ActionCard(
                    title = "Capture Receipt",
                    subtitle = "Take a photo of your receipt",
                    icon = Icons.Default.CameraAlt,
                    onClick = { navigateToCameraCapture() },
                    iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
                    iconTint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                
                // File upload card
                ActionCard(
                    title = "Upload Invoice",
                    subtitle = "Upload PDF or image invoice",
                    icon = Icons.Default.Upload,
                    onClick = { navigateToInvoiceUpload() },
                    iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconTint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                
                // Voice expense card
                ActionCard(
                    title = "Voice Expense",
                    subtitle = "Speak to add expense details",
                    icon = Icons.Default.RecordVoiceOver,
                    onClick = { onVoiceExpense() },
                    iconBackgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                    iconTint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                
                // Manual entry card (moved up with quick actions)
                ActionCard(
                    title = "Add Manually",
                    subtitle = "Enter expense details by hand",
                    icon = Icons.Default.Edit,
                    onClick = onManual,
                    iconBackgroundColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                Spacer(modifier = Modifier.height(8.dp))
                
                // Group Management section
                Text(
                    text = "Group Management",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                
                // Add member card
                ActionCard(
                    title = "Add Member",
                    subtitle = "Invite someone to join this group",
                    icon = Icons.Default.PersonAdd,
                    onClick = onAddMember,
                    iconBackgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                // Show voice transcript if available
                AnimatedVisibility(
                    visible = state.liveTranscript.isNotEmpty(),
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    ModernCard(
                        backgroundColor = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column {
                            Text(
                                text = "Voice Transcript",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = state.liveTranscript,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            ModernButton(
                                text = "Accept Voice Note",
                                onClick = { vm.acceptVoiceTranscript(groupId = groupName, purchaserUserId = "demo-user") },
                                variant = ButtonVariant.Success,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                
                // Show processing state
                AnimatedVisibility(
                    visible = state.imagePath != null && state.expense == null && !state.isSaving,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    ModernCard {
                        LoadingState(message = "Processing your document...")
                    }
                }
                
                // Show processed expense
                AnimatedVisibility(
                    visible = state.expense != null,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    state.expense?.let { expense ->
                        ModernCard(
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column {
                                Text(
                                    text = "Expense Detected",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Total: $${expense.total}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                expense.category?.let { category ->
                                    Text(
                                        text = "Category: $category",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (expense.items.isNotEmpty()) {
                                    Text(
                                        text = "Items: ${expense.items.joinToString(", ") { it.name ?: "Unknown" }}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                ModernButton(
                                    text = if (state.isSaving) "Saving..." else "Save Expense",
                                    onClick = { vm.saveExpense(groupId = groupName, purchaserUserId = "demo-user") },
                                    isLoading = state.isSaving,
                                    variant = ButtonVariant.Success,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                
                // Show AI Recommendations after expense is saved
                AnimatedVisibility(
                    visible = state.recommendation != null && state.showRecommendation,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    state.recommendation?.let { recommendation ->
                        RecommendationCard(
                            recommendation = recommendation,
                            onDismiss = { vm.dismissRecommendation() },
                            onItemClick = { item ->
                                // Handle item click - could navigate to add item manually  
                                showToast("Add ${item.name} to shopping list")
                            }
                        )
                    }
                }
                
                // Show error state
                AnimatedVisibility(
                    visible = state.errorMessage != null,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    state.errorMessage?.let { error ->
                        ModernCard(
                            backgroundColor = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Column {
                                Text(
                                    text = "Error: $error",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                ModernButton(
                                    text = "Dismiss",
                                    onClick = { vm.clearError() },
                                    variant = ButtonVariant.Secondary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                
                // Loading recommendation indicator
                AnimatedVisibility(
                    visible = state.isLoadingRecommendation,
                    enter = fadeIn(),
                    exit = fadeOut()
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
                                text = "🧠 AI is analyzing your spending patterns...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                
                // Extra spacing at bottom
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
private fun GroupSummaryCard(
    uiState: GroupDetailUiState,
    onRetry: () -> Unit
) {
    ModernCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.95f)
    ) {
        when {
            uiState.isLoading -> {
                // Loading state
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Loading group stats...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }
            
            uiState.errorMessage != null -> {
                // Error state
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text(
                        text = "Failed to load group stats",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onRetry) {
                        Text("Retry")
                    }
                }
            }
            
            uiState.groupSummary != null -> {
                // Success state with API data
                val summary = uiState.groupSummary
                val currencyFormatter = DecimalFormat("#,##0.00")
                
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Group Summary",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    // Stats row
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Total expenses
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${summary.currency} ${currencyFormatter.format(summary.totalExpenses)}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Total Spent",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        // Member count
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = summary.memberCount.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Members",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        // Expense count
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = summary.totalExpenseCount.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "Expenses",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    // Additional info row
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Average expense
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${summary.currency} ${currencyFormatter.format(summary.averageExpenseAmount)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Avg/Expense",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        // Recent activity
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = summary.expenseFrequency.expensesLast7Days.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Last 7 Days",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        // Most frequent vendor
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = summary.mostFrequentVendor?.take(10) ?: "N/A",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Top Vendor",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    
                    // Show last expense date if available
                    if (!summary.lastExpenseDate.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Last expense: ${formatDate(summary.lastExpenseDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            
            else -> {
                // Fallback state (shouldn't happen)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No group data available",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun formatDate(dateString: String): String {
    return try {
        val dateTime = LocalDateTime.parse(dateString, DateTimeFormatter.ISO_DATE_TIME)
        dateTime.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
    } catch (e: DateTimeParseException) {
        try {
            // Try parsing as just date
            val date = java.time.LocalDate.parse(dateString)
            date.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
        } catch (e2: DateTimeParseException) {
            // If all parsing fails, return the original string
            dateString
        }
    }
}


