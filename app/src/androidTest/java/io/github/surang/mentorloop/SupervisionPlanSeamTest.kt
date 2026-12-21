package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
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
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SupervisionPlanSeamTest {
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
        messageStore: InMemoryMessageStore? = null,
        goalStore: InMemoryGoalStore? = null,
        todoStore: InMemoryTodoStore? = null,
        pendingActionStore: InMemoryPendingActionStore? = null,
        planStore: SupervisionPlanStore? = null,
        scheduleStore: SupervisionScheduleStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        httpClient: OkHttpClient? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        goalStore = goalStore,
        todoStore = todoStore,
        pendingActionStore = pendingActionStore,
        // Default to an empty plan store here so every test exercises real first-open generation.
        planStore = planStore ?: InMemorySupervisionPlanStore(),
        scheduleStore = scheduleStore ?: InMemorySupervisionScheduleStore(),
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

    private fun checkinJson(
        start: String,
        end: String,
        intent: String,
        draft: String,
    ): String = """{"windowStart":"$start","windowEnd":"$end","intent":"$intent","draft":${MiniJson.quote(draft)}}"""

    private fun planJson(vararg checkins: String): String =
        """{"checkins":[${checkins.joinToString(",")}]}"""

    private fun ssePlanResponse(content: String): MockResponse {
        val body = buildString {
            append("data: {\"choices\":[{\"delta\":{\"content\":")
            append(MiniJson.quote(content))
            append("}}]}\n\n")
            append("data: [DONE]\n\n")
        }
        return MockResponse()
            .setResponseCode(200)
            .setHeader("Content-Type", "text/event-stream")
            .setBody(body)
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

    private fun waitForPlan(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: (SupervisionPlan?) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking {
                    predicate(testContainer.supervisionPlanStore.loadPlan(testContainer.clock.localDate()))
                }
            }.getOrDefault(false)
        }
    }

    private fun waitForChatScreen() {
        waitForTag(MentorLoopTestTags.CHAT_SCREEN)
    }

    private fun replaceField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .performTextReplacement(value)
    }

    private fun scrollClick(tag: String) {
        composeRule.onNodeWithTag(tag)
            .performScrollTo()
            .performClick()
    }

    private fun assertTextExists(text: String, substring: Boolean = false) {
        val nodes = composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes()
        assertTrue("Expected text containing '$text' to exist", nodes.isNotEmpty())
    }

    private fun storedPlan(testContainer: TestAppContainer): SupervisionPlan =
        runBlocking { testContainer.supervisionPlanStore.loadPlan(testContainer.clock.localDate()) }
            ?: error("No persisted plan for today")

    @Test
    fun aiPlanGenerationUsesPersonaGoalTodoContextAndRendersRealPlanCard() {
        val profileStore = InMemoryMentorProfileStore(
            MentorPresets.gentleSenior().copy(
                name = "林学长",
                speakingStyle = "先鼓励，再给下一步",
            ),
        )
        val goalStore = InMemoryGoalStore(
            listOf(
                Goal(
                    id = 1,
                    title = "概率论冲刺",
                    deadline = LocalDate.of(2027, 1, 10),
                    priority = GoalPriority.High,
                    status = GoalStatus.Active,
                ),
            ),
        )
        val todoStore = InMemoryTodoStore(
            listOf(
                Todo(
                    id = 1,
                    goalId = 1,
                    title = "复习条件概率",
                    dueAt = LocalDateTime.of(2026, 12, 20, 18, 0),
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
        testContainer.server.enqueue(
            ssePlanResponse(
                planJson(
                    checkinJson("07:45", "08:45", "plan", "早上先复习条件概率，完成一套例题。"),
                    checkinJson("20:45", "21:45", "review", "晚上回顾概率论冲刺的错题。"),
                ),
            ).setHeadersDelay(300, TimeUnit.MILLISECONDS),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_LOADING)
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("早上先复习条件概率")
        assertTextExists("AI 生成")
        assertTextExists("07:45 – 08:45")
        assertTextExists("20:45 – 21:45")
        assertTextExists("计划")
        assertTextExists("回顾")
        assertTextExists("已排程")
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE).assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_REGENERATE).assertExists()

        val request = testContainer.server.takeRequest(3, TimeUnit.SECONDS)
        assertNotNull(request)
        assertEquals("/chat/completions", request!!.path)
        assertEquals("Bearer $TEST_KEY", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"stream\":true"))
        assertTrue(body.contains("\"thinking\":{\"type\":\"enabled\"}"))
        assertTrue(body.contains("林学长"))
        assertTrue(body.contains("先鼓励，再给下一步"))
        assertTrue(body.contains("概率论冲刺"))
        assertTrue(body.contains("复习条件概率"))
        assertTrue(body.contains("2026-12-20"))
        assertTrue(body.contains("07:30–09:30"))
        assertTrue(body.contains("20:30–22:30"))

        waitForPlan(testContainer) { it?.source == PlanSource.Ai }
        val persisted = storedPlan(testContainer)
        assertEquals(LocalDate.of(2026, 12, 20), persisted.date)
        assertEquals(PlanSource.Ai, persisted.source)
        assertEquals(2, persisted.checkins.size)
        assertEquals(LocalTime.of(7, 45), persisted.checkins[0].windowStart)
        assertEquals(LocalTime.of(8, 45), persisted.checkins[0].windowEnd)
        assertEquals(CheckinIntent.Plan, persisted.checkins[0].intent)
        assertEquals(LocalTime.of(20, 45), persisted.checkins[1].windowStart)
        assertEquals(CheckinIntent.Review, persisted.checkins[1].intent)
        assertTrue(
            persisted.checkins.all {
                it.status == io.github.surang.mentorloop.domain.model.CheckinStatus.Scheduled &&
                    it.scheduledTime != null &&
                    !it.scheduledTime!!.isBefore(it.windowStart) &&
                    it.scheduledTime!!.isBefore(it.windowEnd)
            },
        )
    }

    @Test
    fun firstOpenWithoutApiKeyGeneratesAndPersistsFallbackPlan() {
        val testContainer = newContainer()
        val today = testContainer.clock.localDate()

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("基础方案")
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE).assertExists()
        assertTextExists("07:30 – 09:30")
        assertTextExists("20:30 – 22:30")
        assertTextExists("计划")
        assertTextExists("回顾")
        assertTextExists("已排程")
        assertTextExists("先花 10 分钟", substring = true)

        waitForPlan(testContainer) { it?.source == PlanSource.Fallback }
        val persisted = storedPlan(testContainer)
        assertEquals(today, persisted.date)
        assertEquals(PlanSource.Fallback, persisted.source)
        assertEquals(2, persisted.checkins.size)
        assertEquals(listOf(CheckinIntent.Plan, CheckinIntent.Review), persisted.checkins.map { it.intent })
        assertEquals(0, testContainer.server.requestCount)
    }

    @Test
    fun aiFailureFallsBackToTemplatePlan() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":{"message":"provider unavailable"}}"""),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("基础方案")
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE).assertExists()
        waitForPlan(testContainer) { it?.source == PlanSource.Fallback }
        assertEquals(1, testContainer.server.requestCount)
    }

    @Test
    fun offlineSkipsProviderAndGeneratesFallbackPlan() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.networkMonitor.online.value = false

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("基础方案")
        waitForPlan(testContainer) { it?.source == PlanSource.Fallback }
        assertEquals(0, testContainer.server.requestCount)
    }

    @Test
    fun invalidAiResponseFallsBackToTemplatePlan() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            ssePlanResponse(
                planJson(
                    checkinJson("23:10", "23:40", "plan", "安静时段内的无效窗口"),
                    checkinJson("20:30", "21:30", "review", "晚上回顾"),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("基础方案")
        composeRule.onNodeWithTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE).assertExists()
        waitForPlan(testContainer) { it?.source == PlanSource.Fallback }
        assertEquals(1, testContainer.server.requestCount)
        assertFalse(storedPlan(testContainer).checkins.any { it.windowStart == LocalTime.of(23, 10) })
    }

    @Test
    fun manualRetryRegeneratesFallbackPlanWithAiAndReplacesWithoutDuplicates() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(MockResponse().setResponseCode(503))
        val today = testContainer.clock.localDate()

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("基础方案")
        waitForPlan(testContainer) { it?.source == PlanSource.Fallback }
        assertEquals(1, testContainer.server.requestCount)

        testContainer.server.enqueue(
            ssePlanResponse(
                planJson(
                    checkinJson("07:40", "08:40", "plan", "重试后的早间计划"),
                    checkinJson("20:40", "21:40", "review", "重试后的晚间回顾"),
                ),
            ),
        )
        scrollClick(MentorLoopTestTags.TODAY_PLAN_REGENERATE)

        waitForText("重试后的早间计划")
        waitForPlan(testContainer) { it?.source == PlanSource.Ai }
        assertTextExists("AI 生成")
        assertTextExists("07:40 – 08:40")
        assertTextExists("20:40 – 21:40")
        waitForNoTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE)
        val allPlans = runBlocking { testContainer.supervisionPlanStore.plans.first() }
        assertEquals(1, allPlans.size)
        assertEquals(today, allPlans.single().date)
        assertEquals(PlanSource.Ai, allPlans.single().source)
        assertEquals(2, testContainer.server.requestCount)
    }

    @Test
    fun returningToTodayReusesPersistedPlanAndPreventsDuplicateGeneration() {
        val testContainer = newContainer()
        configureMockProvider(testContainer)
        testContainer.server.enqueue(
            ssePlanResponse(
                planJson(
                    checkinJson("07:45", "08:45", "plan", "只生成一次的计划"),
                    checkinJson("20:45", "21:45", "review", "晚上的回顾"),
                ),
            ),
        )

        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("只生成一次的计划")
        waitForPlan(testContainer) { it?.source == PlanSource.Ai }
        assertEquals(1, testContainer.server.requestCount)

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForChatScreen()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_SCREEN)
        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("只生成一次的计划")
        composeRule.waitForIdle()

        assertEquals(1, testContainer.server.requestCount)
        val allPlans = runBlocking { testContainer.supervisionPlanStore.plans.first() }
        assertEquals(1, allPlans.size)
    }

    @Test
    fun manualEditValidationAndPersistedEditsSurviveContainerRecreation() {
        val sharedPlans = InMemorySupervisionPlanStore()
        val first = newContainer(planStore = sharedPlans)
        val today = first.clock.localDate()
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForPlan(first) { it?.source == PlanSource.Fallback }
        val initialPlan = storedPlan(first)
        val firstCheckinId = initialPlan.checkins.first().id

        composeRule.onNodeWithTag(MentorLoopTestTags.todayPlanEditTag(0))
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.PLAN_EDIT_DIALOG)

        // Overlapping another check-in is rejected.
        replaceField(MentorLoopTestTags.PLAN_EDIT_START, "20:45")
        replaceField(MentorLoopTestTags.PLAN_EDIT_END, "21:15")
        scrollClick(MentorLoopTestTags.PLAN_EDIT_SAVE)
        waitForText("时间窗口不能与其他问候重叠")
        composeRule.onNodeWithTag(MentorLoopTestTags.PLAN_EDIT_DIALOG).assertExists()
        assertEquals(initialPlan, storedPlan(first))

        // Shorter than 10 minutes is rejected.
        replaceField(MentorLoopTestTags.PLAN_EDIT_START, "07:30")
        replaceField(MentorLoopTestTags.PLAN_EDIT_END, "07:35")
        scrollClick(MentorLoopTestTags.PLAN_EDIT_SAVE)
        waitForText("至少需要 10 分钟")
        assertEquals(initialPlan, storedPlan(first))

        // Inside quiet hours is rejected.
        replaceField(MentorLoopTestTags.PLAN_EDIT_START, "23:10")
        replaceField(MentorLoopTestTags.PLAN_EDIT_END, "23:50")
        scrollClick(MentorLoopTestTags.PLAN_EDIT_SAVE)
        waitForText("安静时段")
        assertEquals(initialPlan, storedPlan(first))

        // A valid window + intent edit is saved.
        replaceField(MentorLoopTestTags.PLAN_EDIT_START, "08:00")
        replaceField(MentorLoopTestTags.PLAN_EDIT_END, "09:00")
        composeRule.onNodeWithTag(MentorLoopTestTags.planEditIntentTag(CheckinIntent.Progress))
            .performClick()
        scrollClick(MentorLoopTestTags.PLAN_EDIT_SAVE)
        waitForNoTag(MentorLoopTestTags.PLAN_EDIT_DIALOG)
        waitForPlan(first) { plan ->
            plan?.checkins?.firstOrNull { it.id == firstCheckinId }?.let { checkin ->
                checkin.windowStart == LocalTime.of(8, 0) &&
                    checkin.windowEnd == LocalTime.of(9, 0) &&
                    checkin.intent == CheckinIntent.Progress
            } == true
        }
        waitForText("08:00 – 09:00")
        assertTextExists("进度")
        assertTextExists("基础方案")
        assertEquals(1, runBlocking { sharedPlans.plans.first() }.size)

        // Simulate app restart with a fresh container sharing persistent stores.
        val second = newContainer(planStore = sharedPlans)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        waitForTag(MentorLoopTestTags.TODAY_PLAN_CARD)
        waitForText("08:00 – 09:00")
        assertTextExists("进度")
        assertTextExists("基础方案")
        val restored = storedPlan(second)
        assertEquals(today, restored.date)
        assertEquals(1, runBlocking { sharedPlans.plans.first() }.size)
        val edited = restored.checkins.first { it.id == firstCheckinId }
        assertEquals(LocalTime.of(8, 0), edited.windowStart)
        assertEquals(LocalTime.of(9, 0), edited.windowEnd)
        assertEquals(CheckinIntent.Progress, edited.intent)
        assertNotNull(edited.scheduledTime)
        assertTrue(!edited.scheduledTime!!.isBefore(LocalTime.of(8, 0)))
        assertTrue(edited.scheduledTime!!.isBefore(LocalTime.of(9, 0)))
        assertEquals(io.github.surang.mentorloop.domain.model.CheckinStatus.Scheduled, edited.status)
        assertEquals(0, second.server.requestCount)
    }

    companion object {
        private const val TEST_KEY = "test-plan-api-key-not-for-logs-0009"
    }
}
