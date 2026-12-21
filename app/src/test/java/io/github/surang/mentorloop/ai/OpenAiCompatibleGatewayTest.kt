package io.github.surang.mentorloop.ai

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenAiCompatibleGatewayTest {
    private lateinit var server: MockWebServer

    private val secretKey = "sk-test-redaction-secret-0001"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private fun testClient(
        callTimeoutMillis: Long = 3_000,
        readTimeoutMillis: Long = 2_000,
    ): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(1, TimeUnit.SECONDS)
        .readTimeout(readTimeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(1, TimeUnit.SECONDS)
        .callTimeout(callTimeoutMillis, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun gateway(httpClient: OkHttpClient = testClient()): OpenAiCompatibleGateway =
        OpenAiCompatibleGateway(
            config = AiProviderConfig(baseUrl = baseUrl(), model = "deepseek-flash"),
            httpClient = httpClient,
        )

    @Test
    fun successSendsMinimalOpenAiCompatibleChatRequest() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"id":"chatcmpl-test","choices":[{"message":{"role":"assistant","content":"p"}}]}"""),
        )

        val result = gateway().testConnection(baseUrl(), "deepseek-flash", secretKey)

        assertEquals(ConnectionTestResult.Success, result)
        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/chat/completions", request.path)
        val authorization = request.getHeader("Authorization").orEmpty()
        assertTrue(authorization == "Bearer $secretKey")
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("application/json"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"model\":\"deepseek-flash\""))
        assertTrue(body.contains("\"messages\""))
        assertTrue(body.contains("\"max_tokens\":1"))
        assertTrue(body.contains("\"stream\":false"))
    }

    @Test
    fun mapsEveryHttpErrorCodeToActionableCategoryAndRedactsKey() = runBlocking {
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
            server.enqueue(
                MockResponse()
                    .setResponseCode(status)
                    .setBody("""{"error":{"message":"request failed for key $secretKey"}}"""),
            )

            val result = gateway().testConnection(baseUrl(), "deepseek-flash", secretKey)
            val failure = result as? ConnectionTestResult.Failure
                ?: error("Expected failure for HTTP $status")

            assertEquals("HTTP $status category", expectedCategory, failure.category)
            assertEquals(status, failure.httpStatus)
            assertFalse(
                "HTTP $status result must not contain the API key",
                result.toString().contains(secretKey),
            )
            assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        }
    }

    @Test
    fun providerErrorBodyEchoingKeyNeverLeaksIntoResult() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"Incorrect API key provided: $secretKey"}}"""),
        )

        val result = gateway().testConnection(baseUrl(), "deepseek-flash", secretKey)
        val failure = result as ConnectionTestResult.Failure

        assertEquals(ConnectionErrorCategory.InvalidApiKey, failure.category)
        assertFalse(result.toString().contains(secretKey))
        assertFalse(failure.toString().contains("Incorrect API key"))
    }

    @Test
    fun networkFailureIsReportedSeparately() = runBlocking {
        val url = baseUrl()
        server.shutdown()

        val result = gateway().testConnection(url, "deepseek-flash", secretKey)
        val failure = result as ConnectionTestResult.Failure

        assertEquals(ConnectionErrorCategory.NetworkFailure, failure.category)
        assertFalse(result.toString().contains(secretKey))
    }

    @Test
    fun timeoutIsReportedSeparately() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val client = testClient(callTimeoutMillis = 500, readTimeoutMillis = 250)

        val result = gateway(client).testConnection(baseUrl(), "deepseek-flash", secretKey)
        val failure = result as ConnectionTestResult.Failure

        assertEquals(ConnectionErrorCategory.Timeout, failure.category)
        assertFalse(result.toString().contains(secretKey))
    }

    @Test
    fun invalidInputsAreRejectedWithoutNetworkRequest() = runBlocking {
        val gateway = gateway()

        val invalidUrl = gateway.testConnection("not a url", "deepseek-flash", secretKey)
        val missingKey = gateway.testConnection(baseUrl(), "deepseek-flash", "  ")
        val missingModel = gateway.testConnection(baseUrl(), "  ", secretKey)

        assertEquals(
            ConnectionErrorCategory.InvalidBaseUrl,
            (invalidUrl as ConnectionTestResult.Failure).category,
        )
        assertEquals(
            ConnectionErrorCategory.MissingApiKey,
            (missingKey as ConnectionTestResult.Failure).category,
        )
        assertEquals(
            ConnectionErrorCategory.InvalidModelOrRequest,
            (missingModel as ConnectionTestResult.Failure).category,
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun deepSeekPresetHasExpectedDefaults() {
        assertEquals("https://api.deepseek.com", ProviderPreset.DeepSeek.defaultBaseUrl)
        assertEquals("deepseek-flash", ProviderPreset.DeepSeek.defaultModel)
    }
}
