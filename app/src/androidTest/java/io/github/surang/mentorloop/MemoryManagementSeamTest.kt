package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryConversationSummaryStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMemoryFactStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MemoryFactInput
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.tools.MemoryTools
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MemoryManagementSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val containers = mutableListOf<TestAppContainer>()

    @After
    fun tearDown() {
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        messageStore: MessageStore? = null,
        summaryStore: InMemoryConversationSummaryStore? = null,
        memoryStore: MemoryFactStore? = null,
        goalStore: InMemoryGoalStore? = null,
        todoStore: InMemoryTodoStore? = null,
        pendingActionStore: PendingActionStore? = null,
        planStore: InMemorySupervisionPlanStore? = null,
        scheduleStore: InMemorySupervisionScheduleStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        httpClient: OkHttpClient? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        conversationSummaryStore = summaryStore,
        memoryFactStore = memoryStore,
        goalStore = goalStore,
        todoStore = todoStore,
        pendingActionStore = pendingActionStore,
        planStore = planStore,
        scheduleStore = scheduleStore,
        apiKeyStore = apiKeyStore ?: InMemoryApiKeyStore(),
        httpClient = httpClient ?: OpenAiCompatibleGateway.defaultHttpClient(),
    ).also { containers += it }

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

    private fun waitForTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun waitForMemory(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<MemoryFact>) -> Boolean,
    ): List<MemoryFact> {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.memoryFactStore.facts.first()) }
            }.getOrDefault(false)
        }
        return runBlocking { testContainer.memoryFactStore.facts.first() }
    }

    private fun waitForMessages(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<ChatMessage>) -> Boolean,
    ): List<ChatMessage> {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.messageStore.messages.first()) }
            }.getOrDefault(false)
        }
        return runBlocking { testContainer.messageStore.messages.first() }
    }

    private fun waitForActions(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<io.github.surang.mentorloop.domain.model.PendingAction>) -> Boolean,
    ) = composeRule.let {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.pendingActionStore.actions.first()) }
            }.getOrDefault(false)
        }
        runBlocking { testContainer.pendingActionStore.actions.first() }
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

    private data class ToolCallSpec(
        val id: String,
        val name: String,
        val arguments: String,
        val index: Int = 0,
    )

    private fun sseLine(payload: Map<String, Any?>): String =
        "data: ${MiniJson.stringify(payload)}\n\n"

    private fun toolCallSse(
        calls: List<ToolCallSpec>,
        contentChunks: List<String> = emptyList(),
        finishReason: String = "tool_calls",
    ): MockResponse {
        val body = StringBuilder()
        contentChunks.forEach { text ->
            body.append(
                sseLine(
                    mapOf(
                        "choices" to listOf(
                            mapOf(
                                "index" to 0,
                                "delta" to mapOf("content" to text),
                            ),
                        ),
                    ),
                ),
            )
        }
        calls.forEach { call ->
            val fragments = if (call.arguments.isEmpty()) listOf("") else call.arguments.chunked(11)
            fragments.forEachIndexed { fragmentIndex, fragment ->
                val function = if (fragmentIndex == 0) {
                    linkedMapOf("name" to call.name, "arguments" to fragment)
                } else {
                    linkedMapOf("arguments" to fragment)
                }
                val toolCall = linkedMapOf<String, Any?>("index" to call.index)
                if (fragmentIndex == 0) {
                    toolCall["id"] = call.id
                    toolCall["type"] = "function"
                }
                toolCall["function"] = function
                body.append(
                    sseLine(
                        mapOf(
                            "choices" to listOf(
                                mapOf(
                                    "index" to 0,
                                    "delta" to mapOf("tool_calls" to listOf(toolCall)),
                                ),
                            ),
                        ),
                    ),
                )
            }
        }
        body.append(
            sseLine(
                mapOf(
                    "choices" to listOf(
                        mapOf(
                            "index" to 0,
                            "delta" to emptyMap<String, Any?>(),
                            "finish_reason" to finishReason,
                        ),
                    ),
                ),
            ),
        )
        body.append("data: [DONE]\n\n")
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body.toString())
    }

    private fun sseTextResponse(vararg chunks: String): MockResponse {
        val body = buildString {
            chunks.forEach { text ->
                append(
                    sseLine(
                        mapOf(
                            "choices" to listOf(
                                mapOf(
                                    "index" to 0,
                                    "delta" to mapOf("content" to text),
                                ),
                            ),
                        ),
                    ),
                )
            }
            append("data: [DONE]\n\n")
        }
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body)
    }

    private fun takeRequestPayload(testContainer: TestAppContainer): Map<*, *> {
        val request = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull("Expected an HTTP request to the fake provider", request)
        return MiniJson.parse(request!!.body.readUtf8()) as Map<*, *>
    }

    private fun systemPromptOf(payload: Map<*, *>): String {
        val messages = payload["messages"] as List<*>
        return (messages.first() as Map<*, *>)["content"] as String
    }

    private fun toolNamesOf(payload: Map<*, *>): List<String> {
        val tools = payload["tools"] as? List<*> ?: return emptyList()
        return tools.map { tool ->
            val function = (tool as Map<*, *>)["function"] as Map<*, *>
            function["name"] as String
        }
    }

    @Test
    fun saveMemoryAutoAppliesFeedsNextChatAndPlanGenerationAndShowsNoConfirmationCard() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_memory",
                        name = MemoryTools.SAVE_MEMORY,
                        arguments = """{"facts":[{"category":"exam_date","content":"2027 年 1 月 12 日期末考试"},{"category":"weakness","content":"条件概率和特征值计算"}]}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("我 1 月 12 日期末考概率论，条件概率比较薄弱")

        val facts = waitForMemory(testContainer) { it.size == 2 }
        val actions = waitForActions(testContainer) { list ->
            list.singleOrNull()?.status == PendingActionStatus.Applied
        }
        val action = actions.single()
        assertEquals(MemoryTools.SAVE_MEMORY, action.toolName)
        assertEquals(PendingActionStatus.Applied, action.status)
        assertTrue(action.summary.contains("新增 2 条"))
        val storedMessages = waitForMessages(testContainer) { it.size == 1 }
        val userMessage = storedMessages.single()
        assertEquals(ChatRole.User, userMessage.role)
        assertTrue(storedMessages.none { it.kind == MessageKind.ConfirmationCard })
        assertTrue(facts.all { it.sourceMessageId == userMessage.id })
        assertEquals(
            setOf(MemoryCategory.ExamDate, MemoryCategory.Weakness),
            facts.map { it.category }.toSet(),
        )
        assertEquals(
            listOf("2027 年 1 月 12 日期末考试", "条件概率和特征值计算"),
            facts.map { it.content },
        )
        assertTrue(facts.all { it.createdAt == CLOCK_MILLIS && it.updatedAt == CLOCK_MILLIS })

        val firstPayload = takeRequestPayload(testContainer)
        val toolNames = toolNamesOf(firstPayload)
        assertEquals(8, toolNames.size)
        assertTrue(toolNames.containsAll(listOf("create_goal", "update_supervision_plan", "save_memory")))
        val firstPrompt = systemPromptOf(firstPayload)
        assertTrue(firstPrompt.contains("【工具使用】"))
        assertTrue(firstPrompt.contains("save_memory"))
        assertFalse(firstPrompt.contains("【长期记忆】"))

        testContainer.server.enqueue(sseTextResponse("先复习条件概率，再整理错题。"))
        sendMessage("接下来重点做什么？")
        val afterReply = waitForMessages(testContainer) { list ->
            list.size == 3 && list.last().content == "先复习条件概率，再整理错题。"
        }
        assertEquals(ChatRole.User, afterReply[1].role)
        assertEquals(ChatRole.Mentor, afterReply[2].role)
        val secondPayload = takeRequestPayload(testContainer)
        val secondPrompt = systemPromptOf(secondPayload)
        assertTrue(secondPrompt.contains("【长期记忆】"))
        assertTrue(secondPrompt.contains("考试日期：2027 年 1 月 12 日期末考试"))
        assertTrue(secondPrompt.contains("薄弱点：条件概率和特征值计算"))
        assertTrue(secondPrompt.contains("【最近工具操作】"))
        assertTrue(secondPrompt.contains("保存记忆"))
        val secondMessages = secondPayload["messages"] as List<*>
        assertEquals("system", (secondMessages.first() as Map<*, *>)["role"])
        assertEquals("接下来重点做什么？", (secondMessages.last() as Map<*, *>)["content"])

        // Plan generation shares the same memory-aware context assembly.
        testContainer.server.enqueue(
            sseTextResponse(
                """{"checkins":[{"windowStart":"07:45","windowEnd":"08:45","intent":"plan","draft":"早上先复习考试重点。"},{"windowStart":"20:45","windowEnd":"21:45","intent":"review","draft":"晚上回顾薄弱点。"}]}""",
            ),
        )
        val generated = runBlocking { testContainer.supervisionEngine.ensureTodayPlanScheduled(regenerate = true) }
        assertNotNull(generated)
        assertEquals(PlanSource.Ai, generated!!.source)
        val planPayload = takeRequestPayload(testContainer)
        assertEquals(emptyList<String>(), toolNamesOf(planPayload))
        val planPrompt = systemPromptOf(planPayload)
        assertTrue(planPrompt.contains("【督导计划生成任务】"))
        assertTrue(planPrompt.contains("【长期记忆】"))
        assertTrue(planPrompt.contains("考试日期：2027 年 1 月 12 日期末考试"))
        assertTrue(planPrompt.contains("薄弱点：条件概率和特征值计算"))
        // The saved memory remains persisted after all calls.
        assertEquals(2, runBlocking { testContainer.memoryFactStore.loadAll().size })
    }

    @Test
    fun duplicateFactsUpsertAndInvalidSaveFailsWithoutChangingDataOrAddingCards() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()

        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_save_1",
                        name = MemoryTools.SAVE_MEMORY,
                        arguments = """{"facts":[{"category":"exam_date","content":"2027 年 1 月 12 日期末考试"},{"category":"preference","content":"晚上 学习"}]}""",
                    ),
                ),
            ),
        )
        sendMessage("记住考试日期和我晚上学习")
        val firstFacts = waitForMemory(testContainer) { it.size == 2 }
        waitForActions(testContainer) { it.size == 1 }
        takeRequestPayload(testContainer)
        val exam = firstFacts.single { it.category == MemoryCategory.ExamDate }
        val preference = firstFacts.single { it.category == MemoryCategory.Preference }
        assertEquals(CLOCK_MILLIS, exam.createdAt)
        assertEquals(CLOCK_MILLIS, exam.updatedAt)

        testContainer.clock.advanceBy(Duration.ofMinutes(5))
        val secondMillis = testContainer.clock.now().toEpochMilli()
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_save_2",
                        name = MemoryTools.SAVE_MEMORY,
                        arguments = """{"facts":[{"category":"exam_date","content":"2027  年 1 月 12 日期末考试"},{"category":"commitment","content":"每天至少完成一项数学待办"}]}""",
                    ),
                ),
            ),
        )
        sendMessage("考试日期还是 1 月 12 日，另外我承诺每天做一项数学待办")
        val afterDuplicate = waitForMemory(testContainer) { it.size == 3 }
        val actionsAfterSecond = waitForActions(testContainer) { it.size == 2 }
        takeRequestPayload(testContainer)
        val examAfter = afterDuplicate.single { it.category == MemoryCategory.ExamDate }
        assertEquals(exam.id, examAfter.id)
        assertEquals(1, afterDuplicate.count { it.category == MemoryCategory.ExamDate })
        assertEquals(CLOCK_MILLIS, examAfter.createdAt)
        assertEquals(secondMillis, examAfter.updatedAt)
        val preferenceAfter = afterDuplicate.single { it.category == MemoryCategory.Preference }
        assertEquals(preference, preferenceAfter)
        val updateAction = actionsAfterSecond.last()
        assertTrue(updateAction.summary.contains("新增 1 条"))
        assertTrue(updateAction.summary.contains("更新 1 条"))
        val secondMessages = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(2, secondMessages.size)
        assertTrue(secondMessages.all { it.role == ChatRole.User })
        assertTrue(secondMessages.none { it.kind == MessageKind.ConfirmationCard })

        // Invalid call: one valid + one invalid fact must reject the whole call atomically.
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_save_invalid",
                        name = MemoryTools.SAVE_MEMORY,
                        arguments = """{"facts":[{"category":"other","content":"不应该被保存"},{"category":"unknown","content":"坏类别"}]}""",
                    ),
                ),
            ),
        )
        sendMessage("试试无效记忆")
        val actionsAfterInvalid = waitForActions(testContainer) { it.size == 3 }
        takeRequestPayload(testContainer)
        val failed = actionsAfterInvalid.last()
        assertEquals(PendingActionStatus.Failed, failed.status)
        assertTrue(failed.errorDetail!!.contains("category 无效"))
        assertNotNull(failed.resolvedAt)
        val afterInvalidFacts = runBlocking { testContainer.memoryFactStore.facts.first() }
        assertEquals(afterDuplicate, afterInvalidFacts)
        assertTrue(afterInvalidFacts.none { it.content == "不应该被保存" })
        val messagesAfterInvalid = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(3, messagesAfterInvalid.size)
        assertTrue(messagesAfterInvalid.all { it.role == ChatRole.User })
        assertTrue(messagesAfterInvalid.none { it.kind == MessageKind.ConfirmationCard })

        testContainer.server.enqueue(sseTextResponse("参数有误，记忆没有变化。"))
        sendMessage("刚才记忆保存了吗？")
        val finalMessages = waitForMessages(testContainer) { list ->
            list.size == 5 && list.last().content == "参数有误，记忆没有变化。"
        }
        assertEquals(4, finalMessages.count { it.role == ChatRole.User })
        val finalPayload = takeRequestPayload(testContainer)
        val finalPrompt = systemPromptOf(finalPayload)
        assertTrue(finalPrompt.contains("【长期记忆】"))
        assertTrue(finalPrompt.contains("考试日期：2027 年 1 月 12 日期末考试"))
        assertTrue(finalPrompt.contains("【最近工具操作】"))
        assertTrue(finalPrompt.contains("[失败]"))
        assertTrue(finalPrompt.contains("category 无效"))
        assertEquals(afterInvalidFacts, runBlocking { testContainer.memoryFactStore.facts.first() })
    }

    @Test
    fun settingsListsEditsDeletesAndClearsMemoryWithoutDeletingChatHistory() {
        val messageStore = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 1L,
                    role = ChatRole.User,
                    content = "之前的聊天记录",
                    status = MessageStatus.Sent,
                    timestamp = 100L,
                ),
                ChatMessage(
                    id = 2L,
                    role = ChatRole.Mentor,
                    content = "导师的旧回复",
                    status = MessageStatus.Sent,
                    timestamp = 200L,
                ),
            ),
        )
        val memoryStore = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 1L,
                    category = MemoryCategory.ExamDate,
                    content = "2027 年 1 月 12 日期末考试",
                    createdAt = 10L,
                    updatedAt = 10L,
                ),
                MemoryFact(
                    id = 2L,
                    category = MemoryCategory.Weakness,
                    content = "条件概率",
                    createdAt = 20L,
                    updatedAt = 20L,
                ),
            ),
        )
        val testContainer = newContainer(
            messageStore = messageStore,
            memoryStore = memoryStore,
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.settingsMemoryRowTag(1L))
            .performScrollTo()
            .assertExists()
        waitForText("2027 年 1 月 12 日期末考试")
        waitForText("条件概率")

        // Invalid edit is rejected inside the dialog without persisting.
        composeRule.onNodeWithTag(MentorLoopTestTags.settingsMemoryEditTag(1L))
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_DIALOG)
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_CONTENT)
            .performTextReplacement("   ")
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_SAVE).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_ERROR)
        assertEquals(
            "2027 年 1 月 12 日期末考试",
            runBlocking { testContainer.memoryFactStore.loadAll().single { it.id == 1L }.content },
        )

        // Edit category and content, then save; store and UI reflect the edit.
        composeRule.onNodeWithTag(
            MentorLoopTestTags.settingsMemoryCategoryTag(MemoryCategory.Subject),
        ).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_CONTENT)
            .performTextReplacement("线性代数与概率论")
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_SAVE).performClick()
        waitForNoTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_DIALOG)
        waitForText("线性代数与概率论")
        val edited = runBlocking { testContainer.memoryFactStore.loadAll().single { it.id == 1L } }
        assertEquals(MemoryCategory.Subject, edited.category)
        assertEquals("线性代数与概率论", edited.content)
        assertEquals(10L, edited.createdAt)
        assertEquals(testContainer.clock.now().toEpochMilli(), edited.updatedAt)

        // Delete an individual fact.
        composeRule.onNodeWithTag(MentorLoopTestTags.settingsMemoryDeleteTag(2L))
            .performScrollTo()
            .performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { testContainer.memoryFactStore.loadAll().none { it.id == 2L } }
        }
        composeRule.waitUntil(5_000) {
            runCatching {
                composeRule.onAllNodesWithText("条件概率").fetchSemanticsNodes().isEmpty()
            }.getOrDefault(false)
        }
        assertEquals(1, runBlocking { testContainer.memoryFactStore.loadAll().size })

        // Clear all memory requires confirmation and leaves chat history intact.
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_CLEAR)
            .performScrollTo()
            .performClick()
        waitForText("清空全部记忆？")
        assertEquals(1, runBlocking { testContainer.memoryFactStore.loadAll().size })
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_CLEAR_CONFIRM).performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { testContainer.memoryFactStore.loadAll().isEmpty() }
        }
        waitForTag(MentorLoopTestTags.SETTINGS_MEMORY_EMPTY)
        val messagesAfterClear = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(2, messagesAfterClear.size)
        assertEquals(listOf("之前的聊天记录", "导师的旧回复"), messagesAfterClear.map { it.content })

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("之前的聊天记录")
        waitForText("导师的旧回复")
        assertEquals(2, runBlocking { testContainer.messageStore.messages.first().size })
    }

    @Test
    fun memoryAndChatHistoryPersistAcrossContainerRecreationAndClearedMemoryStaysCleared() {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedProfile = InMemoryMentorProfileStore()
        val sharedMessages = InMemoryMessageStore()
        val sharedSummary = InMemoryConversationSummaryStore()
        val sharedMemory = InMemoryMemoryFactStore()
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val sharedActions = InMemoryPendingActionStore()
        val sharedKeys = InMemoryApiKeyStore()

        fun buildContainer() = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            summaryStore = sharedSummary,
            memoryStore = sharedMemory,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            apiKeyStore = sharedKeys,
        )

        val first = buildContainer()
        configureMockProvider(first)
        first.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_persist",
                        name = MemoryTools.SAVE_MEMORY,
                        arguments = """{"facts":[{"category":"commitment","content":"每天至少完成一项数学待办"}]}""",
                    ),
                ),
            ),
        )
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }
        openChatAndWaitEmpty()
        sendMessage("我承诺每天至少完成一项数学待办")
        waitForMemory(first) { it.size == 1 }
        waitForActions(first) { it.size == 1 }
        waitForMessages(first) { it.size == 1 }
        takeRequestPayload(first)
        val savedFact = runBlocking { sharedMemory.facts.first().single() }
        val userMessage = runBlocking { sharedMessages.messages.first().single() }
        assertEquals(savedFact.sourceMessageId, userMessage.id)

        val second = buildContainer()
        configureMockProvider(second)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.settingsMemoryRowTag(savedFact.id))
            .performScrollTo()
            .assertExists()
        waitForText("每天至少完成一项数学待办")

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_CLEAR)
            .performScrollTo()
            .performClick()
        waitForText("清空全部记忆？")
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_CLEAR_CONFIRM).performClick()
        composeRule.waitUntil(5_000) {
            runBlocking { second.memoryFactStore.loadAll().isEmpty() }
        }
        waitForTag(MentorLoopTestTags.SETTINGS_MEMORY_EMPTY)
        assertEquals(1, runBlocking { sharedMessages.messages.first().size })
        assertEquals("我承诺每天至少完成一项数学待办", runBlocking { sharedMessages.messages.first().single().content })

        val third = buildContainer()
        configureMockProvider(third)
        composeRule.runOnUiThread {
            active = third
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { second.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_MEMORY_EMPTY)
            .performScrollTo()
            .assertExists()
        assertTrue(runBlocking { third.memoryFactStore.loadAll().isEmpty() })
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("我承诺每天至少完成一项数学待办")
        assertEquals(1, runBlocking { sharedMessages.messages.first().size })
    }

    @Test
    fun proactiveCheckinRefreshIncludesMemoryContext() = runBlocking {
        val today = LocalDate.of(2026, 12, 20)
        val seededCheckin = SupervisionCheckin(
            id = 1L,
            windowStart = LocalTime.of(7, 30),
            windowEnd = LocalTime.of(9, 30),
            scheduledTime = LocalTime.of(8, 10),
            intent = CheckinIntent.Plan,
            draft = "预先生成的草稿问候",
            status = CheckinStatus.Scheduled,
            createdAt = 100L,
            updatedAt = 100L,
        )
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(
                SupervisionPlan(
                    date = today,
                    generatedAt = 100L,
                    source = PlanSource.Fallback,
                    status = PlanStatus.Active,
                    checkins = listOf(seededCheckin),
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            ),
        )
        val memoryStore = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 1L,
                    category = MemoryCategory.Weakness,
                    content = "条件概率",
                    createdAt = 10L,
                    updatedAt = 10L,
                ),
            ),
        )
        val testContainer = newContainer(
            memoryStore = memoryStore,
            planStore = planStore,
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(sseTextResponse("早上先复习条件概率，再整理错题。"))

        val plan = testContainer.supervisionPlanStore.loadPlan(today)!!
        val checkinId = plan.checkins.single().id
        testContainer.supervisionEngine.onCheckinAlarm(checkinId.toString())

        val payload = takeRequestPayload(testContainer)
        val systemPrompt = systemPromptOf(payload)
        assertTrue(systemPrompt.contains("【长期记忆】"))
        assertTrue(systemPrompt.contains("薄弱点：条件概率"))
        assertTrue(systemPrompt.contains("【主动督导问候任务】"))
        val messages = testContainer.messageStore.messages.first()
        assertEquals(1, messages.size)
        assertTrue(messages.single().isProactive)
        assertEquals("早上先复习条件概率，再整理错题。", messages.single().content)
        assertEquals(1, testContainer.notifier.notifications.size)
    }

    companion object {
        private const val TEST_KEY = "test-memory-api-key-not-for-logs-0014"
        private val CLOCK_MILLIS = Instant.parse("2026-12-20T00:10:00Z").toEpochMilli()
    }
}
