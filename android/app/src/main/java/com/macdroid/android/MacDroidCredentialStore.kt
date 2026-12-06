package com.macdroid.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MacDroidCredentialStore(context: Context) {
    private val preferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun storePairingToken(token: String) {
        require(token.isNotBlank()) { "Pairing token must not be blank" }
        val encrypted = encrypt(token)
        check(
            preferences.edit()
                .putString(ENCRYPTED_TOKEN_KEY, encrypted)
                .remove(LEGACY_TOKEN_KEY)
                .commit(),
        ) {
            "Unable to persist encrypted pairing token"
        }
    }

    fun getPairingToken(): String? {
        val encrypted = preferences.getString(ENCRYPTED_TOKEN_KEY, null)
        if (encrypted != null) {
            return decryptOrClear(encrypted)
        }

        val legacyToken = preferences.getString(LEGACY_TOKEN_KEY, null) ?: return null
        return try {
            val encryptedLegacyToken = encrypt(legacyToken)
            val migrated = preferences.edit()
                .putString(ENCRYPTED_TOKEN_KEY, encryptedLegacyToken)
                .remove(LEGACY_TOKEN_KEY)
                .commit()
            if (migrated) legacyToken else null
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    fun hasPairingToken(): Boolean =
        preferences.contains(ENCRYPTED_TOKEN_KEY) ||
            preferences.contains(LEGACY_TOKEN_KEY)

    fun storePendingPairing(requestId: String, pollSecret: String, serviceId: String) {
        require(requestId.isNotBlank()) { "Pairing request ID must not be blank" }
        require(pollSecret.isNotBlank()) { "Pairing poll secret must not be blank" }
        require(serviceId.isNotBlank()) { "Pairing service ID must not be blank" }
        val encryptedSecret = encrypt(pollSecret)
        check(
            preferences.edit()
                .putString(PENDING_REQUEST_ID_KEY, requestId)
                .putString(ENCRYPTED_POLL_SECRET_KEY, encryptedSecret)
                .putString(PENDING_SERVICE_ID_KEY, serviceId)
                .commit(),
        ) { "Unable to persist encrypted pairing request credentials" }
    }

    fun getPendingPairing(): PendingPairing? {
        val requestId = preferences.getString(PENDING_REQUEST_ID_KEY, null) ?: return null
        val serviceId = preferences.getString(PENDING_SERVICE_ID_KEY, null) ?: return null
        val encryptedSecret = preferences.getString(ENCRYPTED_POLL_SECRET_KEY, null)
            ?: return null
        val secret = decryptOrClear(encryptedSecret) ?: return null
        return PendingPairing(requestId, secret, serviceId)
    }

    fun clearPendingPairing() {
        preferences.edit()
            .remove(PENDING_REQUEST_ID_KEY)
            .remove(ENCRYPTED_POLL_SECRET_KEY)
            .remove(PENDING_SERVICE_ID_KEY)
            .apply()
    }

    private fun decryptOrClear(encrypted: String): String? {
        return try {
            decrypt(encrypted)
        } catch (_: GeneralSecurityException) {
            clearEncryptedCredentials()
            null
        } catch (_: IllegalArgumentException) {
            clearEncryptedCredentials()
            null
        } catch (_: IllegalStateException) {
            clearEncryptedCredentials()
            null
        }
    }

    private fun clearEncryptedCredentials() {
        preferences.edit()
            .remove(ENCRYPTED_TOKEN_KEY)
            .remove(ENCRYPTED_POLL_SECRET_KEY)
            .remove(LEGACY_TOKEN_KEY)
            .remove(PENDING_REQUEST_ID_KEY)
            .remove(PENDING_SERVICE_ID_KEY)
            .apply()
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
            keyStore.load(null)
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        } catch (_: GeneralSecurityException) {
            // Credentials have already been cleared; a stale keystore entry is unusable.
        } catch (_: IOException) {
            // Credentials have already been cleared; a stale keystore entry is unusable.
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val combined = ByteBuffer.allocate(iv.size + ciphertext.size)
            .put(iv)
            .put(ciphertext)
            .array()
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_BYTES + GCM_TAG_BYTES) {
            throw IllegalArgumentException("Encrypted credential is truncated")
        }
        val buffer = ByteBuffer.wrap(combined)
        val iv = ByteArray(GCM_IV_BYTES).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKey(),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        keyStore.load(null)
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    data class PendingPairing(
        val requestId: String,
        val pollSecret: String,
        val serviceId: String,
    )

    companion object {
        internal const val KEY_ALIAS = "macdroid_pairing_aes_gcm_v1"
        internal const val PREFERENCES_NAME = "macdroid"
        internal const val LEGACY_TOKEN_KEY = "pair_token"
        internal const val ENCRYPTED_TOKEN_KEY = "pair_token_encrypted"
        internal const val PENDING_REQUEST_ID_KEY = "pairing_request_id"
        internal const val ENCRYPTED_POLL_SECRET_KEY = "pairing_poll_secret_encrypted"
        internal const val PENDING_SERVICE_ID_KEY = "pairing_service_id"

        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
    }
}
