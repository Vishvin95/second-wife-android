package com.example.secondwife.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.ArrowBack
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
fun CreateGroupScreen(onCreated: () -> Unit, ownerUserId: Int) {
    val name = remember { mutableStateOf("") }
    val description = remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf("") }
    var descriptionError by remember { mutableStateOf("") }

    // Form validation
    fun validateForm(): Boolean {
        var isValid = true
        
        if (name.value.isBlank()) {
            nameError = "Group name is required"
            isValid = false
        } else if (name.value.length < 2) {
            nameError = "Group name must be at least 2 characters"
            isValid = false
        } else {
            nameError = ""
        }
        
        if (description.value.isBlank()) {
            descriptionError = "Description is required"
            isValid = false
        } else if (description.value.length < 5) {
            descriptionError = "Description must be at least 5 characters"
            isValid = false
        } else {
            descriptionError = ""
        }
        
        return isValid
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
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                }
                
                Text(
                    text = "Create New Group",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = "Set up a new expense group to track shared costs",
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
                        text = "Group Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    // Group name field
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = name.value,
                            onValueChange = { 
                                name.value = it
                                if (nameError.isNotEmpty()) nameError = ""
                            },
                            label = { Text("Group Name") },
                            placeholder = { Text("Enter group name") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            isError = nameError.isNotEmpty(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            singleLine = true
                        )
                        
                        AnimatedVisibility(
                            visible = nameError.isNotEmpty(),
                            enter = slideInVertically() + fadeIn(),
                            exit = slideOutVertically() + fadeOut()
                        ) {
                            Text(
                                text = nameError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                    
                    // Description field
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = description.value,
                            onValueChange = { 
                                description.value = it
                                if (descriptionError.isNotEmpty()) descriptionError = ""
                            },
                            label = { Text("Description") },
                            placeholder = { Text("Describe what this group is for") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            isError = descriptionError.isNotEmpty(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            minLines = 2,
                            maxLines = 4
                        )
                        
                        AnimatedVisibility(
                            visible = descriptionError.isNotEmpty(),
                            enter = slideInVertically() + fadeIn(),
                            exit = slideOutVertically() + fadeOut()
                        ) {
                            Text(
                                text = descriptionError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Action buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModernButton(
                    text = "Create Group",
                    onClick = {
                        if (validateForm()) {
                            isLoading = true
                            CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    val repository = ServiceLocator.groupRepository
                                    if (repository is com.example.secondwife.data.ApiGroupRepository) {
                                        // Use the new API method with proper parameters
                                        val result = repository.createGroupWithAPI(
                                            name = name.value,
                                            description = description.value,
                                            adminUserId = ownerUserId
                                        )
                                        result.fold(
                                            onSuccess = {
                                                // Refresh groups list to include the new group
                                                repository.refreshGroups(ownerUserId)
                                                CoroutineScope(Dispatchers.Main).launch {
                                                    onCreated()
                                                }
                                            },
                                            onFailure = {
                                                CoroutineScope(Dispatchers.Main).launch {
                                                    isLoading = false
                                                    // Could add error handling here
                                                }
                                            }
                                        )
                                    } else {
                                        // Fallback to legacy method for mock repository
                                        repository.createGroup(name.value, ownerUserId)
                                        CoroutineScope(Dispatchers.Main).launch {
                                            onCreated()
                                        }
                                    }
                                } catch (e: Exception) {
                                    CoroutineScope(Dispatchers.Main).launch {
                                        isLoading = false
                                        // Could add error handling here
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    isLoading = isLoading,
                    variant = ButtonVariant.Primary
                )
            }
        }
    }
}


