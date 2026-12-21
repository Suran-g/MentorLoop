package io.github.surang.mentorloop

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.ConversationSummaryStore
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryConversationSummaryStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.ProcessedImage
import io.github.surang.mentorloop.domain.prompt.ContextBudget
import io.github.surang.mentorloop.domain.prompt.ImageContextPolicy
import io.github.surang.mentorloop.domain.prompt.TokenEstimator
import io.github.surang.mentorloop.domain.summary.SummaryTriggerPolicy
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.chat.ChatController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class RollingSummaryContextSeamTest {
    private val containers = mutableListOf<TestAppContainer>()
    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        scopes.clear()
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        messageStore: InMemoryMessageStore? = null,
        summaryStore: ConversationSummaryStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        conversationSummaryStore = summaryStore,
        apiKeyStore = apiKeyStore ?: InMemoryApiKeyStore(),
        httpClient = OpenAiCompatibleGateway.defaultHttpClient(),
    ).also { containers += it }

    private fun newScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scopes += it }

    private suspend fun configureMockProvider(container: TestAppContainer) {
        container.providerSettingsStore.save(
            ProviderSettings(
                preset = ProviderPreset.DeepSeek,
                baseUrl = container.server.url("/").toString().trimEnd('/'),
                model = "deepseek-flash",
            ),
        )
        container.apiKeyStore.save(TEST_KEY)
    }

    private suspend fun appendMessages(container: TestAppContainer, contents: List<String>) {
        var index = container.messageStore.messages.first().size
        contents.forEach { content ->
            index += 1
            container.messageStore.append(
                ChatMessage(
                    role = if (index % 2 == 1) ChatRole.User else ChatRole.Mentor,
                    content = content,
                    status = MessageStatus.Sent,
                    timestamp = 1_700_000_000_000L + index,
                ),
            )
        }
    }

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

    private suspend fun awaitMessages(
        container: TestAppContainer,
        timeoutMillis: Long = 8_000,
        predicate: (List<ChatMessage>) -> Boolean,
    ): List<ChatMessage> = withTimeout(timeoutMillis) {
        container.messageStore.messages.first(predicate)
    }

    private suspend fun awaitSummary(
        container: TestAppContainer,
        timeoutMillis: Long = 8_000,
        predicate: (ConversationSummary) -> Boolean = { true },
    ): ConversationSummary = withTimeout(timeoutMillis) {
        container.conversationSummaryStore.summary.filterNotNull().first(predicate)
    }

    private suspend fun awaitRequestCount(
        container: TestAppContainer,
        count: Int,
        timeoutMillis: Long = 8_000,
    ) {
        withTimeout(timeoutMillis) {
            while (container.server.requestCount < count) delay(10)
        }
    }

    private fun takePayload(container: TestAppContainer): Map<*, *> {
        val request = container.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull("Expected a request to the fake provider", request)
        return MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
    }

    @Test
    fun thresholdTriggersSummaryPersistsLastCoveredAndNextChatUsesSummaryOnly() = runBlocking {
        val container = newContainer()
        configureMockProvider(container)
        appendMessages(container, (1..11).map { "旧消息-$it" })
        container.server.enqueue(sseResponse("新回复一"))
        container.server.enqueue(sseResponse("滚动摘要：已经复习了概率论"))
        val controller = ChatController(container, newScope())

        controller.sendMessage("触发阈值的消息")
        val afterFirst = awaitMessages(container) { list ->
            list.size == 13 && list.last().content == "新回复一"
        }
        val summary = awaitSummary(container)
        assertEquals("滚动摘要：已经复习了概率论", summary.content)
        assertEquals(afterFirst.last().id, summary.lastCoveredMessageId)
        assertEquals(container.clock.now().toEpochMilli(), summary.updatedAt)

        awaitRequestCount(container, 2)
        val chatRequest = container.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(chatRequest)
        val chatPayload = MiniJson.parse(chatRequest!!.body.readUtf8()) as Map<*, *>
        assertEquals("Bearer $TEST_KEY", chatRequest.getHeader("Authorization"))
        assertEquals("deepseek-flash", chatPayload["model"])
        val firstSentMessages = chatPayload["messages"] as List<*>
        assertEquals("system", (firstSentMessages.first() as Map<*, *>)["role"])
        assertEquals("触发阈值的消息", (firstSentMessages.last() as Map<*, *>)["content"])

        val summaryRequest = container.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(summaryRequest)
        val summaryPayload = MiniJson.parse(summaryRequest!!.body.readUtf8()) as Map<*, *>
        assertEquals("Bearer $TEST_KEY", summaryRequest.getHeader("Authorization"))
        assertEquals("deepseek-flash", summaryPayload["model"])
        assertEquals("disabled", (summaryPayload["thinking"] as Map<*, *>)["type"])
        assertFalse(summaryPayload.containsKey("tools"))
        val summaryInput = summaryPayload["messages"] as List<*>
        val transcript = (summaryInput.last() as Map<*, *>)["content"] as String
        assertTrue(transcript.contains("旧消息-1"))
        assertTrue(transcript.contains("触发阈值的消息"))

        container.server.enqueue(sseResponse("新回复二"))
        controller.sendMessage("摘要之后的新问题")
        awaitMessages(container) { list ->
            list.size == 15 && list.last().content == "新回复二"
        }
        awaitRequestCount(container, 3)
        val nextRequest = container.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(nextRequest)
        val nextPayload = MiniJson.parse(nextRequest!!.body.readUtf8()) as Map<*, *>
        val nextMessages = nextPayload["messages"] as List<*>
        assertEquals(2, nextMessages.size)
        val systemPrompt = (nextMessages[0] as Map<*, *>)["content"] as String
        assertTrue(systemPrompt.contains("【对话摘要】"))
        assertTrue(systemPrompt.contains("滚动摘要：已经复习了概率论"))
        assertEquals("user", (nextMessages[1] as Map<*, *>)["role"])
        assertEquals("摘要之后的新问题", (nextMessages[1] as Map<*, *>)["content"])
        assertFalse(nextMessages.any { message ->
            ((message as Map<*, *>)["content"] as? String)?.contains("旧消息-1") == true
        })
        delay(150)
        assertEquals(3, container.server.requestCount)
    }

    @Test
    fun naturalBreakAtCompletedMentorReplyTriggersSummaryBelowThreshold() = runBlocking {
        val container = newContainer()
        configureMockProvider(container)
        appendMessages(container, (1..6).map { "停顿前消息-$it" })
        container.server.enqueue(sseResponse("自然停顿回复"))
        container.server.enqueue(sseResponse("自然停顿摘要"))
        val controller = ChatController(container, newScope())

        controller.sendMessage("停顿前最后一句")
        val afterReply = awaitMessages(container) { list ->
            list.size == 8 && list.last().content == "自然停顿回复"
        }
        val summary = awaitSummary(container)
        assertEquals("自然停顿摘要", summary.content)
        assertEquals(afterReply.last().id, summary.lastCoveredMessageId)
        awaitRequestCount(container, 2)
        takePayload(container)
        val summaryPayload = takePayload(container)
        val summaryInput = summaryPayload["messages"] as List<*>
        assertTrue(
            (summaryInput.last() as Map<*, *>)["content"].toString().contains("停顿前消息-1"),
        )
    }

    @Test
    fun requestStaysWithinConfiguredBudgetAndTrimsOldestPostSummaryMessages() = runBlocking {
        val container = newContainer()
        configureMockProvider(container)
        val contents = listOf("更早消息-1", "更早消息-2") +
            (3..10).map { id -> "长消息-$id-" + "学".repeat(600) }
        appendMessages(container, contents)
        container.conversationSummaryStore.save(
            ConversationSummary(
                content = "受保护的摘要内容",
                lastCoveredMessageId = 2L,
                updatedAt = 100L,
            ),
        )
        container.server.enqueue(sseResponse("预算内回复"))
        val budgetTokens = 2_600
        val controller = ChatController(
            container = container,
            scope = newScope(),
            contextBudget = ContextBudget(maxTotalTokens = budgetTokens),
            summaryPolicy = SummaryTriggerPolicy(
                messageThreshold = 999,
                naturalBreakMinMessages = 999,
            ),
        )

        controller.sendMessage("最新问题")
        awaitMessages(container) { list ->
            list.size == 12 && list.last().content == "预算内回复"
        }
        awaitRequestCount(container, 1)
        val payload = takePayload(container)
        val messages = payload["messages"] as List<*>
        val systemPrompt = (messages.first() as Map<*, *>)["content"] as String
        assertTrue(systemPrompt.contains("【对话摘要】"))
        assertTrue(systemPrompt.contains("受保护的摘要内容"))
        assertTrue(systemPrompt.contains("【人格】"))
        assertEquals("user", (messages.last() as Map<*, *>)["role"])
        assertEquals("最新问题", (messages.last() as Map<*, *>)["content"])
        val historyContents = messages.drop(1).map { (it as Map<*, *>)["content"] as String }
        assertTrue(historyContents.any { it.contains("长消息-10-") })
        assertTrue(historyContents.none { it.contains("长消息-3-") })
        assertTrue(historyContents.none { it.contains("长消息-4-") })
        val estimated = messages.sumOf { message ->
            val content = (message as Map<*, *>)["content"] as? String ?: ""
            TokenEstimator.estimateMessage(
                content = content,
                messageOverheadTokens = TokenEstimator.DEFAULT_MESSAGE_OVERHEAD_TOKENS,
            )
        }
        assertTrue("Estimated $estimated exceeded budget $budgetTokens", estimated <= budgetTokens)
        delay(100)
        assertEquals(1, container.server.requestCount)
    }

    @Test
    fun imageContextBudgetSendsOnlyRecentImagesAndOlderImagesBecomePlaceholders() = runBlocking {
        val container = newContainer()
        configureMockProvider(container)
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3)
        repeat(3) { index ->
            val attachment = container.imageStore.storeProcessed(
                ProcessedImage(
                    bytes = bytes,
                    mimeType = "image/jpeg",
                    width = 100,
                    height = 100,
                ),
                createdAt = 100L + index,
            )
            container.messageStore.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "图片${index + 1}",
                    status = MessageStatus.Sent,
                    timestamp = 1_700_000_000_000L + index,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            )
        }
        container.server.enqueue(sseResponse("图片已读取"))
        val controller = ChatController(
            container = container,
            scope = newScope(),
            summaryPolicy = SummaryTriggerPolicy(
                messageThreshold = 999,
                naturalBreakMinMessages = 999,
            ),
        )

        controller.sendMessage("看最新的文字")
        awaitMessages(container) { list ->
            list.size == 5 && list.last().content == "图片已读取"
        }
        awaitRequestCount(container, 1)
        val payload = takePayload(container)
        val messages = payload["messages"] as List<*>
        assertEquals(5, messages.size)
        val oldestImageContent = (messages[1] as Map<*, *>)["content"]
        assertTrue(oldestImageContent is String)
        assertTrue(oldestImageContent.toString().contains(ImageContextPolicy.OMITTED_IMAGE_MARKER))
        val secondParts = (messages[2] as Map<*, *>)["content"] as List<*>
        assertEquals("image_url", (secondParts[1] as Map<*, *>)["type"])
        val thirdParts = (messages[3] as Map<*, *>)["content"] as List<*>
        assertEquals("image_url", (thirdParts[1] as Map<*, *>)["type"])
        assertEquals("看最新的文字", (messages[4] as Map<*, *>)["content"])
        var imagePartCount = 0
        messages.forEach { message ->
            val content = (message as Map<*, *>)["content"]
            if (content is List<*>) {
                content.forEach { part ->
                    if ((part as Map<*, *>)["type"] == "image_url") imagePartCount += 1
                }
            }
        }
        assertEquals(2, imagePartCount)
    }

    @Test
    fun summaryFailureDoesNotBlockChatAndLaterReplyRetries() = runBlocking {
        val container = newContainer()
        configureMockProvider(container)
        appendMessages(container, (1..11).map { "旧消息-$it" })
        container.server.enqueue(sseResponse("第一次回复"))
        container.server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":{"message":"summary failed"}}"""),
        )
        val controller = ChatController(container, newScope())

        controller.sendMessage("第一条触发消息")
        awaitMessages(container) { list ->
            list.size == 13 && list.last().content == "第一次回复"
        }
        awaitRequestCount(container, 2)
        delay(100)
        assertNull(container.conversationSummaryStore.load())
        assertEquals(13, container.messageStore.messages.first().size)
        assertNull(controller.errorNotice)

        container.server.enqueue(sseResponse("再次回复"))
        container.server.enqueue(sseResponse("重试成功摘要"))
        controller.sendMessage("第二条消息")
        val finalMessages = awaitMessages(container) { list ->
            list.size == 15 && list.last().content == "再次回复"
        }
        val summary = awaitSummary(container)
        assertEquals("重试成功摘要", summary.content)
        assertEquals(finalMessages.last().id, summary.lastCoveredMessageId)
        assertEquals(15, container.messageStore.messages.first().size)
        awaitRequestCount(container, 4)
        assertEquals(4, container.server.requestCount)
    }

    @Test
    fun summaryPersistsAcrossContainerRecreationAndIsIncludedAfterRestart() = runBlocking {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedProfile = InMemoryMentorProfileStore()
        val sharedMessages = InMemoryMessageStore()
        val sharedSummary = InMemoryConversationSummaryStore()
        val sharedKeys = InMemoryApiKeyStore()
        val first = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            summaryStore = sharedSummary,
            apiKeyStore = sharedKeys,
        )
        configureMockProvider(first)
        appendMessages(first, (1..11).map { "重启前旧消息-$it" })
        first.server.enqueue(sseResponse("重启前回复"))
        first.server.enqueue(sseResponse("跨重启摘要内容"))
        val firstController = ChatController(first, newScope())

        firstController.sendMessage("重启前最后提问")
        awaitMessages(first) { list ->
            list.size == 13 && list.last().content == "重启前回复"
        }
        val savedSummary = awaitSummary(first)
        assertEquals("跨重启摘要内容", savedSummary.content)
        assertEquals(13L, savedSummary.lastCoveredMessageId)
        awaitRequestCount(first, 2)
        takePayload(first)
        takePayload(first)
        runCatching { first.shutdown() }

        val second = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            summaryStore = sharedSummary,
            apiKeyStore = sharedKeys,
        )
        configureMockProvider(second)
        second.server.enqueue(sseResponse("重启后的回复"))
        val secondController = ChatController(second, newScope())

        secondController.sendMessage("重启后的问题")
        awaitMessages(second) { list ->
            list.size == 15 && list.last().content == "重启后的回复"
        }
        awaitRequestCount(second, 1)
        val payload = takePayload(second)
        val messages = payload["messages"] as List<*>
        assertEquals(2, messages.size)
        val systemPrompt = (messages[0] as Map<*, *>)["content"] as String
        assertTrue(systemPrompt.contains("【对话摘要】"))
        assertTrue(systemPrompt.contains("跨重启摘要内容"))
        assertEquals("user", (messages[1] as Map<*, *>)["role"])
        assertEquals("重启后的问题", (messages[1] as Map<*, *>)["content"])
        assertFalse((messages[1] as Map<*, *>)["content"].toString().contains("重启前旧消息"))
        assertEquals(savedSummary, second.conversationSummaryStore.load())
    }

    companion object {
        private const val TEST_KEY = "test-summary-api-key-not-for-logs-0013"
    }
}
