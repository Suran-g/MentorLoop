package io.github.surang.mentorloop.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the API key as AES-GCM ciphertext in app-private SharedPreferences, with the
 * non-exportable encryption key held by AndroidKeyStore. Cleartext key material is never written
 * to preferences, Room, logs, or crash messages.
 */
class KeystoreApiKeyStore(
    context: Context,
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
    prefsName: String = DEFAULT_PREFS_NAME,
) : ApiKeyStore {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    override suspend fun save(apiKey: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) {
                clearLocked()
                return@withLock
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKeyLocked())
            val ciphertext = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val payload = buildString {
                append(Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                append(':')
                append(Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            }
            preferences.edit().putString(STORED_CIPHERTEXT_KEY, payload).commit()
        }
    }

    override suspend fun load(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val payload = preferences.getString(STORED_CIPHERTEXT_KEY, null) ?: return@withLock null
            try {
                val parts = payload.split(':', limit = 2)
                if (parts.size != 2) {
                    preferences.edit().remove(STORED_CIPHERTEXT_KEY).commit()
                    return@withLock null
                }
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getSecretKeyLocked(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            } catch (error: Exception) {
                // Corrupted ciphertext or an invalidated key: discard it instead of crashing.
                preferences.edit().remove(STORED_CIPHERTEXT_KEY).commit()
                null
            }
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            clearLocked()
        }
    }

    private fun clearLocked() {
        preferences.edit().remove(STORED_CIPHERTEXT_KEY).commit()
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(keyAlias)) {
                keyStore.deleteEntry(keyAlias)
            }
        }
    }

    private fun getOrCreateSecretKeyLocked(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val specification = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(specification)
        return generator.generateKey()
    }

    private fun getSecretKeyLocked(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: error("Encryption key unavailable")
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "mentorloop_api_key_v1"
        const val DEFAULT_PREFS_NAME = "mentorloop_api_key"
        const val STORED_CIPHERTEXT_KEY = "ciphertext"

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
