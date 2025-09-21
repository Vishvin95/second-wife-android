package com.example.secondwife.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.secondwife.feature.addexpense.AddExpenseViewModel
import com.example.secondwife.feature.addexpense.AddExpenseUiState
import com.example.secondwife.di.ServiceLocator
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun AddExpenseScreen(onBack: () -> Unit, onOpenManual: () -> Unit = {}) {
    val vm: AddExpenseViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return AddExpenseViewModel(
                repo = ServiceLocator.expenseRepository,
                docService = ServiceLocator.documentIntelligence,
                asr = ServiceLocator.transcriptionService,
                recommendationService = ServiceLocator.recommendationService
            ) as T
        }
    })
    val state: AddExpenseUiState by vm.state.collectAsState()
    val context = LocalContext.current

    val cameraPermission = rememberPermissionState(Manifest.permission.CAMERA)
    val audioPermission = rememberPermissionState(Manifest.permission.RECORD_AUDIO)
    val storagePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberPermissionState(Manifest.permission.READ_MEDIA_IMAGES)
    } else {
        rememberPermissionState(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val imageUriState = remember { mutableStateOf<Uri?>(null) }
    
    // Camera launcher for capturing receipts
    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            imageUriState.value?.let { uri ->
                vm.onImageCaptured(uri.toString())
                Toast.makeText(context, "Receipt captured successfully!", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Failed to capture image", Toast.LENGTH_SHORT).show()
        }
    }

    // File picker launcher for PDF and image files
    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Grant persistable permission
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            vm.onImageCaptured(uri.toString())
            Toast.makeText(context, "File selected successfully!", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchCamera() {
        if (!cameraPermission.status.isGranted) {
            cameraPermission.launchPermissionRequest()
            return
        }
        try {
            // Create a unique filename with timestamp
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val photoFile = File.createTempFile("receipt_${timeStamp}_", ".jpg", context.cacheDir)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".provider", photoFile)
            imageUriState.value = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(context, "Error launching camera: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun launchFilePicker() {
        if (!storagePermission.status.isGranted) {
            storagePermission.launchPermissionRequest()
            return
        }
        try {
            // Launch document picker with MIME type filters for PDF and images
            filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
        } catch (e: Exception) {
            Toast.makeText(context, "Error opening file picker: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun startLiveTranscription() {
        if (!audioPermission.status.isGranted) {
            audioPermission.launchPermissionRequest()
            return
        }
        vm.onAudioRecorded("mic://live")
        vm.startLiveTranscription()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(PaddingValues(24.dp)),
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Add Expense")
        Spacer(Modifier.height(12.dp))
        Button(onClick = { launchCamera() }) { Text("Capture Receipt") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { launchFilePicker() }) { Text("Upload from Device (PDF/Image)") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { vm.extractFromImage(groupId = "demo-group", purchaserUserId = "demo-user") }, enabled = state.imagePath != null || imageUriState.value != null) { Text("Analyze Receipt") }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { startLiveTranscription() }) { Text(if (state.isListening) "Listening..." else "Record Voice Note") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.acceptVoiceTranscript(groupId = "demo-group", purchaserUserId = "demo-user") }) { Text("Accept Voice Note") }
        Text(state.liveTranscript)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onOpenManual) { Text("Add Manually") }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { vm.saveExpense(groupId = "demo-group", purchaserUserId = "demo-user"); onBack() }, enabled = !state.isSaving && state.expense != null) { Text(if (state.isSaving) "Saving..." else "Save") }
        if (state.errorMessage != null) {
            Spacer(Modifier.height(8.dp))
            Text("Error: ${'$'}{state.errorMessage}")
        }
    }
}


