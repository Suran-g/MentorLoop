package io.github.surang.mentorloop

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.testing.TestAppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ProviderGatewaySeamTest {
    @Test
    fun testConnectionThroughContainerCoversSuccessEveryErrorCategoryAndRedaction() = runBlocking {
        val container = TestAppContainer()
        try {
            val baseUrl = container.server.url("/").toString().trimEnd('/')
            val cases = listOf(
                401 to ConnectionErrorCategory.InvalidApiKey,
                400 to ConnectionErrorCategory.InvalidModelOrRequest,
                404 to ConnectionErrorCategory.InvalidModelOrRequest,
                429 to ConnectionErrorCategory.RateLimited,
                402 to ConnectionErrorCategory.InsufficientBalance,
                500 to ConnectionErrorCategory.ProviderError,
                503 to ConnectionErrorCategory.ProviderError,
            )
            cases.forEach { (status, expectedCategory) ->
                container.server.enqueue(
                    MockResponse()
                        .setResponseCode(status)
                        .setBody("""{"error":{"message":"echo $SECRET_KEY"}}"""),
                )
                val result = container.aiGateway.testConnection(baseUrl, "deepseek-flash", SECRET_KEY)
                val failure = result as ConnectionTestResult.Failure
                assertEquals("HTTP $status", expectedCategory, failure.category)
                assertEquals(status, failure.httpStatus)
                assertFalse(result.toString().contains(SECRET_KEY))
                val request = container.server.takeRequest(2, TimeUnit.SECONDS)
                assertNotNull(request)
                assertTrue(request!!.getHeader("Authorization").orEmpty() == "Bearer $SECRET_KEY")
            }

            container.server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"p"}}]}"""),
            )
            val success = container.aiGateway.testConnection(baseUrl, "deepseek-flash", SECRET_KEY)
            assertEquals(ConnectionTestResult.Success, success)
            val successRequest = container.server.takeRequest(2, TimeUnit.SECONDS)
            assertNotNull(successRequest)
            assertEquals("/chat/completions", successRequest!!.path)
            assertTrue(successRequest.body.readUtf8().contains("\"model\":\"deepseek-flash\""))

            val deadUrl = baseUrl
            container.shutdown()
            val networkFailure = container.aiGateway.testConnection(deadUrl, "deepseek-flash", SECRET_KEY)
            val failure = networkFailure as ConnectionTestResult.Failure
            assertEquals(ConnectionErrorCategory.NetworkFailure, failure.category)
            assertFalse(networkFailure.toString().contains(SECRET_KEY))
        } finally {
            runCatching { container.shutdown() }
        }
    }

    @Test
    fun timeoutThroughContainerIsDistinctFromNetworkFailure() = runBlocking {
        val shortTimeoutClient = OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(250, TimeUnit.MILLISECONDS)
            .writeTimeout(500, TimeUnit.MILLISECONDS)
            .callTimeout(500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
        val container = TestAppContainer(httpClient = shortTimeoutClient)
        try {
            val baseUrl = container.server.url("/").toString().trimEnd('/')
            container.server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val result = container.aiGateway.testConnection(baseUrl, "deepseek-flash", SECRET_KEY)
            val failure = result as ConnectionTestResult.Failure
            assertEquals(ConnectionErrorCategory.Timeout, failure.category)
            assertFalse(result.toString().contains(SECRET_KEY))
        } finally {
            container.shutdown()
        }
    }

    @Test
    fun settingsAndSecretSurviveContainerRecreation() = runBlocking {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedKeys = InMemoryApiKeyStore()

        val first = TestAppContainer(settingsStore = sharedSettings, apiKeyStore = sharedKeys)
        try {
            val saved = ProviderSettings(
                preset = ProviderPreset.Qwen,
                baseUrl = "https://example.test/v1",
                model = "qwen-max",
            )
            first.providerSettingsStore.save(saved)
            first.apiKeyStore.save(SECRET_KEY)
            assertEquals(saved, first.providerSettingsStore.settings.first())
            assertEquals(SECRET_KEY, first.apiKeyStore.load())
        } finally {
            first.shutdown()
        }

        val second = TestAppContainer(settingsStore = sharedSettings, apiKeyStore = sharedKeys)
        try {
            val restored = second.providerSettingsStore.settings.first()
            assertEquals(ProviderPreset.Qwen, restored.preset)
            assertEquals("https://example.test/v1", restored.baseUrl)
            assertEquals("qwen-max", restored.model)
            assertEquals(SECRET_KEY, second.apiKeyStore.load())
            assertFalse(restored.toString().contains(SECRET_KEY))
        } finally {
            second.shutdown()
        }
    }

    @Test
    fun fakeServerIsStillWiredIntoGatewayPingContract() = runBlocking {
        val container = TestAppContainer()
        try {
            container.server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"object":"list","data":[{"id":"deepseek-flash","object":"model"}]}"""),
            )
            val result = container.aiGateway.ping(apiKey = "test-key")
            assertTrue(result.isSuccess)
            val request = container.server.takeRequest(2, TimeUnit.SECONDS)
            assertNotNull(request)
            assertEquals("/models", request!!.path)
        } finally {
            runCatching { container.shutdown() }
        }
    }

    companion object {
        private const val SECRET_KEY = "test-api-key-not-for-logs-0002"
    }
}
