package io.github.surang.mentorloop.ai

import io.github.surang.mentorloop.domain.model.TokenUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

class OpenAiCompatibleGatewayStreamingTest {
    private lateinit var server: MockWebServer
    private val secretKey = "sk-stream-secret-0003"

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
        callTimeoutMillis: Long = 5_000,
        readTimeoutMillis: Long = 3_000,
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

    private fun chatRequest(
        preset: ProviderPreset? = ProviderPreset.DeepSeek,
        model: String = "deepseek-flash",
        apiKey: String = secretKey,
        baseUrl: String = baseUrl(),
    ): ChatCompletionRequest = ChatCompletionRequest(
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey,
        messages = listOf(
            ChatCompletionMessage(ChatCompletionRole.System, "你是我的学习导师"),
            ChatCompletionMessage(ChatCompletionRole.User, "今天先学什么？"),
        ),
        providerPreset = preset,
    )

    private fun sseResponse(vararg chunks: String): MockResponse {
        val body = buildString {
            chunks.forEach { content ->
                append("data: {\"choices\":[{\"delta\":{\"content\":")
                append(MiniJson.quote(content))
                append("}}]}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body)
    }

    @Test
    fun streamChatAssemblesDeltasUsageAndSendsDeepSeekNonThinkingRequest() = runBlocking {
        val body = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":\"先看\"}}]}\n\n")
            append("data: {\"choices\":[{\"delta\":{\"content\":\"例题\"}}]}\n\n")
            append("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":8,\"total_tokens\":20}}\n\n")
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body),
        )

        val events = gateway().streamChat(chatRequest()).toList()

        assertEquals(
            listOf(
                ChatStreamEvent.ContentDelta("先看"),
                ChatStreamEvent.ContentDelta("例题"),
                ChatStreamEvent.Usage(TokenUsage(12, 8, 20)),
                ChatStreamEvent.Completed,
            ),
            events,
        )

        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/chat/completions", request.path)
        assertEquals("Bearer $secretKey", request.getHeader("Authorization"))
        assertEquals("text/event-stream", request.getHeader("Accept"))
        val requestBody = request.body.readUtf8()
        val payload = MiniJson.parse(requestBody) as Map<*, *>
        assertEquals("deepseek-flash", payload["model"])
        assertEquals(true, payload["stream"])
        assertFalse(requestBody.contains(secretKey))
        val messages = payload["messages"] as List<*>
        assertEquals(2, messages.size)
        assertEquals("system", (messages[0] as Map<*, *>)["role"])
        assertEquals("你是我的学习导师", (messages[0] as Map<*, *>)["content"])
        assertEquals("user", (messages[1] as Map<*, *>)["role"])
        assertEquals("今天先学什么？", (messages[1] as Map<*, *>)["content"])
        val thinking = payload["thinking"] as Map<*, *>
        assertEquals("disabled", thinking["type"])
        val streamOptions = payload["stream_options"] as Map<*, *>
        assertEquals(true, streamOptions["include_usage"])
    }

    @Test
    fun nonDeepSeekProviderOmitsDeepSeekOnlyParameters() = runBlocking {
        server.enqueue(sseResponse("好的"))

        val events = gateway().streamChat(
            chatRequest(
                preset = ProviderPreset.Qwen,
                model = "qwen-plus",
            ),
        ).toList()

        assertEquals(
            listOf(ChatStreamEvent.ContentDelta("好的"), ChatStreamEvent.Completed),
            events,
        )
        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        val payload = MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
        assertFalse(payload.containsKey("thinking"))
        assertFalse(payload.containsKey("stream_options"))
        assertEquals("qwen-plus", payload["model"])
    }

    @Test
    fun providerRejectingOptionalParamsIsRetriedWithoutThem() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"message":"unknown field thinking"}}"""),
        )
        server.enqueue(sseResponse("兼容回复"))

        val events = gateway().streamChat(chatRequest()).toList()

        assertEquals(
            listOf(ChatStreamEvent.ContentDelta("兼容回复"), ChatStreamEvent.Completed),
            events,
        )
        val first = server.takeRequest(2, TimeUnit.SECONDS)!!
        val firstPayload = MiniJson.parse(first.body.readUtf8()) as Map<*, *>
        assertTrue(firstPayload.containsKey("thinking"))
        val second = server.takeRequest(2, TimeUnit.SECONDS)!!
        val secondPayload = MiniJson.parse(second.body.readUtf8()) as Map<*, *>
        assertFalse(secondPayload.containsKey("thinking"))
        assertFalse(secondPayload.containsKey("stream_options"))
        assertEquals(true, secondPayload["stream"])
    }

    @Test
    fun cancellationInterruptsInFlightStreamPromptly() = runBlocking {
        val body = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(MiniJson.quote("第一段"))
            append("}}]}\n\n")
            repeat(800) {
                append(": padding-line-for-throttle-0123456789abcdefghijklmnopqrstuvwxyz\n\n")
            }
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(MiniJson.quote("不应到达"))
            append("}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body)
                .throttleBody(1024, 200, TimeUnit.MILLISECONDS),
        )

        val received = mutableListOf<ChatStreamEvent>()
        val job = launch(Dispatchers.Default) {
            gateway().streamChat(chatRequest()).collect { received += it }
        }
        withTimeout(5_000) {
            while (received.none { it is ChatStreamEvent.ContentDelta && it.text == "第一段" }) {
                delay(10)
            }
        }
        val cancelStartNanos = System.nanoTime()
        job.cancel()
        withTimeout(2_000) { job.join() }
        val elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - cancelStartNanos)

        assertTrue(job.isCancelled)
        assertTrue("Cancellation took ${elapsedMillis}ms", elapsedMillis < 1_500)
        assertFalse(received.any { it is ChatStreamEvent.ContentDelta && it.text == "不应到达" })
    }

    @Test
    fun mapsHttpErrorsWithoutLeakingKey() = runBlocking {
        val cases = listOf(
            401 to ConnectionErrorCategory.InvalidApiKey,
            402 to ConnectionErrorCategory.InsufficientBalance,
            429 to ConnectionErrorCategory.RateLimited,
            500 to ConnectionErrorCategory.ProviderError,
            503 to ConnectionErrorCategory.ProviderError,
        )
        cases.forEach { (status, expectedCategory) ->
            server.enqueue(
                MockResponse()
                    .setResponseCode(status)
                    .setBody("""{"error":{"message":"failed for key $secretKey"}}"""),
            )
            val failure = runCatching {
                gateway().streamChat(chatRequest()).toList()
            }.exceptionOrNull()

            assertTrue("HTTP $status should fail with ChatStreamException", failure is ChatStreamException)
            val streamFailure = failure as ChatStreamException
            assertEquals("HTTP $status category", expectedCategory, streamFailure.category)
            assertEquals(status, streamFailure.httpStatus)
            assertFalse(streamFailure.toString().contains(secretKey))
            assertFalse(streamFailure.message.orEmpty().contains(secretKey))
            assertNotNull(server.takeRequest(2, TimeUnit.SECONDS))
        }
    }

    @Test
    fun invalidModelErrorIsNotRetried() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"message":"model not found"}}"""),
        )

        val failure = runCatching {
            gateway().streamChat(chatRequest()).toList()
        }.exceptionOrNull() as ChatStreamException

        assertEquals(ConnectionErrorCategory.InvalidModelOrRequest, failure.category)
        assertEquals(400, failure.httpStatus)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun timeoutAndNetworkFailureAreMappedSeparately() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val timeout = runCatching {
            gateway(testClient(callTimeoutMillis = 400, readTimeoutMillis = 250))
                .streamChat(chatRequest())
                .toList()
        }.exceptionOrNull()
        assertTrue(timeout is ChatStreamException)
        assertEquals(ConnectionErrorCategory.Timeout, (timeout as ChatStreamException).category)
        assertFalse(timeout.toString().contains(secretKey))

        val url = baseUrl()
        server.shutdown()
        val network = runCatching {
            gateway().streamChat(chatRequest(baseUrl = url)).toList()
        }.exceptionOrNull()
        assertTrue(network is ChatStreamException)
        assertEquals(ConnectionErrorCategory.NetworkFailure, (network as ChatStreamException).category)
        assertFalse(network.toString().contains(secretKey))
    }

    @Test
    fun invalidInputsFailWithoutNetworkRequest() = runBlocking {
        val missingKey = runCatching {
            gateway().streamChat(chatRequest(apiKey = "  ")).toList()
        }.exceptionOrNull() as ChatStreamException
        assertEquals(ConnectionErrorCategory.MissingApiKey, missingKey.category)

        val missingModel = runCatching {
            gateway().streamChat(chatRequest(model = " ")).toList()
        }.exceptionOrNull() as ChatStreamException
        assertEquals(ConnectionErrorCategory.InvalidModelOrRequest, missingModel.category)

        val invalidUrl = runCatching {
            gateway().streamChat(chatRequest(baseUrl = "not a url")).toList()
        }.exceptionOrNull() as ChatStreamException
        assertEquals(ConnectionErrorCategory.InvalidBaseUrl, invalidUrl.category)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun streamChatSendsToolDeclarationsAndEmitsStreamedToolCallsAndFinishReason() = runBlocking {
        val body = buildString {
            append("data: {\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"update_goal\",\"arguments\":\"{\\\"goalId\\\":1,\"}}]}}]}\n\n")
            append("data: {\"choices\":[{\"index\":0,\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"priority\\\":\\\"high\\\"}\"}}]}}]}\n\n")
            append("data: {\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\n")
            append("data: [DONE]\n\n")
        }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body),
        )
        val definition = ChatToolDefinition(
            name = "update_goal",
            description = "update a goal",
            parameters = mapOf(
                "type" to "object",
                "properties" to mapOf("goalId" to mapOf("type" to "integer")),
                "required" to listOf("goalId"),
            ),
        )

        val events = gateway().streamChat(
            chatRequest().copy(tools = listOf(definition)),
        ).toList()

        assertEquals(4, events.size)
        val first = events[0] as ChatStreamEvent.ToolCall
        assertEquals("call_1", first.delta.id)
        assertEquals("update_goal", first.delta.name)
        assertEquals("{\"goalId\":1,", first.delta.argumentsDelta)
        val second = events[1] as ChatStreamEvent.ToolCall
        assertEquals("\"priority\":\"high\"}", second.delta.argumentsDelta)
        assertEquals(ChatStreamEvent.StreamFinished("tool_calls"), events[2])
        assertEquals(ChatStreamEvent.Completed, events[3])

        val request = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        val payload = MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
        val tools = payload["tools"] as List<*>
        assertEquals(1, tools.size)
        val tool = tools.single() as Map<*, *>
        assertEquals("function", tool["type"])
        val function = tool["function"] as Map<*, *>
        assertEquals("update_goal", function["name"])
        assertEquals("update a goal", function["description"])
        val parameters = function["parameters"] as Map<*, *>
        assertEquals("object", parameters["type"])
        assertTrue((parameters["properties"] as Map<*, *>).containsKey("goalId"))
    }
}
