package com.example.secondwife.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.secondwife.ui.components.*
import com.example.secondwife.data.ManualExpenseResponse
import com.example.secondwife.services.InvoiceService
import com.example.secondwife.di.ServiceLocator
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualExpenseScreen(
    onSave: (ManualExpenseResponse) -> Unit,
    onBack: () -> Unit,
    groupId: Int,
    purchaserUserId: Int,
    invoiceService: InvoiceService = ServiceLocator.invoiceService
) {
    val itemName = remember { mutableStateOf("") }
    val merchant = remember { mutableStateOf("") }
    val price = remember { mutableStateOf("") }
    val currency = remember { mutableStateOf("USD") }
    val dateEpoch = remember { mutableStateOf(System.currentTimeMillis()) }
    
    var isLoading by remember { mutableStateOf(false) }
    var itemNameError by remember { mutableStateOf("") }
    var merchantError by remember { mutableStateOf("") }
    var priceError by remember { mutableStateOf("") }
    var currencyError by remember { mutableStateOf("") }
    var apiError by remember { mutableStateOf("") }
    
    val coroutineScope = rememberCoroutineScope()
    
    // Common currencies for dropdown - same as LoginScreen
    val currencies = listOf(
        "USD", "EUR", "GBP", "JPY", "CAD", "AUD", "CHF", "CNY", "INR", "SGD",
        "HKD", "NZD", "SEK", "NOK", "MXN", "BRL", "RUB", "KRW", "TRY", "ZAR"
    )
    
    // Currency symbol mapping
    fun getCurrencySymbol(currencyCode: String): String {
        return when (currencyCode) {
            "USD", "CAD", "MXN" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            "JPY", "CNY" -> "¥"
            "AUD" -> "A$"
            "CHF" -> "CHF"
            "INR" -> "₹"
            "SGD" -> "S$"
            "HKD" -> "HK$"
            "NZD" -> "NZ$"
            "SEK", "NOK" -> "kr"
            "BRL" -> "R$"
            "RUB" -> "₽"
            "KRW" -> "₩"
            "TRY" -> "₺"
            "ZAR" -> "R"
            else -> currencyCode
        }
    }
    var expandedCurrency by remember { mutableStateOf(false) }
    
    // Date formatting
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()) }
    
    // Form validation
    fun validateForm(): Boolean {
        var isValid = true
        
        if (itemName.value.isBlank()) {
            itemNameError = "Item name is required"
            isValid = false
        } else if (itemName.value.length < 2) {
            itemNameError = "Item name must be at least 2 characters"
            isValid = false
        } else {
            itemNameError = ""
        }
        
        if (price.value.isBlank()) {
            priceError = "Price is required"
            isValid = false
        } else {
            try {
                val priceValue = price.value.toDouble()
                if (priceValue <= 0) {
                    priceError = "Price must be greater than 0"
                    isValid = false
                } else {
                    priceError = ""
                }
            } catch (e: NumberFormatException) {
                priceError = "Please enter a valid price"
                isValid = false
            }
        }
        
        if (currency.value.isBlank()) {
            currencyError = "Currency is required"
            isValid = false
        } else {
            currencyError = ""
        }
        
        return isValid
    }

    GradientBackground(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Header section
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Receipt,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = Color.White
                    )
                }
                
                Text(
                    text = "Add Manual Expense",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                
                Text(
                    text = "Enter expense details manually",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center
                )
            }

            // Form card
            ModernCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Text(
                        text = "Expense Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    // Item name field
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = itemName.value,
                            onValueChange = { 
                                itemName.value = it
                                if (itemNameError.isNotEmpty()) itemNameError = ""
                            },
                            label = { Text("Item Name") },
                            placeholder = { Text("What did you buy?") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            isError = itemNameError.isNotEmpty(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ShoppingCart,
                                    contentDescription = null
                                )
                            }
                        )
                        
                        AnimatedVisibility(
                            visible = itemNameError.isNotEmpty(),
                            enter = slideInVertically() + fadeIn(),
                            exit = slideOutVertically() + fadeOut()
                        ) {
                            Text(
                                text = itemNameError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                    
                    // Merchant/Place field
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = merchant.value,
                            onValueChange = { 
                                merchant.value = it
                                if (merchantError.isNotEmpty()) merchantError = ""
                            },
                            label = { Text("Merchant/Place") },
                            placeholder = { Text("Where did you buy this? (Optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            isError = merchantError.isNotEmpty(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary
                            ),
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Store,
                                    contentDescription = null
                                )
                            }
                        )
                        
                        AnimatedVisibility(
                            visible = merchantError.isNotEmpty(),
                            enter = slideInVertically() + fadeIn(),
                            exit = slideOutVertically() + fadeOut()
                        ) {
                            Text(
                                text = merchantError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp)
                            )
                        }
                    }
                    
                    // Price and currency row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Price field
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(2f)
                        ) {
                            OutlinedTextField(
                                value = price.value,
                                onValueChange = { 
                                    price.value = it.filter { char -> char.isDigit() || char == '.' }
                                    if (priceError.isNotEmpty()) priceError = ""
                                },
                                label = { Text("Price") },
                                placeholder = { Text("0.00") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                isError = priceError.isNotEmpty(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    focusedLabelColor = MaterialTheme.colorScheme.primary
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                leadingIcon = {
                                    Text(
                                        text = getCurrencySymbol(currency.value),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 12.dp)
                                    )
                                }
                            )
                            
                            AnimatedVisibility(
                                visible = priceError.isNotEmpty(),
                                enter = slideInVertically() + fadeIn(),
                                exit = slideOutVertically() + fadeOut()
                            ) {
                                Text(
                                    text = priceError,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(start = 16.dp)
                                )
                            }
                        }
                        
                        // Currency dropdown
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            ExposedDropdownMenuBox(
                                expanded = expandedCurrency,
                                onExpandedChange = { expandedCurrency = !expandedCurrency }
                            ) {
                                OutlinedTextField(
                                    value = currency.value,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Currency") },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(
                                            expanded = expandedCurrency
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(),
                                    shape = RoundedCornerShape(12.dp),
                                    isError = currencyError.isNotEmpty(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        focusedLabelColor = MaterialTheme.colorScheme.primary
                                    ),
                                    singleLine = true
                                )
                                
                                ExposedDropdownMenu(
                                    expanded = expandedCurrency,
                                    onDismissRequest = { expandedCurrency = false }
                                ) {
                                    currencies.forEach { currencyOption ->
                                        DropdownMenuItem(
                                            text = { Text(currencyOption) },
                                            onClick = {
                                                currency.value = currencyOption
                                                expandedCurrency = false
                                                if (currencyError.isNotEmpty()) currencyError = ""
                                            }
                                        )
                                    }
                                }
                            }
                            
                            AnimatedVisibility(
                                visible = currencyError.isNotEmpty(),
                                enter = slideInVertically() + fadeIn(),
                                exit = slideOutVertically() + fadeOut()
                            ) {
                                Text(
                                    text = currencyError,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(start = 16.dp)
                                )
                            }
                        }
                    }
                    
                    // Date display (current date for now, could be made editable later)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Date",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = dateFormatter.format(Date(dateEpoch.value)),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            
            // Show API error message
            AnimatedVisibility(
                visible = apiError.isNotEmpty(),
                enter = slideInVertically() + fadeIn(),
                exit = slideOutVertically() + fadeOut()
            ) {
                ModernCard(backgroundColor = MaterialTheme.colorScheme.errorContainer) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = apiError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Action buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModernButton(
                    text = "Save Expense",
                    onClick = {
                        if (validateForm()) {
                            isLoading = true
                            apiError = ""
                            
                            coroutineScope.launch {
                                try {
                                    // Format date to ISO string if needed
                                    val isoDate = java.time.Instant.ofEpochMilli(dateEpoch.value)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .toLocalDateTime()
                                        .toString() + "Z"
                                    
                                    val result = invoiceService.createManualExpense(
                                        userId = purchaserUserId,
                                        groupId = groupId,
                                        vendorName = merchant.value,
                                        itemName = itemName.value,
                                        price = price.value.toDouble(),
                                        currency = currency.value,
                                        date = isoDate
                                    )
                                    
                                    result.fold(
                                        onSuccess = { response ->
                                            isLoading = false
                                            onSave(response)
                                        },
                                        onFailure = { error ->
                                            isLoading = false
                                            apiError = error.message ?: "Failed to create expense"
                                        }
                                    )
                                } catch (e: Exception) {
                                    isLoading = false
                                    apiError = "Error: ${e.message}"
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    isLoading = isLoading,
                    variant = ButtonVariant.Primary
                )
                
                ModernButton(
                    text = "Cancel",
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth(),
                    variant = ButtonVariant.Secondary
                )
            }
        }
    }
}


