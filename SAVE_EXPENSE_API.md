# Save Expense API Integration

## Overview
Added integration with the backend `/api/Invoice/save-expense` endpoint to save expenses to the server when users create expenses from invoice uploads.

## Changes Made

### 1. Data Models (Models.kt)
Added new serializable data classes:

```kotlin
@Serializable
data class SaveExpenseRequest(
    val groupId: String,
    val userId: String,
    val blobSasUrl: String,
    val webhookUrl: String? = null
)

@Serializable
data class SaveExpenseResponse(
    val success: Boolean,
    val expenseId: String? = null,
    val message: String? = null
)
```

### 2. InvoiceService Interface
Added new method to the interface:
```kotlin
suspend fun saveExpense(
    groupId: String,
    userId: String,
    blobSasUrl: String,
    webhookUrl: String? = null
): Result<SaveExpenseResponse>
```

### 3. InvoiceServiceImpl Implementation
- Comprehensive HTTP error handling (400, 401, 403, 404, 5xx)
- JSON serialization of request/response
- Detailed logging for debugging
- Network error handling with appropriate error messages

### 4. MockInvoiceService Implementation  
- Mock implementation for development/testing
- Simulates network delay (1 second)
- Returns success response with mock expense ID

### 5. InvoiceUploadScreen Integration
Updated `createExpenseFromInvoice()` method to:
- Call the new `/api/Invoice/save-expense` endpoint
- Handle success/failure responses
- Fallback to local repository save if backend fails
- Maintain existing functionality for offline usage

## API Integration Details

**Endpoint:** `POST /api/Invoice/save-expense`

**Request Format:**
```json
{
  "groupId": "string",
  "userId": "string", 
  "blobSasUrl": "string",
  "webhookUrl": "string" // optional
}
```

**Response Format:**
```json
{
  "success": boolean,
  "expenseId": "string", // optional
  "message": "string" // optional
}
```

## Error Handling
- **400**: Invalid expense data - malformed request
- **401/403**: Authentication/authorization failures  
- **404**: Group or user not found
- **5xx**: Server errors - temporary issues
- **Network errors**: Connection problems

All errors fallback to saving in local repository to ensure no data loss.

## Usage Flow
1. User uploads invoice → extraction completes
2. `createExpenseFromInvoice()` creates expense object
3. Calls `saveExpense()` API with group ID, user ID, and blob URL
4. On success: saves to local repository
5. On failure: still saves to local repository as fallback
6. User sees expense created regardless of backend status

## Testing
- Mock service provides realistic testing without backend dependency
- Real service integrates with actual backend API
- Graceful degradation ensures functionality during network issues

This implementation provides reliable expense saving with backend integration while maintaining offline capability.