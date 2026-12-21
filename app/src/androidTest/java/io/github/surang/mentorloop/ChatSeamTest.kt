package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ChatSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var container: TestAppContainer? = null

    @After
    fun tearDown() {
        runCatching { container?.shutdown() }
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        messageStore: InMemoryMessageStore? = null,
        goalStore: InMemoryGoalStore? = null,
        todoStore: InMemoryTodoStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        httpClient: OkHttpClient? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        goalStore = goalStore,
        todoStore = todoStore,
        apiKeyStore = apiKeyStore ?: InMemoryApiKeyStore(),
        httpClient = httpClient ?: OpenAiCompatibleGateway.defaultHttpClient(),
    ).also { container = it }

    private fun configureMockProvider(
        testContainer: TestAppContainer,
        apiKey: String = TEST_KEY,
        preset: ProviderPreset = ProviderPreset.DeepSeek,
    ) {
        runBlocking {
            testContainer.providerSettingsStore.save(
                ProviderSettings(
                    preset = preset,
                    baseUrl = testContainer.server.url("/").toString().trimEnd('/'),
                    model = if (preset == ProviderPreset.DeepSeek) "deepseek-flash" else "test-model",
                ),
            )
            testContainer.apiKeyStore.save(apiKey)
        }
    }

    private fun openChatAndWaitEmpty() {
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_EMPTY_STATE)
    }

    private fun sendMessage(text: String) {
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT)
            .performTextReplacement(text)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).performClick()
    }

    private fun sseResponse(vararg chunks: String, usage: TokenUsage? = null): MockResponse {
        val body = buildString {
            chunks.forEach { content ->
                append("data: {\"choices\":[{\"delta\":{\"content\":")
                append(MiniJson.quote(content))
                append("}}]}\n\n")
            }
            if (usage != null) {
                append("data: {\"choices\":[],\"usage\":{")
                append("\"prompt_tokens\":${usage.promptTokens ?: 0},")
                append("\"completion_tokens\":${usage.completionTokens ?: 0},")
                append("\"total_tokens\":${usage.totalTokens ?: 0}")
                append("}}\n\n")
            }
            append("data: [DONE]\n\n")
        }
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body)
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 8_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForMessages(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 8_000,
        predicate: (List<ChatMessage>) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.messageStore.messages.first()) }
            }.getOrDefault(false)
        }
    }

    private fun scrollToTag(tag: String) {
        runCatching {
            composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST)
                .performScrollToNode(hasTestTag(tag))
        }
    }

    @Test
    fun streamingReplyRendersMarkdownPersistsUsageTimestampAndSupportsCopyAndDelete() {
        val profileStore = InMemoryMentorProfileStore(
            MentorPresets.gentleSenior().copy(
                name = "阿澄",
                speakingStyle = "先鼓励，再给下一步",
            ),
        )
        val testContainer = newContainer(profileStore = profileStore)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            sseResponse(
                "### 今日建议\n\n先看 **条件概率**，再写一段代码：\n\n```kotlin\nval answer = 42\n```\n\n",
                "- 完成 3 道例题\n",
                "- 复习错题",
                usage = TokenUsage(11, 22, 33),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_EMPTY_STATE)
        composeRule.onNodeWithText("还没有对话").assertIsDisplayed()
        composeRule.onNodeWithText("演示状态").assertDoesNotExist()
        composeRule.onNodeWithText("占位对话").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_COMPOSER).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT).assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ATTACH).assertIsDisplayed()

        sendMessage("今天先学什么？")
        waitForText("今日建议")
        waitForText("val answer = 42")
        waitForText("条件概率")
        waitForText("完成 3 道例题")
        waitForMessages(testContainer) { list ->
            list.size == 2 && list.last().status == MessageStatus.Sent
        }
        composeRule.onNodeWithText("```", substring = true).assertDoesNotExist()

        // Request includes persona system prompt and the user message with DeepSeek non-thinking mode.
        val request = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(request)
        val payload = MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
        val sentMessages = payload["messages"] as List<*>
        val systemPrompt = (sentMessages.first() as Map<*, *>)["content"] as String
        assertTrue(systemPrompt.contains("阿澄"))
        assertTrue(systemPrompt.contains("先鼓励，再给下一步"))
        assertTrue(systemPrompt.contains("【人格】"))
        assertEquals("user", (sentMessages.last() as Map<*, *>)["role"])
        assertEquals("今天先学什么？", (sentMessages.last() as Map<*, *>)["content"])
        assertEquals("disabled", (payload["thinking"] as Map<*, *>)["type"])
        assertEquals(true, payload["stream"])
        assertEquals("Bearer $TEST_KEY", request.getHeader("Authorization"))

        val stored = runBlocking { testContainer.messageStore.messages.first() }
        val userMessage = stored[0]
        val mentorMessage = stored[1]
        assertEquals(ChatRole.User, userMessage.role)
        assertEquals("今天先学什么？", userMessage.content)
        assertEquals(MessageStatus.Sent, userMessage.status)
        assertEquals(Instant.parse("2026-12-20T00:10:00Z").toEpochMilli(), userMessage.timestamp)
        assertEquals(ChatRole.Mentor, mentorMessage.role)
        assertEquals(MessageStatus.Sent, mentorMessage.status)
        assertEquals(TokenUsage(11, 22, 33), mentorMessage.tokenUsage)
        assertTrue(mentorMessage.content.contains("val answer = 42"))
        assertTrue(mentorMessage.content.contains("复习错题"))
        assertTrue(mentorMessage.content.contains("```kotlin"))

        // The long markdown reply auto-scrolls the lazy list to the footnote, so earlier
        // messages can be virtualized out of composition. Scroll to each item before asserting.
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST).performScrollToIndex(0)
        composeRule.onNodeWithText("12月20日 · 星期日").assertIsDisplayed()

        scrollToTag(MentorLoopTestTags.chatMessageTag(userMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatMessageTag(userMessage.id))
            .assertIsDisplayed()
        composeRule.onNode(
            hasTestTag(MentorLoopTestTags.chatMessageTag(userMessage.id)) and
                hasAnyDescendant(hasText("08:10")),
        ).assertExists()

        scrollToTag(MentorLoopTestTags.chatMessageTag(mentorMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatMessageTag(mentorMessage.id))
            .assertIsDisplayed()
        composeRule.onNode(
            hasTestTag(MentorLoopTestTags.chatMessageTag(mentorMessage.id)) and
                hasAnyDescendant(hasText("08:10")),
        ).assertExists()
        scrollToTag(MentorLoopTestTags.chatUsageTag(mentorMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatUsageTag(mentorMessage.id))
            .assertIsDisplayed()
        composeRule.onNodeWithText("用量 33 tokens").assertIsDisplayed()

        // Copy action gives feedback.
        scrollToTag(MentorLoopTestTags.chatCopyTag(mentorMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatCopyTag(mentorMessage.id))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText("已复制").assertIsDisplayed()

        // Delete needs confirmation; Cancel keeps the message, confirm persists removal.
        scrollToTag(MentorLoopTestTags.chatDeleteTag(userMessage.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatDeleteTag(userMessage.id)).performClick()
        composeRule.onNodeWithText("删除这条消息？").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertTrue(
            runBlocking { testContainer.messageStore.messages.first() }
                .any { it.id == userMessage.id },
        )
        composeRule.onNodeWithTag(MentorLoopTestTags.chatDeleteTag(userMessage.id)).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM).performClick()
        waitForMessages(testContainer) { list ->
            list.size == 1 && list.single().id == mentorMessage.id
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("今天先学什么？").assertDoesNotExist()
    }

    @Test
    fun requestContextIncludesActivePersonaAndRecentConversation() {
        val profileStore = InMemoryMentorProfileStore(
            MentorPresets.humorousBuddy().copy(name = "小芽"),
        )
        val testContainer = newContainer(profileStore = profileStore)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseResponse("第一条回复"))
        testContainer.server.enqueue(sseResponse("第二条回复"))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("第一句话")
        waitForText("第一条回复")
        waitForMessages(testContainer) { it.size == 2 }

        val firstRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(firstRequest)
        val firstPayload = MiniJson.parse(firstRequest!!.body.readUtf8()) as Map<*, *>
        val firstMessages = firstPayload["messages"] as List<*>
        assertEquals(2, firstMessages.size)
        assertTrue(((firstMessages[0] as Map<*, *>)["content"] as String).contains("小芽"))
        assertEquals("第一句话", (firstMessages[1] as Map<*, *>)["content"])

        sendMessage("第二句话")
        waitForText("第二条回复")
        waitForMessages(testContainer) { it.size == 4 }

        val secondRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(secondRequest)
        val secondPayload = MiniJson.parse(secondRequest!!.body.readUtf8()) as Map<*, *>
        val messages = secondPayload["messages"] as List<*>
        assertEquals(4, messages.size)
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            messages.map { (it as Map<*, *>)["role"] },
        )
        assertTrue(((messages[0] as Map<*, *>)["content"] as String).contains("小芽"))
        assertEquals("第一句话", (messages[1] as Map<*, *>)["content"])
        assertEquals("第一条回复", (messages[2] as Map<*, *>)["content"])
        assertEquals("第二句话", (messages[3] as Map<*, *>)["content"])
    }

    @Test
    fun requestContextIncludesRealGoalsAndTodosWhileKeepingConversationHistory() {
        val profileStore = InMemoryMentorProfileStore(
            MentorPresets.strictCoach().copy(name = "林老师"),
        )
        val goalStore = InMemoryGoalStore(
            initial = listOf(
                Goal(
                    id = 1,
                    title = "期末考试冲刺",
                    category = "考试",
                    deadline = LocalDate.of(2027, 1, 10),
                    priority = GoalPriority.High,
                    status = GoalStatus.Active,
                ),
                Goal(
                    id = 2,
                    title = "已归档的旧目标",
                    deadline = LocalDate.of(2026, 12, 21),
                    status = GoalStatus.Archived,
                ),
                Goal(
                    id = 3,
                    title = "已完成的目标",
                    deadline = LocalDate.of(2026, 12, 22),
                    status = GoalStatus.Completed,
                ),
            ),
        )
        val todoStore = InMemoryTodoStore(
            initial = listOf(
                Todo(
                    id = 1,
                    goalId = 1,
                    title = "补交概率论作业",
                    dueAt = LocalDateTime.of(2026, 12, 18, 20, 0),
                    estimatedMinutes = 30,
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 2,
                    goalId = 1,
                    title = "复习英语单词",
                    dueAt = LocalDateTime.of(2026, 12, 20, 19, 0),
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 3,
                    goalId = 1,
                    title = "完成物理模拟卷",
                    dueAt = LocalDateTime.of(2026, 12, 24, 10, 0),
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 4,
                    goalId = 1,
                    title = "已经完成的旧待办",
                    dueAt = LocalDateTime.of(2026, 12, 19, 9, 0),
                    status = TodoStatus.Completed,
                    completedAt = Instant.parse("2026-12-19T02:00:00Z").toEpochMilli(),
                ),
                Todo(
                    id = 5,
                    goalId = 2,
                    title = "归档目标的遗留待办",
                    dueAt = LocalDateTime.of(2026, 12, 20, 10, 0),
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 6,
                    title = "未设日期的整理笔记",
                    status = TodoStatus.Open,
                ),
            ),
        )
        val testContainer = newContainer(
            profileStore = profileStore,
            goalStore = goalStore,
            todoStore = todoStore,
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseResponse("先补交概率论作业，再复习英语单词。"))
        testContainer.server.enqueue(sseResponse("明天继续完成物理模拟卷。"))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("帮我安排今天的学习")
        waitForText("先补交概率论作业")
        waitForMessages(testContainer) { it.size == 2 }

        val firstRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(firstRequest)
        val firstPayload = MiniJson.parse(firstRequest!!.body.readUtf8()) as Map<*, *>
        val firstMessages = firstPayload["messages"] as List<*>
        assertEquals(2, firstMessages.size)
        val firstSystemPrompt = (firstMessages.first() as Map<*, *>)["content"] as String
        listOf(
            "林老师",
            "2026-12-20 08:10",
            "Asia/Shanghai",
            "期末考试冲刺",
            "2027-01-10",
            "优先级：高",
            "补交概率论作业",
            "复习英语单词",
            "完成物理模拟卷",
            "未设日期的整理笔记",
        ).forEach { expected ->
            assertTrue("Chat system prompt should contain: $expected", firstSystemPrompt.contains(expected))
        }
        val promptLines = firstSystemPrompt.lines()
        assertTrue(promptLines.any { it.contains("补交概率论作业") && it.contains("逾期") })
        assertTrue(promptLines.any { it.contains("复习英语单词") && it.contains("今天") })
        assertTrue(promptLines.any { it.contains("完成物理模拟卷") && it.contains("即将") })
        listOf(
            "已归档的旧目标",
            "已完成的目标",
            "已经完成的旧待办",
            "归档目标的遗留待办",
        ).forEach { excluded ->
            assertFalse("Chat system prompt must exclude: $excluded", firstSystemPrompt.contains(excluded))
        }
        assertEquals("user", (firstMessages.last() as Map<*, *>)["role"])
        assertEquals("帮我安排今天的学习", (firstMessages.last() as Map<*, *>)["content"])

        sendMessage("那明天呢")
        waitForText("明天继续完成物理模拟卷")
        waitForMessages(testContainer) { it.size == 4 }

        val secondRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(secondRequest)
        val secondPayload = MiniJson.parse(secondRequest!!.body.readUtf8()) as Map<*, *>
        val secondMessages = secondPayload["messages"] as List<*>
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            secondMessages.map { (it as Map<*, *>)["role"] },
        )
        val secondSystemPrompt = (secondMessages.first() as Map<*, *>)["content"] as String
        assertTrue(secondSystemPrompt.contains("期末考试冲刺"))
        assertTrue(secondSystemPrompt.contains("完成物理模拟卷"))
        assertEquals("帮我安排今天的学习", (secondMessages[1] as Map<*, *>)["content"])
        assertEquals("先补交概率论作业，再复习英语单词。", (secondMessages[2] as Map<*, *>)["content"])
        assertEquals("那明天呢", (secondMessages[3] as Map<*, *>)["content"])

        val stored = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(
            listOf(
                "帮我安排今天的学习",
                "先补交概率论作业，再复习英语单词。",
                "那明天呢",
                "明天继续完成物理模拟卷。",
            ),
            stored.map { it.content },
        )
        assertEquals(
            listOf(ChatRole.User, ChatRole.Mentor, ChatRole.User, ChatRole.Mentor),
            stored.map { it.role },
        )
    }

    @Test
    fun streamingCanBeCancelledAndRetriedWithoutRetyping() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        val slowBody = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(MiniJson.quote("第一段"))
            append("}}]}\n\n")
            repeat(600) {
                append(": padding-line-for-throttle-0123456789abcdefghijklmnopqrstuvwxyz\n\n")
            }
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(MiniJson.quote("不应出现"))
            append("}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        testContainer.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(slowBody)
                .throttleBody(1024, 200, TimeUnit.MILLISECONDS),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("讲一个很长的故事")
        waitForText("第一段")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_STOP)
            .assertIsDisplayed()
            .performClick()
        waitForNoTag(MentorLoopTestTags.CHAT_STOP)
        waitForMessages(testContainer) { list ->
            list.size == 2 && list.last().status == MessageStatus.Cancelled
        }
        val cancelled = runBlocking { testContainer.messageStore.messages.first() }.last()
        assertTrue(cancelled.content.contains("第一段"))
        assertFalse(cancelled.content.contains("不应出现"))
        composeRule.onNodeWithText("已停止生成 · 可重试").assertExists()
        assertNotNull(testContainer.server.takeRequest(3, TimeUnit.SECONDS))

        testContainer.server.enqueue(sseResponse("重新生成的回复"))
        scrollToTag(MentorLoopTestTags.chatRetryTag(cancelled.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatRetryTag(cancelled.id)).performClick()
        waitForText("重新生成的回复")
        waitForMessages(testContainer) { list ->
            list.size == 2 &&
                list.last().content == "重新生成的回复" &&
                list.last().status == MessageStatus.Sent
        }
        val retryRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(retryRequest)
        val retryPayload = MiniJson.parse(retryRequest!!.body.readUtf8()) as Map<*, *>
        val retryMessages = retryPayload["messages"] as List<*>
        assertEquals(2, retryMessages.size)
        assertEquals("user", (retryMessages[1] as Map<*, *>)["role"])
        assertEquals("讲一个很长的故事", (retryMessages[1] as Map<*, *>)["content"])
    }

    @Test
    fun failedReplyShowsActionableErrorAndRetryDoesNotDuplicateUserMessage() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":{"message":"boom for $TEST_KEY"}}"""),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("帮我检查复习计划")
        waitForTag(MentorLoopTestTags.CHAT_INLINE_ERROR)
        waitForText("服务商暂时不可用（5xx）")
        assertTrue(
            composeRule.onAllNodesWithText(TEST_KEY, substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
        waitForMessages(testContainer) { list ->
            list.size == 1 && list.single().role == ChatRole.User
        }

        testContainer.server.enqueue(sseResponse("恢复后的回复"))
        scrollToTag(MentorLoopTestTags.CHAT_ERROR_RETRY)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ERROR_RETRY)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitUntil(3_000) { testContainer.server.requestCount >= 2 }
        waitForText("恢复后的回复")
        waitForMessages(testContainer) { list ->
            list.size == 2 && list.last().content == "恢复后的回复"
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INLINE_ERROR).assertDoesNotExist()

        val firstRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        val secondRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(firstRequest)
        assertNotNull(secondRequest)
        val firstMessages = (MiniJson.parse(firstRequest!!.body.readUtf8()) as Map<*, *>)["messages"] as List<*>
        val secondMessages = (MiniJson.parse(secondRequest!!.body.readUtf8()) as Map<*, *>)["messages"] as List<*>
        assertEquals(2, firstMessages.size)
        assertEquals(2, secondMessages.size)
        assertEquals("帮我检查复习计划", (secondMessages.last() as Map<*, *>)["content"])
        assertEquals(1, secondMessages.count { (it as Map<*, *>)["role"] == "user" })
        assertEquals(
            1,
            runBlocking { testContainer.messageStore.messages.first() }
                .count { it.role == ChatRole.User },
        )

        // Retrying a satisfactory-but-unwanted assistant reply replaces it without retyping.
        testContainer.server.enqueue(sseResponse("更强的第二次回复"))
        val assistant = runBlocking { testContainer.messageStore.messages.first() }.last()
        scrollToTag(MentorLoopTestTags.chatRetryTag(assistant.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatRetryTag(assistant.id)).performClick()
        waitForText("更强的第二次回复")
        waitForMessages(testContainer) { list ->
            list.size == 2 && list.last().content == "更强的第二次回复"
        }
        val thirdRequest = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(thirdRequest)
        val thirdMessages = (MiniJson.parse(thirdRequest!!.body.readUtf8()) as Map<*, *>)["messages"] as List<*>
        assertEquals(2, thirdMessages.size)
        assertEquals("user", (thirdMessages.last() as Map<*, *>)["role"])
        val finalMessages = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(2, finalMessages.size)
        assertTrue(finalMessages.none { it.id == assistant.id })
    }

    @Test
    fun httpErrorsAreActionableWithoutLeakingKey() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        val cases = listOf(
            401 to "（401）",
            402 to "（402）",
            429 to "（429）",
            500 to "（5xx）",
        )
        cases.forEachIndexed { index, (status, expectedCode) ->
            testContainer.server.enqueue(
                MockResponse()
                    .setResponseCode(status)
                    .setBody("""{"error":{"message":"echo $TEST_KEY"}}"""),
            )
            sendMessage("错误场景 $status")
            waitForText(expectedCode)
            composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INLINE_ERROR).assertExists()
            assertTrue(
                composeRule.onAllNodesWithText(TEST_KEY, substring = true)
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
            waitForMessages(testContainer) { it.size == index + 1 }
        }
        assertEquals(4, testContainer.server.requestCount)
        runBlocking { testContainer.messageStore.messages.first() }.forEach {
            assertFalse(it.content.contains(TEST_KEY))
        }
    }

    @Test
    fun timeoutShowsActionableError() {
        val shortClient = OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(250, TimeUnit.MILLISECONDS)
            .writeTimeout(500, TimeUnit.MILLISECONDS)
            .callTimeout(500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
        val testContainer = newContainer(httpClient = shortClient)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("会超时的消息")
        waitForTag(MentorLoopTestTags.CHAT_INLINE_ERROR)
        waitForText("响应超时")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ERROR_RETRY).assertExists()
        assertTrue(
            composeRule.onAllNodesWithText(TEST_KEY, substring = true)
                .fetchSemanticsNodes()
                .isEmpty(),
        )
    }

    @Test
    fun offlineBannerKeepsHistoryReadableAndBlocksAiUntilReconnect() {
        val timestamp = Instant.parse("2026-12-20T00:00:00Z").toEpochMilli()
        val sharedMessages = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 1,
                    role = ChatRole.User,
                    content = "离线也能看到的问题",
                    timestamp = timestamp,
                ),
                ChatMessage(
                    id = 2,
                    role = ChatRole.Mentor,
                    content = "离线也能看到的回复",
                    timestamp = timestamp + 60_000,
                ),
            ),
        )
        val testContainer = newContainer(messageStore = sharedMessages)
        configureMockProvider(testContainer)
        testContainer.networkMonitor.online.value = false

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_OFFLINE_BANNER)
        waitForText("离线也能看到的问题")
        waitForText("离线也能看到的回复")
        composeRule.onNodeWithText("当前离线", substring = true).assertIsDisplayed()

        sendMessage("离线发送的消息")
        waitForTag(MentorLoopTestTags.CHAT_INLINE_ERROR)
        waitForText("当前处于离线状态")
        waitForMessages(testContainer) { list ->
            list.size == 3 && list.last().content == "离线发送的消息"
        }
        assertEquals(0, testContainer.server.requestCount)

        testContainer.networkMonitor.online.value = true
        waitForNoTag(MentorLoopTestTags.CHAT_OFFLINE_BANNER)
        testContainer.server.enqueue(sseResponse("恢复网络后的回复"))
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_ERROR_RETRY).performClick()
        waitForText("恢复网络后的回复")
        waitForMessages(testContainer) { list ->
            list.size == 4 && list.last().content == "恢复网络后的回复"
        }
        assertEquals(1, testContainer.server.requestCount)
    }

    @Test
    fun conversationTimestampsUsageAndDeletionPersistAcrossContainerRecreation() {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedProfile = InMemoryMentorProfileStore(
            MentorPresets.strictCoach().copy(name = "重启导师"),
        )
        val sharedMessages = InMemoryMessageStore()
        val sharedKeys = InMemoryApiKeyStore(TEST_KEY)

        val first = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            apiKeyStore = sharedKeys,
        )
        configureMockProvider(first)
        first.server.enqueue(sseResponse("重启前的回复", usage = TokenUsage(4, 5, 9)))
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }
        openChatAndWaitEmpty()
        sendMessage("重启前的消息")
        waitForText("重启前的回复")
        waitForMessages(first) { it.size == 2 }
        val assistantBefore = runBlocking { first.messageStore.messages.first() }.last()
        assertEquals(TokenUsage(4, 5, 9), assistantBefore.tokenUsage)

        // Simulate an app restart with a newly created container sharing persistent stores.
        val second = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            apiKeyStore = sharedKeys,
        )
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("重启前的消息")
        waitForText("重启前的回复")
        waitForTag(MentorLoopTestTags.chatUsageTag(assistantBefore.id))
        composeRule.onNodeWithText("用量 9 tokens").assertExists()

        val userBefore = runBlocking { second.messageStore.messages.first() }.first()
        scrollToTag(MentorLoopTestTags.chatDeleteTag(userBefore.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatDeleteTag(userBefore.id)).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM).performClick()
        waitForMessages(second) { list ->
            list.size == 1 && list.single().id == assistantBefore.id
        }

        val third = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            apiKeyStore = sharedKeys,
        )
        composeRule.runOnUiThread {
            active = third
            generation += 1
        }
        container = third
        composeRule.waitForIdle()
        runCatching { second.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("重启前的回复")
        waitForTag(MentorLoopTestTags.chatUsageTag(assistantBefore.id))
        composeRule.onNodeWithText("重启前的消息").assertDoesNotExist()
        assertEquals(
            listOf(assistantBefore),
            runBlocking { sharedMessages.messages.first() },
        )
    }

    companion object {
        private const val TEST_KEY = "test-chat-api-key-not-for-logs-0005"
    }
}
