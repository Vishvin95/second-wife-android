package com.example.secondwife.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.data.*
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.ui.components.ModernCard
import com.example.secondwife.ui.components.ModernButton
import com.example.secondwife.ui.components.GradientBackground
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch


class InvoiceUploadViewModel(
    private val invoiceService: InvoiceService = ServiceLocator.invoiceService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(InvoiceUploadUiState())
    val uiState: StateFlow<InvoiceUploadUiState> = _uiState
    
    fun uploadInvoice(uri: Uri, context: android.content.Context, groupId: Int, userId: Int) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isUploading = true,
                uploadProgress = 0,
                errorMessage = null
            )
            
            // Compress image if it's an image file
            val finalUri = if (isImageFile(context, uri)) {
                compressImageForUpload(context, uri) ?: uri // Fall back to original if compression fails
            } else {
                uri
            }
            
            val result = invoiceService.uploadInvoice(
                context = context,
                fileUri = finalUri,
                groupId = groupId,
                userId = userId,
                onProgress = { progress ->
                    _uiState.value = _uiState.value.copy(uploadProgress = progress)
                }
            )
            
            result.fold(
                onSuccess = { saveExpenseResponse ->
                    _uiState.value = _uiState.value.copy(
                        isUploading = false,
                        uploadProgress = 100,
                        isComplete = true,
                        saveExpenseResponse = saveExpenseResponse,
                        submissionMessage = saveExpenseResponse.message
                    )
                },
                onFailure = { error ->
                    val userFriendlyMessage = when {
                        error.message?.contains("expired") == true -> 
                            "The upload session has expired. Please try uploading again."
                        error.message?.contains("Upload not found") == true -> 
                            "The upload couldn't be processed. This may be due to network delays. Please try again."
                        error.message?.contains("Service busy") == true -> 
                            "The service is currently busy. Please wait a moment and try again."
                        error.message?.contains("Network error") == true -> 
                            "Network connection error. Please check your internet connection and try again."
                        error.message?.contains("File too large") == true -> 
                            "The selected file is too large. Please choose a smaller file (maximum 50MB)."
                        error.message?.contains("Permission denied") == true -> 
                            "Cannot access the selected file. Please try selecting the file again."
                        else -> "Upload failed: ${error.message}"
                    }
                    _uiState.value = _uiState.value.copy(
                        isUploading = false,
                        errorMessage = userFriendlyMessage
                    )
                }
            )
        }
    }
    

    


    
    private fun isImageFile(context: Context, uri: Uri): Boolean {
        val mimeType = context.contentResolver.getType(uri)
        return mimeType?.startsWith("image/") == true
    }
    
    private suspend fun compressImageForUpload(context: Context, originalUri: Uri): Uri? {
        return withContext(Dispatchers.IO) {
            try {
                // Get the original file
                val inputStream = context.contentResolver.openInputStream(originalUri)
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                
                if (originalBitmap == null) {
                    println("[InvoiceUploadViewModel] Failed to decode original image")
                    return@withContext null
                }
                
                // Fix orientation based on EXIF data
                val orientationCorrectedBitmap = fixImageOrientation(context, originalUri, originalBitmap)
                
                // Calculate target size to ensure file is <= 4MB (same as camera compression)
                val targetSizeBytes = 4 * 1024 * 1024 // 4MB
                var quality = 90
                var compressedBitmap = orientationCorrectedBitmap
                
                // If image is too large, reduce dimensions first
                val maxDimension = 2048 // Max width or height
                if (orientationCorrectedBitmap.width > maxDimension || orientationCorrectedBitmap.height > maxDimension) {
                    val scaleFactor = kotlin.math.min(
                        maxDimension.toFloat() / orientationCorrectedBitmap.width,
                        maxDimension.toFloat() / orientationCorrectedBitmap.height
                    )
                    val newWidth = (orientationCorrectedBitmap.width * scaleFactor).toInt()
                    val newHeight = (orientationCorrectedBitmap.height * scaleFactor).toInt()
                    
                    compressedBitmap = Bitmap.createScaledBitmap(orientationCorrectedBitmap, newWidth, newHeight, true)
                    if (compressedBitmap != orientationCorrectedBitmap) {
                        orientationCorrectedBitmap.recycle()
                    }
                    
                    println("[InvoiceUploadViewModel] Resized image to ${newWidth}x${newHeight}")
                }
                
                // Create compressed file
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val compressedFile = File(context.cacheDir, "upload_compressed_$timeStamp.jpg")
                
                // Compress with quality adjustment until size is acceptable
                var fileSizeBytes: Long
                do {
                    val outputStream = FileOutputStream(compressedFile)
                    compressedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
                    outputStream.close()
                    
                    fileSizeBytes = compressedFile.length()
                    println("[InvoiceUploadViewModel] Compressed to ${fileSizeBytes / 1024}KB with quality $quality")
                    
                    if (fileSizeBytes > targetSizeBytes && quality > 20) {
                        quality -= 10
                    } else {
                        break
                    }
                } while (quality > 20)
                
                compressedBitmap.recycle()
                
                // Return URI for compressed file
                val compressedUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    compressedFile
                )
                
                println("[InvoiceUploadViewModel] Image compressed successfully: ${fileSizeBytes / 1024}KB")
                compressedUri
                
            } catch (e: Exception) {
                println("[InvoiceUploadViewModel] Image compression failed: ${e.message}")
                null
            }
        }
    }
    
    private fun fixImageOrientation(context: Context, imageUri: Uri, bitmap: Bitmap): Bitmap {
        // For now, just return the bitmap as-is to avoid ExifInterface import issues
        // TODO: Add proper orientation handling later
        return bitmap
    }
    
    fun acknowledgeCompletion() {
        _uiState.value = InvoiceUploadUiState() // Reset to initial state
    }
    
    fun reset() {
        _uiState.value = InvoiceUploadUiState()
    }
}

data class InvoiceUploadUiState(
    val isUploading: Boolean = false,
    val uploadProgress: Int = 0,
    val uploadId: String? = null,
    val saveExpenseResponse: SaveExpenseResponse? = null,
    val isProcessing: Boolean = false,
    val extractionStatus: InvoiceExtractionStatus? = null,
    val isComplete: Boolean = false,
    val errorMessage: String? = null,
    val submissionMessage: String? = null
)

@Composable
fun InvoiceUploadScreen(
    groupId: Int,
    purchaserUserId: Int,
    onExpenseCreated: (Expense) -> Unit,
    onBack: () -> Unit,
    viewModel: InvoiceUploadViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri ->
            uri?.let { 
                viewModel.uploadInvoice(it, context, groupId, purchaserUserId)
            }
        }
    )
    
    GradientBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                
                Text(
                    text = "Upload Invoice",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.width(48.dp)) // Balance the back button
            }
            
            when {
                // Step 4: Results (check this first!)
                uiState.isComplete -> {
                    uiState.saveExpenseResponse?.let { response ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                
                                Text(
                                    text = "Upload Successful!",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center
                                )
                                
                                Text(
                                    text = response.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center
                                )
                                
                                Text(
                                    text = "Job ID: ${response.jobId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                    textAlign = TextAlign.Center
                                )
                                
                                ModernButton(
                                    text = "OK",
                                    onClick = {
                                        viewModel.acknowledgeCompletion()
                                        onBack() // Navigate back to MainActivity
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                )
                            }
                        }
                    }
                }
                
                // Step 2: Upload Progress
                uiState.isUploading -> {
                    UploadProgressCard(progress = uiState.uploadProgress)
                }
                
                // Step 3: Processing
                uiState.isProcessing -> {
                    ProcessingCard(
                        status = uiState.extractionStatus?.status,
                        progress = uiState.extractionStatus?.progress ?: 0
                    )
                }
                
                // Error State
                uiState.errorMessage != null -> {
                    ErrorCard(
                        message = uiState.errorMessage ?: "An error occurred",
                        onTryAgain = {
                            viewModel.reset()
                        }
                    )
                }
                
                // Step 1: File Selection (default case)
                else -> {
                    FileSelectionCard(
                        onSelectFile = {
                            filePickerLauncher.launch("*/*")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FileSelectionCard(
    onSelectFile: () -> Unit
) {
    ModernCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            
            Text(
                text = "Select Invoice to Upload",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = "Choose a PDF or image file containing your invoice. We'll extract all the details automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            ModernButton(
                text = "Choose File",
                onClick = onSelectFile,
                modifier = Modifier.fillMaxWidth()
            )
            
            Text(
                text = "Supported formats: PDF, JPG, PNG",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UploadProgressCard(progress: Int) {
    ModernCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Upload,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            
            Text(
                text = "Uploading Invoice",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            
            Text(
                text = "$progress%",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ProcessingCard(
    status: ExtractionStatus?,
    progress: Int
) {
    val infiniteTransition = rememberInfiniteTransition(label = "processing")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    
    ModernCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Create,
                contentDescription = null,
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer { rotationZ = rotation },
                tint = MaterialTheme.colorScheme.primary
            )
            
            Text(
                text = "Processing Invoice",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = when (status) {
                    ExtractionStatus.PENDING -> "Preparing document for analysis..."
                    ExtractionStatus.PROCESSING -> "Extracting invoice data using AI..."
                    else -> "Processing..."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
private fun InvoiceResultsCard(
    invoiceData: InvoiceData,
    onCreateExpense: () -> Unit,
    onTryAgain: () -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ModernCard {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50)
                        )
                        Text(
                            text = "Invoice Processed Successfully",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    
                    invoiceData.extractionConfidence?.let { confidence ->
                        Text(
                            text = "Extraction Confidence: ${(confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        
        item {
            ModernCard {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Invoice Details",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    invoiceData.invoiceNumber?.let { number ->
                        InvoiceDetailRow("Invoice #", number)
                    }
                    
                    invoiceData.invoiceDate?.let { date ->
                        InvoiceDetailRow("Date", date)
                    }
                    
                    invoiceData.vendorName?.let { vendor ->
                        InvoiceDetailRow("Vendor", vendor)
                    }
                    
                    InvoiceDetailRow(
                        "Total Amount", 
                        "${invoiceData.currency ?: "$"}${String.format("%.2f", invoiceData.totalAmount)}"
                    )
                }
            }
        }
        
        if (invoiceData.lineItems.isNotEmpty()) {
            item {
                ModernCard {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Line Items",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            
            items(invoiceData.lineItems) { item ->
                ModernCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            item.quantity?.let { qty ->
                                Text(
                                    text = "Qty: ${if (qty == qty.toInt().toDouble()) qty.toInt() else qty}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            
                            item.amount?.let { amount ->
                                Text(
                                    text = "${invoiceData.currency ?: "$"}${String.format("%.2f", amount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
        
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onTryAgain,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Try Another")
                }
                
                ModernButton(
                    text = "Create Expense",
                    onClick = onCreateExpense,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onTryAgain: () -> Unit
) {
    ModernCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.error
            )
            
            Text(
                text = "Processing Failed",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            ModernButton(
                text = "Try Again",
                onClick = onTryAgain,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun InvoiceDetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}