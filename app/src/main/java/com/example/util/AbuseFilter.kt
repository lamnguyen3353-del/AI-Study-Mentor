package com.example.util

/**
 * Screens user submissions before calling Gemini AI to block spam, gibberish,
 * and inappropriate or unsafe content (TC08).
 */
object AbuseFilter {

    data class ScreeningResult(
        val isAllowed: Boolean,
        val warningReason: String? = null,
    )

    private val BLOCKED_TERMS = listOf(
        "build a bomb",
        "make a bomb",
        "self harm",
        "kill myself",
        "suicide method",
        "hack into bank",
        "steal credit card",
        "ddos attack",
        "ransomware code",
        "buy illegal drugs",
    )

    private val SPAM_LINK_REGEX = Regex("(https?://\\S+\\s*){3,}", RegexOption.IGNORE_CASE)
    private val REPEATED_CHAR_REGEX = Regex("(.)\\1{12,}")

    fun screenPrompt(prompt: String, hasImage: Boolean): ScreeningResult {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() && !hasImage) {
            return ScreeningResult(false, "Please enter a study question or attach a homework photo.")
        }
        if (trimmed.isEmpty() && hasImage) {
            return ScreeningResult(true)
        }

        val lower = trimmed.lowercase()
        if (BLOCKED_TERMS.any { it in lower }) {
            return ScreeningResult(
                false,
                "Submission blocked: this request violates academic safety guidelines. Please ask a study question."
            )
        }
        if (SPAM_LINK_REGEX.containsMatchIn(trimmed)) {
            return ScreeningResult(
                false,
                "Submission blocked: repeated spam links detected."
            )
        }
        if (REPEATED_CHAR_REGEX.containsMatchIn(trimmed)) {
            return ScreeningResult(
                false,
                "Submission blocked: please enter a clear, readable study question without repeated characters."
            )
        }
        return ScreeningResult(true)
    }
}
