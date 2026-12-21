package io.github.surang.mentorloop.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.surang.mentorloop.ai.ProviderPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.providerSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "provider_settings",
)

/**
 * Persists only non-secret provider settings (preset, base URL, model). The API key is never
 * written here; it lives in [ApiKeyStore] backed by the Android Keystore.
 */
class DataStoreProviderSettingsStore(context: Context) : ProviderSettingsStore {
    private val appContext = context.applicationContext
    private val dataStore = appContext.providerSettingsDataStore

    override val settings: Flow<ProviderSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences.toProviderSettings() }

    override suspend fun save(settings: ProviderSettings) {
        dataStore.edit { preferences ->
            preferences[Keys.PRESET] = settings.preset.id
            preferences[Keys.BASE_URL] = settings.baseUrl
            preferences[Keys.MODEL] = settings.model
        }
    }

    override suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    private fun Preferences.toProviderSettings(): ProviderSettings {
        val preset = ProviderPreset.entries.firstOrNull { it.id == this[Keys.PRESET] }
            ?: ProviderPreset.DeepSeek
        return ProviderSettings(
            preset = preset,
            baseUrl = this[Keys.BASE_URL] ?: preset.defaultBaseUrl,
            model = this[Keys.MODEL] ?: preset.defaultModel,
        )
    }

    private object Keys {
        val PRESET = stringPreferencesKey("provider_preset")
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
    }
}
