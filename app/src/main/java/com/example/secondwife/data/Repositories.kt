package com.example.secondwife.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

interface GroupRepository {
    val groups: StateFlow<List<Group>>
    suspend fun createGroup(name: String, ownerUserId: Int): Group
    suspend fun loadGroups(userId: Int): Result<List<GroupInfo>>
    suspend fun createGroupWithAPI(name: String, description: String, adminUserId: Int): Result<CreateGroupResponse>
    suspend fun addUserToGroup(groupId: Int, userId: Int): Result<AddUserToGroupResponse>
}

interface ExpenseRepository {
    val expenses: StateFlow<List<Expense>>
    suspend fun addExpense(expense: Expense): Expense
    suspend fun getExpenses(groupId: String): Result<List<Expense>>
}

class InMemoryGroupRepository : GroupRepository {
    private val internal = MutableStateFlow<List<Group>>(emptyList())
    override val groups: StateFlow<List<Group>> = internal

    override suspend fun createGroup(name: String, ownerUserId: Int): Group {
        delay(200)
        val g = Group(
            id = (1..999999).random(), // Generate random ID for mock
            name = name,
            ownerUserId = ownerUserId,
            memberUserIds = listOf(ownerUserId)
        )
        internal.update { it + g }
        return g
    }
    
    override suspend fun loadGroups(userId: Int): Result<List<GroupInfo>> {
        // This is just for backward compatibility - not used in new API flow
        return Result.success(emptyList())
    }
    
    override suspend fun createGroupWithAPI(name: String, description: String, adminUserId: Int): Result<CreateGroupResponse> {
        // This is just for backward compatibility - not used in new API flow
        return Result.success(CreateGroupResponse(
            success = true,
            message = "Group created (in-memory)",
            groupId = 1
        ))
    }
    
    override suspend fun addUserToGroup(groupId: Int, userId: Int): Result<AddUserToGroupResponse> {
        // Mock implementation - just return success
        return Result.success(AddUserToGroupResponse(
            success = true,
            message = "User added to group (in-memory)"
        ))
    }
}

// New API-based GroupRepository
class ApiGroupRepository(
    private val groupService: com.example.secondwife.services.GroupService
) : GroupRepository {
    private val internal = MutableStateFlow<List<Group>>(emptyList())
    override val groups: StateFlow<List<Group>> = internal

    // Helper function to convert GroupInfo to Group for backward compatibility
    private fun GroupInfo.toGroup(): Group {
        return Group(
            id = this.id,
            name = this.name,
            description = this.description,
            ownerUserId = this.admin.id,
            memberUserIds = this.members.map { it.id }
        )
    }

    // Store the detailed group info for access by UI
    private val _groupInfoList = MutableStateFlow<List<GroupInfo>>(emptyList())
    val groupInfoList: StateFlow<List<GroupInfo>> = _groupInfoList

    // Load groups from API and update both StateFlows
    suspend fun refreshGroups(userId: Int) {
        loadGroups(userId).fold(
            onSuccess = { groupInfoList ->
                _groupInfoList.value = groupInfoList
                val legacyGroups = groupInfoList.map { it.toGroup() }
                internal.value = legacyGroups
            },
            onFailure = {
                // Keep existing groups on error, or set empty list if first load
                // Error handling could be improved here
            }
        )
    }

    override suspend fun createGroup(name: String, ownerUserId: Int): Group {
        // Legacy method - convert to new API call
        val result = createGroupWithAPI(name, "", ownerUserId)
        return result.fold(
            onSuccess = { response ->
                val newGroup = Group(
                    id = response.groupId ?: (1..999999).random(),
                    name = name,
                    ownerUserId = ownerUserId,
                    memberUserIds = listOf(ownerUserId)
                )
                // Update the internal list
                internal.update { it + newGroup }
                newGroup
            },
            onFailure = {
                // Fallback to in-memory creation on failure
                val fallbackGroup = Group(
                    id = (1..999999).random(),
                    name = name,
                    ownerUserId = ownerUserId,
                    memberUserIds = listOf(ownerUserId)
                )
                internal.update { it + fallbackGroup }
                fallbackGroup
            }
        )
    }
    
    override suspend fun loadGroups(userId: Int): Result<List<GroupInfo>> {
        return groupService.getGroups(userId).map { response ->
            response.groups
        }
    }
    
    override suspend fun createGroupWithAPI(name: String, description: String, adminUserId: Int): Result<CreateGroupResponse> {
        val request = CreateGroupRequest(
            name = name,
            description = description,
            adminUserId = adminUserId
        )
        return groupService.createGroup(request)
    }
    
    override suspend fun addUserToGroup(groupId: Int, userId: Int): Result<AddUserToGroupResponse> {
        val request = AddUserToGroupRequest(
            groupId = groupId,
            userId = userId
        )
        return groupService.addUserToGroup(request)
    }
}

class InMemoryExpenseRepository : ExpenseRepository {
    private val internal = MutableStateFlow<List<Expense>>(emptyList())
    override val expenses: StateFlow<List<Expense>> = internal

    override suspend fun addExpense(expense: Expense): Expense {
        delay(200)
        internal.update { it + expense }
        return expense
    }
    
    override suspend fun getExpenses(groupId: String): Result<List<Expense>> {
        delay(100)
        val filteredExpenses = internal.value.filter { it.groupId == groupId }
        return Result.success(filteredExpenses)
    }
}


