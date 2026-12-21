package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.ai.ProviderPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Non-secret provider configuration. The API key is intentionally not part of this model.
 */
data class ProviderSettings(
    val preset: ProviderPreset = ProviderPreset.DeepSeek,
    val baseUrl: String = ProviderPreset.DeepSeek.defaultBaseUrl,
    val model: String = ProviderPreset.DeepSeek.defaultModel,
)

/**
 * Persistent storage for non-secret provider settings. The default implementation uses DataStore;
 * tests can supply an in-memory fake.
 */
interface ProviderSettingsStore {
    val settings: Flow<ProviderSettings>

    suspend fun save(settings: ProviderSettings)

    suspend fun clear()
}

class InMemoryProviderSettingsStore(
    initial: ProviderSettings = ProviderSettings(),
) : ProviderSettingsStore {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<ProviderSettings> = state

    override suspend fun save(settings: ProviderSettings) {
        state.value = settings
    }

    override suspend fun clear() {
        state.value = ProviderSettings()
    }
}
