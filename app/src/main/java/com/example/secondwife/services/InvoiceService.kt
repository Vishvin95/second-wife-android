package com.example.secondwife.services

import android.content.Context
import android.net.Uri
import com.example.secondwife.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.azure.storage.blob.BlobClientBuilder
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.*

interface InvoiceService {
    suspend fun uploadInvoice(
        context: Context,
        fileUri: Uri,
        groupId: Int,
        userId: Int,
        onProgress: (Int) -> Unit = {}
    ): Result<SaveExpenseResponse>
    
    suspend fun getExtractionStatus(uploadId: String): Result<InvoiceExtractionStatus>
    
    fun monitorExtraction(uploadId: String): Flow<InvoiceExtractionStatus>
    
    suspend fun createExpenseFromInvoice(
        invoiceData: InvoiceData,
        groupId: Int,
        purchaserUserId: Int
    ): Expense
    
    suspend fun saveExpense(
        groupId: Int,
        userId: Int,
        blobSasUrl: String,
        webhookUrl: String? = null
    ): Result<SaveExpenseResponse>
    
    suspend fun createManualExpense(
        userId: Int,
        groupId: Int,
        vendorName: String,
        itemName: String,
        price: Double,
        currency: String? = null,
        date: String? = null
    ): Result<ManualExpenseResponse>
    
    suspend fun createVoiceExpense(
        userId: Int,
        groupId: Int,
        speechText: String
    ): Result<VoiceExpenseResponse>
    
    suspend fun getUserSummary(userId: Int): Result<UserExpenseSummaryResponse>
    
    suspend fun getGroupSummary(groupId: Int): Result<GroupSummaryResponse>
}

class InvoiceServiceImpl(
    private val baseUrl: String = "https://secondwife-g9hkamd5bkdxdsgk.centralus-01.azurewebsites.net",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()
) : InvoiceService {
    
    private val json = Json { ignoreUnknownKeys = true }
    
    override suspend fun uploadInvoice(
        context: Context,
        fileUri: Uri,
        groupId: Int,
        userId: Int,
        onProgress: (Int) -> Unit
    ): Result<SaveExpenseResponse> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            onProgress(5) // Starting
            println("[InvoiceService] Starting invoice upload process")
            
            // Step 1: Copy file to temporary location and get file info
            tempFile = copyUriToTempFile(context, fileUri)
            val fileName = getFileName(context, fileUri)
            val contentType = getContentType(context, fileUri)
            val checksum = calculateChecksum(tempFile)
            
            println("[InvoiceService] File prepared - name: $fileName, size: ${tempFile.length()}, type: $contentType")
            onProgress(15) // File prepared
            
            // Step 2: Request upload URL from backend with retry logic
            val uploadRequest = InvoiceUploadRequest(
                fileName = fileName,
                fileSize = tempFile.length(),
                contentType = contentType,
                checksum = checksum
            )
            
            val uploadResponse = requestUploadUrlWithRetry(uploadRequest)
            println("[InvoiceService] Upload URL obtained - uploadId: ${uploadResponse.uploadId}, expires: ${uploadResponse.expiresAt}")
            onProgress(25) // Upload URL obtained
            
            // Step 3: Check if SAS URL is still valid
            val currentTime = System.currentTimeMillis()
            if (uploadResponse.expiresAt <= currentTime) {
                println("[InvoiceService] SAS URL expired - current: $currentTime, expires: ${uploadResponse.expiresAt}")
                throw AzureUploadException("Upload URL has expired. Please try again.")
            }
            
            // Step 4: Upload file to Azure Blob Storage using SAS URL with progress tracking
            println("[InvoiceService] Starting blob upload to Azure Storage")
            uploadToBlobWithProgress(tempFile, uploadResponse.sasUrl, contentType, onProgress)
            println("[InvoiceService] Blob upload completed successfully")
            onProgress(85) // Upload completed
            
            // Step 5: Trigger save expense on backend with retry logic
            println("[InvoiceService] Starting save expense process")
            onProgress(90) // Starting save expense process
            
            val saveExpenseResponse = triggerSaveExpenseWithRetry(uploadResponse.uploadId, uploadResponse.sasUrl, groupId, userId)
            
            // Only reach 100% if we successfully got a response with job ID
            println("[InvoiceService] Invoice upload and save expense completed successfully - JobId: ${saveExpenseResponse.jobId}")
            onProgress(100) // All done - expense queued or processed with valid job ID
            
            Result.success(saveExpenseResponse)
        } catch (e: Exception) {
            println("[InvoiceService] Upload failed: ${e.message}")
            when (e) {
                is AzureUploadException -> Result.failure(e)
                else -> Result.failure(AzureUploadException("Upload failed: ${e.message}", e))
            }
        } finally {
            // Always clean up temp file
            tempFile?.delete()
        }
    }
    
    override suspend fun getExtractionStatus(uploadId: String): Result<InvoiceExtractionStatus> = 
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/api/invoices/$uploadId/status")
                    .get()
                    .build()
                
                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val responseBody = response.body?.string() ?: ""
                    val status = json.decodeFromString<InvoiceExtractionStatus>(responseBody)
                    Result.success(status)
                } else {
                    Result.failure(IOException("Failed to get extraction status: ${response.code}"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    
    override fun monitorExtraction(uploadId: String): Flow<InvoiceExtractionStatus> = flow {
        var status: InvoiceExtractionStatus
        do {
            val result = getExtractionStatus(uploadId)
            status = result.getOrElse { 
                InvoiceExtractionStatus(
                    uploadId = uploadId,
                    status = ExtractionStatus.FAILED,
                    errorMessage = it.message,
                    createdAt = System.currentTimeMillis()
                )
            }
            emit(status)
            
            if (status.status == ExtractionStatus.PENDING || status.status == ExtractionStatus.PROCESSING) {
                delay(2000) // Poll every 2 seconds
            }
        } while (status.status == ExtractionStatus.PENDING || status.status == ExtractionStatus.PROCESSING)
    }
    
    override suspend fun createExpenseFromInvoice(
        invoiceData: InvoiceData,
        groupId: Int,
        purchaserUserId: Int
    ): Expense {
        val expenseItems = invoiceData.lineItems.map { lineItem ->
            ExpenseItem(
                name = lineItem.description,
                quantity = lineItem.quantity?.toInt() ?: 1,
                unitPrice = lineItem.unitPrice ?: lineItem.amount
            )
        }
        
        return Expense(
            id = UUID.randomUUID().toString(),
            groupId = groupId.toString(),
            purchaserUserId = purchaserUserId.toString(),
            dateEpochMs = System.currentTimeMillis(),
            currency = invoiceData.currency ?: "USD",
            items = expenseItems,
            total = invoiceData.totalAmount,
            category = "Invoice",
            receiptImageUrl = null,
            voiceNoteUrl = null,
            invoiceData = invoiceData
        )
    }
    
    override suspend fun saveExpense(
        groupId: Int,
        userId: Int,
        blobSasUrl: String,
        webhookUrl: String?
    ): Result<SaveExpenseResponse> = withContext(Dispatchers.IO) {
        try {
            println("[InvoiceService] Saving expense for groupId: $groupId, userId: $userId")
            
            val saveRequest = SaveExpenseRequest(
                groupId = groupId,
                userId = userId,
                blobSasUrl = blobSasUrl,
                webhookUrl = webhookUrl
            )
            
            val requestBody = json.encodeToString(SaveExpenseRequest.serializer(), saveRequest)
                .toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("$baseUrl/api/Invoice/save-expense")
                .post(requestBody)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .build()

            println("[InvoiceService] SaveExpenseRequest: $saveRequest")
            val response = client.newCall(request).execute()

            when (response.code) {
                200 -> {
                    // Synchronous success - expense processed immediately
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for sync success")
                        return@withContext Result.success(SaveExpenseResponse(
                            jobId = "unknown",
                            status = "completed",
                            message = "Expense processed successfully (no response body)"
                        ))
                    }
                    
                    println("[InvoiceService] SaveExpenseResponse (sync): $responseBody")
                    try {
                        val saveResponse = json.decodeFromString<SaveExpenseResponse>(responseBody)
                        println("[InvoiceService] ✅ Expense processed successfully: ${saveResponse.message}")
                        println("[InvoiceService] 📋 Job ID: ${saveResponse.jobId}")
                        println("[InvoiceService] 🔄 Status: ${saveResponse.status}")
                        Result.success(saveResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for 200 response: ${e.message}")
                        Result.success(SaveExpenseResponse(
                            jobId = "parse-error",
                            status = "completed",
                            message = "Expense processed successfully (JSON parse error)"
                        ))
                    }
                }
                202 -> {
                    // Asynchronous success - expense queued for processing
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for async success")
                        return@withContext Result.success(SaveExpenseResponse(
                            jobId = "unknown",
                            status = "queued",
                            message = "Expense queued for processing (no response body)"
                        ))
                    }
                    
                    println("[InvoiceService] SaveExpenseResponse (async): $responseBody")
                    try {
                        val saveResponse = json.decodeFromString<SaveExpenseResponse>(responseBody)
                        println("[InvoiceService] ⏳ Expense queued for processing: ${saveResponse.message}")
                        println("[InvoiceService] 📋 Job ID: ${saveResponse.jobId}")
                        println("[InvoiceService] 🔄 Status: ${saveResponse.status}")
                        Result.success(saveResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for 202 response: ${e.message}")
                        Result.success(SaveExpenseResponse(
                            jobId = "parse-error",
                            status = "queued",
                            message = "Expense queued for processing (JSON parse error)"
                        ))
                    }
                }
                in 201..299 -> {
                    // Other 2xx responses
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for ${response.code} success")
                        return@withContext Result.success(SaveExpenseResponse(
                            jobId = "unknown",
                            status = "accepted",
                            message = "Expense request accepted (no response body)"
                        ))
                    }
                    
                    println("[InvoiceService] SaveExpenseResponse (${response.code}): $responseBody")
                    try {
                        val saveResponse = json.decodeFromString<SaveExpenseResponse>(responseBody)
                        println("[InvoiceService] ✅ Expense request accepted: ${saveResponse.message}")
                        println("[InvoiceService] 📋 Job ID: ${saveResponse.jobId}")
                        println("[InvoiceService] 🔄 Status: ${saveResponse.status}")
                        Result.success(saveResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for ${response.code} response: ${e.message}")
                        Result.success(SaveExpenseResponse(
                            jobId = "parse-error",
                            status = "accepted",
                            message = "Expense request accepted (JSON parse error)"
                        ))
                    }
                }
                400 -> {
                    val errorBody = response.body?.string() ?: "Invalid request"
                    println("[InvoiceService] Save expense error (400): $errorBody")
                    Result.failure(Exception("Invalid expense data: $errorBody"))
                }
                401, 403 -> {
                    val errorBody = response.body?.string() ?: "Unauthorized"
                    println("[InvoiceService] Save expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Authentication failed: $errorBody"))
                }
                404 -> {
                    val errorBody = response.body?.string() ?: "Not found"
                    println("[InvoiceService] Save expense error (404): $errorBody")
                    Result.failure(Exception("Group or user not found: $errorBody"))
                }
                in 500..599 -> {
                    val errorBody = response.body?.string() ?: "Server error"
                    println("[InvoiceService] Save expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Server error saving expense: $errorBody"))
                }
                else -> {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    println("[InvoiceService] Save expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Failed to save expense: ${response.code}: $errorBody"))
                }
            }
        } catch (e: Exception) {
            println("[InvoiceService] Exception saving expense: ${e.message}")
            Result.failure(Exception("Network error saving expense: ${e.message}", e))
        }
    }
    
    private suspend fun requestUploadUrlWithRetry(
        request: InvoiceUploadRequest,
        maxRetries: Int = 3
    ): InvoiceUploadResponse = withContext(Dispatchers.IO) {
        var lastException: Exception? = null
        
        repeat(maxRetries) { attempt ->
            try {
                println("[InvoiceService] InvoiceUploadRequest: $request")
                val requestBody = json.encodeToString(InvoiceUploadRequest.serializer(), request)
                    .toRequestBody("application/json".toMediaType())

                val httpRequest = Request.Builder()
                    .url("$baseUrl/api/Invoice/generate-sas-uri")
                    .post(requestBody)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Accept", "application/json")
                    .build()

                val response = client.newCall(httpRequest).execute()

                when (response.code) {
                    in 200..299 -> {
                        val responseBody = response.body?.string()
                            ?: throw AzureUploadException("Empty response body from server")
                        println("[InvoiceService] InvoiceUploadResponse: $responseBody")
                        return@withContext json.decodeFromString<InvoiceUploadResponse>(responseBody)
                    }
                    else -> {
                        val errorBody = response.body?.string() ?: "Unknown error"
                        println("[InvoiceService] Upload SAS URI error (${response.code}): $errorBody")
                        when (response.code) {
                            400 -> throw AzureUploadException("Invalid file or request parameters: $errorBody")
                            401, 403 -> throw AzureUploadException("Authentication failed: $errorBody")
                            429 -> {
                                if (attempt < maxRetries - 1) {
                                    delay(1000L * (attempt + 1)) // Exponential backoff
                                    return@repeat
                                }
                                throw AzureUploadException("Server is too busy, please try again later: $errorBody")
                            }
                            in 500..599 -> {
                                if (attempt < maxRetries - 1) {
                                    delay(1000L * (attempt + 1))
                                    return@repeat
                                }
                                throw AzureUploadException("Server error, please try again later: $errorBody")
                            }
                            else -> throw AzureUploadException("Failed to get upload URL: ${response.code}: $errorBody")
                        }
                    }
                }
            } catch (e: AzureUploadException) {
                throw e // Re-throw custom exceptions as-is
            } catch (e: Exception) {
                lastException = e
                if (attempt < maxRetries - 1) {
                    delay(1000L * (attempt + 1))
                } else {
                    throw AzureUploadException("Network error: ${e.message}", e)
                }
            }
        }
        
        throw lastException ?: AzureUploadException("Failed to get upload URL after $maxRetries attempts")
    }

    private suspend fun uploadToBlobWithProgress(
        file: File,
        sasUrl: String,
        contentType: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        try {
            // For full SAS URL, use BlobUrlParts to parse and create client
            val blobClient = BlobClientBuilder()
                .endpoint(sasUrl)
                .buildClient()

            try {
                file.inputStream().use { inputStream ->
                    blobClient.upload(inputStream, file.length(), true)
                }
                onProgress(85)
            } catch (e: Exception) {
                throw AzureUploadException("Azure SDK upload failed: ${e.message}", e)
            }
        } catch (e: AzureUploadException) {
            throw e
        } catch (e: Exception) {
            throw AzureUploadException("File upload failed: ${e.message}", e)
        }
    }


    private suspend fun triggerSaveExpenseWithRetry(
        uploadId: String,
        blobSasUrl: String,
        groupId: Int,
        userId: Int,
        maxRetries: Int = 3,  // Reduced retries for async API
        initialDelay: Long = 1000L // Reduced initial delay
    ): SaveExpenseResponse = withContext(Dispatchers.IO) {
        var lastException: Exception? = null
        
        for (attempt in 0 until maxRetries) {
            try {
                // For async APIs, we don't need as much delay
                if (attempt > 0) {
                    val delay = initialDelay * attempt // 1s, 2s for retries
                    println("[InvoiceService] Waiting ${delay}ms before retry (attempt ${attempt + 1}/$maxRetries)")
                    delay(delay)
                } else {
                    // Give a moment for blob upload to be recognized by backend
                    delay(500L)
                    println("[InvoiceService] Triggering save expense (attempt ${attempt + 1}/$maxRetries)")
                }
                
                val result = saveExpense(
                    groupId = groupId,
                    userId = userId,
                    blobSasUrl = blobSasUrl
                )
                
                result.fold(
                    onSuccess = { response ->
                        println("[InvoiceService] Save expense triggered successfully - JobId: ${response.jobId}, Status: ${response.status}")
                        return@withContext response // Success - return the response and exit retry loop
                    },
                    onFailure = { exception ->
                        println("[InvoiceService] Save expense failed: ${exception.message}")
                        // For network errors or server issues, we should retry
                        if (exception.message?.contains("Network error") == true || 
                            exception.message?.contains("Server error") == true ||
                            exception.message?.contains("timeout") == true) {
                            println("[InvoiceService] Retryable error, will retry if attempts remaining")
                            throw exception // This will trigger retry
                        } else {
                            // For client errors (400, 401, 404), don't retry
                            println("[InvoiceService] Client error, not retrying: ${exception.message}")
                            throw Exception("Save expense failed: ${exception.message}", exception)
                        }
                    }
                )
                
            } catch (e: Exception) {
                lastException = e
                println("[InvoiceService] Save expense error (attempt ${attempt + 1}/$maxRetries): ${e.message}")
                e.printStackTrace() // Add stack trace for debugging
                
                if (attempt < maxRetries - 1) {
                    println("[InvoiceService] Will retry save expense operation...")
                    continue // Try again
                } else {
                    println("[InvoiceService] All retry attempts exhausted, giving up")
                    throw Exception("Save expense failed after $maxRetries attempts: ${e.message}", e)
                }
            }
        }
        
        // If we get here, all retries failed
        throw lastException ?: Exception("Failed to save expense after $maxRetries attempts")
    }

    private fun copyUriToTempFile(context: Context, uri: Uri): File {
        val tempFile = File(context.cacheDir, "invoice_${System.currentTimeMillis()}")
        
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val bytesWritten = input.copyTo(output)
                    if (bytesWritten == 0L) {
                        throw AzureUploadException("File is empty or could not be read")
                    }
                }
            } ?: throw AzureUploadException("Could not access the selected file")
            
            // Validate file size (max 50MB for example)
            if (tempFile.length() > 50 * 1024 * 1024) {
                tempFile.delete()
                throw AzureUploadException("File too large. Maximum size is 50MB.")
            }
            
            return tempFile
        } catch (e: AzureUploadException) {
            tempFile.delete()
            throw e
        } catch (e: SecurityException) {
            tempFile.delete()
            throw AzureUploadException("Permission denied accessing the file")
        } catch (e: Exception) {
            tempFile.delete()
            throw AzureUploadException("Could not prepare file for upload: ${e.message}", e)
        }
    }
    
    private fun getFileName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }
                } else null
            } ?: "invoice_${System.currentTimeMillis()}.pdf"
        } catch (e: Exception) {
            "invoice_${System.currentTimeMillis()}.pdf"
        }
    }
    
    private fun getContentType(context: Context, uri: Uri): String {
        return context.contentResolver.getType(uri) ?: "application/octet-stream"
    }
    
    private fun calculateChecksum(file: File): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            Base64.getEncoder().encodeToString(digest.digest())
        } catch (e: Exception) {
            throw AzureUploadException("Could not calculate file checksum: ${e.message}", e)
        }
    }
    
    override suspend fun createManualExpense(
        userId: Int,
        groupId: Int,
        vendorName: String,
        itemName: String,
        price: Double,
        currency: String?,
        date: String?
    ): Result<ManualExpenseResponse> = withContext(Dispatchers.IO) {
        try {
            println("[InvoiceService] Creating manual expense for userId: $userId, groupId: $groupId")
            
            val request = ManualExpenseRequest(
                userId = userId,
                groupId = groupId,
                vendorName = vendorName,
                itemName = itemName,
                price = price,
                currency = currency,
                date = date
            )
            
            val requestBody = json.encodeToString(ManualExpenseRequest.serializer(), request)
                .toRequestBody("application/json".toMediaType())

            val httpRequest = Request.Builder()
                .url("$baseUrl/api/Invoice/manual-expense")
                .post(requestBody)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .build()

            println("[InvoiceService] ManualExpenseRequest: $request")
            val response = client.newCall(httpRequest).execute()

            when (response.code) {
                in 200..299 -> {
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for manual expense")
                        return@withContext Result.failure(Exception("Empty response from server"))
                    }
                    
                    println("[InvoiceService] ManualExpenseResponse (${response.code}): $responseBody")
                    try {
                        val manualExpenseResponse = json.decodeFromString<ManualExpenseResponse>(responseBody)
                        println("[InvoiceService] ✅ Manual expense created successfully: ${manualExpenseResponse.message}")
                        println("[InvoiceService] 📋 Expense ID: ${manualExpenseResponse.expenseId}")
                        println("[InvoiceService] 💰 Total Amount: ${manualExpenseResponse.currency} ${manualExpenseResponse.totalAmount}")
                        Result.success(manualExpenseResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for manual expense response: ${e.message}")
                        Result.failure(Exception("Invalid response format from server"))
                    }
                }
                400 -> {
                    val errorBody = response.body?.string() ?: "Invalid request"
                    println("[InvoiceService] Manual expense error (400): $errorBody")
                    Result.failure(Exception("Invalid expense data: $errorBody"))
                }
                401, 403 -> {
                    val errorBody = response.body?.string() ?: "Unauthorized"
                    println("[InvoiceService] Manual expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Authentication failed: $errorBody"))
                }
                404 -> {
                    val errorBody = response.body?.string() ?: "Not found"
                    println("[InvoiceService] Manual expense error (404): $errorBody")
                    Result.failure(Exception("Group or user not found: $errorBody"))
                }
                in 500..599 -> {
                    val errorBody = response.body?.string() ?: "Server error"
                    println("[InvoiceService] Manual expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Server error creating expense: $errorBody"))
                }
                else -> {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    println("[InvoiceService] Manual expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Failed to create expense: ${response.code}: $errorBody"))
                }
            }
        } catch (e: Exception) {
            println("[InvoiceService] Exception creating manual expense: ${e.message}")
            Result.failure(Exception("Network error creating expense: ${e.message}", e))
        }
    }
    
    override suspend fun createVoiceExpense(
        userId: Int,
        groupId: Int,
        speechText: String
    ): Result<VoiceExpenseResponse> = withContext(Dispatchers.IO) {
        try {
            println("[InvoiceService] Creating voice expense for userId: $userId, groupId: $groupId")
            
            val request = VoiceExpenseRequest(
                userId = userId,
                groupId = groupId,
                speechText = speechText
            )
            
            val requestBody = json.encodeToString(VoiceExpenseRequest.serializer(), request)
                .toRequestBody("application/json".toMediaType())

            val httpRequest = Request.Builder()
                .url("$baseUrl/api/Invoice/voice-expense")
                .post(requestBody)
                .addHeader("Content-Type", "application/json")
                .addHeader("Accept", "application/json")
                .build()

            println("[InvoiceService] VoiceExpenseRequest: $request")
            val response = client.newCall(httpRequest).execute()

            when (response.code) {
                in 200..299 -> {
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for voice expense")
                        return@withContext Result.failure(Exception("Empty response from server"))
                    }
                    
                    println("[InvoiceService] VoiceExpenseResponse (${response.code}): $responseBody")
                    try {
                        val voiceExpenseResponse = json.decodeFromString<VoiceExpenseResponse>(responseBody)
                        println("[InvoiceService] ✅ Voice expense created successfully: ${voiceExpenseResponse.message}")
                        println("[InvoiceService] 📋 Expense ID: ${voiceExpenseResponse.expenseId}")
                        println("[InvoiceService] 💰 Total Amount: ${voiceExpenseResponse.currency} ${voiceExpenseResponse.totalAmount}")
                        Result.success(voiceExpenseResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for voice expense response: ${e.message}")
                        Result.failure(Exception("Invalid response format from server"))
                    }
                }
                400 -> {
                    val errorBody = response.body?.string() ?: "Invalid request"
                    println("[InvoiceService] Voice expense error (400): $errorBody")
                    Result.failure(Exception("Invalid speech text data: $errorBody"))
                }
                401, 403 -> {
                    val errorBody = response.body?.string() ?: "Unauthorized"
                    println("[InvoiceService] Voice expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Authentication failed: $errorBody"))
                }
                404 -> {
                    val errorBody = response.body?.string() ?: "Not found"
                    println("[InvoiceService] Voice expense error (404): $errorBody")
                    Result.failure(Exception("Group or user not found: $errorBody"))
                }
                in 500..599 -> {
                    val errorBody = response.body?.string() ?: "Server error"
                    println("[InvoiceService] Voice expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Server error creating expense: $errorBody"))
                }
                else -> {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    println("[InvoiceService] Voice expense error (${response.code}): $errorBody")
                    Result.failure(Exception("Failed to create voice expense: ${response.code}: $errorBody"))
                }
            }
        } catch (e: Exception) {
            println("[InvoiceService] Exception creating voice expense: ${e.message}")
            Result.failure(Exception("Network error creating voice expense: ${e.message}", e))
        }
    }
    
    override suspend fun getUserSummary(userId: Int): Result<UserExpenseSummaryResponse> = withContext(Dispatchers.IO) {
        try {
            println("[InvoiceService] Getting user summary for userId: $userId")
            
            val httpRequest = Request.Builder()
                .url("$baseUrl/api/Analytics/user-summary/$userId")
                .get()
                .addHeader("Accept", "application/json")
                .build()

            val response = client.newCall(httpRequest).execute()

            when (response.code) {
                in 200..299 -> {
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for user summary")
                        return@withContext Result.failure(Exception("Empty response from server"))
                    }
                    
                    println("[InvoiceService] UserSummaryResponse (${response.code}): $responseBody")
                    try {
                        val userSummaryResponse = json.decodeFromString<UserExpenseSummaryResponse>(responseBody)
                        println("[InvoiceService] ✅ User summary retrieved successfully for user: ${userSummaryResponse.username}")
                        println("[InvoiceService] 💰 Total Amount: ${userSummaryResponse.currency} ${userSummaryResponse.totalExpenseAmount}")
                        println("[InvoiceService] 👥 Groups: ${userSummaryResponse.groupCount}")
                        println("[InvoiceService] 📋 Expenses: ${userSummaryResponse.totalExpenseCount}")
                        Result.success(userSummaryResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for user summary response: ${e.message}")
                        Result.failure(Exception("Invalid response format from server"))
                    }
                }
                404 -> {
                    val errorBody = response.body?.string() ?: "User not found"
                    println("[InvoiceService] User summary error (404): $errorBody")
                    Result.failure(Exception("User not found: $errorBody"))
                }
                401, 403 -> {
                    val errorBody = response.body?.string() ?: "Unauthorized"
                    println("[InvoiceService] User summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Authentication failed: $errorBody"))
                }
                in 500..599 -> {
                    val errorBody = response.body?.string() ?: "Server error"
                    println("[InvoiceService] User summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Server error retrieving user summary: $errorBody"))
                }
                else -> {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    println("[InvoiceService] User summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Failed to get user summary: ${response.code}: $errorBody"))
                }
            }
        } catch (e: Exception) {
            println("[InvoiceService] Exception getting user summary: ${e.message}")
            Result.failure(Exception("Network error getting user summary: ${e.message}", e))
        }
    }
    
    override suspend fun getGroupSummary(groupId: Int): Result<GroupSummaryResponse> = withContext(Dispatchers.IO) {
        try {
            println("[InvoiceService] Getting group summary for groupId: $groupId")
            
            val httpRequest = Request.Builder()
                .url("$baseUrl/api/Analytics/group-summary/$groupId")
                .get()
                .addHeader("Accept", "application/json")
                .build()

            val response = client.newCall(httpRequest).execute()

            when (response.code) {
                in 200..299 -> {
                    val responseBody = response.body?.string()
                    if (responseBody.isNullOrBlank()) {
                        println("[InvoiceService] Warning: Empty response body for group summary")
                        return@withContext Result.failure(Exception("Empty response from server"))
                    }
                    
                    println("[InvoiceService] GroupSummaryResponse (${response.code}): $responseBody")
                    try {
                        val groupSummaryResponse = json.decodeFromString<GroupSummaryResponse>(responseBody)
                        println("[InvoiceService] ✅ Group summary retrieved successfully for group: ${groupSummaryResponse.groupName}")
                        println("[InvoiceService] 💰 Total Expenses: ${groupSummaryResponse.currency} ${groupSummaryResponse.totalExpenses}")
                        println("[InvoiceService] 👥 Members: ${groupSummaryResponse.memberCount}")
                        println("[InvoiceService] 📋 Expenses: ${groupSummaryResponse.totalExpenseCount}")
                        Result.success(groupSummaryResponse)
                    } catch (e: Exception) {
                        println("[InvoiceService] JSON parsing error for group summary response: ${e.message}")
                        Result.failure(Exception("Invalid response format from server"))
                    }
                }
                404 -> {
                    val errorBody = response.body?.string() ?: "Group not found"
                    println("[InvoiceService] Group summary error (404): $errorBody")
                    Result.failure(Exception("Group not found: $errorBody"))
                }
                401, 403 -> {
                    val errorBody = response.body?.string() ?: "Unauthorized"
                    println("[InvoiceService] Group summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Authentication failed: $errorBody"))
                }
                in 500..599 -> {
                    val errorBody = response.body?.string() ?: "Server error"
                    println("[InvoiceService] Group summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Server error retrieving group summary: $errorBody"))
                }
                else -> {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    println("[InvoiceService] Group summary error (${response.code}): $errorBody")
                    Result.failure(Exception("Failed to get group summary: ${response.code}: $errorBody"))
                }
            }
        } catch (e: Exception) {
            println("[InvoiceService] Exception getting group summary: ${e.message}")
            Result.failure(Exception("Network error getting group summary: ${e.message}", e))
        }
    }
}

// Custom exception for Azure upload errors
class AzureUploadException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

// Progress-tracking request body for file uploads
private class ProgressRequestBody(
    private val file: File,
    private val contentType: MediaType,
    private val onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit
) : RequestBody() {
    
    override fun contentType(): MediaType = contentType
    
    override fun contentLength(): Long = file.length()
    
    override fun writeTo(sink: BufferedSink) {
        val totalBytes = contentLength()
        var bytesWritten = 0L
        
        file.source().use { source ->
            var readBytes: Long
            while (source.read(sink.buffer, 8192).also { readBytes = it } != -1L) {
                bytesWritten += readBytes
                sink.flush()
                onProgress(bytesWritten, totalBytes)
            }
        }
    }
}

// Mock implementation for testing
class MockInvoiceService : InvoiceService {
    override suspend fun uploadInvoice(
        context: Context,
        fileUri: Uri,
        groupId: Int,
        userId: Int,
        onProgress: (Int) -> Unit
    ): Result<SaveExpenseResponse> {
        // Simulate upload progress with more realistic timing for camera images
        val progressSteps = listOf(0, 25, 50, 75, 90, 100)
        val delays = listOf(0, 300, 400, 300, 200, 100) // Faster for camera vs file upload
        
        progressSteps.forEachIndexed { index, progress ->
            delay(delays[index].toLong())
            onProgress(progress)
        }
        
        // Return a mock SaveExpenseResponse
        return Result.success(
            SaveExpenseResponse(
                jobId = "mock-job-${System.currentTimeMillis()}",
                status = "QUEUED",
                message = "Your receipt is being processed and you will be notified when it's ready. You can continue adding more expenses!"
            )
        )
    }
    
    override suspend fun getExtractionStatus(uploadId: String): Result<InvoiceExtractionStatus> {
        delay(1000)
        
        val mockInvoiceData = InvoiceData(
            invoiceNumber = "INV-2024-001",
            invoiceDate = "2024-01-15",
            vendorName = "Mock Vendor Corp",
            vendorAddress = "123 Business St, City, State 12345",
            subtotal = 85.50,
            taxAmount = 8.55,
            totalAmount = 94.05,
            currency = "USD",
            lineItems = listOf(
                InvoiceLineItem(
                    description = "Professional Services",
                    quantity = 2.0,
                    unitPrice = 35.00,
                    amount = 70.00
                ),
                InvoiceLineItem(
                    description = "Software License",
                    quantity = 1.0,
                    unitPrice = 15.50,
                    amount = 15.50
                )
            ),
            extractionConfidence = 0.95
        )
        
        return Result.success(
            InvoiceExtractionStatus(
                uploadId = uploadId,
                status = ExtractionStatus.COMPLETED,
                progress = 100,
                invoiceData = mockInvoiceData,
                createdAt = System.currentTimeMillis(),
                completedAt = System.currentTimeMillis()
            )
        )
    }
    
    override fun monitorExtraction(uploadId: String): Flow<InvoiceExtractionStatus> = flow {
        // Simulate processing stages
        val stages = listOf(
            Pair(ExtractionStatus.PENDING, 0),
            Pair(ExtractionStatus.PROCESSING, 25),
            Pair(ExtractionStatus.PROCESSING, 50),
            Pair(ExtractionStatus.PROCESSING, 75),
            Pair(ExtractionStatus.COMPLETED, 100)
        )
        
        for ((status, progress) in stages) {
            delay(1500)
            
            if (status == ExtractionStatus.COMPLETED) {
                val result = getExtractionStatus(uploadId)
                emit(result.getOrThrow())
            } else {
                emit(
                    InvoiceExtractionStatus(
                        uploadId = uploadId,
                        status = status,
                        progress = progress,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }
    
    override suspend fun createExpenseFromInvoice(
        invoiceData: InvoiceData,
        groupId: Int,
        purchaserUserId: Int
    ): Expense {
        val expenseItems = invoiceData.lineItems.map { lineItem ->
            ExpenseItem(
                name = lineItem.description,
                quantity = lineItem.quantity?.toInt() ?: 1,
                unitPrice = lineItem.unitPrice ?: lineItem.amount
            )
        }
        
        return Expense(
            id = UUID.randomUUID().toString(),
            groupId = groupId.toString(),
            purchaserUserId = purchaserUserId.toString(),
            dateEpochMs = System.currentTimeMillis(),
            currency = invoiceData.currency ?: "USD",
            items = expenseItems,
            total = invoiceData.totalAmount,
            category = "Invoice",
            receiptImageUrl = null,
            voiceNoteUrl = null,
            invoiceData = invoiceData
        )
    }
    
    override suspend fun saveExpense(
        groupId: Int,
        userId: Int,
        blobSasUrl: String,
        webhookUrl: String?
    ): Result<SaveExpenseResponse> {
        delay(1000) // Simulate network delay
        
        println("[MockInvoiceService] Mock saving expense for groupId: $groupId, userId: $userId")
        
        return Result.success(
            SaveExpenseResponse(
                jobId = "mock-job-${System.currentTimeMillis()}",
                status = "QUEUED",
                message = "Expense processing has been queued successfully"
            )
        )
    }
    
    override suspend fun createManualExpense(
        userId: Int,
        groupId: Int,
        vendorName: String,
        itemName: String,
        price: Double,
        currency: String?,
        date: String?
    ): Result<ManualExpenseResponse> {
        delay(1000) // Simulate network delay
        
        println("[MockInvoiceService] Mock creating manual expense - Item: $itemName, Price: ${currency ?: "USD"} $price")
        
        return Result.success(
            ManualExpenseResponse(
                success = true,
                message = "Manual expense created successfully",
                expenseId = "${userId}_${System.currentTimeMillis()}",
                totalAmount = price,
                currency = currency ?: "USD",
                date = date ?: java.time.LocalDateTime.now().toString()
            )
        )
    }
    
    override suspend fun createVoiceExpense(
        userId: Int,
        groupId: Int,
        speechText: String
    ): Result<VoiceExpenseResponse> {
        delay(1500) // Simulate network delay for processing speech
        
        println("[MockInvoiceService] Mock creating voice expense - Speech: $speechText")
        
        // Mock extraction of amount from speech (very basic)
        val amount = speechText
            .split(" ")
            .find { it.matches(Regex("\\d+(\\.\\d+)?")) }
            ?.toDoubleOrNull() ?: 25.0
        
        return Result.success(
            VoiceExpenseResponse(
                success = true,
                message = "Voice expense created successfully from speech",
                expenseId = "${userId}_voice_${System.currentTimeMillis()}",
                extractedData = ExtractedExpenseData(
                    amount = amount,
                    item = speechText.takeIf { it.length > 20 }?.substring(0, 20) ?: speechText,
                    date = null,
                    currency = "USD",
                    merchant = null
                ),
                totalAmount = amount,
                currency = "USD",
                date = java.time.LocalDateTime.now().toString()
            )
        )
    }
    
    override suspend fun getUserSummary(userId: Int): Result<UserExpenseSummaryResponse> {
        delay(800) // Simulate network delay
        
        println("[MockInvoiceService] Mock getting user summary for userId: $userId")
        
        return Result.success(
            UserExpenseSummaryResponse(
                userId = userId,
                username = "user$userId",
                totalExpenseAmount = 2847.50,
                currency = "USD",
                groupCount = 4,
                totalExpenseCount = 28,
                lastExpenseDate = java.time.LocalDateTime.now().minusDays(1).toString()
            )
        )
    }
    
    override suspend fun getGroupSummary(groupId: Int): Result<GroupSummaryResponse> {
        delay(800) // Simulate network delay
        
        println("[MockInvoiceService] Mock getting group summary for groupId: $groupId")
        
        return Result.success(
            GroupSummaryResponse(
                groupId = groupId,
                groupName = "Sample Group $groupId",
                description = "A sample expense sharing group",
                adminUserId = 1,
                adminUsername = "admin_user",
                adminDisplayName = "Admin User",
                totalExpenses = 1847.25,
                currency = "USD",
                totalExpenseCount = 24,
                memberCount = 5,
                createdAt = java.time.LocalDateTime.now().minusDays(30).toString(),
                lastExpenseDate = java.time.LocalDateTime.now().minusHours(6).toString(),
                averageExpenseAmount = 76.97,
                mostFrequentVendor = "Starbucks",
                vendorCount = 12,
                expenseFrequency = ExpenseFrequency(
                    expensesLast7Days = 8,
                    expensesLast30Days = 24,
                    averageExpensesPerWeek = 5.6,
                    averageExpensesPerMonth = 22.4
                ),
                members = listOf(
                    GroupMemberSummary(
                        userId = 1,
                        username = "admin_user",
                        displayName = "Admin User",
                        joinedAt = java.time.LocalDateTime.now().minusDays(30).toString(),
                        isAdmin = true
                    ),
                    GroupMemberSummary(
                        userId = 2,
                        username = "john_doe",
                        displayName = "John Doe",
                        joinedAt = java.time.LocalDateTime.now().minusDays(25).toString(),
                        isAdmin = false
                    ),
                    GroupMemberSummary(
                        userId = 3,
                        username = "jane_smith",
                        displayName = "Jane Smith",
                        joinedAt = java.time.LocalDateTime.now().minusDays(20).toString(),
                        isAdmin = false
                    ),
                    GroupMemberSummary(
                        userId = 4,
                        username = "bob_wilson",
                        displayName = "Bob Wilson",
                        joinedAt = java.time.LocalDateTime.now().minusDays(15).toString(),
                        isAdmin = false
                    ),
                    GroupMemberSummary(
                        userId = 5,
                        username = "alice_jones",
                        displayName = "Alice Jones",
                        joinedAt = java.time.LocalDateTime.now().minusDays(10).toString(),
                        isAdmin = false
                    )
                )
            )
        )
    }
}