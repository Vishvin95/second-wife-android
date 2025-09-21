package com.example.secondwife.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.ui.components.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMemberToGroupScreen(
    groupId: String,
    groupName: String,
    onMemberAdded: () -> Unit,
    onBack: () -> Unit
) {
    val userId = remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var userIdError by remember { mutableStateOf("") }
    var successMessage by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }

    // Form validation
    fun validateForm(): Boolean {
        var isValid = true
        
        if (userId.value.isBlank()) {
            userIdError = "User ID is required"
            isValid = false
        } else if (userId.value.toIntOrNull() == null) {
            userIdError = "User ID must be a valid number"
            isValid = false
        } else {
            userIdError = ""
        }
        
        return isValid
    }

    // Add member function
    fun addMember() {
        if (validateForm()) {
            isLoading = true
            successMessage = ""
            errorMessage = ""
            
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repository = ServiceLocator.groupRepository
                    val groupIdInt = groupId.toIntOrNull()
                    
                    if (groupIdInt == null) {
                        CoroutineScope(Dispatchers.Main).launch {
                            isLoading = false
                            errorMessage = "Invalid group ID: '$groupId'. Expected a numeric ID."
                        }
                        return@launch
                    }
                    
                    val result = repository.addUserToGroup(
                        groupId = groupIdInt,
                        userId = userId.value.toInt()
                    )
                    
                    CoroutineScope(Dispatchers.Main).launch {
                        isLoading = false
                        result.fold(
                            onSuccess = { response ->
                                if (response.success) {
                                    successMessage = response.message.ifEmpty { "Member added successfully!" }
                                    userId.value = ""
                                    
                                    // Refresh groups if using API repository
                                    if (repository is com.example.secondwife.data.ApiGroupRepository) {
                                        CoroutineScope(Dispatchers.IO).launch {
                                            repository.refreshGroups(userId = 1) // TODO: Use actual current user ID
                                        }
                                    }
                                } else {
                                    errorMessage = response.message.ifEmpty { "Failed to add member" }
                                }
                            },
                            onFailure = { exception ->
                                errorMessage = "Error: ${exception.message ?: "Failed to add member"}"
                            }
                        )
                    }
                } catch (e: Exception) {
                    CoroutineScope(Dispatchers.Main).launch {
                        isLoading = false
                        errorMessage = "Error: ${e.message ?: "Failed to add member"}"
                    }
                }
            }
        }
    }

    GradientBackground(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Header section
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                }
                
                Text(
                    text = "Add Member",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = "Add a new member to \"$groupName\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }

            // Form card
            ModernCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                Text(
                    text = "Member Information",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )                    // User ID field
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = userId.value,
                            onValueChange = { 
                                userId.value = it
                                if (userIdError.isNotEmpty()) userIdError = ""
                                if (successMessage.isNotEmpty()) successMessage = ""
                                if (errorMessage.isNotEmpty()) errorMessage = ""
                            },
                            label = { Text("User ID") },
                            placeholder = { Text("Enter the user's ID number") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            isError = userIdError.isNotEmpty(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            singleLine = true
                        )
                        
                        AnimatedVisibility(
                            visible = userIdError.isNotEmpty(),
                            enter = slideInVertically() + fadeIn(),
                            exit = slideOutVertically() + fadeOut()
                        ) {
                            Text(
                                text = userIdError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                    
                    // Info text
                    Text(
                        text = "Note: You need to know the exact User ID of the person you want to add to this group. Ask them for their User ID from the app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // Success message
            AnimatedVisibility(
                visible = successMessage.isNotEmpty(),
                enter = slideInVertically() + fadeIn(),
                exit = slideOutVertically() + fadeOut()
            ) {
                ModernCard(
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = successMessage,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Error message
            AnimatedVisibility(
                visible = errorMessage.isNotEmpty(),
                enter = slideInVertically() + fadeIn(),
                exit = slideOutVertically() + fadeOut()
            ) {
                ModernCard(
                    backgroundColor = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Action buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModernButton(
                    text = "Add Member",
                    onClick = { addMember() },
                    modifier = Modifier.fillMaxWidth(),
                    isLoading = isLoading,
                    variant = ButtonVariant.Primary
                )
                
                ModernButton(
                    text = "Back to Group",
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ButtonVariant.Secondary
                )
            }
        }
    }
}