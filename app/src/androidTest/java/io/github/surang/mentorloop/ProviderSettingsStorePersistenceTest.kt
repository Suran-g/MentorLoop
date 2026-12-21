package io.github.surang.mentorloop

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.DataStoreProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProviderSettingsStorePersistenceTest {
    @Test
    fun dataStorePersistsNonSecretSettingsOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DataStoreProviderSettingsStore(context)
        val original = store.settings.first()
        try {
            val updated = ProviderSettings(
                preset = ProviderPreset.Qwen,
                baseUrl = "https://example.test/v1",
                model = "qwen-max",
            )
            store.save(updated)

            val recreated = DataStoreProviderSettingsStore(context)
            assertEquals(updated, recreated.settings.first())

            val dataFile = File(context.filesDir, "datastore/provider_settings.preferences_pb")
            assertTrue(dataFile.exists())
            val raw = dataFile.readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(raw.contains("https://example.test/v1"))
            assertTrue(raw.contains("qwen-max"))
        } finally {
            store.save(original)
        }
    }
}
