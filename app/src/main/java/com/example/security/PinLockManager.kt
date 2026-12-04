package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Hardware-backed Android Keystore AES-256-GCM + PBKDF2-HMAC-SHA256 salted PIN lock manager.
 * Includes 5-attempt temporary lockout and automatic counter reset on successful unlock (TC03, DF04).
 */
class PinLockManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isPinEnabled(userId: String): Boolean {
        if (userId.isBlank()) return false
        return prefs.contains(keyForUser(userId))
    }

    fun getFailedAttempts(userId: String): Int {
        if (userId.isBlank()) return 0
        return prefs.getInt(attemptsKeyForUser(userId), 0)
    }

    fun remainingLockoutSeconds(userId: String, nowMs: Long = System.currentTimeMillis()): Int {
        if (userId.isBlank()) return 0
        val lockedUntil = prefs.getLong(lockUntilKeyForUser(userId), 0L)
        val remainingMs = lockedUntil - nowMs
        return if (remainingMs > 0L) ((remainingMs + 999L) / 1000L).toInt() else 0
    }

    fun isTemporarilyLocked(userId: String, nowMs: Long = System.currentTimeMillis()): Boolean =
        remainingLockoutSeconds(userId, nowMs) > 0

    fun recordFailedAttempt(userId: String, nowMs: Long = System.currentTimeMillis()): Int {
        if (userId.isBlank()) return 0
        val next = getFailedAttempts(userId) + 1
        val editor = prefs.edit().putInt(attemptsKeyForUser(userId), next)
        if (next >= MAX_FAILED_ATTEMPTS) {
            editor.putLong(lockUntilKeyForUser(userId), nowMs + LOCKOUT_DURATION_MS)
        }
        editor.apply()
        return next
    }

    fun resetFailedAttempts(userId: String) {
        if (userId.isBlank()) return
        prefs.edit()
            .remove(attemptsKeyForUser(userId))
            .remove(lockUntilKeyForUser(userId))
            .apply()
    }

    fun setPin(userId: String, pin: String): Boolean {
        if (userId.isBlank() || pin.length != 4 || !pin.all { it.isDigit() }) return false
        return try {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val hash = pbkdf2(pin, salt)
            val payload = "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(hash, Base64.NO_WRAP)}"
            val encrypted = encryptWithKeystore(payload.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(keyForUser(userId), encrypted)
                .remove(attemptsKeyForUser(userId))
                .remove(lockUntilKeyForUser(userId))
                .apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to store encrypted PIN", e)
            false
        }
    }

    fun verifyPin(userId: String, pin: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (userId.isBlank() || pin.length != 4) return false
        if (isTemporarilyLocked(userId, nowMs)) return false
        val encrypted = prefs.getString(keyForUser(userId), null) ?: return false
        return try {
            val decrypted = String(decryptWithKeystore(encrypted), Charsets.UTF_8)
            val parts = decrypted.split(":")
            if (parts.size != 2) return false
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val expectedHash = Base64.decode(parts[1], Base64.NO_WRAP)
            val actualHash = pbkdf2(pin, salt)
            val matched = MessageDigest.isEqual(expectedHash, actualHash)
            if (matched) {
                resetFailedAttempts(userId)
            } else {
                recordFailedAttempt(userId, nowMs)
            }
            matched
        } catch (e: Exception) {
            Log.e(TAG, "Failed to verify encrypted PIN", e)
            false
        }
    }

    fun clearPin(userId: String) {
        if (userId.isBlank()) return
        prefs.edit()
            .remove(keyForUser(userId))
            .remove(attemptsKeyForUser(userId))
            .remove(lockUntilKeyForUser(userId))
            .apply()
    }

    private fun keyForUser(userId: String): String = "pin_blob_$userId"
    private fun attemptsKeyForUser(userId: String): String = "pin_attempts_$userId"
    private fun lockUntilKeyForUser(userId: String): String = "pin_lock_until_$userId"

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encryptWithKeystore(plain: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain)
        return "${Base64.encodeToString(iv, Base64.NO_WRAP)}.${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
    }

    private fun decryptWithKeystore(blob: String): ByteArray {
        val parts = blob.split(".")
        require(parts.size == 2) { "Malformed encrypted PIN blob" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 30_000L
        private const val TAG = "PinLockManager"
        private const val PREFS_NAME = "study_mentor_keystore_pin_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "study_mentor_pin_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PBKDF2_ITERATIONS = 100_000
    }
}
