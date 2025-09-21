package com.example.secondwife.services

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

// Data models for expense extraction
@Serializable
data class ExtractedExpense(
    val amount: Double,
    val item: String,
    val date: String? = null,
    val currency: String, // Currency code (USD, EUR, GBP, etc.) - now extracted separately
    val merchant: String? = null // Merchant/store/place where the expense occurred
)

@Serializable
data class OpenAIMessage(
    val role: String,
    val content: String
)

@Serializable
data class OpenAIFunction(
    val name: String,
    val description: String,
    val parameters: JsonObject
)

@Serializable
data class OpenAIRequest(
    val messages: List<OpenAIMessage>,
    val functions: List<OpenAIFunction>,
    val function_call: String = "auto"
)

@Serializable
data class FunctionCall(
    val name: String,
    val arguments: String
)

@Serializable
data class OpenAIChoice(
    val message: JsonObject
)

@Serializable
data class OpenAIResponse(
    val choices: List<OpenAIChoice>
)

// Expense extraction states
sealed class ExtractionState {
    object Idle : ExtractionState()
    object Processing : ExtractionState()
    data class Success(val expense: ExtractedExpense) : ExtractionState()
    data class Error(val message: String) : ExtractionState()
}

// Interface for expense extraction service
interface ExpenseExtractionService {
    suspend fun extractExpense(speechText: String): ExtractionState
}

// Azure OpenAI implementation
class AzureOpenAIExtractionService(
    private val endpoint: String,
    private val apiKey: String,
    private val deploymentName: String
) : ExpenseExtractionService {
    
    private val client = OkHttpClient.Builder()
        .build()
    
    private val json = Json { 
        ignoreUnknownKeys = true
        isLenient = true
    }
    
    override suspend fun extractExpense(speechText: String): ExtractionState = withContext(Dispatchers.IO) {
        try {
            if (endpoint.isEmpty() || apiKey.isEmpty() || deploymentName.isEmpty()) {
                return@withContext ExtractionState.Error("Azure OpenAI service not configured")
            }
            
            val requestBody = createRequestBody(speechText)
            val request = Request.Builder()
                .url("$endpoint/openai/deployments/$deploymentName/chat/completions?api-version=2024-02-15-preview")
                .addHeader("Content-Type", "application/json")
                .addHeader("api-key", apiKey)
                .post(requestBody)
                .build()
            
            val response = client.newCall(request).execute()
            
            if (!response.isSuccessful) {
                return@withContext ExtractionState.Error("API call failed: ${response.code} ${response.message}")
            }
            
            val responseBody = response.body?.string()
                ?: return@withContext ExtractionState.Error("Empty response from API")
            
            val openAIResponse = json.decodeFromString<OpenAIResponse>(responseBody)
            
            if (openAIResponse.choices.isEmpty()) {
                return@withContext ExtractionState.Error("No choices in API response")
            }
            
            val choice = openAIResponse.choices[0]
            val functionCall = choice.message["function_call"]?.jsonObject
            
            if (functionCall == null) {
                return@withContext ExtractionState.Error("No function call found in response")
            }
            
            val functionName = functionCall["name"]?.jsonPrimitive?.content
            val argumentsString = functionCall["arguments"]?.jsonPrimitive?.content
            
            if (functionName != "extract_expense" || argumentsString == null) {
                return@withContext ExtractionState.Error("Invalid function call format")
            }
            
            val arguments = json.parseToJsonElement(argumentsString).jsonObject
            val amount = arguments["amount"]?.jsonPrimitive?.doubleOrNull
                ?: return@withContext ExtractionState.Error("Missing or invalid amount")
            
            val rawCurrency = arguments["currency"]?.jsonPrimitive?.content
                ?: return@withContext ExtractionState.Error("Missing currency")
            
            val item = arguments["item"]?.jsonPrimitive?.content
                ?: return@withContext ExtractionState.Error("Missing item")
            
            val merchantString = arguments["merchant"]?.jsonPrimitive?.contentOrNull
            val dateString = arguments["date"]?.jsonPrimitive?.contentOrNull
            val processedDate = processDate(dateString)
            
            // Normalize currency to standard format
            val normalizedCurrency = normalizeCurrency(rawCurrency)
            
            val extractedExpense = ExtractedExpense(
                amount = amount,
                item = item,
                date = processedDate,
                currency = normalizedCurrency,
                merchant = merchantString?.takeIf { it.isNotBlank() }
            )
            
            ExtractionState.Success(extractedExpense)
            
        } catch (e: IOException) {
            ExtractionState.Error("Network error: ${e.message}")
        } catch (e: Exception) {
            ExtractionState.Error("Extraction failed: ${e.message}")
        }
    }
    
    private fun createRequestBody(speechText: String): RequestBody {
        val request = OpenAIRequest(
            messages = listOf(
                OpenAIMessage(
                    role = "user",
                    content = speechText
                )
            ),
            functions = listOf(
                OpenAIFunction(
                    name = "extract_expense",
                    description = "Extract amount, currency, item, merchant/place, and optional date from a free-form expense sentence",
                    parameters = buildJsonObject {
                        put("type", "object")
                        put("properties", buildJsonObject {
                            put("amount", buildJsonObject { 
                                put("type", "number")
                                put("description", "The numerical amount without currency symbol")
                            })
                            put("currency", buildJsonObject { 
                                put("type", "string")
                                put("description", "The currency code (USD, EUR, GBP, etc.) or symbol ($, €, £)")
                            })
                            put("item", buildJsonObject { 
                                put("type", "string")
                                put("description", "The item or category of the expense")
                            })
                            put("merchant", buildJsonObject { 
                                put("type", "string")
                                put("nullable", true)
                                put("description", "The merchant, store, or place where the expense occurred if mentioned")
                            })
                            put("date", buildJsonObject { 
                                put("type", "string")
                                put("nullable", true)
                                put("description", "The date of the expense if mentioned")
                            })
                        })
                        put("required", buildJsonArray {
                            add("amount")
                            add("currency")
                            add("item")
                        })
                    }
                )
            ),
            function_call = "auto"
        )
        
        val jsonString = json.encodeToString(OpenAIRequest.serializer(), request)
        return jsonString.toRequestBody("application/json".toMediaType())
    }
    
    private fun normalizeCurrency(rawCurrency: String): String {
        val currency = rawCurrency.trim().uppercase()
        
        return when (currency) {
            "$", "DOLLAR", "DOLLARS", "USD", "US DOLLAR", "US DOLLARS" -> "USD"
            "€", "EURO", "EUROS", "EUR" -> "EUR"
            "£", "POUND", "POUNDS", "GBP", "BRITISH POUND" -> "GBP"
            "¥", "YEN", "JPY", "JAPANESE YEN" -> "JPY"
            "₹", "RUPEE", "RUPEES", "INR", "INDIAN RUPEE" -> "INR"
            "C$", "CAD", "CANADIAN DOLLAR", "CANADIAN DOLLARS" -> "CAD"
            "A$", "AUD", "AUSTRALIAN DOLLAR", "AUSTRALIAN DOLLARS" -> "AUD"
            "CHF", "SWISS FRANC", "SWISS FRANCS" -> "CHF"
            "CNY", "YUAN", "CHINESE YUAN", "RMB" -> "CNY"
            "KRW", "WON", "KOREAN WON" -> "KRW"
            // If it's already a 3-letter currency code, use it as-is
            else -> if (currency.length == 3 && currency.all { it.isLetter() }) {
                currency
            } else {
                "USD" // Default fallback
            }
        }
    }
    
    private fun processDate(dateString: String?): String? {
        if (dateString.isNullOrBlank()) return null
        
        return try {
            // Handle common date phrases
            when (dateString.lowercase()) {
                "today" -> LocalDate.now().toString()
                "yesterday" -> LocalDate.now().minusDays(1).toString()
                "tomorrow" -> LocalDate.now().plusDays(1).toString()
                else -> {
                    // Try to parse as ISO date or return as-is
                    try {
                        LocalDate.parse(dateString).toString()
                    } catch (e: DateTimeParseException) {
                        // If parsing fails, return the original string
                        dateString
                    }
                }
            }
        } catch (e: Exception) {
            dateString // Return original if processing fails
        }
    }
}

// Mock implementation for testing
class MockExpenseExtractionService : ExpenseExtractionService {
    override suspend fun extractExpense(speechText: String): ExtractionState {
        // Simulate processing delay
        kotlinx.coroutines.delay(1500)
        
        // Simple mock extraction based on speech text
        return try {
            val words = speechText.lowercase().split(" ")
            val amount = words.find { it.matches(Regex("\\d+(\\.\\d+)?")) }?.toDoubleOrNull() ?: 0.0
            
            // Mock currency detection
            val currency = when {
                words.any { it.contains("dollar") || it.contains("$") || it.contains("usd") } -> "USD"
                words.any { it.contains("euro") || it.contains("€") || it.contains("eur") } -> "EUR"
                words.any { it.contains("pound") || it.contains("£") || it.contains("gbp") } -> "GBP"
                words.any { it.contains("yen") || it.contains("¥") || it.contains("jpy") } -> "JPY"
                words.any { it.contains("rupee") || it.contains("₹") || it.contains("inr") } -> "INR"
                else -> "USD" // Default
            }
            
            val item = when {
                words.any { it.contains("lunch") || it.contains("food") || it.contains("dinner") } -> "Food"
                words.any { it.contains("gas") || it.contains("fuel") } -> "Gas"
                words.any { it.contains("grocery") || it.contains("groceries") } -> "Groceries"
                words.any { it.contains("coffee") } -> "Coffee"
                else -> "Miscellaneous"
            }
            
            val date = when {
                words.contains("yesterday") -> LocalDate.now().minusDays(1).toString()
                words.contains("today") -> LocalDate.now().toString()
                else -> null
            }
            
            ExtractionState.Success(
                ExtractedExpense(
                    amount = amount,
                    item = item,
                    date = date,
                    currency = currency
                )
            )
        } catch (e: Exception) {
            ExtractionState.Error("Mock extraction failed: ${e.message}")
        }
    }
}