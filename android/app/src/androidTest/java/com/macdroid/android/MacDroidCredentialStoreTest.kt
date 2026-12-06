package com.macdroid.android

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.security.KeyStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MacDroidCredentialStoreTest {
    private lateinit var context: Context
    private lateinit var preferences: android.content.SharedPreferences
    private lateinit var credentialStore: MacDroidCredentialStore

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        preferences = context.getSharedPreferences(
            MacDroidCredentialStore.PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        )
        preferences.edit().clear().commit()
        deleteKeystoreKey()
        credentialStore = MacDroidCredentialStore(context)
    }

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
        deleteKeystoreKey()
    }

    @Test
    fun tokenIsEncryptedAndCanBeReadBack() {
        val token = "test-bearer-token-never-store-plaintext"
        credentialStore.storePairingToken(token)

        assertEquals(token, credentialStore.getPairingToken())
        assertFalse(preferences.contains(MacDroidCredentialStore.LEGACY_TOKEN_KEY))
        assertFalse(preferences.all.values.contains(token))
        assertTrue(
            preferences.getString(
                MacDroidCredentialStore.ENCRYPTED_TOKEN_KEY,
                null,
            ) != token,
        )
    }

    @Test
    fun legacyPlaintextTokenMigratesAndIsRemoved() {
        val token = "legacy-token-to-migrate"
        preferences.edit()
            .putString(MacDroidCredentialStore.LEGACY_TOKEN_KEY, token)
            .commit()

        assertEquals(token, credentialStore.getPairingToken())
        assertFalse(preferences.contains(MacDroidCredentialStore.LEGACY_TOKEN_KEY))
        assertFalse(preferences.all.values.contains(token))
        assertTrue(preferences.contains(MacDroidCredentialStore.ENCRYPTED_TOKEN_KEY))
    }

    @Test
    fun corruptedCiphertextIsClearedSafely() {
        credentialStore.storePairingToken("token-to-corrupt")
        preferences.edit()
            .putString(MacDroidCredentialStore.ENCRYPTED_TOKEN_KEY, "not-valid-base64")
            .commit()

        assertNull(credentialStore.getPairingToken())
        assertFalse(preferences.contains(MacDroidCredentialStore.ENCRYPTED_TOKEN_KEY))
    }

    @Test
    fun missingKeystoreKeyClearsUnreadableToken() {
        credentialStore.storePairingToken("token-with-deleted-key")
        deleteKeystoreKey()

        assertNull(credentialStore.getPairingToken())
        assertFalse(preferences.contains(MacDroidCredentialStore.ENCRYPTED_TOKEN_KEY))
    }

    @Test
    fun pairingPollSecretIsEncryptedAtRest() {
        val secret = "pair-poll-secret-value"
        credentialStore.storePendingPairing("request-123", secret, "MacDroid-Mac")

        val pending = credentialStore.getPendingPairing()
        assertEquals(secret, pending?.pollSecret)
        assertFalse(preferences.all.values.contains(secret))
        assertTrue(
            preferences.contains(MacDroidCredentialStore.ENCRYPTED_POLL_SECRET_KEY),
        )
    }

    private fun deleteKeystoreKey() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        if (keyStore.containsAlias(MacDroidCredentialStore.KEY_ALIAS)) {
            keyStore.deleteEntry(MacDroidCredentialStore.KEY_ALIAS)
        }
    }
}
