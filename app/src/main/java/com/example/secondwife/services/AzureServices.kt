package com.example.secondwife.services

import com.azure.ai.formrecognizer.FormRecognizerClientBuilder
import com.azure.core.credential.AzureKeyCredential
import com.example.secondwife.data.Expense
import com.example.secondwife.data.ExpenseItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

interface AzureDocumentIntelligenceService {
    suspend fun extractFromImage(imagePath: String): Expense
}

interface TranscriptionService {
    fun startLive(onPartial: (String) -> Unit)
    suspend fun stopAndFinalize(): String
}

class MockAzureDocumentIntelligenceService : AzureDocumentIntelligenceService {
    override suspend fun extractFromImage(imagePath: String): Expense {
        delay(200)
        val items = listOf(
            ExpenseItem(name = "Milk", quantity = 2, unitPrice = 1.5),
            ExpenseItem(name = "Bread", quantity = 1, unitPrice = 2.0)
        )
        val total = items.sumOf { it.unitPrice ?: 0.0 }
        return Expense(
            id = "",
            groupId = "",
            purchaserUserId = "",
            dateEpochMs = System.currentTimeMillis(),
            currency = "USD",
            items = items,
            total = total,
            category = null,
            receiptImageUrl = imagePath,
            voiceNoteUrl = null
        )
    }
}

class MockTranscriptionService : TranscriptionService {
    private var buffer: String = ""
    override fun startLive(onPartial: (String) -> Unit) {
        buffer = "Listening... Milk two packs, Bread one pack"
        onPartial(buffer)
    }
    override suspend fun stopAndFinalize(): String {
        delay(200)
        return buffer
    }
}

class RealAzureDocumentIntelligenceService(
    private val endpoint: String,
    private val apiKey: String
) : AzureDocumentIntelligenceService {
    override suspend fun extractFromImage(imagePath: String): Expense = withContext(Dispatchers.IO) {
        val client = FormRecognizerClientBuilder()
            .endpoint(endpoint)
            .credential(AzureKeyCredential(apiKey))
            .buildClient()

        val file = File(imagePath.removePrefix("file://"))
        FileInputStream(file).use { inputStream ->
            val poller = client.beginRecognizeInvoices(inputStream, file.length())
            val first = poller.finalResult.firstOrNull()
            val items = mutableListOf<ExpenseItem>()
            var total = 0.0
            if (first != null) {
                val fields = first.fields
                val totalField = fields["Total"]?.value?.asFloat()
                if (totalField != null) total = totalField.toDouble()
                val itemsField = fields["Items"]?.value?.asList()
                itemsField?.forEach { itemField ->
                    val map = itemField.value?.asMap()
                    val name = map?.get("Name")?.valueData?.text ?: map?.get("Description")?.valueData?.text ?: "Item"
                    val unitPrice = map?.get("Price")?.value?.asFloat()?.toDouble() ?: 0.0
                    val quantity = map?.get("Quantity")?.value?.asLong()?.toInt() ?: 1
                    items.add(ExpenseItem(name = name, quantity = quantity, unitPrice = unitPrice))
                }
                if (total == 0.0 && items.isNotEmpty()) total = items.sumOf { it.unitPrice ?: 0.0 }
            }
            Expense(
                id = "",
                groupId = "",
                purchaserUserId = "",
                dateEpochMs = System.currentTimeMillis(),
                currency = "USD",
                items = if (items.isNotEmpty()) items else listOf(ExpenseItem(name = "Item", quantity = 1, unitPrice = 0.0)),
                total = total,
                category = null,
                receiptImageUrl = imagePath,
                voiceNoteUrl = null
            )
        }
    }
}

// Real Azure Speech implementation (mic-based when audioPath == "mic://live")
class RealAzureTranscriptionService(
    private val region: String,
    private val apiKey: String
) : TranscriptionService {
    private var recognizer: com.microsoft.cognitiveservices.speech.SpeechRecognizer? = null
    private var config: com.microsoft.cognitiveservices.speech.SpeechConfig? = null
    private var latestText: String = ""

    override fun startLive(onPartial: (String) -> Unit) {
        stopInternal()
        val cfg = com.microsoft.cognitiveservices.speech.SpeechConfig.fromSubscription(apiKey, region)
        val rec = com.microsoft.cognitiveservices.speech.SpeechRecognizer(cfg)
        config = cfg
        recognizer = rec
        rec.recognizing.addEventListener { _, e ->
            val t = e.result?.text ?: ""
            latestText = t
            onPartial(t)
        }
        rec.recognized.addEventListener { _, e ->
            val t = e.result?.text ?: ""
            latestText = t
            onPartial(t)
        }
        rec.startContinuousRecognitionAsync()
    }

    override suspend fun stopAndFinalize(): String {
        recognizer?.stopContinuousRecognitionAsync()?.get()
        val finalText = latestText
        stopInternal()
        return finalText
    }

    private fun stopInternal() {
        recognizer?.close()
        config?.close()
        recognizer = null
        config = null
    }
}


