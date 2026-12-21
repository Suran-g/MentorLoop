package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.FallbackPlanFactory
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PlanAdjustmentSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val containers = mutableListOf<TestAppContainer>()
    private val today = LocalDate.of(2026, 12, 20)

    @After
    fun tearDown() {
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        messageStore: InMemoryMessageStore? = null,
        goalStore: InMemoryGoalStore? = null,
        todoStore: InMemoryTodoStore? = null,
        pendingActionStore: InMemoryPendingActionStore? = null,
        planStore: InMemorySupervisionPlanStore? = null,
        scheduleStore: InMemorySupervisionScheduleStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        httpClient: OkHttpClient? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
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

    private fun waitForNoText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isEmpty()
            }.getOrDefault(true)
        }
    }

    private fun waitForPlan(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (io.github.surang.mentorloop.domain.model.SupervisionPlan?) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking {
                    predicate(testContainer.supervisionPlanStore.loadPlan(testContainer.clock.localDate()))
                }
            }.getOrDefault(false)
        }
    }

    private fun waitForMessages(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (List<io.github.surang.mentorloop.domain.model.ChatMessage>) -> Boolean,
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

    private fun sendMessage(text: String) {
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_INPUT)
            .performTextReplacement(text)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_SEND).performClick()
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

    private fun toolCallSse(calls: List<ToolCallSpec>): MockResponse {
        val body = StringBuilder()
        calls.forEach { call ->
            val fragments = call.arguments.chunked(11)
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
                            "finish_reason" to "tool_calls",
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

    private fun openChatAndWaitEmpty() {
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_EMPTY_STATE)
    }

    private fun seedFallbackPlan(nowMillis: Long = 1_000L) = FallbackPlanFactory.create(
        targetDate = today,
        schedule = SupervisionSchedule(),
        nowMillis = nowMillis,
    )

    @Test
    fun validAdjustmentAutoAppliesUpdatesTodayShowsUndoCardAndFeedsNextRequest() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForPlan(testContainer) { plan ->
            plan?.checkins?.size == 2 && plan.checkins.all {
                it.status == CheckinStatus.Scheduled && it.scheduledTime != null
            }
        }
        val originalPlan = runBlocking { testContainer.supervisionPlanStore.loadPlan(today) }!!
        val originalAlarms = testContainer.reminderScheduler.scheduled.toList()
        val morning = originalPlan.checkins.first { it.intent == CheckinIntent.Plan }
        val toolArgs =
            """{"changes":[{"checkinId":${morning.id},"windowStart":"08:30","windowEnd":"09:00","intent":"progress","draft":"新的早间问候草稿"}]}"""
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_plan_adjust",
                        name = SupervisionPlanTools.UPDATE_SUPERVISION_PLAN,
                        arguments = toolArgs,
                    ),
                ),
            ),
        )

        openChatAndWaitEmpty()
        sendMessage("我九点要出门，帮我把早上的问候调一下")

        val applied = waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }.single()
        waitForMessages(testContainer) { it.size == 2 }
        val storedMessages = runBlocking { testContainer.messageStore.messages.first() }
        assertEquals(MessageKind.PlanUpdateCard, storedMessages.last().kind)
        assertEquals(applied.id, storedMessages.last().pendingActionId)

        val updatedPlan = runBlocking { testContainer.supervisionPlanStore.loadPlan(today) }!!
        val updatedMorning = updatedPlan.checkins.first { it.id == morning.id }
        assertEquals(LocalTime.of(8, 30), updatedMorning.windowStart)
        assertEquals(LocalTime.of(9, 0), updatedMorning.windowEnd)
        assertEquals(CheckinIntent.Progress, updatedMorning.intent)
        assertEquals("新的早间问候草稿", updatedMorning.draft)
        assertNotNull(updatedMorning.scheduledTime)
        assertFalse(updatedMorning.scheduledTime!!.isBefore(LocalTime.of(8, 30)))
        assertTrue(updatedMorning.scheduledTime!!.isBefore(LocalTime.of(9, 0)))
        assertEquals(
            originalPlan.checkins.first { it.id != morning.id },
            updatedPlan.checkins.first { it.id != morning.id },
        )
        val expectedAlarm = Instant.parse("2026-12-20T00:30:00Z")
        assertTrue(
            testContainer.reminderScheduler.scheduled.any {
                it.checkinId == morning.id.toString() && it.triggerAt == expectedAlarm
            },
        )

        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD).assertExists()
        waitForText("督导计划已更新")
        waitForText("调整今日督导计划")
        waitForText("新的早间问候草稿")
        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO).assertExists()

        val firstPayload = takeRequestPayload(testContainer)
        val toolNames = (firstPayload["tools"] as List<*>).map {
            ((it as Map<*, *>)["function"] as Map<*, *>)["name"] as String
        }
        assertTrue(toolNames.contains(SupervisionPlanTools.UPDATE_SUPERVISION_PLAN))
        val firstSystemPrompt = systemPromptOf(firstPayload)
        assertTrue(firstSystemPrompt.contains("【今日督导计划】"))
        assertTrue(firstSystemPrompt.contains("问候 #${morning.id}"))
        assertTrue(firstSystemPrompt.contains("07:30–09:30"))

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("08:30 – 09:00")
        waitForText("新的早间问候草稿")
        waitForText("进度")

        testContainer.server.enqueue(sseTextResponse("好的，已经按新的时间调整。"))
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
        sendMessage("刚才改了什么？")
        waitForMessages(testContainer) { it.size == 4 }
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST)
            .performScrollToNode(hasText("好的，已经按新的时间调整。", substring = true))
        waitForText("好的，已经按新的时间调整。")
        val secondPayload = takeRequestPayload(testContainer)
        val secondSystemPrompt = systemPromptOf(secondPayload)
        assertTrue(secondSystemPrompt.contains("【最近工具操作】"))
        assertTrue(secondSystemPrompt.contains("[已应用]"))
        assertTrue(secondSystemPrompt.contains("调整今日督导计划"))
        assertTrue(secondSystemPrompt.contains("【今日督导计划】"))
        assertTrue(secondSystemPrompt.contains("08:30–09:00"))
        assertTrue(secondSystemPrompt.contains("新的早间问候草稿"))
        assertTrue(secondSystemPrompt.contains("意图：进度"))
        val secondMessages = secondPayload["messages"] as List<*>
        assertEquals(
            listOf("system", "user", "assistant", "user"),
            secondMessages.map { (it as Map<*, *>)["role"] },
        )
        val cardContext = (secondMessages[2] as Map<*, *>)["content"] as String
        assertTrue(cardContext.contains("【督导计划调整记录】"))
        assertTrue(cardContext.contains("已应用"))
        assertTrue(cardContext.contains("新的早间问候草稿"))

        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO).performClick()
        waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Undone
        }
        waitForText("已撤销")
        waitForNoTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO)
        val expectedAlarms = originalAlarms.map { it.checkinId to it.triggerAt }.toSet()
        composeRule.waitUntil(10_000) {
            runCatching {
                runBlocking { testContainer.supervisionPlanStore.loadPlan(today) } == originalPlan &&
                    testContainer.reminderScheduler.scheduled
                        .map { it.checkinId to it.triggerAt }.toSet() == expectedAlarms
            }.getOrDefault(false)
        }
        assertEquals(originalPlan, runBlocking { testContainer.supervisionPlanStore.loadPlan(today) })
        assertEquals(
            expectedAlarms,
            testContainer.reminderScheduler.scheduled.map { it.checkinId to it.triggerAt }.toSet(),
        )

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("07:30 – 09:30")
        waitForText(morning.draft)
        waitForNoText("新的早间问候草稿")
    }

    @Test
    fun outOfBoundsAdjustmentIsRejectedWithExplanationNoDataChangeAndRecordedOutcome() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForPlan(testContainer) { plan ->
            plan?.checkins?.size == 2 && plan.checkins.all {
                it.status == CheckinStatus.Scheduled && it.scheduledTime != null
            }
        }
        val beforePlan = runBlocking { testContainer.supervisionPlanStore.loadPlan(today) }!!
        val beforeAlarms = testContainer.reminderScheduler.scheduled.toList()
        val target = beforePlan.checkins.first()
        val toolArgs =
            """{"changes":[{"checkinId":${target.id},"windowStart":"10:00","windowEnd":"11:00"}]}"""
        testContainer.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_bad_plan",
                        name = SupervisionPlanTools.UPDATE_SUPERVISION_PLAN,
                        arguments = toolArgs,
                    ),
                ),
            ),
        )

        openChatAndWaitEmpty()
        sendMessage("把早上的问候挪到十点")

        val failed = waitForActions(testContainer) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Failed
        }.single()
        assertTrue(failed.errorDetail!!.contains("允许时段"))
        waitForMessages(testContainer) { it.size == 2 }
        val cardMessage = runBlocking { testContainer.messageStore.messages.first() }.last()
        assertEquals(MessageKind.PlanUpdateCard, cardMessage.kind)
        assertEquals(failed.id, cardMessage.pendingActionId)
        assertEquals(beforePlan, runBlocking { testContainer.supervisionPlanStore.loadPlan(today) })
        assertEquals(beforeAlarms, testContainer.reminderScheduler.scheduled)

        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD)
        waitForText("督导计划未调整")
        waitForText("未应用")
        waitForText("允许时段")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD).assertExists()
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO).assertDoesNotExist()
        takeRequestPayload(testContainer)

        testContainer.server.enqueue(sseTextResponse("十点不在允许时段内，我没有修改计划。"))
        sendMessage("为什么没改成？")
        waitForMessages(testContainer) { it.size == 4 }
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_LIST)
            .performScrollToNode(hasText("十点不在允许时段内，我没有修改计划。", substring = true))
        waitForText("十点不在允许时段内，我没有修改计划。")
        val secondPayload = takeRequestPayload(testContainer)
        val secondSystemPrompt = systemPromptOf(secondPayload)
        assertTrue(secondSystemPrompt.contains("【最近工具操作】"))
        assertTrue(secondSystemPrompt.contains("[失败]"))
        assertTrue(secondSystemPrompt.contains("无法调整今日督导计划"))
        assertTrue(secondSystemPrompt.contains("允许时段"))
        val secondMessages = secondPayload["messages"] as List<*>
        val cardContext = (secondMessages[2] as Map<*, *>)["content"] as String
        assertTrue(cardContext.contains("【督导计划调整记录】"))
        assertTrue(cardContext.contains("失败"))
        assertTrue(cardContext.contains("允许时段"))
        assertEquals(beforePlan, runBlocking { testContainer.supervisionPlanStore.loadPlan(today) })
    }

    @Test
    fun adjustmentAndUndoStatePersistAcrossContainerRecreation() {
        val sharedSettings = InMemoryProviderSettingsStore()
        val sharedProfile = InMemoryMentorProfileStore()
        val sharedMessages = InMemoryMessageStore()
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val sharedActions = InMemoryPendingActionStore()
        val sharedPlans = InMemorySupervisionPlanStore(initialPlans = listOf(seedFallbackPlan()))
        val sharedSchedule = InMemorySupervisionScheduleStore()
        val sharedKeys = InMemoryApiKeyStore()
        val httpClient = OpenAiCompatibleGateway.defaultHttpClient()

        val first = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            planStore = sharedPlans,
            scheduleStore = sharedSchedule,
            apiKeyStore = sharedKeys,
            httpClient = httpClient,
        )
        configureMockProvider(first)
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForPlan(first) { plan ->
            plan?.checkins?.size == 2 && plan.checkins.all {
                it.status == CheckinStatus.Scheduled && it.scheduledTime != null
            }
        }
        val originalPlan = runBlocking { sharedPlans.loadPlan(today) }!!
        val morning = originalPlan.checkins.first()
        val toolArgs =
            """{"changes":[{"checkinId":${morning.id},"windowStart":"08:30","windowEnd":"09:00","intent":"progress","draft":"重启后仍可见的草稿"}]}"""
        first.server.enqueue(
            toolCallSse(
                listOf(
                    ToolCallSpec(
                        id = "call_plan_restart",
                        name = SupervisionPlanTools.UPDATE_SUPERVISION_PLAN,
                        arguments = toolArgs,
                    ),
                ),
            ),
        )

        openChatAndWaitEmpty()
        sendMessage("帮我调整早上的问候")
        val applied = waitForActions(first) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Applied
        }.single()
        waitForMessages(first) { it.size == 2 }
        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD)
        waitForText("督导计划已更新")
        takeRequestPayload(first)
        val updatedPlan = runBlocking { sharedPlans.loadPlan(today) }!!

        val second = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            planStore = sharedPlans,
            scheduleStore = sharedSchedule,
            apiKeyStore = sharedKeys,
            httpClient = httpClient,
        )
        configureMockProvider(second)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD)
        waitForText("督导计划已更新")
        waitForText("重启后仍可见的草稿")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD).assertExists()
        assertEquals(updatedPlan, runBlocking { sharedPlans.loadPlan(today) })
        assertEquals(applied, runBlocking { sharedActions.load(applied.id) })

        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO).performClick()
        waitForActions(second) { actions ->
            actions.singleOrNull()?.status == PendingActionStatus.Undone
        }
        waitForText("已撤销")
        waitForNoTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO)
        assertEquals(originalPlan, runBlocking { sharedPlans.loadPlan(today) })

        val third = newContainer(
            settingsStore = sharedSettings,
            profileStore = sharedProfile,
            messageStore = sharedMessages,
            goalStore = sharedGoals,
            todoStore = sharedTodos,
            pendingActionStore = sharedActions,
            planStore = sharedPlans,
            scheduleStore = sharedSchedule,
            apiKeyStore = sharedKeys,
            httpClient = httpClient,
        )
        configureMockProvider(third)
        composeRule.runOnUiThread {
            active = third
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { second.shutdown() }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
        scrollToTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD)
        waitForText("已撤销")
        waitForText("已恢复调整前的督导计划与排程")
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO).assertDoesNotExist()
        assertEquals(originalPlan, runBlocking { sharedPlans.loadPlan(today) })
        assertEquals(
            PendingActionStatus.Undone,
            runBlocking { sharedActions.load(applied.id) }!!.status,
        )
    }

    companion object {
        private const val TEST_KEY = "test-plan-adjustment-key-not-for-logs-0011"
    }
}
