package com.example.secondwife.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import com.example.secondwife.ui.components.*
import com.example.secondwife.ui.theme.*
import com.example.secondwife.services.AuthService
import com.example.secondwife.di.ServiceLocator
import com.example.secondwife.data.*

// ViewModel for handling authentication
class AuthViewModel(
    private val authService: AuthService = ServiceLocator.authService
) : ViewModel() {
    
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState
    
    private var usernameCheckJob: Job? = null
    
    fun toggleMode() {
        _uiState.value = _uiState.value.copy(
            isSignUpMode = !_uiState.value.isSignUpMode,
            errorMessage = null,
            successMessage = null,
            usernameAvailable = null
        )
    }
    
    fun signIn(username: String, password: String, onSuccess: (String) -> Unit) {
        if (username.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter username and password")
            return
        }
        
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        
        viewModelScope.launch {
            val request = SignInRequest(username = username, password = password)
            val result = authService.signIn(request)
            
            result.fold(
                onSuccess = { response ->
                    if (response.success && response.user != null) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            successMessage = "Sign in successful!"
                        )
                        onSuccess(response.user.id.toString())
                    } else {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            errorMessage = response.message.takeIf { it.isNotBlank() } ?: "Sign in failed"
                        )
                    }
                },
                onFailure = { error ->
                    val errorMsg = error.message?.takeIf { it.isNotBlank() && it != "null" } 
                        ?: "Sign in failed. Please try again."
                    println("[AuthViewModel] Sign in error: $errorMsg")
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = errorMsg
                    )
                }
            )
        }
    }
    
    fun signUp(username: String, password: String, confirmPassword: String, email: String, displayName: String, currency: String) {
        println("[AuthViewModel] Sign up attempt - Username: $username, Email: $email, DisplayName: $displayName")
        
        // Validate inputs
        if (username.isBlank() || password.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter username and password")
            return
        }
        
        if (password != confirmPassword) {
            _uiState.value = _uiState.value.copy(errorMessage = "Passwords do not match")
            return
        }
        
        if (password.length < 6) {
            _uiState.value = _uiState.value.copy(errorMessage = "Password must be at least 6 characters")
            return
        }
        
        if (_uiState.value.usernameAvailable == false) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please choose a different username")
            return
        }
        
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        
        viewModelScope.launch {
            val request = SignUpRequest(
                username = username,
                password = password,
                email = email.takeIf { it.isNotBlank() },
                displayName = displayName.takeIf { it.isNotBlank() },
                currency = currency
            )
            
            val result = authService.signUp(request)
            
            result.fold(
                onSuccess = { response ->
                    if (response.success) {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            successMessage = "Account created successfully! You can now sign in.",
                            isSignUpMode = false // Switch back to sign in mode
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            errorMessage = response.message ?: "Sign up failed"
                        )
                    }
                },
                onFailure = { error ->
                    val errorMsg = error.message?.takeIf { it.isNotBlank() && it != "null" } 
                        ?: "Sign up failed. Please try again."
                    println("[AuthViewModel] Sign up error: $errorMsg")
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = errorMsg
                    )
                }
            )
        }
    }
    
    fun checkUsername(username: String) {
        if (username.length < 3) {
            _uiState.value = _uiState.value.copy(usernameAvailable = null)
            return
        }
        
        usernameCheckJob?.cancel()
        _uiState.value = _uiState.value.copy(isCheckingUsername = true)
        
        usernameCheckJob = viewModelScope.launch {
            delay(500) // Debounce
            
            val request = CheckUsernameRequest(username = username)
            val result = authService.checkUsername(request)
            
            result.fold(
                onSuccess = { response ->
                    _uiState.value = _uiState.value.copy(
                        isCheckingUsername = false,
                        usernameAvailable = response.isAvailable
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        isCheckingUsername = false,
                        usernameAvailable = null
                    )
                }
            )
        }
    }
    
    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            errorMessage = null,
            successMessage = null
        )
    }
    
    fun clearUsernameValidation() {
        _uiState.value = _uiState.value.copy(
            usernameAvailable = null,
            isCheckingUsername = false
        )
    }
}

data class AuthUiState(
    val isSignUpMode: Boolean = false,
    val isLoading: Boolean = false,
    val isCheckingUsername: Boolean = false,
    val usernameAvailable: Boolean? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

@Composable
fun LoginScreen(onSubmit: (String) -> Unit) {
    // ViewModel
    val authViewModel: AuthViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return AuthViewModel() as T
        }
    })
    
    val authState by authViewModel.uiState.collectAsState()
    
    // Form states
    val username = remember { mutableStateOf("") }
    val password = remember { mutableStateOf("") }
    val confirmPassword = remember { mutableStateOf("") }
    val email = remember { mutableStateOf("") }
    val displayName = remember { mutableStateOf("") }
    val selectedCurrency = remember { mutableStateOf("USD") }
    val currencyDropdownExpanded = remember { mutableStateOf(false) }
    val passwordVisible = remember { mutableStateOf(false) }
    val confirmPasswordVisible = remember { mutableStateOf(false) }
    
    // Popular currencies list
    val currencies = listOf(
        "USD" to "US Dollar ($)",
        "EUR" to "Euro (€)",
        "GBP" to "British Pound (£)",
        "JPY" to "Japanese Yen (¥)",
        "CAD" to "Canadian Dollar (C$)",
        "AUD" to "Australian Dollar (A$)",
        "CHF" to "Swiss Franc (CHF)",
        "CNY" to "Chinese Yuan (¥)",
        "INR" to "Indian Rupee (₹)",
        "SGD" to "Singapore Dollar (S$)",
        "HKD" to "Hong Kong Dollar (HK$)",
        "NZD" to "New Zealand Dollar (NZ$)",
        "SEK" to "Swedish Krona (kr)",
        "NOK" to "Norwegian Krona (kr)",
        "MXN" to "Mexican Peso ($)",
        "BRL" to "Brazilian Real (R$)",
        "RUB" to "Russian Ruble (₽)",
        "KRW" to "South Korean Won (₩)",
        "TRY" to "Turkish Lira (₺)",
        "ZAR" to "South African Rand (R)"
    )
    
    val scrollState = rememberScrollState()
    var isVisible by remember { mutableStateOf(false) }
    
    LaunchedEffect(Unit) {
        isVisible = true
    }
    
    // Clear messages when switching modes
    LaunchedEffect(authState.isSignUpMode) {
        authViewModel.clearMessages()
    }
    

    
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            // Header with gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(GradientStart, GradientEnd)
                        )
                    )
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Spacer(modifier = Modifier.height(60.dp))
                    
                    AnimatedVisibility(
                        visible = isVisible,
                        enter = slideInVertically() + fadeIn()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // App icon placeholder
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(20.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Face,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            
                            Spacer(modifier = Modifier.height(20.dp))
                            
                            Text(
                                text = "Essentia.AI",
                                style = MaterialTheme.typography.displayMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            Text(
                                text = "Your AI companion for life essentials",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(40.dp))
                }
            }
            
            // Auth form
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Show success message
                AnimatedVisibility(
                    visible = authState.successMessage != null,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    ModernCard(backgroundColor = MaterialTheme.colorScheme.primaryContainer) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = authState.successMessage ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                
                // Show error message
                AnimatedVisibility(
                    visible = authState.errorMessage != null,
                    enter = slideInVertically() + fadeIn(),
                    exit = slideOutVertically() + fadeOut()
                ) {
                    ModernCard(backgroundColor = MaterialTheme.colorScheme.errorContainer) {
                        Text(
                            text = authState.errorMessage ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                
                AnimatedVisibility(
                    visible = isVisible,
                    enter = slideInVertically() + fadeIn()
                ) {
                    ModernCard {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (authState.isSignUpMode) "Create Account" else "Welcome Back",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                
                                TextButton(onClick = { authViewModel.toggleMode() }) {
                                    Text(
                                        text = if (authState.isSignUpMode) "Sign In" else "Sign Up",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            
                            // Username field
                            OutlinedTextField(
                                value = username.value,
                                onValueChange = { 
                                    username.value = it
                                    // Clear previous validation state when typing
                                    if (authState.isSignUpMode) {
                                        authViewModel.clearUsernameValidation()
                                    }
                                },
                                label = { Text("Username") },
                                leadingIcon = {
                                    Icon(Icons.Default.Person, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (authState.isSignUpMode) {
                                        when {
                                            authState.isCheckingUsername -> {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            }
                                            authState.usernameAvailable == true -> {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Username available",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            authState.usernameAvailable == false -> {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Username taken",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { focusState ->
                                        if (!focusState.isFocused && authState.isSignUpMode && username.value.isNotBlank()) {
                                            // Check username when user leaves the field
                                            authViewModel.checkUsername(username.value)
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                isError = authState.isSignUpMode && authState.usernameAvailable == false,
                                supportingText = if (authState.isSignUpMode && authState.usernameAvailable == false) {
                                    { Text("Username already exists", color = MaterialTheme.colorScheme.error) }
                                } else null
                            )
                            
                            // Additional fields for sign up mode
                            AnimatedVisibility(
                                visible = authState.isSignUpMode,
                                enter = slideInVertically() + fadeIn(),
                                exit = slideOutVertically() + fadeOut()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    OutlinedTextField(
                                        value = email.value,
                                        onValueChange = { email.value = it },
                                        label = { Text("Email (Optional)") },
                                        leadingIcon = {
                                            Icon(Icons.Default.Email, contentDescription = null)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    
                                    OutlinedTextField(
                                        value = displayName.value,
                                        onValueChange = { displayName.value = it },
                                        label = { Text("Display Name (Optional)") },
                                        leadingIcon = {
                                            Icon(Icons.Default.Face, contentDescription = null)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    
                                    // Currency selection
                                    Box {
                                        OutlinedTextField(
                                            value = currencies.find { it.first == selectedCurrency.value }?.second ?: "USD - US Dollar ($)",
                                            onValueChange = { },
                                            readOnly = true,
                                            label = { Text("Preferred Currency") },
                                            leadingIcon = {
                                                Icon(Icons.Default.AttachMoney, contentDescription = null)
                                            },
                                            trailingIcon = {
                                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .let { modifier ->
                                                    modifier.then(
                                                        Modifier.clickable { currencyDropdownExpanded.value = true }
                                                    )
                                                },
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        
                                        DropdownMenu(
                                            expanded = currencyDropdownExpanded.value,
                                            onDismissRequest = { currencyDropdownExpanded.value = false },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            currencies.forEach { (code, name) ->
                                                DropdownMenuItem(
                                                    text = { Text(name) },
                                                    onClick = {
                                                        selectedCurrency.value = code
                                                        currencyDropdownExpanded.value = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            
                            // Password field
                            OutlinedTextField(
                                value = password.value,
                                onValueChange = { password.value = it },
                                label = { Text("Password") },
                                leadingIcon = {
                                    Icon(Icons.Default.Lock, contentDescription = null)
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { passwordVisible.value = !passwordVisible.value }
                                    ) {
                                        Icon(
                                            imageVector = if (passwordVisible.value) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (passwordVisible.value) "Hide password" else "Show password"
                                        )
                                    }
                                },
                                visualTransformation = if (passwordVisible.value) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            
                            // Confirm password field (sign up mode only)
                            AnimatedVisibility(
                                visible = authState.isSignUpMode,
                                enter = slideInVertically() + fadeIn(),
                                exit = slideOutVertically() + fadeOut()
                            ) {
                                OutlinedTextField(
                                    value = confirmPassword.value,
                                    onValueChange = { confirmPassword.value = it },
                                    label = { Text("Confirm Password") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Lock, contentDescription = null)
                                    },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { confirmPasswordVisible.value = !confirmPasswordVisible.value }
                                        ) {
                                            Icon(
                                                imageVector = if (confirmPasswordVisible.value) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (confirmPasswordVisible.value) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    visualTransformation = if (confirmPasswordVisible.value) VisualTransformation.None else PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    isError = authState.isSignUpMode && confirmPassword.value.isNotBlank() && password.value != confirmPassword.value
                                )
                            }
                            
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            ModernButton(
                                text = if (authState.isSignUpMode) "Create Account" else "Sign In",
                                onClick = {
                                    if (authState.isSignUpMode) {
                                        authViewModel.signUp(
                                            username = username.value,
                                            password = password.value,
                                            confirmPassword = confirmPassword.value,
                                            email = email.value,
                                            displayName = displayName.value,
                                            currency = selectedCurrency.value
                                        )
                                    } else {
                                        authViewModel.signIn(
                                            username = username.value,
                                            password = password.value,
                                            onSuccess = onSubmit
                                        )
                                    }
                                },
                                isLoading = authState.isLoading,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                
                // Alternative login options (only for sign in mode)
                AnimatedVisibility(
                    visible = isVisible && !authState.isSignUpMode,
                    enter = slideInVertically() + fadeIn()
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f))
                            Text(
                                text = "  Or continue with  ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f))
                        }
                        
                        Spacer(modifier = Modifier.height(20.dp))
                        
                        ModernButton(
                            text = "Continue with Phone",
                            onClick = { /* phone otp flow */ },
                            variant = ButtonVariant.Secondary,
                            icon = Icons.Default.Phone,
                            modifier = Modifier.fillMaxWidth()
                        )
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        ModernButton(
                            text = "Sign in with Google",
                            onClick = { /* google sign-in */ },
                            variant = ButtonVariant.Secondary,
                            icon = Icons.Default.Create,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}


