package com.example.secondwife.di

import com.example.secondwife.BuildConfig
import com.example.secondwife.data.InMemoryExpenseRepository
import com.example.secondwife.data.InMemoryGroupRepository
import com.example.secondwife.data.ApiGroupRepository
import com.example.secondwife.data.ExpenseRepository
import com.example.secondwife.data.GroupRepository
import com.example.secondwife.services.AzureDocumentIntelligenceService
import com.example.secondwife.services.MockAzureDocumentIntelligenceService
import com.example.secondwife.services.TranscriptionService
import com.example.secondwife.services.MockTranscriptionService
import com.example.secondwife.services.RealAzureDocumentIntelligenceService
import com.example.secondwife.services.RealAzureTranscriptionService
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.services.InvoiceServiceImpl
import com.example.secondwife.services.MockInvoiceService
import com.example.secondwife.services.SpeechRecognitionService
import com.example.secondwife.services.AndroidSpeechRecognitionService
import com.example.secondwife.services.AzureSpeechRecognitionService
import com.example.secondwife.services.MockSpeechRecognitionService


import com.example.secondwife.services.AuthService
import com.example.secondwife.services.AuthServiceImpl
import com.example.secondwife.services.MockAuthService
import com.example.secondwife.services.GroupService
import com.example.secondwife.services.GroupServiceImpl
import com.example.secondwife.services.MockGroupService
import com.example.secondwife.services.RecommendationService

object ServiceLocator {
    
    // Context will be set by Application class
    var applicationContext: android.content.Context? = null
    val expenseRepository: ExpenseRepository by lazy { InMemoryExpenseRepository() }
    val groupRepository: GroupRepository by lazy { 
        if (BuildConfig.USE_MOCKS) {
            InMemoryGroupRepository()
        } else {
            ApiGroupRepository(groupService)
        }
    }

    val documentIntelligence: AzureDocumentIntelligenceService by lazy {
        if (BuildConfig.USE_MOCKS || BuildConfig.AZURE_DI_ENDPOINT.isBlank() || BuildConfig.AZURE_DI_KEY.isBlank()) {
            MockAzureDocumentIntelligenceService()
        } else {
            RealAzureDocumentIntelligenceService(
                endpoint = BuildConfig.AZURE_DI_ENDPOINT,
                apiKey = BuildConfig.AZURE_DI_KEY
            )
        }
    }

    val transcriptionService: TranscriptionService by lazy {
        if (BuildConfig.USE_MOCKS || BuildConfig.AZURE_SPEECH_REGION.isBlank() || BuildConfig.AZURE_SPEECH_KEY.isBlank()) {
            MockTranscriptionService()
        } else {
            RealAzureTranscriptionService(
                region = BuildConfig.AZURE_SPEECH_REGION,
                apiKey = BuildConfig.AZURE_SPEECH_KEY
            )
        }
    }
    
    val invoiceService: InvoiceService by lazy {
        if (BuildConfig.USE_MOCKS || BuildConfig.BACKEND_API_URL.isBlank()) {
            MockInvoiceService()
        } else {
            InvoiceServiceImpl(baseUrl = BuildConfig.BACKEND_API_URL)
        }
    }
    
    val speechRecognitionService: SpeechRecognitionService by lazy {
        when {
            // Priority: Use Android Speech Recognition if context is available
            applicationContext != null -> AndroidSpeechRecognitionService(applicationContext!!)
            // Fallback: Azure Speech Service if configured
            !BuildConfig.AZURE_SPEECH_KEY.isBlank() && !BuildConfig.AZURE_SPEECH_REGION.isBlank() -> {
                AzureSpeechRecognitionService(
                    context = applicationContext!!,
                    subscriptionKey = BuildConfig.AZURE_SPEECH_KEY,
                    region = BuildConfig.AZURE_SPEECH_REGION
                )
            }
            // Last resort: Mock service
            else -> MockSpeechRecognitionService()
        }
    }
    


    
    val authService: AuthService by lazy {
        AuthServiceImpl()
    }
    
    val groupService: GroupService by lazy {
        if (BuildConfig.USE_MOCKS) {
            MockGroupService()
        } else {
            GroupServiceImpl()
        }
    }
    
    val recommendationService: RecommendationService by lazy {
        RecommendationService()
    }
}


