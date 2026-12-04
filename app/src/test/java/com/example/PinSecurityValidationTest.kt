package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.PinLockManager
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Security validation tests for PinLockManager PIN format enforcement and user scoping.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PinSecurityValidationTest {

    private fun manager(): PinLockManager {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PinLockManager(context)
    }

    @Test
    fun setPin_rejectsWeakShortLongNonNumericAndBlankUserInputs() {
        val pinManager = manager()

        assertFalse(pinManager.setPin("", "1234"))
        assertFalse(pinManager.setPin("   ", "1234"))
        assertFalse(pinManager.setPin("student_1", ""))
        assertFalse(pinManager.setPin("student_1", "123"))
        assertFalse(pinManager.setPin("student_1", "12345"))
        assertFalse(pinManager.setPin("student_1", "12a4"))
        assertFalse(pinManager.isPinEnabled("student_1"))
    }

    @Test
    fun verifyPin_returnsFalseForBlankUserOrInvalidPinLength() {
        val pinManager = manager()

        assertFalse(pinManager.verifyPin("", "1234"))
        assertFalse(pinManager.verifyPin("student_1", "12"))
        assertFalse(pinManager.verifyPin("student_1", "9999"))
    }

    @Test
    fun clearPin_handlesUnsetAndBlankUsersSafely() {
        val pinManager = manager()
        pinManager.clearPin("")
        pinManager.clearPin("student_1")
        assertFalse(pinManager.isPinEnabled("student_1"))
    }
}
