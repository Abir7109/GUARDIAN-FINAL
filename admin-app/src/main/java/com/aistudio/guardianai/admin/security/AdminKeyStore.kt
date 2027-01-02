package com.aistudio.guardianai.admin.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AdminKeyException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class KeySummary(
    val hardwareBacked: Boolean,
    val strongbox: Boolean,
    val securityLevelLabel: String,
)

class AdminKeyStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    fun existingSummary(): KeySummary? {
        val info = signingKeyInfo() ?: return null
        return summarize(info)
    }

    fun ensureSigningKey(): KeySummary {
        existingSummary()?.let { return it }
        val canTryStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        if (canTryStrongBox) {
            try {
                generateSigningKey(strongBox = true)
                prefs.edit().putBoolean(strongboxKeyFlag(SIGNING_ALIAS), true).commit()
                return existingSummary() ?: throw AdminKeyException(
                    "Could not verify the newly generated signing key.",
                )
            } catch (first: Exception) {
                runCatching { keyStore().deleteEntry(SIGNING_ALIAS) }
            }
        }
        try {
            generateSigningKey(strongBox = false)
        } catch (error: Exception) {
            throw AdminKeyException(
                "Could not create the hardware-backed signing key on this device.",
                error,
            )
        }
        prefs.edit().putBoolean(strongboxKeyFlag(SIGNING_ALIAS), false).commit()
        return existingSummary() ?: throw AdminKeyException(
            "Could not verify the newly generated signing key.",
        )
    }

    private fun generateSigningKey(strongBox: Boolean) {
        val builder = KeyGenParameterSpec.Builder(
            SIGNING_ALIAS,
            KeyProperties.PURPOSE_SIGN,
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
            if (strongBox) builder.setIsStrongBoxBacked(true)
        }
        val generator = java.security.KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            KEYSTORE,
        )
        generator.initialize(builder.build())
        generator.generateKeyPair()
    }

    fun createSignature(): Signature {
        val key = try {
            keyStore().getKey(SIGNING_ALIAS, null) as? PrivateKey
        } catch (error: Exception) {
            throw AdminKeyException(
                "The device security key is no longer available. Sign out and enroll again.",
                error,
            )
        } ?: throw AdminKeyException(
            "Enroll this device before signing secure requests.",
        )
        return try {
            Signature.getInstance("SHA256withECDSA").apply { initSign(key) }
        } catch (error: Exception) {
            throw AdminKeyException(
                "Biometric authentication is required and the device key must be re-enrolled.",
                error,
            )
        }
    }

    fun publicKeyPem(): String {
        val certificate = try {
            keyStore().getCertificate(SIGNING_ALIAS)
        } catch (error: Exception) {
            throw AdminKeyException("Could not read the device public key.", error)
        } ?: throw AdminKeyException("The device public key is missing. Enroll again.")
        val encoded = Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP)
        val body = encoded.chunked(64).joinToString("\n")
        return "-----BEGIN PUBLIC KEY-----\n$body\n-----END PUBLIC KEY-----\n"
    }

    fun verifySignature(data: ByteArray, signatureBytes: ByteArray): Boolean {
        return try {
            val certificate = keyStore().getCertificate(SIGNING_ALIAS) ?: return false
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(certificate.publicKey)
            verifier.update(data)
            verifier.verify(signatureBytes)
        } catch (_: Exception) {
            false
        }
    }

    fun deleteSigningKey() {
        runCatching { keyStore().deleteEntry(SIGNING_ALIAS) }
        prefs.edit().remove(strongboxKeyFlag(SIGNING_ALIAS)).commit()
    }

    fun seal(plaintext: String): String {
        val key = getOrCreateStorageKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val body = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$iv.$body"
    }

    fun open(sealed: String): String? {
        return try {
            val parts = sealed.split(".")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val key = getOrCreateStorageKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateStorageKey(): SecretKey {
        val store = keyStore()
        val existing = store.getKey(STORAGE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            STORAGE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setUnlockedDeviceRequired(true)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    private fun signingKeyInfo(): KeyInfo? {
        return try {
            val key = keyStore().getKey(SIGNING_ALIAS, null) ?: return null
            val factory = KeyFactory.getInstance(key.algorithm, KEYSTORE)
            factory.getKeySpec(key, KeyInfo::class.java) as? KeyInfo
        } catch (_: Exception) {
            null
        }
    }

    private fun summarize(info: KeyInfo): KeySummary {
        val hardware = info.isInsideSecureHardware
        val stored = prefs.contains(strongboxKeyFlag(SIGNING_ALIAS)).let { hasStored ->
            if (hasStored) prefs.getBoolean(strongboxKeyFlag(SIGNING_ALIAS), false) else null
        }
        val strongbox = stored ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
        } else {
            false
        }
        val level = when {
            strongbox -> "StrongBox"
            hardware -> "Trusted environment"
            else -> "Software"
        }
        return KeySummary(
            hardwareBacked = hardware || strongbox,
            strongbox = strongbox,
            securityLevelLabel = level,
        )
    }

    private fun strongboxKeyFlag(alias: String): String = "strongbox_$alias"

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val SIGNING_ALIAS = "guardian_admin_device_signing_v1"
        private const val STORAGE_ALIAS = "guardian_admin_session_storage_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "admin_key_security"
    }
}
