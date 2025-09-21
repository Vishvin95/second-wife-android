package com.example.secondwife.services

import com.example.secondwife.data.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * Unified expense creation service that standardizes expense data
 * regardless of input method (speech, manual, receipt, upload)
 */
class ExpenseBuilder {
    
    /**
     * Creates an Expense from voice/speech input
     */
    fun createFromSpeech(
        extractedExpense: ExtractedExpense,
        groupId: String,
        purchaserUserId: String,
        voiceNoteUrl: String? = null
    ): Expense {
        return Expense(
            id = generateExpenseId(),
            groupId = groupId,
            purchaserUserId = purchaserUserId,
            dateEpochMs = parseDateToEpoch(extractedExpense.date),
            currency = extractedExpense.currency,
            items = listOf(
                ExpenseItem(
                    name = extractedExpense.item,
                    quantity = 1,
                    unitPrice = extractedExpense.amount
                )
            ),
            total = extractedExpense.amount,
            category = categorizeExpense(extractedExpense.item),
            merchant = extractedExpense.merchant,
            receiptImageUrl = null,
            voiceNoteUrl = voiceNoteUrl,
            invoiceData = null
        )
    }
    
    /**
     * Creates an Expense from manual input
     */
    fun createFromManual(
        amount: Double,
        currency: String,
        item: String,
        date: LocalDate?,
        category: String?,
        merchant: String?,
        groupId: String,
        purchaserUserId: String,
        items: List<ExpenseItem>? = null
    ): Expense {
        val expenseItems = items ?: listOf(
            ExpenseItem(
                name = item,
                quantity = 1,
                unitPrice = amount
            )
        )
        
        return Expense(
            id = generateExpenseId(),
            groupId = groupId,
            purchaserUserId = purchaserUserId,
            dateEpochMs = date?.atStartOfDay(ZoneId.systemDefault())?.toEpochSecond()?.times(1000)
                ?: System.currentTimeMillis(),
            currency = currency,
            items = expenseItems,
            total = amount,
            category = category ?: categorizeExpense(item),
            merchant = merchant,
            receiptImageUrl = null,
            voiceNoteUrl = null,
            invoiceData = null
        )
    }
    
    /**
     * Creates an Expense from receipt/camera input
     */
    fun createFromReceipt(
        amount: Double,
        currency: String,
        vendorName: String?,
        date: LocalDate?,
        items: List<ExpenseItem>,
        groupId: String,
        purchaserUserId: String,
        receiptImageUrl: String?,
        category: String? = null
    ): Expense {
        return Expense(
            id = generateExpenseId(),
            groupId = groupId,
            purchaserUserId = purchaserUserId,
            dateEpochMs = date?.atStartOfDay(ZoneId.systemDefault())?.toEpochSecond()?.times(1000)
                ?: System.currentTimeMillis(),
            currency = currency,
            items = items,
            total = amount,
            category = category ?: categorizeFromVendor(vendorName) ?: categorizeFromItems(items),
            merchant = vendorName,
            receiptImageUrl = receiptImageUrl,
            voiceNoteUrl = null,
            invoiceData = null
        )
    }
    
    /**
     * Creates an Expense from invoice upload
     */
    fun createFromInvoice(
        invoiceData: InvoiceData,
        groupId: String,
        purchaserUserId: String,
        receiptImageUrl: String? = null
    ): Expense {
        val items = invoiceData.lineItems.map { lineItem ->
            ExpenseItem(
                name = lineItem.description,
                quantity = lineItem.quantity?.toInt() ?: 1,
                unitPrice = lineItem.unitPrice ?: lineItem.amount
            )
        }
        
        return Expense(
            id = generateExpenseId(),
            groupId = groupId,
            purchaserUserId = purchaserUserId,
            dateEpochMs = parseDateToEpoch(invoiceData.invoiceDate),
            currency = invoiceData.currency ?: "USD",
            items = items,
            total = invoiceData.totalAmount,
            category = categorizeFromVendor(invoiceData.vendorName) ?: categorizeFromItems(items),
            merchant = invoiceData.vendorName,
            receiptImageUrl = receiptImageUrl,
            voiceNoteUrl = null,
            invoiceData = invoiceData
        )
    }
    
    /**
     * Updates an existing expense with new data
     */
    fun updateExpense(
        existingExpense: Expense,
        amount: Double? = null,
        currency: String? = null,
        items: List<ExpenseItem>? = null,
        category: String? = null,
        merchant: String? = null,
        date: LocalDate? = null
    ): Expense {
        return existingExpense.copy(
            total = amount ?: existingExpense.total,
            currency = currency ?: existingExpense.currency,
            items = items ?: existingExpense.items,
            category = category ?: existingExpense.category,
            merchant = merchant ?: existingExpense.merchant,
            dateEpochMs = date?.atStartOfDay(ZoneId.systemDefault())?.toEpochSecond()?.times(1000)
                ?: existingExpense.dateEpochMs
        )
    }
    
    // Private helper methods
    
    private fun generateExpenseId(): String = "exp_${UUID.randomUUID()}"
    
    private fun parseDateToEpoch(dateString: String?): Long {
        if (dateString.isNullOrBlank()) {
            return System.currentTimeMillis()
        }
        
        return try {
            when (dateString.lowercase()) {
                "today" -> System.currentTimeMillis()
                "yesterday" -> System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                "tomorrow" -> System.currentTimeMillis() + (24 * 60 * 60 * 1000)
                else -> {
                    // Try to parse as ISO date
                    LocalDate.parse(dateString)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toEpochSecond() * 1000
                }
            }
        } catch (e: DateTimeParseException) {
            System.currentTimeMillis()
        }
    }
    
    private fun categorizeExpense(item: String): String {
        val itemLower = item.lowercase()
        return when {
            itemLower.contains("food") || itemLower.contains("lunch") || 
            itemLower.contains("dinner") || itemLower.contains("breakfast") ||
            itemLower.contains("restaurant") || itemLower.contains("meal") -> "Food & Dining"
            
            itemLower.contains("gas") || itemLower.contains("fuel") ||
            itemLower.contains("transportation") || itemLower.contains("taxi") ||
            itemLower.contains("uber") || itemLower.contains("bus") -> "Transportation"
            
            itemLower.contains("grocery") || itemLower.contains("groceries") ||
            itemLower.contains("supermarket") || itemLower.contains("shopping") -> "Groceries"
            
            itemLower.contains("coffee") || itemLower.contains("tea") ||
            itemLower.contains("drink") || itemLower.contains("beverage") -> "Beverages"
            
            itemLower.contains("movie") || itemLower.contains("cinema") ||
            itemLower.contains("entertainment") || itemLower.contains("game") -> "Entertainment"
            
            itemLower.contains("hotel") || itemLower.contains("accommodation") ||
            itemLower.contains("travel") || itemLower.contains("flight") -> "Travel"
            
            itemLower.contains("medical") || itemLower.contains("pharmacy") ||
            itemLower.contains("doctor") || itemLower.contains("health") -> "Healthcare"
            
            else -> "Miscellaneous"
        }
    }
    
    private fun categorizeFromVendor(vendorName: String?): String? {
        if (vendorName.isNullOrBlank()) return null
        
        val vendor = vendorName.lowercase()
        return when {
            vendor.contains("restaurant") || vendor.contains("cafe") ||
            vendor.contains("pizza") || vendor.contains("burger") -> "Food & Dining"
            
            vendor.contains("gas") || vendor.contains("shell") ||
            vendor.contains("bp") || vendor.contains("exxon") -> "Transportation"
            
            vendor.contains("walmart") || vendor.contains("target") ||
            vendor.contains("grocery") || vendor.contains("market") -> "Groceries"
            
            vendor.contains("starbucks") || vendor.contains("coffee") -> "Beverages"
            
            vendor.contains("hotel") || vendor.contains("motel") ||
            vendor.contains("inn") -> "Travel"
            
            else -> null
        }
    }
    
    private fun categorizeFromItems(items: List<ExpenseItem>): String {
        val allItemNames = items.mapNotNull { it.name }.joinToString(" ").lowercase()
        return categorizeExpense(allItemNames)
    }
}

/**
 * Standardized expense creation interface
 */
interface ExpenseCreationService {
    suspend fun createExpense(expense: Expense): Result<Expense>
    suspend fun updateExpense(expense: Expense): Result<Expense>
    suspend fun deleteExpense(expenseId: String): Result<Unit>
}

/**
 * Extension functions to convert between different expense representations
 */
fun ExtractedExpense.toExpense(
    groupId: String,
    purchaserUserId: String,
    voiceNoteUrl: String? = null
): Expense {
    return ExpenseBuilder().createFromSpeech(
        extractedExpense = this,
        groupId = groupId,
        purchaserUserId = purchaserUserId,
        voiceNoteUrl = voiceNoteUrl
    )
}

fun InvoiceData.toExpense(
    groupId: String,
    purchaserUserId: String,
    receiptImageUrl: String? = null
): Expense {
    return ExpenseBuilder().createFromInvoice(
        invoiceData = this,
        groupId = groupId,
        purchaserUserId = purchaserUserId,
        receiptImageUrl = receiptImageUrl
    )
}