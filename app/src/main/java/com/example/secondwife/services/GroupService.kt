package com.example.secondwife.services

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.example.secondwife.data.*
import java.util.concurrent.TimeUnit

interface GroupService {
    suspend fun createGroup(request: CreateGroupRequest): Result<CreateGroupResponse>
    suspend fun getGroups(userId: Int): Result<GetGroupsResponse>
    suspend fun addUserToGroup(request: AddUserToGroupRequest): Result<AddUserToGroupResponse>
}

class GroupServiceImpl(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            println("[GroupService] HTTP Request: ${request.method} ${request.url}")
            println("[GroupService] HTTP Headers: ${request.headers}")
            val response = chain.proceed(request)
            println("[GroupService] HTTP Response: ${response.code} ${response.message}")
            response
        }
        .build(),
    private val json: Json = Json { 
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : GroupService {
    
    private val baseUrl = "https://secondwife-g9hkamd5bkdxdsgk.centralus-01.azurewebsites.net"
    
    override suspend fun createGroup(request: CreateGroupRequest): Result<CreateGroupResponse> {
        return withContext(Dispatchers.IO) {
            try {
                println("[GroupService] Creating group: ${request.name}")
                println("[GroupService] Admin user ID: ${request.adminUserId}")
                
                val requestBody = json.encodeToString(CreateGroupRequest.serializer(), request)
                println("[GroupService] Request body: $requestBody")
                
                val fullUrl = "$baseUrl/api/Group/create-group"
                println("[GroupService] Full URL: $fullUrl")
                
                val httpRequest = Request.Builder()
                    .url(fullUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Content-Type", "application/json")
                    .build()
                
                println("[GroupService] Making HTTP request...")
                val response = httpClient.newCall(httpRequest).execute()
                val responseBody = response.body?.string() ?: ""
                
                println("[GroupService] Create group response code: ${response.code}")
                println("[GroupService] Create group response headers: ${response.headers}")
                println("[GroupService] Create group response body: $responseBody")
                
                if (response.isSuccessful) {
                    try {
                        val createGroupResponse = json.decodeFromString<CreateGroupResponse>(responseBody)
                        println("[GroupService] Group creation successful: ${createGroupResponse.success}")
                        println("[GroupService] Group ID: ${createGroupResponse.groupId}")
                        Result.success(createGroupResponse)
                    } catch (jsonException: Exception) {
                        println("[GroupService] JSON parsing failed: ${jsonException.message}")
                        println("[GroupService] Raw response body was: '$responseBody'")
                        Result.failure(Exception("Invalid response format from server. Expected JSON but got: ${responseBody.take(100)}"))
                    }
                } else {
                    val errorMessage = when (response.code) {
                        400 -> "Invalid group data. Please check your input."
                        401 -> "Unauthorized. Please sign in again."
                        409 -> "Group with this name already exists."
                        500 -> "Server error. Please try again later."
                        else -> "Group creation failed: HTTP ${response.code} - $responseBody"
                    }
                    println("[GroupService] Group creation failed: $errorMessage")
                    Result.failure(Exception(errorMessage))
                }
            } catch (e: Exception) {
                println("[GroupService] Create group exception: ${e.message}")
                println("[GroupService] Exception type: ${e.javaClass.simpleName}")
                e.printStackTrace()
                
                val userFriendlyMessage = when {
                    e is java.net.SocketTimeoutException -> "Request timed out. Please check your internet connection and try again."
                    e is java.net.UnknownHostException -> "Cannot connect to server. Please check your internet connection."
                    e is java.net.ConnectException -> "Connection refused. The server may be down."
                    e is javax.net.ssl.SSLException -> "SSL connection error. Please try again."
                    e.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please check your internet connection and try again."
                    e.message?.contains("network", ignoreCase = true) == true -> "Network error. Please check your internet connection."
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true -> "Cannot connect to server. Please check your internet connection."
                    e.message?.contains("JSON", ignoreCase = true) == true -> "Server returned invalid data format."
                    e.message.isNullOrBlank() -> "Group creation failed due to unknown error. Please try again."
                    else -> "Group creation failed: ${e.message}"
                }
                Result.failure(Exception(userFriendlyMessage))
            }
        }
    }
    
    override suspend fun getGroups(userId: Int): Result<GetGroupsResponse> {
        return withContext(Dispatchers.IO) {
            try {
                println("[GroupService] Getting groups for user ID: $userId")
                
                val fullUrl = "$baseUrl/api/Group/get-groups/$userId"
                println("[GroupService] Full URL: $fullUrl")
                
                val httpRequest = Request.Builder()
                    .url(fullUrl)
                    .get()
                    .addHeader("Content-Type", "application/json")
                    .build()
                
                println("[GroupService] Making HTTP request...")
                val response = httpClient.newCall(httpRequest).execute()
                val responseBody = response.body?.string() ?: ""
                
                println("[GroupService] Get groups response code: ${response.code}")
                println("[GroupService] Get groups response headers: ${response.headers}")
                println("[GroupService] Get groups response body: $responseBody")
                
                if (response.isSuccessful) {
                    try {
                        val getGroupsResponse = json.decodeFromString<GetGroupsResponse>(responseBody)
                        println("[GroupService] Get groups successful: ${getGroupsResponse.success}")
                        println("[GroupService] Number of groups: ${getGroupsResponse.groups.size}")
                        Result.success(getGroupsResponse)
                    } catch (jsonException: Exception) {
                        println("[GroupService] JSON parsing failed: ${jsonException.message}")
                        println("[GroupService] Raw response body was: '$responseBody'")
                        Result.failure(Exception("Invalid response format from server. Expected JSON but got: ${responseBody.take(100)}"))
                    }
                } else {
                    val errorMessage = when (response.code) {
                        400 -> "Invalid user ID."
                        401 -> "Unauthorized. Please sign in again."
                        404 -> "User not found or no groups available."
                        500 -> "Server error. Please try again later."
                        else -> "Get groups failed: HTTP ${response.code} - $responseBody"
                    }
                    println("[GroupService] Get groups failed: $errorMessage")
                    Result.failure(Exception(errorMessage))
                }
            } catch (e: Exception) {
                println("[GroupService] Get groups exception: ${e.message}")
                println("[GroupService] Exception type: ${e.javaClass.simpleName}")
                e.printStackTrace()
                
                val userFriendlyMessage = when {
                    e is java.net.SocketTimeoutException -> "Request timed out. Please check your internet connection and try again."
                    e is java.net.UnknownHostException -> "Cannot connect to server. Please check your internet connection."
                    e is java.net.ConnectException -> "Connection refused. The server may be down."
                    e is javax.net.ssl.SSLException -> "SSL connection error. Please try again."
                    e.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please check your internet connection and try again."
                    e.message?.contains("network", ignoreCase = true) == true -> "Network error. Please check your internet connection."
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true -> "Cannot connect to server. Please check your internet connection."
                    e.message?.contains("JSON", ignoreCase = true) == true -> "Server returned invalid data format."
                    e.message.isNullOrBlank() -> "Get groups failed due to unknown error. Please try again."
                    else -> "Get groups failed: ${e.message}"
                }
                Result.failure(Exception(userFriendlyMessage))
            }
        }
    }
    
    override suspend fun addUserToGroup(request: AddUserToGroupRequest): Result<AddUserToGroupResponse> {
        return withContext(Dispatchers.IO) {
            try {
                println("[GroupService] Adding user ${request.userId} to group ${request.groupId}")
                
                val requestBody = json.encodeToString(AddUserToGroupRequest.serializer(), request)
                println("[GroupService] Request body: $requestBody")
                
                val fullUrl = "$baseUrl/api/Group/add-user-to-group"
                println("[GroupService] Full URL: $fullUrl")
                
                val httpRequest = Request.Builder()
                    .url(fullUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Content-Type", "application/json")
                    .build()
                
                println("[GroupService] Making HTTP request...")
                val response = httpClient.newCall(httpRequest).execute()
                val responseBody = response.body?.string() ?: ""
                
                println("[GroupService] Add user response code: ${response.code}")
                println("[GroupService] Add user response headers: ${response.headers}")
                println("[GroupService] Add user response body: $responseBody")
                
                if (response.isSuccessful) {
                    try {
                        val addUserResponse = json.decodeFromString<AddUserToGroupResponse>(responseBody)
                        println("[GroupService] Add user successful: ${addUserResponse.success}")
                        Result.success(addUserResponse)
                    } catch (jsonException: Exception) {
                        println("[GroupService] JSON parsing failed: ${jsonException.message}")
                        println("[GroupService] Raw response body was: '$responseBody'")
                        Result.failure(Exception("Invalid response format from server. Expected JSON but got: ${responseBody.take(100)}"))
                    }
                } else {
                    val errorMessage = when (response.code) {
                        400 -> "Invalid request. Please check group ID and user ID."
                        401 -> "Unauthorized. Only group admin can add users."
                        404 -> "Group or user not found."
                        409 -> "User is already a member of this group."
                        500 -> "Server error. Please try again later."
                        else -> "Add user failed: HTTP ${response.code} - $responseBody"
                    }
                    println("[GroupService] Add user failed: $errorMessage")
                    Result.failure(Exception(errorMessage))
                }
            } catch (e: Exception) {
                println("[GroupService] Add user exception: ${e.message}")
                println("[GroupService] Exception type: ${e.javaClass.simpleName}")
                e.printStackTrace()
                
                val userFriendlyMessage = when {
                    e is java.net.SocketTimeoutException -> "Request timed out. Please check your internet connection and try again."
                    e is java.net.UnknownHostException -> "Cannot connect to server. Please check your internet connection."
                    e is java.net.ConnectException -> "Connection refused. The server may be down."
                    e is javax.net.ssl.SSLException -> "SSL connection error. Please try again."
                    e.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please check your internet connection and try again."
                    e.message?.contains("network", ignoreCase = true) == true -> "Network error. Please check your internet connection."
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true -> "Cannot connect to server. Please check your internet connection."
                    e.message?.contains("JSON", ignoreCase = true) == true -> "Server returned invalid data format."
                    e.message.isNullOrBlank() -> "Add user failed due to unknown error. Please try again."
                    else -> "Add user failed: ${e.message}"
                }
                Result.failure(Exception(userFriendlyMessage))
            }
        }
    }
}

class MockGroupService : GroupService {
    private val groups = mutableListOf<GroupInfo>()
    private var nextGroupId = 1
    
    override suspend fun createGroup(request: CreateGroupRequest): Result<CreateGroupResponse> {
        kotlinx.coroutines.delay(1000) // Simulate network delay
        
        println("[MockGroupService] Creating group: ${request.name}")
        
        val groupId = nextGroupId++
        val newGroup = GroupInfo(
            id = groupId,
            name = request.name,
            description = request.description,
            isAdmin = true,
            admin = AdminInfo(
                id = request.adminUserId,
                username = "user${request.adminUserId}",
                displayName = "User ${request.adminUserId}"
            ),
            members = emptyList(),
            createdAt = java.time.Instant.now().toString()
        )
        
        groups.add(newGroup)
        
        return Result.success(CreateGroupResponse(
            success = true,
            message = "Group created successfully",
            groupId = groupId
        ))
    }
    
    override suspend fun getGroups(userId: Int): Result<GetGroupsResponse> {
        kotlinx.coroutines.delay(800) // Simulate network delay
        
        println("[MockGroupService] Getting groups for user: $userId")
        
        // Filter groups where user is admin or member
        val userGroups = groups.filter { group ->
            group.admin.id == userId || group.members.any { it.id == userId }
        }
        
        return Result.success(GetGroupsResponse(
            success = true,
            message = "Groups retrieved successfully",
            groups = userGroups
        ))
    }
    
    override suspend fun addUserToGroup(request: AddUserToGroupRequest): Result<AddUserToGroupResponse> {
        kotlinx.coroutines.delay(600) // Simulate network delay
        
        println("[MockGroupService] Adding user ${request.userId} to group ${request.groupId}")
        
        return Result.success(AddUserToGroupResponse(
            success = true,
            message = "User added to group successfully"
        ))
    }
}