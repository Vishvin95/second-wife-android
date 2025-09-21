package com.example.secondwife.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.data.UserExpenseSummaryResponse
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.ui.components.*
import com.example.secondwife.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class HomeUiState(
    val isLoading: Boolean = false,
    val userSummary: UserExpenseSummaryResponse? = null,
    val errorMessage: String? = null
)

class HomeViewModel(
    private val invoiceService: InvoiceService = ServiceLocator.invoiceService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    
    fun loadUserSummary(userId: Int) {
        if (_uiState.value.isLoading) return // Prevent multiple concurrent calls
        
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        
        viewModelScope.launch {
            try {
                val result = invoiceService.getUserSummary(userId)
                result.fold(
                    onSuccess = { summary ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            userSummary = summary,
                            errorMessage = null
                        )
                    },
                    onFailure = { exception ->
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            userSummary = null,
                            errorMessage = exception.message ?: "Failed to load user summary"
                        )
                    }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    userSummary = null,
                    errorMessage = e.message ?: "An unexpected error occurred"
                )
            }
        }
    }
    
    fun retry(userId: Int) {
        loadUserSummary(userId)
    }
}

@Composable
fun HomeScreen(
    userId: String, 
    onViewGroups: () -> Unit, 
    onCreateGroup: () -> Unit,
    onOpenCompanion: () -> Unit
) {
    val scrollState = rememberScrollState()
    var isVisible by remember { mutableStateOf(false) }
    
    // ViewModel for handling user summary data
    val viewModel: HomeViewModel = viewModel(
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return HomeViewModel(ServiceLocator.invoiceService) as T
            }
        }
    )
    
    val uiState by viewModel.uiState.collectAsState()
    
    // Load user summary when screen is first displayed
    LaunchedEffect(userId) {
        isVisible = true
        // Convert userId string to int, defaulting to 1 if conversion fails
        val userIdInt = userId.toIntOrNull() ?: 1
        viewModel.loadUserSummary(userIdInt)
    }
    
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            // Header section with gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(GradientStart, GradientEnd)
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Spacer(modifier = Modifier.height(40.dp))
                    
                    AnimatedVisibility(
                        visible = isVisible,
                        enter = slideInVertically() + fadeIn()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Welcome Back!",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Your AI companion for life essentials",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
            
            // Main content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Quick stats section
                AnimatedVisibility(
                    visible = isVisible,
                    enter = slideInVertically() + fadeIn()
                ) {
                    QuickStatsCard(
                        uiState = uiState,
                        onRetry = { 
                            val userIdInt = userId.toIntOrNull() ?: 1
                            viewModel.retry(userIdInt) 
                        }
                    )
                }
                
                // Actions section
                Text(
                    text = "What can I help with today?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                AnimatedVisibility(
                    visible = isVisible,
                    enter = slideInVertically() + fadeIn()
                ) {
                    ActionCard(
                        title = "My Life Groups",
                        subtitle = "Organize your expenses with friends & family",
                        icon = Icons.Default.Groups,
                        onClick = onViewGroups
                    )
                }
                
                AnimatedVisibility(
                    visible = isVisible,
                    enter = slideInVertically() + fadeIn()
                ) {
                    ActionCard(
                        title = "Create New Group",
                        subtitle = "Start a new shared expense group",
                        icon = Icons.Default.GroupAdd,
                        onClick = onCreateGroup,
                        iconBackgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
        
        // Floating AI Companion Button
        CompanionFloatingButton(
            onClick = onOpenCompanion,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        )
    }
}

/**
 * Floating AI Companion button with subtle pulsing animation
 * This creates an inviting, always-accessible entry point to the companion feature
 */
@Composable
private fun CompanionFloatingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "companion button")
    
    // Gentle pulsing animation to make it feel alive
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse scale"
    )
    
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow alpha"
    )
    
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        // Glow effect background
        Box(
            modifier = Modifier
                .size(72.dp * pulseScale)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GradientStart.copy(alpha = glowAlpha),
                            GradientStart.copy(alpha = 0f)
                        )
                    ),
                    shape = CircleShape
                )
        )
        
        // Main companion button
        FloatingActionButton(
            onClick = onClick,
            modifier = Modifier
                .size(64.dp)
                .scale(pulseScale),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 6.dp,
                pressedElevation = 12.dp
            )
        ) {
            Box(
                contentAlignment = Alignment.Center
            ) {
                // Background sparkle effect
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier
                        .size(20.dp)
                        .offset(x = (-4).dp, y = (-4).dp),
                    tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)
                )
                
                // Main voice icon
                Icon(
                    imageVector = Icons.Default.RecordVoiceOver,
                    contentDescription = "AI Companion - Share what's on your mind",
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickStatsCard(
    uiState: HomeUiState,
    onRetry: () -> Unit
) {
    ModernCard {
        Column {
            Text(
                text = "Quick Stats",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(12.dp))
            
            when {
                uiState.isLoading -> {
                    // Loading state
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                
                uiState.errorMessage != null -> {
                    // Error state
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Failed to load stats",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = onRetry) {
                            Text("Retry")
                        }
                    }
                }
                
                uiState.userSummary != null -> {
                    // Success state with API data
                    val summary = uiState.userSummary
                    val currencyFormatter = DecimalFormat("#,##0.00")
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = summary.groupCount.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Groups",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${summary.currency} ${currencyFormatter.format(summary.totalExpenseAmount)}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Total Spent",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
                    
                    // Show last expense date if available
                    if (summary.lastExpenseDate.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Last expense: ${formatDate(summary.lastExpenseDate)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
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
                            text = "No data available",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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


