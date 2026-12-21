package io.github.surang.mentorloop

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.KeystoreApiKeyStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

@RunWith(AndroidJUnit4::class)
class KeystoreApiKeyStoreTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var store: KeystoreApiKeyStore

    @Before
    fun setUp() {
        store = KeystoreApiKeyStore(context)
        runBlocking { store.clear() }
    }

    @After
    fun tearDown() {
        runBlocking { store.clear() }
    }

    @Test
    fun apiKeyIsEncryptedAtRestRoundTripsAndClears() = runBlocking {
        val secret = "test-keystore-secret-value-0001"
        store.save(secret)

        assertEquals(secret, store.load())

        val prefs = context.getSharedPreferences(
            KeystoreApiKeyStore.DEFAULT_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        val payload = prefs.getString(KeystoreApiKeyStore.STORED_CIPHERTEXT_KEY, null)
        assertNotNull(payload)
        assertFalse(payload!!.contains(secret))
        assertFalse(payload.contains("test-keystore"))
        assertTrue(payload.contains(':'))

        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(keyStore.containsAlias(KeystoreApiKeyStore.DEFAULT_KEY_ALIAS))

        // Randomized encryption means saving the same key again yields a different ciphertext.
        store.save(secret)
        val secondPayload = prefs.getString(KeystoreApiKeyStore.STORED_CIPHERTEXT_KEY, null)
        assertNotNull(secondPayload)
        assertTrue(payload != secondPayload)
        assertEquals(secret, store.load())

        store.clear()
        assertNull(store.load())
        assertTrue(prefs.all.isEmpty())
        assertFalse(keyStore.containsAlias(KeystoreApiKeyStore.DEFAULT_KEY_ALIAS))
    }

    @Test
    fun corruptedCiphertextIsDiscardedWithoutCrashing() = runBlocking {
        val prefs = context.getSharedPreferences(
            KeystoreApiKeyStore.DEFAULT_PREFS_NAME,
            Context.MODE_PRIVATE,
        )
        prefs.edit().putString(KeystoreApiKeyStore.STORED_CIPHERTEXT_KEY, "not-valid-base64").commit()

        assertNull(store.load())
        assertNull(prefs.getString(KeystoreApiKeyStore.STORED_CIPHERTEXT_KEY, null))
    }
}
