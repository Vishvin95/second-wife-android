package com.example.secondwife.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.secondwife.data.*
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.ui.components.ModernCard
import com.example.secondwife.ui.components.ModernButton
import com.example.secondwife.ui.components.GradientBackground
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class CameraReceiptViewModel(
    private val invoiceService: InvoiceService = ServiceLocator.invoiceService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(CameraReceiptUiState())
    val uiState: StateFlow<CameraReceiptUiState> = _uiState
    
    fun onImageCaptured(imageUri: Uri) {
        _uiState.value = _uiState.value.copy(
            capturedImageUri = imageUri,
            showPreview = true,
            errorMessage = null
        )
    }
    
    fun processImage(context: Context, groupId: Int, purchaserUserId: Int) {
        val imageUri = _uiState.value.capturedImageUri ?: return
        
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                processingProgress = 0,
                errorMessage = null
            )
            
            try {
                // Compress image to ensure size <= 4MB
                val compressedImageUri = compressImage(context, imageUri)
                
                val result = invoiceService.uploadInvoice(
                    context = context,
                    fileUri = compressedImageUri ?: imageUri, // Use compressed or original if compression fails
                    groupId = groupId,
                    userId = purchaserUserId,
                    onProgress = { progress ->
                        _uiState.value = _uiState.value.copy(processingProgress = progress)
                    }
                )
            
            result.fold(
                onSuccess = { saveExpenseResponse ->
                    _uiState.value = _uiState.value.copy(
                        isProcessing = false,
                        processingProgress = 100,
                        isComplete = true,
                        saveExpenseResponse = saveExpenseResponse
                    )
                },
                onFailure = { error ->
                    val userFriendlyMessage = when {
                        error.message?.contains("expired") == true -> 
                            "The processing session has expired. Please try capturing again."
                        error.message?.contains("Upload not found") == true -> 
                            "The image couldn't be processed. This may be due to network delays. Please try again."
                        error.message?.contains("Service busy") == true -> 
                            "The service is currently busy. Please wait a moment and try again."
                        error.message?.contains("Network error") == true -> 
                            "Network connection error. Please check your internet connection and try again."
                        error.message?.contains("File too large") == true -> 
                            "The captured image is too large. Please try capturing again."
                        error.message?.contains("Permission denied") == true -> 
                            "Cannot access the camera or save the image. Please check app permissions."
                        else -> "Processing failed: ${error.message}"
                    }
                    _uiState.value = _uiState.value.copy(
                        isProcessing = false,
                        errorMessage = userFriendlyMessage
                    )
                }
            )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isProcessing = false,
                    errorMessage = "Failed to process image: ${e.message}"
                )
            }
        }
    }
    
    private suspend fun compressImage(context: Context, originalUri: Uri): Uri? {
        return withContext(Dispatchers.IO) {
            try {
                // Get the original file path
                val inputStream = context.contentResolver.openInputStream(originalUri)
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                
                if (originalBitmap == null) {
                    println("[CameraReceiptViewModel] Failed to decode original image")
                    return@withContext null
                }
                
                // Fix orientation based on EXIF data
                val orientationCorrectedBitmap = fixImageOrientation(context, originalUri, originalBitmap)
                
                // Calculate target size to ensure file is <= 4MB
                val targetSizeBytes = 4 * 1024 * 1024 // 4MB
                var quality = 90
                var compressedBitmap = orientationCorrectedBitmap
                
                // If image is too large, reduce dimensions first
                val maxDimension = 2048 // Max width or height
                if (orientationCorrectedBitmap.width > maxDimension || orientationCorrectedBitmap.height > maxDimension) {
                    val scaleFactor = min(
                        maxDimension.toFloat() / orientationCorrectedBitmap.width,
                        maxDimension.toFloat() / orientationCorrectedBitmap.height
                    )
                    val newWidth = (orientationCorrectedBitmap.width * scaleFactor).toInt()
                    val newHeight = (orientationCorrectedBitmap.height * scaleFactor).toInt()
                    
                    compressedBitmap = Bitmap.createScaledBitmap(orientationCorrectedBitmap, newWidth, newHeight, true)
                    if (compressedBitmap != orientationCorrectedBitmap) {
                        orientationCorrectedBitmap.recycle()
                    }
                    
                    println("[CameraReceiptViewModel] Resized image to ${newWidth}x${newHeight}")
                }
                
                // Create compressed file
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val compressedFile = File(context.cacheDir, "compressed_receipt_$timeStamp.jpg")
                
                // Compress with quality adjustment until size is acceptable
                var fileSizeBytes: Long
                do {
                    val outputStream = FileOutputStream(compressedFile)
                    compressedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
                    outputStream.close()
                    
                    fileSizeBytes = compressedFile.length()
                    println("[CameraReceiptViewModel] Compressed to ${fileSizeBytes / 1024}KB with quality $quality")
                    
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
                
                println("[CameraReceiptViewModel] Image compressed successfully: ${fileSizeBytes / 1024}KB")
                compressedUri
                
            } catch (e: Exception) {
                println("[CameraReceiptViewModel] Image compression failed: ${e.message}")
                null
            }
        }
    }
    
    private fun fixImageOrientation(context: Context, imageUri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val inputStream = context.contentResolver.openInputStream(imageUri)
            val exif = ExifInterface(inputStream!!)
            inputStream.close()
            
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            
            val rotationAngle = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            
            if (rotationAngle != 0f) {
                val matrix = Matrix()
                matrix.postRotate(rotationAngle)
                val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotatedBitmap != bitmap) {
                    bitmap.recycle()
                }
                println("[CameraReceiptViewModel] Fixed image orientation: $rotationAngle degrees")
                rotatedBitmap
            } else {
                bitmap
            }
        } catch (e: Exception) {
            println("[CameraReceiptViewModel] Failed to fix orientation: ${e.message}")
            bitmap
        }
    }
    

    

    
    fun retryCapture() {
        _uiState.value = CameraReceiptUiState()
    }
    
    fun retryProcessing(context: Context, groupId: Int, purchaserUserId: Int) {
        _uiState.value = _uiState.value.copy(
            isProcessing = false,
            isExtracting = false,
            isComplete = false,
            errorMessage = null,
            processingProgress = 0,
            extractionStatus = null
        )
        processImage(context, groupId, purchaserUserId)
    }
}

data class CameraReceiptUiState(
    val capturedImageUri: Uri? = null,
    val showPreview: Boolean = false,
    val isProcessing: Boolean = false,
    val processingProgress: Int = 0,
    val uploadId: String? = null,
    val saveExpenseResponse: SaveExpenseResponse? = null,
    val isExtracting: Boolean = false,
    val extractionStatus: InvoiceExtractionStatus? = null,
    val isComplete: Boolean = false,
    val errorMessage: String? = null
)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraReceiptScreen(
    groupId: Int,
    purchaserUserId: Int,
    onExpenseCreated: (Expense) -> Unit,
    onBack: () -> Unit,
    viewModel: CameraReceiptViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    
    // Camera permission
    val cameraPermission = rememberPermissionState(android.Manifest.permission.CAMERA)
    
    // Create image URI function
    fun createImageUri(): Uri? {
        return try {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val imageFile = File(context.filesDir, "receipt_$timeStamp.jpg")
            FileProvider.getUriForFile(context, "${context.packageName}.provider", imageFile)
        } catch (e: Exception) {
            null
        }
    }
    
    // Store the current image URI
    var currentImageUri by remember { mutableStateOf<Uri?>(null) }
    
    // Camera launcher
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success && currentImageUri != null) {
                viewModel.onImageCaptured(currentImageUri!!)
                Toast.makeText(context, "Receipt captured successfully!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Failed to capture image", Toast.LENGTH_SHORT).show()
            }
        }
    )
    
    fun launchCamera() {
        if (!cameraPermission.status.isGranted) {
            cameraPermission.launchPermissionRequest()
            return
        }
        
        val imageUri = createImageUri()
        if (imageUri == null) {
            Toast.makeText(context, "Error: Could not create image file. Please check app permissions.", Toast.LENGTH_LONG).show()
            return
        }
        
        currentImageUri = imageUri
        
        try {
            cameraLauncher.launch(imageUri)
        } catch (e: Exception) {
            Toast.makeText(context, "Error launching camera: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
    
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
                    text = "Capture Receipt",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.width(48.dp))
            }
            
            when {
                // Step 1: Camera Capture
                !uiState.showPreview && uiState.errorMessage == null -> {
                    CameraCaptureCard(
                        onLaunchCamera = { launchCamera() },
                        hasPermission = cameraPermission.status.isGranted,
                        onRequestPermission = { cameraPermission.launchPermissionRequest() }
                    )
                }
                
                // Step 2: Image Preview & Confirmation
                uiState.showPreview && !uiState.isProcessing && !uiState.isExtracting && !uiState.isComplete -> {
                    ImagePreviewCard(
                        imageUri = uiState.capturedImageUri,
                        onConfirm = { 
                            viewModel.processImage(context, groupId, purchaserUserId) 
                        },
                        onRetake = { 
                            viewModel.retryCapture()
                            launchCamera() 
                        }
                    )
                }
                
                // Step 3: Processing
                uiState.isProcessing -> {
                    ProcessingCard(
                        title = "Processing Receipt",
                        subtitle = "Uploading and analyzing your receipt...",
                        progress = uiState.processingProgress
                    )
                }
                
                // Step 4: AI Extraction
                uiState.isExtracting -> {
                    ProcessingCard(
                        title = "Extracting Data",
                        subtitle = when (uiState.extractionStatus?.status) {
                            ExtractionStatus.PENDING -> "Preparing receipt for analysis..."
                            ExtractionStatus.PROCESSING -> "Extracting receipt data using AI..."
                            else -> "Processing..."
                        },
                        progress = uiState.extractionStatus?.progress ?: 0
                    )
                }
                
                // Step 5: Results
                uiState.isComplete -> {
                    uiState.saveExpenseResponse?.let { response ->
                        SuccessCard(
                            response = response,
                            onBackToMain = {
                                viewModel.retryCapture() // Reset state
                                onBack() // Navigate back to MainActivity
                            }
                        )
                    }
                }
                
                // Error State
                uiState.errorMessage != null -> {
                    ErrorCard(
                        title = "Processing Failed",
                        message = uiState.errorMessage ?: "An error occurred",
                        onTryAgain = {
                            if (uiState.capturedImageUri != null) {
                                viewModel.retryProcessing(context, groupId, purchaserUserId)
                            } else {
                                viewModel.retryCapture()
                            }
                        },
                        onStartOver = {
                            viewModel.retryCapture()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraCaptureCard(
    onLaunchCamera: () -> Unit,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit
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
                imageVector = Icons.Default.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            
            Text(
                text = "Capture Receipt",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = if (hasPermission) {
                    "Take a clear photo of your receipt. Make sure all text is visible and the image is well-lit."
                } else {
                    "Camera permission is required to capture receipts. Please grant permission to continue."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            ModernButton(
                text = if (hasPermission) "Open Camera" else "Grant Permission",
                onClick = if (hasPermission) onLaunchCamera else onRequestPermission,
                modifier = Modifier.fillMaxWidth()
            )
            
            if (hasPermission) {
                Text(
                    text = "Tips: Hold the camera steady and ensure good lighting for best results",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewCard(
    imageUri: Uri?,
    onConfirm: () -> Unit,
    onRetake: () -> Unit
) {
    ModernCard {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Preview Captured Receipt",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            // Image preview
            if (imageUri != null) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = "Captured receipt",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            
            Text(
                text = "Is the receipt clear and readable? We'll extract the details automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onRetake,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Retake")
                }
                
                ModernButton(
                    text = "Process Receipt",
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ProcessingCard(
    title: String,
    subtitle: String,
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
                imageVector = Icons.Default.Save,
                contentDescription = null,
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer { rotationZ = rotation },
                tint = MaterialTheme.colorScheme.primary
            )
            
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun ReceiptResultsCard(
    imageUri: Uri?,
    invoiceData: InvoiceData,
    onCreateExpense: () -> Unit,
    onTryAgain: () -> Unit
) {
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
                    text = "Receipt Processed Successfully",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            
            // Show captured image thumbnail
            if (imageUri != null) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = "Processed receipt",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            
            // Extracted data summary
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                invoiceData.vendorName?.let { vendor ->
                    DetailRow("Vendor", vendor)
                }
                
                invoiceData.invoiceDate?.let { date ->
                    DetailRow("Date", date)
                }
                
                DetailRow(
                    "Total Amount", 
                    "${invoiceData.currency ?: "$"}${String.format("%.2f", invoiceData.totalAmount)}"
                )
                
                DetailRow("Items Found", "${invoiceData.lineItems.size}")
                
                invoiceData.extractionConfidence?.let { confidence ->
                    DetailRow("Confidence", "${(confidence * 100).toInt()}%")
                }
            }
            
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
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
    title: String,
    message: String,
    onTryAgain: () -> Unit,
    onStartOver: () -> Unit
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
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick = onStartOver,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start Over")
                }
                
                ModernButton(
                    text = "Try Again",
                    onClick = onTryAgain,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun DetailRow(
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

@Composable
private fun SuccessCard(
    response: SaveExpenseResponse,
    onBackToMain: () -> Unit
) {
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
                onClick = onBackToMain,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }
    }
}