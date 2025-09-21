package com.example.secondwife.services

import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.example.secondwife.data.*
import java.util.concurrent.TimeUnit

interface AuthService {
    suspend fun signUp(request: SignUpRequest): Result<SignUpResponse>
    suspend fun checkUsername(request: CheckUsernameRequest): Result<CheckUsernameResponse>
    suspend fun signIn(request: SignInRequest): Result<SignInResponse>
    suspend fun testConnectivity(): Result<String>
}

class AuthServiceImpl(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            println("[AuthService] HTTP Request: ${request.method} ${request.url}")
            println("[AuthService] HTTP Headers: ${request.headers}")
            val response = chain.proceed(request)
            println("[AuthService] HTTP Response: ${response.code} ${response.message}")
            response
        }
        .build(),
    private val json: Json = Json { 
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : AuthService {
    
    private val baseUrl = "https://secondwife-g9hkamd5bkdxdsgk.centralus-01.azurewebsites.net"
    
    override suspend fun signUp(request: SignUpRequest): Result<SignUpResponse> {
        return withContext(Dispatchers.IO) {
            try {
            println("[AuthService] Attempting sign up for username: ${request.username}")
            println("[AuthService] Base URL: $baseUrl")
            
            val requestBody = json.encodeToString(SignUpRequest.serializer(), request)
            println("[AuthService] Request body: $requestBody")
            
            val fullUrl = "$baseUrl/api/UserAuthentication/sign-up"
            println("[AuthService] Full URL: $fullUrl")
            
            val httpRequest = Request.Builder()
                .url(fullUrl)
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .addHeader("Content-Type", "application/json")
                .build()
            
            println("[AuthService] Making HTTP request...")
            val response = httpClient.newCall(httpRequest).execute()
            val responseBody = response.body?.string() ?: ""
            
            println("[AuthService] Sign up response code: ${response.code}")
            println("[AuthService] Sign up response headers: ${response.headers}")
            println("[AuthService] Sign up response body: $responseBody")
            
            if (response.isSuccessful) {
                try {
                    val signUpResponse = json.decodeFromString<SignUpResponse>(responseBody)
                    println("[AuthService] Sign up successful: ${signUpResponse.success}")
                    println("[AuthService] Parsed response: success=${signUpResponse.success}, message='${signUpResponse.message}'")
                    Result.success(signUpResponse)
                } catch (jsonException: Exception) {
                    println("[AuthService] JSON parsing failed: ${jsonException.message}")
                    println("[AuthService] Raw response body was: '$responseBody'")
                    Result.failure(Exception("Invalid response format from server. Expected JSON but got: ${responseBody.take(100)}"))
                }
            } else {
                val errorMessage = when (response.code) {
                    400 -> "Invalid request. Please check your input."
                    409 -> "Username already exists. Please choose a different username."
                    422 -> "Invalid input format. Please check your username and password requirements."
                    500 -> "Server error. Please try again later."
                    else -> "Sign up failed: HTTP ${response.code} - $responseBody"
                }
                println("[AuthService] Sign up failed: $errorMessage")
                Result.failure(Exception(errorMessage))
            }
        } catch (e: Exception) {
            println("[AuthService] Sign up exception: ${e.message}")
            println("[AuthService] Exception type: ${e.javaClass.simpleName}")
            e.printStackTrace()
            
            val userFriendlyMessage = when {
                e.message?.contains("timeout") == true -> "Request timed out. Please check your internet connection and try again."
                e.message?.contains("network") == true -> "Network error. Please check your internet connection."
                e.message?.contains("Unable to resolve host") == true -> "Cannot connect to server. Please check your internet connection."
                e.message?.contains("JSON") == true -> "Invalid response format from server."
                e.message.isNullOrBlank() -> "Sign up failed. Please check your internet connection and try again."
                else -> "Sign up failed: ${e.message}"
            }
            Result.failure(Exception(userFriendlyMessage))
            } catch (e: Exception) {
                println("[AuthService] Outer exception in signUp: ${e.message}")
                Result.failure(Exception("Sign up failed: ${e.message}"))
            }
        }
    }
    
    override suspend fun checkUsername(request: CheckUsernameRequest): Result<CheckUsernameResponse> {
        return withContext(Dispatchers.IO) {
            try {
            println("[AuthService] Checking username availability: ${request.username}")
            
            val requestBody = json.encodeToString(CheckUsernameRequest.serializer(), request)
            val httpRequest = Request.Builder()
                .url("$baseUrl/api/UserAuthentication/check-username")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .addHeader("Content-Type", "application/json")
                .build()
            
            val response = httpClient.newCall(httpRequest).execute()
            val responseBody = response.body?.string() ?: ""
            
            println("[AuthService] Check username response code: ${response.code}")
            println("[AuthService] Check username response body: $responseBody")
            
            if (response.isSuccessful) {
                val checkResponse = json.decodeFromString<CheckUsernameResponse>(responseBody)
                println("[AuthService] Username available: ${checkResponse.isAvailable}")
                Result.success(checkResponse)
            } else {
                val errorMessage = "Failed to check username: ${response.code}"
                println("[AuthService] Check username failed: $errorMessage")
                Result.failure(Exception(errorMessage))
            }
        } catch (e: Exception) {
            println("[AuthService] Check username exception: ${e.message}")
            // For username check, we can be more lenient and assume availability on error
            Result.success(CheckUsernameResponse(isAvailable = true, message = "Unable to verify username availability"))
            }
        }
    }
    
    override suspend fun signIn(request: SignInRequest): Result<SignInResponse> {
        return withContext(Dispatchers.IO) {
            try {
                println("[AuthService] Attempting sign in for username: ${request.username}")
                println("[AuthService] Base URL: $baseUrl")
                
                val requestBody = json.encodeToString(SignInRequest.serializer(), request)
                println("[AuthService] Request body: $requestBody")
                
                val fullUrl = "$baseUrl/api/UserAuthentication/sign-in"
                println("[AuthService] Full URL: $fullUrl")
                
                val httpRequest = Request.Builder()
                    .url(fullUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Content-Type", "application/json")
                    .build()
                
                println("[AuthService] Making HTTP request...")
                val response = httpClient.newCall(httpRequest).execute()
                val responseBody = response.body?.string() ?: ""
            
            println("[AuthService] Sign in response code: ${response.code}")
            println("[AuthService] Sign in response headers: ${response.headers}")
            println("[AuthService] Sign in response body: $responseBody")
            
            if (response.isSuccessful) {
                try {
                    val signInResponse = json.decodeFromString<SignInResponse>(responseBody)
                    println("[AuthService] Sign in successful: ${signInResponse.success}")
                    println("[AuthService] Parsed response: success=${signInResponse.success}, message='${signInResponse.message}', user=${signInResponse.user}")
                    Result.success(signInResponse)
                } catch (jsonException: Exception) {
                    println("[AuthService] JSON parsing failed: ${jsonException.message}")
                    println("[AuthService] Raw response body was: '$responseBody'")
                    Result.failure(Exception("Invalid response format from server. Expected JSON but got: ${responseBody.take(100)}"))
                }
            } else {
                val errorMessage = when (response.code) {
                    400 -> "Invalid request. Please check your input."
                    401 -> "Invalid username or password."
                    404 -> "User not found."
                    500 -> "Server error. Please try again later."
                    else -> "Sign in failed: HTTP ${response.code} - $responseBody"
                }
                println("[AuthService] Sign in failed: $errorMessage")
                Result.failure(Exception(errorMessage))
            }
        } catch (e: Exception) {
            println("[AuthService] Sign in exception: ${e.message}")
            println("[AuthService] Exception type: ${e.javaClass.simpleName}")
            e.printStackTrace()
            
            val userFriendlyMessage = when {
                e is java.net.SocketTimeoutException -> "Request timed out. Please check your internet connection and try again."
                e is java.net.UnknownHostException -> "Cannot connect to server. Please check your internet connection."
                e is java.net.ConnectException -> "Connection refused. The server may be down."
                e is javax.net.ssl.SSLException -> "SSL connection error. Please try again."
                e.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please check your internet connection and try again."
                e.message?.contains("network", ignoreCase = true) == true -> "Network error. Please check your internet connection."
                e.message?.contains("Unable to resolve host", ignoreCase = true) == true -> "Cannot connect to server. Please check your internet connection."
                e.message?.contains("JSON", ignoreCase = true) == true -> "Server returned invalid data format."
                e.message.isNullOrBlank() -> "Sign in failed due to unknown error. Please try again."
                else -> "Sign in failed: ${e.message}"
            }
            Result.failure(Exception(userFriendlyMessage))
            } catch (e: Exception) {
                println("[AuthService] Outer exception in signIn: ${e.message}")
                Result.failure(Exception("Sign in failed: ${e.message}"))
            }
        }
    }
    
    override suspend fun testConnectivity(): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
            println("[AuthService] Testing connectivity to: $baseUrl")
            
            // Try a simple GET request to see if server responds
            val httpRequest = Request.Builder()
                .url("$baseUrl/api/UserAuthentication/sign-in")
                .get() // Changed to GET to see what server returns
                .build()
            
            val response = httpClient.newCall(httpRequest).execute()
            val responseBody = response.body?.string() ?: ""
            
            val message = "Server responded with code: ${response.code}, body: ${responseBody.take(200)}"
            println("[AuthService] Connectivity test: $message")
            
            Result.success(message)
        } catch (e: Exception) {
            val errorMessage = "Connectivity test failed: ${e.message} (${e.javaClass.simpleName})"
            println("[AuthService] $errorMessage")
            Result.failure(Exception(errorMessage))
            }
        }
    }
}

class MockAuthService : AuthService {
    
    private val existingUsernames = mutableSetOf("admin", "test", "user", "demo")
    
    override suspend fun signUp(request: SignUpRequest): Result<SignUpResponse> {
        delay(1500) // Simulate network delay
        
        println("[MockAuthService] Mock sign up for username: ${request.username}")
        
        return if (existingUsernames.contains(request.username.lowercase())) {
            Result.failure(Exception("Username already exists. Please choose a different username."))
        } else {
            existingUsernames.add(request.username.lowercase())
            Result.success(SignUpResponse(
                success = true,
                userId = "user_${request.username}",
                message = "Account created successfully with ${request.currency} currency",
                token = "mock_token_${System.currentTimeMillis()}"
            ))
        }
    }
    
    override suspend fun checkUsername(request: CheckUsernameRequest): Result<CheckUsernameResponse> {
        delay(800) // Simulate network delay
        
        println("[MockAuthService] Mock check username: ${request.username}")
        
        val isAvailable = !existingUsernames.contains(request.username.lowercase())
        return Result.success(CheckUsernameResponse(
            isAvailable = isAvailable,
            message = if (isAvailable) "Username is available" else "Username is already taken"
        ))
    }
    
    override suspend fun signIn(request: SignInRequest): Result<SignInResponse> {
        delay(1200) // Simulate network delay
        
        println("[MockAuthService] Mock sign in for username: ${request.username}")
        
        return if (existingUsernames.contains(request.username.lowercase())) {
            Result.success(SignInResponse(
                success = true,
                message = "Sign in successful",
                user = UserInfo(
                    id = 1001,
                    username = request.username,
                    email = "${request.username}@example.com",
                    firstName = request.username.replaceFirstChar { it.uppercase() },
                    lastName = "User",
                    currency = "USD" // Default for existing users, ideally this would come from database
                )
            ))
        } else {
            Result.failure(Exception("Invalid username or password."))
        }
    }
    
    override suspend fun testConnectivity(): Result<String> {
        return Result.success("Mock service - connectivity test passed")
    }
}