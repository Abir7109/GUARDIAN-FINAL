package com.example.guard

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class GuardPinHash(
    val salt: String,
    val hash: String,
)

object GuardPinManager {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private const val PREFIX_SHA256 = "sha256"
    private const val PREFIX_SHA1 = "sha1"

    fun isValidPin(pin: String): Boolean = pin.length == 4 && pin.all { it.isDigit() }

    fun createHash(pin: String): GuardPinHash {
        val saltBytes = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val salt = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val algorithm = preferredAlgorithm()
        val derived = derive(pin, saltBytes, algorithm)
        val prefix = if (algorithm.endsWith("SHA256")) PREFIX_SHA256 else PREFIX_SHA1
        val encoded = "$prefix:$ITERATIONS:${Base64.encodeToString(derived, Base64.NO_WRAP)}"
        return GuardPinHash(salt = salt, hash = encoded)
    }

    fun verify(pin: String, salt: String, expectedHash: String): Boolean {
        if (pin.isBlank() || salt.isBlank() || expectedHash.isBlank()) return false
        return try {
            val parts = expectedHash.split(":", limit = 3)
            if (parts.size != 3) return false
            val algorithm = when (parts[0]) {
                PREFIX_SHA256 -> "PBKDF2WithHmacSHA256"
                PREFIX_SHA1 -> "PBKDF2WithHmacSHA1"
                else -> return false
            }
            val iterations = parts[1].toIntOrNull() ?: return false
            val expected = Base64.decode(parts[2], Base64.NO_WRAP)
            val saltBytes = Base64.decode(salt, Base64.NO_WRAP)
            val actual = derive(pin, saltBytes, algorithm, iterations)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    private fun preferredAlgorithm(): String {
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            "PBKDF2WithHmacSHA256"
        } catch (_: Exception) {
            "PBKDF2WithHmacSHA1"
        }
    }

    private fun derive(
        pin: String,
        salt: ByteArray,
        algorithm: String,
        iterations: Int = ITERATIONS,
    ): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
