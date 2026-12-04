package com.example.util

/**
 * Validates password strength and security credentials against common weak values.
 */
object PasswordValidator {

    private val COMMON_PASSWORDS = setOf(
        "12345",
        "123456",
        "12345678",
        "password",
        "qwerty",
        "abc123",
        "admin123",
        "letmein",
    )

    data class ValidationResult(
        val isValid: Boolean,
        val errorMessage: String? = null,
    )

    fun validatePassword(password: String): ValidationResult {
        if (password.isBlank()) {
            return ValidationResult(false, "Password cannot be empty.")
        }
        if (password.lowercase() in COMMON_PASSWORDS) {
            return ValidationResult(false, "Password is too common. Choose a stronger password.")
        }
        if (password.length < 8) {
            return ValidationResult(false, "Password must be at least 8 characters long.")
        }
        if (!password.any { it.isUpperCase() }) {
            return ValidationResult(false, "Password must include at least one uppercase letter.")
        }
        if (!password.any { it.isLowerCase() }) {
            return ValidationResult(false, "Password must include at least one lowercase letter.")
        }
        if (!password.any { it.isDigit() }) {
            return ValidationResult(false, "Password must include at least one number.")
        }
        if (password.all { it.isLetterOrDigit() }) {
            return ValidationResult(false, "Password must include at least one special character.")
        }
        return ValidationResult(true)
    }

    fun isValidPin(pin: String): Boolean = pin.length == 4 && pin.all { it.isDigit() }
}
