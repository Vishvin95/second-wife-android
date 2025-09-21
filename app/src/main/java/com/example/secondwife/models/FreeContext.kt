package com.example.secondwife.models

import kotlinx.serialization.Serializable

/**
 * Represents a piece of free context that the user shares with their AI companion.
 * This creates an intimate, personal experience where users can share life updates,
 * plans, thoughts, and context that helps the app understand their lifestyle better.
 */
@Serializable
data class FreeContext(
    val id: String,
    val userId: String,
    val content: String, // The actual text of what the user shared
    val timestamp: Long, // When this context was shared (epoch milliseconds)
    val category: ContextCategory = ContextCategory.GENERAL,
    val confidence: Float = 0.0f, // Speech recognition confidence if from voice
    val tags: List<String> = emptyList(), // Auto-generated or user tags
    val relatedExpenseIds: List<String> = emptyList(), // Expenses this context might relate to
    val isFromSpeech: Boolean = false, // Whether this came from voice input
    val sentiment: ContextSentiment = ContextSentiment.NEUTRAL, // Detected mood/sentiment
    val location: String? = null, // Optional location context
    val reminderDate: Long? = null // If user wants to be reminded about this
)

/**
 * Categories help organize and understand the type of context being shared
 */
@Serializable
enum class ContextCategory {
    GENERAL,        // Default for miscellaneous context
    TRAVEL,         // "I'll be out of station", "Going to Paris next week"
    LIFESTYLE,      // "Starting a new diet", "Working out more"
    WORK,          // "New job starting", "Working from home this week"
    HEALTH,        // "Feeling sick", "Doctor's appointment"
    RELATIONSHIPS, // "Anniversary coming up", "Meeting friends"
    FINANCES,      // "Saving for a car", "Trying to spend less"
    FOOD,          // "Trying new restaurants", "Cooking more at home"
    SHOPPING,      // "Need new clothes", "Planning to buy electronics"
    EVENTS,        // "Birthday party", "Wedding next month"
    GOALS          // "Learning new language", "Reading more books"
}

/**
 * Detected emotional sentiment helps the app respond appropriately
 */
@Serializable
enum class ContextSentiment {
    VERY_POSITIVE,  // Excited, happy, enthusiastic
    POSITIVE,       // Good, satisfied, pleased
    NEUTRAL,        // Matter-of-fact, informational
    NEGATIVE,       // Concerned, disappointed, stressed
    VERY_NEGATIVE   // Upset, angry, very worried
}

/**
 * Quick context suggestions for common scenarios
 * These appear as chips/buttons for quick input without speech
 */
data class ContextSuggestion(
    val text: String,
    val category: ContextCategory,
    val icon: String? = null // Material icon name
)

/**
 * Common context suggestions that users might want to share
 */
object CommonContextSuggestions {
    val suggestions = listOf(
        ContextSuggestion("I'll be traveling this week", ContextCategory.TRAVEL, "flight_takeoff"),
        ContextSuggestion("Starting to eat healthier", ContextCategory.LIFESTYLE, "restaurant"),
        ContextSuggestion("Trying to save money", ContextCategory.FINANCES, "savings"),
        ContextSuggestion("Working from home", ContextCategory.WORK, "home"),
        ContextSuggestion("Planning a big purchase", ContextCategory.SHOPPING, "shopping_cart"),
        ContextSuggestion("Celebrating something special", ContextCategory.EVENTS, "celebration"),
        ContextSuggestion("Feeling stressed about money", ContextCategory.FINANCES, "mood_bad"),
        ContextSuggestion("Starting a new routine", ContextCategory.LIFESTYLE, "schedule"),
        ContextSuggestion("Meeting friends often", ContextCategory.RELATIONSHIPS, "group"),
        ContextSuggestion("Working on personal goals", ContextCategory.GOALS, "flag")
    )
}