# Invoice Upload Error Fix - "Upload not found. The file may have expired"

## Problem Description
The invoice upload was failing with the error "Upload failed: Upload failed: Upload not found. The file may have expired." This error occurred when the `triggerExtraction` method received a 404 response from the backend API endpoint `/api/invoices/{uploadId}/extract`.

## Root Cause Analysis
The issue was a **timing problem** in the upload flow:

1. File gets uploaded to Azure Blob Storage via SAS URL
2. `triggerExtraction` is called immediately after blob upload completes  
3. Backend may not yet be aware that the blob upload completed (eventual consistency)
4. 404 error occurs because backend hasn't processed the upload notification yet

## Solutions Implemented

### 1. Added SAS URL Expiration Check
- Now validates `InvoiceUploadResponse.expiresAt` before starting blob upload
- Prevents attempts to upload with expired SAS URLs
- Provides clear error message if URL has expired

```kotlin
// Check if SAS URL is still valid
val currentTime = System.currentTimeMillis()
if (uploadResponse.expiresAt <= currentTime) {
    throw AzureUploadException("Upload URL has expired. Please try again.")
}
```

### 2. Implemented Retry Logic with Progressive Delays
- New `triggerExtractionWithRetry()` method with intelligent retry logic
- Progressive delays: 2s, 4s, 6s, 8s, 10s between attempts
- Handles 404 and 429 errors with retry, fails immediately on other errors
- Maximum 5 retry attempts with proper logging

```kotlin
private suspend fun triggerExtractionWithRetry(
    uploadId: String,
    maxRetries: Int = 5,
    initialDelay: Long = 2000L // Start with 2 second delay
)
```

### 3. Enhanced Error Handling and Logging
- Added comprehensive logging throughout the upload process
- Better error differentiation between network, timing, and server issues
- More informative error messages for debugging

### 4. Improved User Experience
- User-friendly error messages in both upload and camera capture flows
- Specific guidance for different error scenarios:
  - Expired sessions: "Please try uploading again"
  - Network issues: "Check your internet connection"
  - Service busy: "Please wait a moment and try again"
  - File access issues: "Please try selecting the file again"

## Files Modified

### InvoiceService.kt
- Added `triggerExtractionWithRetry()` method with retry logic
- Enhanced `triggerExtraction()` with better logging and error handling
- Added SAS URL expiration validation
- Improved exception handling throughout upload flow

### InvoiceUploadScreen.kt
- Enhanced error message handling in ViewModel
- Added user-friendly error descriptions for common scenarios

### CameraReceiptScreen.kt
- Applied same improved error handling for camera capture flow
- Consistent error messaging across both upload methods

## Benefits

### 1. Reliability Improvements
- **Timing Issues Resolved**: Progressive delays allow backend time to process blob uploads
- **Network Resilience**: Automatic retry for transient network errors
- **Validation**: SAS URL expiration prevents wasted upload attempts

### 2. Better User Experience
- **Clear Error Messages**: Users get specific, actionable error descriptions
- **Automatic Recovery**: Most timing issues resolve automatically with retries
- **Consistent Behavior**: Same error handling for both upload methods

### 3. Enhanced Debugging
- **Comprehensive Logging**: Detailed logs help identify and debug issues
- **Error Classification**: Different error types handled appropriately
- **Retry Visibility**: Progress tracking shows retry attempts

## Testing Recommendations

### 1. Timing Edge Cases
- Test upload with slow blob storage responses
- Simulate backend processing delays
- Verify retry logic handles various timing scenarios

### 2. Error Scenarios
- Test with expired SAS URLs
- Simulate network connectivity issues
- Verify user-friendly error messages display correctly

### 3. Performance Impact
- Verify retry delays don't significantly impact user experience
- Test with various file sizes and network conditions
- Monitor overall upload success rates

## Monitoring

The enhanced logging will help monitor:
- Upload success/failure rates
- Retry attempt patterns
- Common error types and frequencies
- Backend processing timing characteristics

This fix should resolve the "Upload not found" error while providing a more robust and user-friendly upload experience.