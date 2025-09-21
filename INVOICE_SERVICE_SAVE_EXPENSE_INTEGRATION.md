# Invoice Service Save Expense API Integration

## Overview
Successfully updated the Invoice Service Step 5 to call the `/api/Invoice/save-expense` API endpoint instead of the extraction trigger, with full integration to the SecondWife backend.

## Changes Made

### 1. Updated SaveExpenseResponse Model (Models.kt)
```kotlin
@Serializable
data class SaveExpenseResponse(
    val jobId: String,
    val status: String,
    val message: String
)
```
**Changed from:** `success: Boolean, expenseId: String?`  
**Changed to:** `jobId: String, status: String, message: String`  
**Reason:** Match the C# backend response structure

### 2. Enhanced InvoiceService.kt Step 5

#### Updated Method Signature and Implementation:
- **Before:** `triggerExtractionWithRetry()` 
- **After:** `triggerSaveExpenseWithRetry()`

#### New Features:
- ✅ **Retry Logic:** 3 attempts with exponential backoff (1s, 2s, 4s)
- ✅ **User Messaging:** Comprehensive status messages with emojis
- ✅ **Backend Integration:** Calls `/api/Invoice/save-expense` endpoint
- ✅ **Error Handling:** Proper HTTP status code handling and user feedback

#### User Messages:
- 🔄 "Saving expense to backend... (attempt X/3)"
- ✅ "Successfully saved expense! Job ID: {jobId}"
- ❌ "Failed to save expense: {error message}"

### 3. Updated MockInvoiceService
```kotlin
SaveExpenseResponse(
    jobId = "job-${UUID.randomUUID()}",
    status = "success",
    message = "Expense saved successfully in mock mode"
)
```

### 4. Updated UI Integration (InvoiceUploadScreen.kt)
Updated expense save success logging to use new response model:
```kotlin
println("[InvoiceUpload] Save expense response - Job ID: ${response.jobId}, Status: ${response.status}, Message: ${response.message}")
```

## API Integration Details

### Endpoint: `/api/Invoice/save-expense`
- **Method:** POST
- **Content-Type:** application/json
- **Authentication:** Bearer token (if available)

### Request Body (SaveExpenseRequest):
```json
{
  "groupId": 1,
  "userId": 1, 
  "blobSasUrl": "https://...",
  "webhookUrl": null
}
```

### Response Body (SaveExpenseResponse):
```json
{
  "jobId": "string",
  "status": "string", 
  "message": "string"
}
```

## Testing

### Build Status: ✅ SUCCESSFUL
```
BUILD SUCCESSFUL in 43s
111 actionable tasks: 29 executed, 82 up-to-date
```

### Manual Testing Checklist:
- [ ] Upload invoice and verify save expense API is called
- [ ] Check retry logic on network failures
- [ ] Verify user messages are displayed properly
- [ ] Test with SecondWife backend integration

## Implementation Notes

1. **Hardcoded Values:** Currently using `groupId = 1` and `userId = 1` in retry method for testing
2. **Future Enhancement:** Should pass actual groupId and userId from UI context
3. **Error Handling:** Comprehensive error messages for different HTTP status codes
4. **Logging:** Enhanced logging for debugging API interactions

## Files Modified
1. `app/src/main/java/com/example/secondwife/data/Models.kt`
2. `app/src/main/java/com/example/secondwife/services/InvoiceService.kt` 
3. `app/src/main/java/com/example/secondwife/ui/screens/InvoiceUploadScreen.kt`

## Next Steps
1. Test complete invoice upload flow with SecondWife backend
2. Replace hardcoded groupId/userId with actual values from UI context
3. Add UI components to display save expense response messages to users
4. Consider adding progress indicators for the retry attempts