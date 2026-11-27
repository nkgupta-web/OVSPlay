package com.ovsplay.app.core.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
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
 * 100% offline Private Folder security engine backed by AndroidKeyStore AES-256-GCM encryption,
 * salted PBKDF2WithHmacSHA256 digests, and AndroidX BiometricPrompt.
 */
class AppLockManager {

    fun createEncryptedPinPayload(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val digest = deriveDigest(pin, salt)
        val plain = "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(digest, Base64.NO_WRAP)}"

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        return "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(cipherBytes, Base64.NO_WRAP)}"
    }

    fun verifyPin(pin: String, encryptedPayload: String?): Boolean {
        if (pin.length !in 4..6 || encryptedPayload.isNullOrBlank()) return false
        return runCatching {
            val parts = encryptedPayload.split(':')
            if (parts.size != 2) return@runCatching false
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)

            val hashParts = plain.split(':')
            if (hashParts.size != 2) return@runCatching false
            val salt = Base64.decode(hashParts[0], Base64.NO_WRAP)
            val expectedDigest = Base64.decode(hashParts[1], Base64.NO_WRAP)
            val actualDigest = deriveDigest(pin, salt)
            MessageDigest.isEqual(expectedDigest, actualDigest)
        }.getOrDefault(false)
    }

    private fun deriveDigest(pin: String, salt: ByteArray): ByteArray {
        return runCatching {
            val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }.getOrElse {
            MessageDigest.getInstance("SHA-256").apply {
                update(salt)
                update(pin.toByteArray(Charsets.UTF_8))
            }.digest()
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "ovsplay_app_lock_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun canAuthenticateBiometric(context: Context): Boolean {
            val mgr = BiometricManager.from(context)
            val result = mgr.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            return result == BiometricManager.BIOMETRIC_SUCCESS
        }

        fun showBiometricPrompt(
            activity: FragmentActivity,
            title: String,
            subtitle: String,
            onSuccess: () -> Unit,
            onFailureOrCancel: () -> Unit
        ) {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        onFailureOrCancel()
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText("Use PIN")
                .build()

            prompt.authenticate(promptInfo)
        }

        fun canAuthenticateDeviceCredential(context: Context): Boolean {
            val mgr = BiometricManager.from(context)
            val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
            return mgr.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        }

        fun showDeviceCredentialPrompt(
            activity: FragmentActivity,
            title: String,
            subtitle: String,
            onSuccess: () -> Unit,
            onFailureOrUnavailable: (String?) -> Unit
        ) {
            val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            } else {
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
            val canAuth = BiometricManager.from(activity).canAuthenticate(authenticators)
            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                onFailureOrUnavailable("Set up a device screen lock (PIN, pattern, or fingerprint) in Android Settings to recover your vault PIN.")
                return
            }

            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != BiometricPrompt.ERROR_CANCELED
                        ) {
                            onFailureOrUnavailable(errString.toString())
                        } else {
                            onFailureOrUnavailable(null)
                        }
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators)
                .build()

            runCatching {
                prompt.authenticate(promptInfo)
            }.onFailure { err ->
                onFailureOrUnavailable(err.message ?: "Unable to launch device authentication.")
            }
        }
    }
}
