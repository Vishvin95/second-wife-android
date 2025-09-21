package com.example.secondwife.data

import kotlinx.serialization.Serializable

@Serializable
data class User(
    val id: String,
    val email: String,
    val displayName: String,
    val currency: String = "USD" // Default currency
)

@Serializable
data class UserInfo(
    val id: Int,
    val username: String = "",
    val email: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val currency: String = "USD" // Default currency
)

@Serializable
data class Group(
    val id: Int,
    val name: String,
    val description: String? = null,
    val ownerUserId: Int,
    val memberUserIds: List<Int>
)

@Serializable
data class ExpenseItem(
    val name: String?,
    val quantity: Int?,
    val unitPrice: Double?
)

@Serializable
data class Expense(
    val id: String,
    val groupId: String,
    val purchaserUserId: String,
    val dateEpochMs: Long,
    val currency: String,
    val items: List<ExpenseItem>,
    val total: Double,
    val category: String? = null,
    val merchant: String? = null,
    val receiptImageUrl: String? = null,
    val voiceNoteUrl: String? = null,
    val invoiceData: InvoiceData? = null
)

// Invoice-related data models
@Serializable
data class InvoiceData(
    val invoiceNumber: String? = null,
    val invoiceDate: String? = null,
    val vendorName: String? = null,
    val vendorAddress: String? = null,
    val subtotal: Double? = null,
    val taxAmount: Double? = null,
    val totalAmount: Double,
    val currency: String? = null,
    val lineItems: List<InvoiceLineItem>,
    val extractionConfidence: Double? = null,
    val extractionTimestamp: Long = System.currentTimeMillis()
)

@Serializable
data class InvoiceLineItem(
    val description: String,
    val quantity: Double? = null,
    val unitPrice: Double? = null,
    val amount: Double? = null,
    val taxRate: Double? = null
)

@Serializable
data class InvoiceUploadRequest(
    val fileName: String,
    val fileSize: Long,
    val contentType: String,
    val checksum: String? = null
)

@Serializable
data class InvoiceUploadResponse(
    val uploadId: String,
    val sasUrl: String,
    val expiresAt: Long
)

@Serializable
data class InvoiceExtractionStatus(
    val uploadId: String,
    val status: ExtractionStatus,
    val progress: Int = 0,
    val invoiceData: InvoiceData? = null,
    val errorMessage: String? = null,
    val createdAt: Long,
    val completedAt: Long? = null
)

enum class ExtractionStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED
}

@Serializable
data class SaveExpenseRequest(
    val groupId: Int,
    val userId: Int,
    val blobSasUrl: String,
    val webhookUrl: String? = null
)

@Serializable
data class SaveExpenseResponse(
    val jobId: String,
    val status: String,
    val message: String
)

// Authentication-related data models
@Serializable
data class SignUpRequest(
    val username: String,
    val password: String,
    val email: String? = null,
    val displayName: String? = null,
    val currency: String = "USD" // Default currency
)

@Serializable
data class SignUpResponse(
    val success: Boolean,
    val userId: String? = null,
    val message: String? = null,
    val token: String? = null
)

@Serializable
data class CheckUsernameRequest(
    val username: String
)

@Serializable
data class CheckUsernameResponse(
    val isAvailable: Boolean,
    val message: String? = null
)

@Serializable
data class SignInRequest(
    val username: String,
    val password: String
)

@Serializable
data class SignInResponse(
    val success: Boolean,
    val message: String = "",
    val user: UserInfo? = null
)

// Group Management API Models
@Serializable
data class CreateGroupRequest(
    val name: String,
    val description: String = "",
    val adminUserId: Int
)

@Serializable
data class CreateGroupResponse(
    val success: Boolean,
    val message: String = "",
    val groupId: Int? = null
)

@Serializable
data class AddUserToGroupRequest(
    val groupId: Int,
    val userId: Int
)

@Serializable
data class AddUserToGroupResponse(
    val success: Boolean,
    val message: String = ""
)

@Serializable
data class GetGroupsResponse(
    val success: Boolean,
    val message: String = "",
    val groups: List<GroupInfo> = emptyList()
)

@Serializable
data class GroupInfo(
    val id: Int,
    val name: String = "",
    val description: String = "",
    val isAdmin: Boolean,
    val admin: AdminInfo,
    val members: List<GroupMemberInfo> = emptyList(),
    val createdAt: String // Using String for DateTime serialization
)

@Serializable
data class AdminInfo(
    val id: Int,
    val username: String = "",
    val displayName: String = ""
)

@Serializable
data class GroupMemberInfo(
    val id: Int,
    val username: String = "",
    val displayName: String = "",
    val joinedAt: String // Using String for DateTime serialization
)

// Manual Expense API Models
@Serializable
data class ManualExpenseRequest(
    val userId: Int,
    val groupId: Int,
    val vendorName: String = "", // merchant/vendor/place
    val itemName: String = "",
    val price: Double,
    val currency: String? = null, // Optional, defaults to USD
    val date: String? = null // Optional, defaults to today, format: "2024-01-15T10:30:00Z"
)

@Serializable
data class ManualExpenseResponse(
    val success: Boolean,
    val message: String = "",
    val expenseId: String? = null, // Format: {UserId}_{Date}
    val totalAmount: Double,
    val currency: String = "",
    val date: String // ISO date string
)

// Voice Expense API Models
@Serializable
data class VoiceExpenseRequest(
    val userId: Int,
    val groupId: Int,
    val speechText: String
)

@Serializable
data class VoiceExpenseResponse(
    val success: Boolean,
    val message: String = "",
    val expenseId: String? = null,
    val extractedData: ExtractedExpenseData? = null,
    val totalAmount: Double,
    val currency: String = "",
    val date: String // ISO date string
)

@Serializable
data class ExtractedExpenseData(
    val amount: Double,
    val item: String = "",
    val date: String? = null,
    val currency: String = "",
    val merchant: String? = null
)

// User Analytics API Models
@Serializable
data class UserExpenseSummaryResponse(
    val userId: Int,
    val username: String = "",
    val totalExpenseAmount: Double,
    val currency: String = "USD",
    val groupCount: Int,
    val totalExpenseCount: Int,
    val lastExpenseDate: String // ISO date string
)

@Serializable
data class GroupExpenseDetailsResponse(
    val groupId: Int,
    val groupName: String = "",
    val totalGroupExpenses: Double,
    val currency: String = "USD",
    val totalExpenseCount: Int,
    val userExpenses: List<UserExpenseInGroup> = emptyList(),
    val recentExpenses: List<ExpenseDetail> = emptyList()
)

@Serializable
data class UserExpenseInGroup(
    val userId: Int,
    val username: String = "",
    val displayName: String? = null,
    val totalAmount: Double,
    val currency: String = "USD",
    val expenseCount: Int,
    val lastExpenseDate: String? = null // ISO date string
)

@Serializable
data class ExpenseDetail(
    val expenseId: Int,
    val userId: Int,
    val username: String = "",
    val displayName: String? = null,
    val expenseDate: String, // ISO date string
    val vendorName: String? = null,
    val totalAmount: Double,
    val currency: String = "USD",
    val items: List<ExpenseItemDetail> = emptyList()
)

@Serializable
data class ExpenseItemDetail(
    val expenseItemId: Int,
    val description: String? = null,
    val amount: Double,
    val currency: String = "USD",
    val quantity: Double? = null
)

// Group Analytics API Models
@Serializable
data class GroupSummaryResponse(
    val groupId: Int,
    val groupName: String = "",
    val description: String = "",
    val adminUserId: Int,
    val adminUsername: String = "",
    val adminDisplayName: String? = null,
    val totalExpenses: Double,
    val currency: String = "USD",
    val totalExpenseCount: Int,
    val memberCount: Int,
    val createdAt: String, // ISO date string
    val lastExpenseDate: String? = null, // ISO date string
    val averageExpenseAmount: Double,
    val mostFrequentVendor: String? = null,
    val vendorCount: Int,
    val expenseFrequency: ExpenseFrequency = ExpenseFrequency(),
    val members: List<GroupMemberSummary> = emptyList()
)

@Serializable
data class GroupMemberSummary(
    val userId: Int,
    val username: String = "",
    val displayName: String? = null,
    val joinedAt: String, // ISO date string
    val isAdmin: Boolean
)

@Serializable
data class ExpenseFrequency(
    val expensesLast7Days: Int = 0,
    val expensesLast30Days: Int = 0,
    val averageExpensesPerWeek: Double = 0.0,
    val averageExpensesPerMonth: Double = 0.0
)

// Extension functions
fun Expense.getLocalDate(): java.time.LocalDate {
    return java.time.LocalDate.ofEpochDay(this.dateEpochMs / (24 * 60 * 60 * 1000))
}


