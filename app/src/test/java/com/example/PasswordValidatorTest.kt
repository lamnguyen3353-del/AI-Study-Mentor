package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.PinLockManager
import com.example.util.PasswordValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Table 19 Unit Test: PasswordValidatorTest & 5-attempt PIN lockout / reset (TC03, DF04).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PasswordValidatorTest {

    @Test
    fun validatePassword_acceptsStrongPassword() {
        val result = PasswordValidator.validatePassword("StudyMentor!2026")
        assertTrue(result.isValid)
    }

    @Test
    fun validatePassword_rejectsCommonWeakAndIncompletePasswords() {
        assertFalse(PasswordValidator.validatePassword("12345").isValid)
        assertFalse(PasswordValidator.validatePassword("password").isValid)
        assertFalse(PasswordValidator.validatePassword("").isValid)
        assertFalse(PasswordValidator.validatePassword("Short1!").isValid)
        assertFalse(PasswordValidator.validatePassword("alllowercase1!").isValid)
        assertFalse(PasswordValidator.validatePassword("NoDigitsHere!").isValid)
        assertFalse(PasswordValidator.validatePassword("NoSpecialChar1").isValid)
        assertTrue(PasswordValidator.isValidPin("2580"))
        assertFalse(PasswordValidator.isValidPin("123"))
    }

    @Test
    fun pinLockout_triggersAfterFiveFailedAttemptsAndResetsOnUnlock() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pinManager = PinLockManager(context)
        val userId = "lockout_test_user"
        pinManager.clearPin(userId)
        val baseTime = 1_700_000_000_000L

        repeat(4) { attempt ->
            val count = pinManager.recordFailedAttempt(userId, baseTime)
            assertEquals(attempt + 1, count)
            assertFalse(pinManager.isTemporarilyLocked(userId, baseTime))
        }

        // 5th failed attempt enforces 30-second temporary lock
        val fifth = pinManager.recordFailedAttempt(userId, baseTime)
        assertEquals(PinLockManager.MAX_FAILED_ATTEMPTS, fifth)
        assertTrue(pinManager.isTemporarilyLocked(userId, baseTime + 5_000L))
        assertTrue(pinManager.remainingLockoutSeconds(userId, baseTime + 5_000L) >= 24)

        // After 30 seconds elapse, lockout expires
        assertFalse(pinManager.isTemporarilyLocked(userId, baseTime + 31_000L))

        // Successful unlock resets counter & lockout (DF04)
        pinManager.resetFailedAttempts(userId)
        assertEquals(0, pinManager.getFailedAttempts(userId))
        assertFalse(pinManager.isTemporarilyLocked(userId, baseTime + 1_000L))
    }
}
