package com.example.secondwife.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsScreen(onGroupClick: (Int) -> Unit, onCreateGroup: () -> Unit = {}) {
    val groups by ServiceLocator.groupRepository.groups.collectAsState()
    val query = remember { mutableStateOf("") }
    
    // Get detailed group info if using API repository
    val repository = ServiceLocator.groupRepository
    val groupInfoList by if (repository is com.example.secondwife.data.ApiGroupRepository) {
        repository.groupInfoList.collectAsState()
    } else {
        remember { mutableStateOf(emptyList<com.example.secondwife.data.GroupInfo>()) }
    }
    
    // Load groups when the screen is first displayed
    LaunchedEffect(Unit) {
        if (repository is com.example.secondwife.data.ApiGroupRepository) {
            // For now, use a hardcoded userId. In a real app, get this from auth context
            repository.refreshGroups(userId = 1)
        }
    }
    
    val filteredGroups = groups.filter { 
        it.name.contains(query.value, ignoreCase = true) 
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
                        imageVector = Icons.Default.Face,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                }
                
                Text(
                    text = "My Groups",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = "Manage and view your expense groups",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }

            // Search and create section
            ModernCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Search field
                    OutlinedTextField(
                        value = query.value,
                        onValueChange = { query.value = it },
                        label = { Text("Search groups") },
                        placeholder = { Text("Type to search...") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            focusedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null
                            )
                        }
                    )
                    
                    // Create group button
                    ModernButton(
                        text = "Create New Group",
                        onClick = onCreateGroup,
                        modifier = Modifier.fillMaxWidth(),
                        variant = ButtonVariant.Primary
                    )
                }
            }

            // Groups list or empty state
            if (groups.isEmpty()) {
                // Empty state
                ModernCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EmptyState(
                        title = "No Groups Yet",
                        subtitle = "Create your first group to start tracking shared expenses with friends and family.",
                        icon = Icons.Default.Face
                    )
                }
            } else {
                // Groups list
                ModernCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Your Groups",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            
                            if (query.value.isNotEmpty()) {
                                Text(
                                    text = "${filteredGroups.size} of ${groups.size}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        
                        if (filteredGroups.isEmpty() && query.value.isNotEmpty()) {
                            // No search results
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Text(
                                    text = "No groups found",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Try a different search term",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            // Groups list
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredGroups) { group ->
                                    // Find the corresponding GroupInfo for additional details
                                    val groupInfo = groupInfoList.find { 
                                        it.id == group.id 
                                    }
                                    GroupCard(
                                        group = group,
                                        groupInfo = groupInfo,
                                        onClick = { onGroupClick(group.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun GroupCard(
    group: com.example.secondwife.data.Group,
    groupInfo: com.example.secondwife.data.GroupInfo?,
    onClick: () -> Unit
) {
    // Create subtitle with admin and member info if available
    val subtitle = if (groupInfo != null) {
        val adminName = groupInfo.admin?.displayName ?: "Unknown Admin"
        val memberCount = groupInfo.members?.size ?: 0
        "Admin: $adminName • $memberCount members"
    } else {
        "Tap to view details and add expenses"
    }
    
    ActionCard(
        title = group.name,
        subtitle = subtitle,
        icon = Icons.Default.Face,
        onClick = onClick,
        iconBackgroundColor = MaterialTheme.colorScheme.primaryContainer,
        iconTint = MaterialTheme.colorScheme.onPrimaryContainer
    )
}


