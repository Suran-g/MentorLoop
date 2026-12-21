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
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import io.github.surang.mentorloop.domain.tools.MemoryTools
import io.github.surang.mentorloop.domain.tools.SupervisionPlanTools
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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ToolConfirmationSeamTest {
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
        pendingActionStore: InMemoryPendingActionStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        httpClient: OkHttpClient? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        goalStore = goalStore,
        todoStore = todoStore,
        pendingActionStore = pendingActionStore,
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

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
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

    private fun waitForMessages(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<ChatMessage>) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.messageStore.messages.first()) }
            }.getOrDefault(false)
        }
    }

    private fun waitForActions(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<PendingAction>) -> Boolean,
    ): List<PendingAction> {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer.pendingActionStore.actions.first()) }
            }.getOrDefault(false)
        }
        return runBlocking { testContainer.pendingActionStore.actions.first() }
    }

    private fun scrollToTag(tag: String) {
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST)
            .performScrollToNode(hasTestTag(tag))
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

    private fun assertToolDeclarations(payload: Map<*, *>) {
        val tools = payload["tools"] as List<*>
        val names = tools.map { tool ->
            val function = (tool as Map<*, *>)["function"] as Map<*, *>
            function["name"] as String
        }
        assertEquals(
            (
                GoalTodoTools.allNames +
                    SupervisionPlanTools.UPDATE_SUPERVISION_PLAN +
                    MemoryTools.SAVE_MEMORY
                ).toSet(),
            names.toSet(),
        )
        assertEquals(8, tools.size)
        tools.forEach { tool ->
            val map = tool as Map<*, *>
            assertEquals("function", map["type"])
            val function = map["function"] as Map<*, *>
            assertTrue((function["description"] as String).isNotBlank())
            val parameters = function["parameters"] as Map<*, *>
            assertEquals("object", parameters["type"])
            assertTrue((parameters["properties"] as Map<*, *>).isNotEmpty())
            assertTrue((parameters["required"] as List<*>).isNotEmpty())
        }
        val systemPrompt = systemPromptOf(payload)
        assertTrue(systemPrompt.contains("【工具使用】"))
        assertTrue(systemPrompt.contains("确认卡片"))
        assertTrue(systemPrompt.contains("真实存在的目标或待办 ID"))
        assertTrue(systemPrompt.contains("save_memory"))
    }

    private fun seededGoal(): Goal = Goal(
        id = 1,
        title = "线性代数",
        description = "旧描述",
        category = "数学",
        deadline = LocalDate.of(2027, 1, 10),
        priority = GoalPriority.Medium,
        status = GoalStatus.Active,
        createdAt = 100L,
        updatedAt = 100L,
    )

    private fun seededTodo(): Todo = Todo(
        id = 5,
        goalId = 1,
        title = "整理笔记",
        notes = "旧备注",
        dueAt = LocalDateTime.of(2026, 12, 21, 9, 0),
        recurrence = RecurrenceRule(RecurrenceType.None),
        estimatedMinutes = 20,
        status = TodoStatus.Open,
        createdAt = 200L,
        updatedAt = 200L,
    )

    private fun assertCardStatus(
        cardTag: String,
        statusLabel: String,
    ) {
        scrollToTag(cardTag)
        waitForText(statusLabel)
        composeRule.onNode(
            hasTestTag(cardTag) and hasAnyDescendant(hasText(statusLabel)),
        ).assertExists()
    }

    @Test
    fun createGoalProposalRequiresAcceptThenWritesAndOutcomeFeedsNextRequest() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_goal",
                        name = GoalTodoTools.CREATE_GOAL,
                        arguments = """{"title":"期末复习","description":"每天两小时","category":"数学","deadline":"2027-01-10","priority":"high"}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("帮我建一个期末复习目标")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        assertEquals(PendingActionStatus.Pending, pending.status)
        waitForMessages(testContainer) { it.size == 2 }
        waitForText("创建目标「期末复习」")
        waitForText("每天两小时")
        scrollToTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
            .assertIsDisplayed()
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).assertExists()
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmRejectTag(pending.id)).assertExists()

        // No silent write occurs while the proposal is pending.
        assertTrue(runBlocking { testContainer.goalStore.goals.first() }.isEmpty())
        assertTrue(runBlocking { testContainer.todoStore.todos.first() }.isEmpty())

        val firstPayload = takeRequestPayload(testContainer)
        assertToolDeclarations(firstPayload)
        val firstMessages = firstPayload["messages"] as List<*>
        assertEquals(2, firstMessages.size)
        assertEquals("帮我建一个期末复习目标", (firstMessages.last() as Map<*, *>)["content"])

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).performClick()

        val applied = waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }.single()
        assertNotNull(applied.resolvedAt)
        val goal = runBlocking { testContainer.goalStore.goals.first() }.single()
        assertEquals("期末复习", goal.title)
        assertEquals("每天两小时", goal.description)
        assertEquals("数学", goal.category)
        assertEquals(LocalDate.of(2027, 1, 10), goal.deadline)
        assertEquals(GoalPriority.High, goal.priority)
        assertEquals(GoalStatus.Active, goal.status)
        assertEquals(CLOCK_MILLIS, goal.createdAt)
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(pending.id), "已应用")
        waitForNoTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))

        val storedMessages = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(2, storedMessages.size)
        assertEquals(MessageKind.ConfirmationCard, storedMessages.last().kind)
        assertEquals(pending.id, storedMessages.last().pendingActionId)

        testContainer.server.enqueue(sseTextResponse("已经按你的确认保存。"))
        sendMessage("接下来做什么？")
        waitForText("已经按你的确认保存。")
        waitForMessages(testContainer) { it.size == 4 }

        val secondPayload = takeRequestPayload(testContainer)
        assertToolDeclarations(secondPayload)
        val secondSystemPrompt = systemPromptOf(secondPayload)
        assertTrue(secondSystemPrompt.contains("【最近工具操作】"))
        assertTrue(secondSystemPrompt.contains("已应用"))
        assertTrue(secondSystemPrompt.contains("创建目标「期末复习」"))
        assertTrue(secondSystemPrompt.contains("期末复习"))
        val secondMessages = secondPayload["messages"] as List<*>
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            secondMessages.map { (it as Map<*, *>)["role"] },
        )
        val cardContext = (secondMessages[2] as Map<*, *>)["content"] as String
        assertTrue(cardContext.contains("【工具操作记录】"))
        assertTrue(cardContext.contains("已应用"))
        assertTrue(cardContext.contains("创建目标「期末复习」"))
        assertTrue(
            secondMessages.drop(1).none {
                ((it as Map<*, *>)["content"] as String).contains("待确认操作")
            },
        )
    }

    @Test
    fun updateGoalProposalRejectLeavesDataUnchangedAndRecordsOutcome() {
        val goalStore = InMemoryGoalStore(listOf(seededGoal()))
        val todoStore = InMemoryTodoStore()
        val testContainer = newContainer(goalStore = goalStore, todoStore = todoStore)
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_update",
                        name = GoalTodoTools.UPDATE_GOAL,
                        arguments = """{"goalId":1,"title":"线性代数冲刺","priority":"high"}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("把线性代数目标改个名")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        waitForMessages(testContainer) { it.size == 2 }
        val cardTag = MentorLoopTestTags.chatConfirmCardTag(pending.id)
        scrollToTag(cardTag)
        waitForText("修改目标「线性代数」")
        waitForText("线性代数冲刺")
        waitForText("优先级")
        assertEquals(seededGoal(), runBlocking { goalStore.goals.first() }.single())
        assertNotNull(takeRequestPayload(testContainer))

        scrollToTag(MentorLoopTestTags.chatConfirmRejectTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmRejectTag(pending.id)).performClick()
        val rejected = waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Rejected
        }.single()
        assertNotNull(rejected.resolvedAt)
        assertEquals(seededGoal(), runBlocking { goalStore.goals.first() }.single())
        assertCardStatus(cardTag, "已拒绝")
        waitForNoTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))

        testContainer.server.enqueue(sseTextResponse("好的，那我先不改动。"))
        sendMessage("先不要改")
        waitForText("好的，那我先不改动。")
        waitForMessages(testContainer) { it.size == 4 }
        val secondSystemPrompt = systemPromptOf(takeRequestPayload(testContainer))
        assertTrue(secondSystemPrompt.contains("【最近工具操作】"))
        assertTrue(secondSystemPrompt.contains("已拒绝"))
        assertTrue(secondSystemPrompt.contains("修改目标「线性代数」"))
        assertTrue(secondSystemPrompt.contains("线性代数冲刺"))
        assertTrue(
            secondSystemPrompt.lines().any {
                it.startsWith("- 线性代数（") && it.contains("优先级：中")
            },
        )
        assertFalse(secondSystemPrompt.lines().any { it.startsWith("- 线性代数冲刺（") })
    }

    @Test
    fun archiveGoalProposalAppliesOnlyOnAcceptAndKeepsLinkedTodos() {
        val linkedTodo = Todo(id = 10, goalId = 1, title = "复习第一章", status = TodoStatus.Open)
        val testContainer = newContainer(
            goalStore = InMemoryGoalStore(listOf(seededGoal())),
            todoStore = InMemoryTodoStore(listOf(linkedTodo)),
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_archive",
                        name = GoalTodoTools.ARCHIVE_GOAL,
                        arguments = """{"goalId":1}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("先归档线性代数这个目标")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        waitForMessages(testContainer) { it.size == 2 }
        scrollToTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
        waitForText("归档目标「线性代数」")
        assertEquals(GoalStatus.Active, runBlocking { testContainer.goalStore.goals.first() }.single().status)
        assertNotNull(takeRequestPayload(testContainer))

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).performClick()
        waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }
        val archived = runBlocking { testContainer.goalStore.goals.first() }.single()
        assertEquals(GoalStatus.Archived, archived.status)
        assertEquals(CLOCK_MILLIS, archived.updatedAt)
        assertEquals(listOf(linkedTodo), runBlocking { testContainer.todoStore.todos.first() })
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(pending.id), "已应用")
    }

    @Test
    fun createTodoProposalAppliesLinkedFieldsOnlyOnAccept() {
        val testContainer = newContainer(
            goalStore = InMemoryGoalStore(listOf(seededGoal())),
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_create_todo",
                        name = GoalTodoTools.CREATE_TODO,
                        arguments = """{"goalId":1,"title":"背单词","notes":"每天 30 个","dueAt":"2026-12-20 20:00","recurrence":"daily","estimatedMinutes":25}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("帮我加一个每天背单词的待办")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        waitForMessages(testContainer) { it.size == 2 }
        scrollToTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
        waitForText("创建待办「背单词」")
        waitForText("每天 30 个")
        assertTrue(runBlocking { testContainer.todoStore.todos.first() }.isEmpty())
        assertNotNull(takeRequestPayload(testContainer))

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).performClick()
        waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }
        val todo = runBlocking { testContainer.todoStore.todos.first() }.single()
        assertEquals(1L, todo.goalId)
        assertEquals("背单词", todo.title)
        assertEquals("每天 30 个", todo.notes)
        assertEquals(LocalDateTime.of(2026, 12, 20, 20, 0), todo.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Daily), todo.recurrence)
        assertEquals(25, todo.estimatedMinutes)
        assertEquals(TodoStatus.Open, todo.status)
        assertEquals(CLOCK_MILLIS, todo.createdAt)
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(pending.id), "已应用")
    }

    @Test
    fun updateTodoProposalShowsDiffAndAppliesChangesOnAccept() {
        val testContainer = newContainer(
            goalStore = InMemoryGoalStore(listOf(seededGoal())),
            todoStore = InMemoryTodoStore(listOf(seededTodo())),
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_update_todo",
                        name = GoalTodoTools.UPDATE_TODO,
                        arguments = """{"todoId":5,"title":"整理错题","notes":"新备注","goalId":null,"dueAt":"2026-12-22 10:30","recurrence":"custom","customIntervalDays":3,"estimatedMinutes":45}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("把整理笔记改一下")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        waitForMessages(testContainer) { it.size == 2 }
        scrollToTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
        waitForText("修改待办「整理笔记」")
        waitForText("整理错题")
        waitForText("关联目标")
        assertEquals(listOf(seededTodo()), runBlocking { testContainer.todoStore.todos.first() })
        assertNotNull(takeRequestPayload(testContainer))

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).performClick()
        waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }
        val updated = runBlocking { testContainer.todoStore.todos.first() }.single()
        assertEquals("整理错题", updated.title)
        assertEquals("新备注", updated.notes)
        assertNull(updated.goalId)
        assertEquals(LocalDateTime.of(2026, 12, 22, 10, 30), updated.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Custom, 3), updated.recurrence)
        assertEquals(45, updated.estimatedMinutes)
        assertEquals(CLOCK_MILLIS, updated.updatedAt)
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(pending.id), "已应用")
    }

    @Test
    fun completeTodoProposalCompletesAndCreatesNextOccurrenceOnAccept() {
        val recurring = Todo(
            id = 7,
            title = "复习物理",
            dueAt = LocalDateTime.of(2026, 12, 20, 19, 0),
            recurrence = RecurrenceRule(RecurrenceType.Weekly),
            status = TodoStatus.Open,
            createdAt = 300L,
            updatedAt = 300L,
        )
        val testContainer = newContainer(
            todoStore = InMemoryTodoStore(listOf(recurring)),
        )
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_complete",
                        name = GoalTodoTools.COMPLETE_TODO,
                        arguments = """{"todoId":7}""",
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("今天的物理复习做完了")

        val pending = waitForActions(testContainer) { it.size == 1 }.single()
        waitForMessages(testContainer) { it.size == 2 }
        scrollToTag(MentorLoopTestTags.chatConfirmCardTag(pending.id))
        waitForText("完成待办「复习物理」")
        assertEquals(TodoStatus.Open, runBlocking { testContainer.todoStore.todos.first() }.single().status)
        assertEquals(1, runBlocking { testContainer.todoStore.todos.first() }.size)
        assertNotNull(takeRequestPayload(testContainer))

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(pending.id)).performClick()
        waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }
        val todos = runBlocking { testContainer.todoStore.todos.first() }
        assertEquals(2, todos.size)
        val completed = todos.first { it.id == 7L }
        assertEquals(TodoStatus.Completed, completed.status)
        assertEquals(CLOCK_MILLIS, completed.completedAt)
        val next = todos.first { it.id != 7L }
        assertEquals(TodoStatus.Open, next.status)
        assertEquals(LocalDateTime.of(2026, 12, 27, 19, 0), next.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Weekly), next.recurrence)
        assertNull(completed.goalId)
        assertNull(next.goalId)
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(pending.id), "已应用")
    }

    @Test
    fun invalidArgumentsAndNonexistentIdsBecomeFailedCardsWithoutWrites() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_bad_goal",
                        name = GoalTodoTools.CREATE_GOAL,
                        arguments = """{"title":"   "}""",
                        index = 0,
                    ),
                    ToolCallSpec(
                        id = "call_missing_goal",
                        name = GoalTodoTools.UPDATE_GOAL,
                        arguments = """{"goalId":999,"title":"x"}""",
                        index = 1,
                    ),
                    ToolCallSpec(
                        id = "call_missing_todo",
                        name = GoalTodoTools.COMPLETE_TODO,
                        arguments = """{"todoId":777}""",
                        index = 2,
                    ),
                    ToolCallSpec(
                        id = "call_bad_json",
                        name = GoalTodoTools.CREATE_TODO,
                        arguments = "{not json",
                        index = 3,
                    ),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        openChatAndWaitEmpty()
        sendMessage("试试这些修改")

        val failedActions = waitForActions(testContainer) { it.size == 4 }
        assertTrue(failedActions.all { it.status == PendingActionStatus.Failed })
        assertTrue(failedActions.all { !it.errorDetail.isNullOrBlank() })
        assertTrue(failedActions.any { it.errorDetail!!.contains("不能为空") })
        assertTrue(failedActions.any { it.errorDetail!!.contains("找不到 ID 为 999 的目标") })
        assertTrue(failedActions.any { it.errorDetail!!.contains("找不到 ID 为 777 的待办") })
        assertTrue(failedActions.any { it.errorDetail!!.contains("JSON") })
        assertTrue(runBlocking { testContainer.goalStore.goals.first() }.isEmpty())
        assertTrue(runBlocking { testContainer.todoStore.todos.first() }.isEmpty())
        waitForMessages(testContainer) { it.size == 5 }
        assertTrue(
            runBlocking { testContainer.messageStore.messages.first() }
                .drop(1)
                .all { it.kind == MessageKind.ConfirmationCard },
        )
        assertToolDeclarations(takeRequestPayload(testContainer))

        failedActions.forEach { action ->
            val cardTag = MentorLoopTestTags.chatConfirmCardTag(action.id)
            scrollToTag(cardTag)
            waitForText(action.errorDetail!!)
            composeRule.onNode(
                hasTestTag(cardTag) and hasAnyDescendant(hasText("失败")),
            ).assertExists()
            composeRule.onNode(
                hasTestTag(cardTag) and hasAnyDescendant(hasText(action.errorDetail!!)),
            ).assertExists()
            composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(action.id))
                .assertDoesNotExist()
            composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmRejectTag(action.id))
                .assertDoesNotExist()
        }

        testContainer.server.enqueue(sseTextResponse("参数有问题，我没有改动任何数据。"))
        sendMessage("刚才怎么了")
        waitForText("参数有问题，我没有改动任何数据。")
        waitForMessages(testContainer) { it.size == 7 }
        val secondSystemPrompt = systemPromptOf(takeRequestPayload(testContainer))
        assertTrue(secondSystemPrompt.contains("【最近工具操作】"))
        assertTrue(secondSystemPrompt.contains("[失败]"))
        assertTrue(secondSystemPrompt.contains("参数不是有效的 JSON"))
        assertTrue(runBlocking { testContainer.goalStore.goals.first() }.isEmpty())
        assertTrue(runBlocking { testContainer.todoStore.todos.first() }.isEmpty())
    }

    @Test
    fun pendingConfirmationsSurviveRestartAndCanBeAcceptedOrRejectedLater() {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedProfile = InMemoryMentorProfileStore(
            MentorPresets.gentleSenior().copy(name = "重启导师"),
        )
        val sharedMessages = InMemoryMessageStore()
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val sharedActions = InMemoryPendingActionStore()
        val sharedKeys = InMemoryApiKeyStore(TEST_KEY)

        val first = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            apiKeyStore = sharedKeys,
        )
        configureMockProvider(first)
        first.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_a",
                        name = GoalTodoTools.CREATE_GOAL,
                        arguments = """{"title":"目标A"}""",
                        index = 0,
                    ),
                    ToolCallSpec(
                        id = "call_b",
                        name = GoalTodoTools.CREATE_GOAL,
                        arguments = """{"title":"目标B"}""",
                        index = 1,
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
        sendMessage("帮我建两个目标")

        val pendingActions = waitForActions(first) { actions ->
            actions.size == 2 && actions.all { it.status == PendingActionStatus.Pending }
        }
        waitForMessages(first) { it.size == 3 }
        val actionA = pendingActions.first { it.title.contains("目标A") }
        val actionB = pendingActions.first { it.title.contains("目标B") }
        assertTrue(runBlocking { sharedGoals.goals.first() }.isEmpty())
        assertNotNull(takeRequestPayload(first))

        val second = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            apiKeyStore = sharedKeys,
        )
        configureMockProvider(second)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("创建目标「目标A」")
        waitForText("创建目标「目标B」")
        val restoredPending = runBlocking { sharedActions.actions.first() }
        assertEquals(2, restoredPending.size)
        assertTrue(restoredPending.all { it.status == PendingActionStatus.Pending })
        assertTrue(
            runBlocking { sharedMessages.messages.first() }
                .count { it.kind == MessageKind.ConfirmationCard } == 2,
        )
        assertTrue(runBlocking { sharedGoals.goals.first() }.isEmpty())
        assertNull(actionA.resolvedAt)
        assertNull(actionB.resolvedAt)

        scrollToTag(MentorLoopTestTags.chatConfirmAcceptTag(actionA.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(actionA.id)).performClick()
        waitForActions(second) { actions ->
            actions.first { it.id == actionA.id }.status == PendingActionStatus.Applied
        }
        scrollToTag(MentorLoopTestTags.chatConfirmRejectTag(actionB.id))
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmRejectTag(actionB.id)).performClick()
        val resolved = waitForActions(second) { actions ->
            actions.first { it.id == actionA.id }.status == PendingActionStatus.Applied &&
                actions.first { it.id == actionB.id }.status == PendingActionStatus.Rejected
        }
        assertEquals(PendingActionStatus.Applied, resolved.first { it.id == actionA.id }.status)
        assertEquals(PendingActionStatus.Rejected, resolved.first { it.id == actionB.id }.status)
        val goals = runBlocking { sharedGoals.goals.first() }
        assertEquals(1, goals.size)
        assertEquals("目标A", goals.single().title)

        // No second apply is possible from the resolved card.
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(actionA.id), "已应用")
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmAcceptTag(actionA.id))
            .assertDoesNotExist()
        assertCardStatus(MentorLoopTestTags.chatConfirmCardTag(actionB.id), "已拒绝")
        composeRule.onNodeWithTag(MentorLoopTestTags.chatConfirmRejectTag(actionB.id))
            .assertDoesNotExist()
        assertEquals(1, runBlocking { sharedGoals.goals.first() }.size)
        assertEquals("目标A", runBlocking { sharedGoals.goals.first() }.single().title)
    }

    companion object {
        private const val TEST_KEY = "test-tools-api-key-not-for-logs-0008"
        private val CLOCK_MILLIS = Instant.parse("2026-12-20T00:10:00Z").toEpochMilli()
    }
}
