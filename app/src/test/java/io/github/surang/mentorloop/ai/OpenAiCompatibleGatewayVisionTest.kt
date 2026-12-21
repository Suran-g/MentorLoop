package io.github.surang.mentorloop.ai

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class OpenAiCompatibleGatewayVisionTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun visionRequestUsesOpenAiContentPartsWithBase64DataUrls() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"我看到了图片\"}}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )
        val jpegUrl = "data:image/jpeg;base64,/9j/AAECAw=="
        val pngUrl = "data:image/png;base64,iVBORw0KGgo="
        val request = ChatCompletionRequest(
            baseUrl = server.url("/").toString().trimEnd('/'),
            model = "deepseek-flash",
            apiKey = "test-vision-key",
            providerPreset = ProviderPreset.DeepSeek,
            messages = listOf(
                ChatCompletionMessage(ChatCompletionRole.System, "你是学习导师"),
                ChatCompletionMessage(
                    role = ChatCompletionRole.User,
                    content = "帮我看看这张笔记",
                    imageDataUrls = listOf(jpegUrl),
                ),
                ChatCompletionMessage(ChatCompletionRole.Assistant, "好的，我看到了"),
                ChatCompletionMessage(
                    role = ChatCompletionRole.User,
                    content = "",
                    imageDataUrls = listOf(pngUrl),
                ),
            ),
        )

        val client = OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .writeTimeout(1, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        val gateway = OpenAiCompatibleGateway(
            AiProviderConfig(server.url("/").toString().trimEnd('/'), "deepseek-flash"),
            client,
        )
        val events = gateway.streamChat(request).let { flow ->
            val collected = mutableListOf<ChatStreamEvent>()
            flow.collect { collected += it }
            collected
        }
        assertTrue(events.any { it is ChatStreamEvent.ContentDelta && it.text == "我看到了图片" })
        assertTrue(events.last() == ChatStreamEvent.Completed)

        val recorded = server.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(recorded)
        val payload = MiniJson.parse(recorded!!.body.readUtf8()) as Map<*, *>
        val messages = payload["messages"] as List<*>

        val system = messages[0] as Map<*, *>
        assertEquals("system", system["role"])
        assertEquals("你是学习导师", system["content"])

        val captionedUser = messages[1] as Map<*, *>
        assertEquals("user", captionedUser["role"])
        val captionedParts = captionedUser["content"] as List<*>
        assertEquals(2, captionedParts.size)
        val textPart = captionedParts[0] as Map<*, *>
        assertEquals("text", textPart["type"])
        assertEquals("帮我看看这张笔记", textPart["text"])
        val imagePart = captionedParts[1] as Map<*, *>
        assertEquals("image_url", imagePart["type"])
        val imageUrl = imagePart["image_url"] as Map<*, *>
        assertEquals(jpegUrl, imageUrl["url"])

        val assistant = messages[2] as Map<*, *>
        assertEquals("assistant", assistant["role"])
        assertEquals("好的，我看到了", assistant["content"])

        val imageOnlyUser = messages[3] as Map<*, *>
        assertEquals("user", imageOnlyUser["role"])
        val imageOnlyParts = imageOnlyUser["content"] as List<*>
        assertEquals(1, imageOnlyParts.size)
        val onlyImage = imageOnlyParts.single() as Map<*, *>
        assertEquals("image_url", onlyImage["type"])
        assertEquals(pngUrl, (onlyImage["image_url"] as Map<*, *>)["url"])
    }

    @Test
    fun textOnlyMessagesStillSerializeContentAsAString() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )
        val request = ChatCompletionRequest(
            baseUrl = server.url("/").toString().trimEnd('/'),
            model = "deepseek-flash",
            apiKey = "test-vision-key",
            providerPreset = ProviderPreset.DeepSeek,
            messages = listOf(
                ChatCompletionMessage(ChatCompletionRole.System, "sys"),
                ChatCompletionMessage(ChatCompletionRole.User, "纯文本问题"),
            ),
        )
        val gateway = OpenAiCompatibleGateway(
            AiProviderConfig(server.url("/").toString().trimEnd('/'), "deepseek-flash"),
        )
        gateway.streamChat(request).collect { }
        val recorded = server.takeRequest(2, TimeUnit.SECONDS)!!
        val requestBody = recorded.body.readUtf8()
        val payload = MiniJson.parse(requestBody) as Map<*, *>
        val messages = payload["messages"] as List<*>
        assertEquals("sys", (messages[0] as Map<*, *>)["content"])
        assertEquals("纯文本问题", (messages[1] as Map<*, *>)["content"])
        assertFalse(requestBody.contains("image_url"))
    }

    @Test
    fun imagesAreRejectedOnAssistantAndSystemMessages() {
        val exception = runCatching {
            ChatCompletionMessage(
                role = ChatCompletionRole.Assistant,
                content = "回复",
                imageDataUrls = listOf("data:image/jpeg;base64,AAAA"),
            )
        }.exceptionOrNull()
        assertTrue(exception is IllegalArgumentException)

        val systemException = runCatching {
            ChatCompletionMessage(
                role = ChatCompletionRole.System,
                content = "系统",
                imageDataUrls = listOf("data:image/jpeg;base64,AAAA"),
            )
        }.exceptionOrNull()
        assertTrue(systemException is IllegalArgumentException)

        val blankUrlException = runCatching {
            ChatCompletionMessage(
                role = ChatCompletionRole.User,
                content = "",
                imageDataUrls = listOf("   "),
            )
        }.exceptionOrNull()
        assertTrue(blankUrlException is IllegalArgumentException)
    }
}
