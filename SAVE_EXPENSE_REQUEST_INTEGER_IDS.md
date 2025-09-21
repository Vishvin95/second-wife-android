# SaveExpenseRequest Model Update & Context Parameter Integration

## Overview
Updated the `SaveExpenseRequest` model and invoice service to use integer IDs matching the C# backend structure, and integrated group/user context parameters throughout the upload flow.

## Changes Made

### 1. Updated SaveExpenseRequest Model (Models.kt)
```kotlin
@Serializable
data class SaveExpenseRequest(
    val groupId: Int,        // Changed from String
    val userId: Int,         // Changed from String  
    val blobSasUrl: String,
    val webhookUrl: String? = null
)
```
**Reason:** Match C# backend structure with integer IDs

### 2. Updated InvoiceService Interface & Implementation

#### Interface Changes:
```kotlin
suspend fun uploadInvoice(
    context: Context,
    fileUri: Uri,
    groupId: Int,      // NEW: Added groupId parameter
    userId: Int,       // NEW: Added userId parameter
    onProgress: (Int) -> Unit = {}
): Result<String>

suspend fun saveExpense(
    groupId: Int,      // Changed from String
    userId: Int,       // Changed from String
    blobSasUrl: String,
    webhookUrl: String? = null
): Result<SaveExpenseResponse>
```

#### Implementation Changes:
- Updated `triggerSaveExpenseWithRetry()` to accept `groupId: Int` and `userId: Int` parameters
- Removed hardcoded values ("1", "1") in favor of actual parameters from UI context
- Updated method calls to pass through the context parameters

### 3. Updated UI Components

#### InvoiceUploadScreen.kt:
```kotlin
// ViewModel method updated
fun uploadInvoice(uri: Uri, context: android.content.Context, groupId: Int, userId: Int)

// UI calls updated to convert string parameters to integers
viewModel.uploadInvoice(it, context, groupId.toInt(), purchaserUserId.toInt())

// Direct saveExpense calls updated
invoiceService.saveExpense(
    groupId = groupId.toInt(),
    userId = purchaserUserId.toInt(),
    blobSasUrl = expense.receiptImageUrl ?: "",
    webhookUrl = null
)
```

#### CameraReceiptScreen.kt:
```kotlin
// Updated processImage method to pass integer parameters
val result = invoiceService.uploadInvoice(
    context = context,
    fileUri = imageUri,
    groupId = groupId.toInt(),
    userId = purchaserUserId.toInt(),
    onProgress = { progress -> ... }
)
```

#### MockInvoiceService:
- Updated method signatures to match interface changes
- Updated parameter types from String to Int

### 4. Context Parameter Flow

**Complete Flow:**
1. **UI Screen receives:** `groupId: String`, `purchaserUserId: String` (from navigation)
2. **Convert to integers:** `groupId.toInt()`, `purchaserUserId.toInt()`
3. **Pass to ViewModel:** `uploadInvoice(uri, context, groupId.toInt(), userId.toInt())`
4. **ViewModel calls service:** `invoiceService.uploadInvoice(context, fileUri, groupId, userId, onProgress)`
5. **Service uploads blob:** Upload to Azure storage
6. **Service calls save expense:** `triggerSaveExpenseWithRetry(uploadId, sasUrl, groupId, userId)`
7. **Backend integration:** POST `/api/Invoice/save-expense` with integer IDs

## API Integration Details

### SaveExpenseRequest JSON Structure:
```json
{
  "groupId": 1,          // Integer (was string)
  "userId": 1,           // Integer (was string)
  "blobSasUrl": "https://...",
  "webhookUrl": null
}
```

### Context Parameter Sources:
- **groupId:** Comes from group navigation (converted from string route parameter)  
- **userId:** Comes from purchaser selection (converted from string user ID)

## Testing

### Build Status: ✅ SUCCESSFUL
```
BUILD SUCCESSFUL in 36s
111 actionable tasks: 28 executed, 83 up-to-date
```

### Verification Checklist:
- [x] SaveExpenseRequest uses integer IDs matching C# backend
- [x] uploadInvoice method accepts groupId and userId parameters
- [x] triggerSaveExpenseWithRetry uses actual context parameters (not hardcoded)
- [x] UI components pass converted integer values
- [x] MockInvoiceService updated to match interface
- [x] Project builds successfully without errors

## Benefits

1. **Backend Compatibility:** Integer IDs match C# model structure exactly
2. **Context Awareness:** Expense upload now knows which group and user initiated it
3. **No Hardcoding:** Removed hardcoded "1" values in favor of actual context
4. **Type Safety:** Proper integer typing throughout the flow
5. **API Consistency:** All service calls use the same ID format

## Next Steps

1. Test invoice upload flow with real group/user context
2. Verify backend API receives correct integer IDs
3. Test both file picker and camera capture workflows
4. Validate expense assignment to correct group and user