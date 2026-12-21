package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ChatStreamException
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.supervision.PlanEditResult
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanService
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SupervisionPlanServiceTest {
    private val instant = Instant.parse("2026-12-20T00:10:00Z")
    private val zone = ZoneId.of("Asia/Shanghai")

    private class FixedClock(
        var current: Instant,
        override val zone: ZoneId,
    ) : AppClock {
        override fun now(): Instant = current
    }

    private class TestNetworkMonitor(online: Boolean) : NetworkMonitor {
        val online = MutableStateFlow(online)
        override val isOnline: Flow<Boolean> = this.online
    }

    private class ScriptedGateway : AiGateway {
        val requests = mutableListOf<ChatCompletionRequest>()
        var calls = 0
        var handler: (ChatCompletionRequest) -> Flow<ChatStreamEvent> = { flowOf() }

        fun respondWithContent(content: String) {
            handler = {
                flowOf(
                    ChatStreamEvent.ContentDelta(content),
                    ChatStreamEvent.Completed,
                )
            }
        }

        fun fail() {
            handler = {
                flow { throw ChatStreamException(ConnectionErrorCategory.ProviderError, 500) }
            }
        }

        override suspend fun ping(apiKey: String?): Result<Unit> = Result.success(Unit)

        override suspend fun testConnection(
            baseUrl: String,
            model: String,
            apiKey: String?,
        ): ConnectionTestResult = ConnectionTestResult.Success

        override fun streamChat(request: ChatCompletionRequest): Flow<ChatStreamEvent> {
            calls += 1
            requests += request
            return handler(request)
        }
    }

    private data class Fixture(
        val service: SupervisionPlanService,
        val gateway: ScriptedGateway,
        val planStore: InMemorySupervisionPlanStore,
        val scheduleStore: InMemorySupervisionScheduleStore,
        val profileStore: InMemoryMentorProfileStore,
        val settingsStore: InMemoryProviderSettingsStore,
        val network: TestNetworkMonitor,
        val clock: FixedClock,
    )

    private fun fixture(
        apiKey: String? = "test-key",
        online: Boolean = true,
        schedule: SupervisionSchedule = SupervisionSchedule(),
        goals: List<Goal> = emptyList(),
        todos: List<Todo> = emptyList(),
        profile: io.github.surang.mentorloop.domain.model.MentorProfile =
            MentorPresets.strictCoach().copy(name = "陈教练"),
        gateway: ScriptedGateway = ScriptedGateway(),
    ): Fixture {
        val clock = FixedClock(instant, zone)
        val network = TestNetworkMonitor(online)
        val planStore = InMemorySupervisionPlanStore()
        val scheduleStore = InMemorySupervisionScheduleStore(schedule)
        val profileStore = InMemoryMentorProfileStore(profile)
        val settingsStore = InMemoryProviderSettingsStore(
            ProviderSettings(
                preset = ProviderPreset.DeepSeek,
                baseUrl = "https://example.test",
                model = "deepseek-flash",
            ),
        )
        val service = SupervisionPlanService(
            clock = clock,
            networkMonitor = network,
            profileStore = profileStore,
            providerSettingsStore = settingsStore,
            apiKeyStore = InMemoryApiKeyStore(apiKey),
            goalStore = InMemoryGoalStore(goals),
            todoStore = InMemoryTodoStore(todos),
            scheduleStore = scheduleStore,
            planStore = planStore,
            aiGateway = gateway,
        )
        return Fixture(
            service = service,
            gateway = gateway,
            planStore = planStore,
            scheduleStore = scheduleStore,
            profileStore = profileStore,
            settingsStore = settingsStore,
            network = network,
            clock = clock,
        )
    }

    private fun planJson(vararg checkins: String): String =
        """{"checkins":[${checkins.joinToString(",")}]}"""

    private fun checkinJson(
        start: String,
        end: String,
        intent: String,
        draft: String,
    ): String = """{"windowStart":"$start","windowEnd":"$end","intent":"$intent","draft":${MiniJson.quote(draft)}}"""

    @Test
    fun aiSuccessUsesPersonaGoalTodoContextValidatesAndPersistsPlan() = runTest {
        val goal = Goal(
            id = 1,
            title = "概率论冲刺",
            deadline = LocalDate.of(2027, 1, 10),
            priority = GoalPriority.High,
            status = GoalStatus.Active,
        )
        val todo = Todo(
            id = 2,
            goalId = 1,
            title = "复习条件概率",
            dueAt = null,
            status = TodoStatus.Open,
        )
        val fixture = fixture(goals = listOf(goal), todos = listOf(todo))
        fixture.gateway.respondWithContent(
            planJson(
                checkinJson("07:45", "08:45", "plan", "早上先复习条件概率，完成一套例题。"),
                checkinJson("20:45", "21:45", "review", "晚上回顾概率论冲刺的错题。"),
            ),
        )

        val plan = fixture.service.ensureTodayPlan()

        assertEquals(LocalDate.of(2026, 12, 20), plan.date)
        assertEquals(PlanSource.Ai, plan.source)
        assertEquals(2, plan.checkins.size)
        val morning = plan.checkins[0]
        assertEquals(LocalTime.of(7, 45), morning.windowStart)
        assertEquals(LocalTime.of(8, 45), morning.windowEnd)
        assertEquals(CheckinIntent.Plan, morning.intent)
        assertEquals("早上先复习条件概率，完成一套例题。", morning.draft)
        assertEquals(CheckinStatus.Planned, morning.status)
        assertEquals(null, morning.scheduledTime)
        assertEquals(CheckinIntent.Review, plan.checkins[1].intent)
        assertEquals(instant.toEpochMilli(), plan.generatedAt)
        assertEquals(instant.toEpochMilli(), plan.checkins.first().createdAt)
        assertTrue(plan.id > 0L)
        assertTrue(plan.checkins.all { it.id > 0L })

        val persisted = fixture.planStore.loadPlan(LocalDate.of(2026, 12, 20))
        assertEquals(plan, persisted)

        assertEquals(1, fixture.gateway.calls)
        val request = fixture.gateway.requests.single()
        assertEquals("test-key", request.apiKey)
        assertEquals("https://example.test", request.baseUrl)
        assertEquals("deepseek-flash", request.model)
        assertEquals(ProviderPreset.DeepSeek, request.providerPreset)
        assertTrue(request.thinkingEnabled)
        val systemPrompt = request.messages.first { it.role.apiValue == "system" }.content
        assertTrue(systemPrompt.contains("陈教练"))
        assertTrue(systemPrompt.contains("概率论冲刺"))
        assertTrue(systemPrompt.contains("复习条件概率"))
        assertTrue(systemPrompt.contains("2026-12-20"))
        assertTrue(systemPrompt.contains("07:30–09:30"))
        assertTrue(systemPrompt.contains("20:30–22:30"))
        assertTrue(systemPrompt.contains("23:00–07:30"))
    }

    @Test
    fun aiFailureFallsBackToDeterministicPlan() = runTest {
        val fixture = fixture()
        fixture.gateway.fail()

        val plan = fixture.service.ensureTodayPlan()

        assertEquals(PlanSource.Fallback, plan.source)
        assertEquals(2, plan.checkins.size)
        assertEquals(listOf(CheckinIntent.Plan, CheckinIntent.Review), plan.checkins.map { it.intent })
        assertEquals(SupervisionSchedule.DEFAULT_MORNING_WINDOW.start, plan.checkins[0].windowStart)
        assertEquals(SupervisionSchedule.DEFAULT_EVENING_WINDOW.end, plan.checkins[1].windowEnd)
        assertEquals(1, fixture.gateway.calls)
        assertEquals(plan, fixture.planStore.loadPlan(LocalDate.of(2026, 12, 20)))
    }

    @Test
    fun missingApiKeyFallsBackWithoutCallingProvider() = runTest {
        val fixture = fixture(apiKey = null)
        fixture.gateway.respondWithContent(
            planJson(checkinJson("07:45", "08:45", "plan", "不该使用")),
        )

        val plan = fixture.service.ensureTodayPlan()

        assertEquals(PlanSource.Fallback, plan.source)
        assertEquals(0, fixture.gateway.calls)
    }

    @Test
    fun offlineFallsBackWithoutCallingProvider() = runTest {
        val fixture = fixture(online = false)
        fixture.gateway.respondWithContent(
            planJson(checkinJson("07:45", "08:45", "plan", "不该使用")),
        )

        val plan = fixture.service.ensureTodayPlan()

        assertEquals(PlanSource.Fallback, plan.source)
        assertEquals(0, fixture.gateway.calls)
    }

    @Test
    fun invalidOrOutOfBoundsAiOutputFallsBack() = runTest {
        val malformed = fixture()
        malformed.gateway.respondWithContent("这不是 JSON")
        assertEquals(PlanSource.Fallback, malformed.service.ensureTodayPlan().source)

        val quiet = fixture()
        quiet.gateway.respondWithContent(
            planJson(
                checkinJson("23:10", "23:40", "plan", "安静时段"),
                checkinJson("07:30", "09:30", "plan", "早上"),
            ),
        )
        assertEquals(PlanSource.Fallback, quiet.service.ensureTodayPlan().source)

        val outsideAllowed = fixture()
        outsideAllowed.gateway.respondWithContent(
            planJson(
                checkinJson("10:00", "11:00", "plan", "不在配置窗口"),
                checkinJson("20:30", "21:30", "review", "晚上"),
            ),
        )
        assertEquals(PlanSource.Fallback, outsideAllowed.service.ensureTodayPlan().source)

        val tooMany = fixture()
        tooMany.gateway.respondWithContent(
            planJson(
                checkinJson("07:30", "08:30", "plan", "一"),
                checkinJson("12:30", "13:30", "progress", "二"),
                checkinJson("20:30", "21:30", "review", "三"),
            ),
        )
        assertEquals(PlanSource.Fallback, tooMany.service.ensureTodayPlan().source)
    }

    @Test
    fun duplicateGenerationForSameDateIsPreventedIncludingConcurrentCalls() = runTest {
        val fixture = fixture()
        fixture.gateway.respondWithContent(
            planJson(
                checkinJson("07:45", "08:45", "plan", "早上计划"),
                checkinJson("20:45", "21:45", "review", "晚上回顾"),
            ),
        )

        val first = fixture.service.ensureTodayPlan()
        val second = fixture.service.ensureTodayPlan()
        assertEquals(first, second)
        assertEquals(1, fixture.gateway.calls)

        val concurrentFixture = fixture()
        concurrentFixture.gateway.respondWithContent(
            planJson(
                checkinJson("07:45", "08:45", "plan", "并发早上"),
                checkinJson("20:45", "21:45", "review", "并发晚上"),
            ),
        )
        val concurrent = listOf(
            async { concurrentFixture.service.ensureTodayPlan() },
            async { concurrentFixture.service.ensureTodayPlan() },
        ).awaitAll()
        assertEquals(concurrent[0], concurrent[1])
        assertEquals(1, concurrentFixture.gateway.calls)
        val stored = concurrentFixture.planStore.plans.first()
        assertEquals(1, stored.size)
        assertEquals(LocalDate.of(2026, 12, 20), stored.single().date)
    }

    @Test
    fun nextLocalDayPlanCanBeGeneratedAndIsReused() = runTest {
        val fixture = fixture()
        fixture.gateway.respondWithContent(
            planJson(
                checkinJson("07:45", "08:45", "plan", "明天早上"),
                checkinJson("20:45", "21:45", "review", "明天晚上"),
            ),
        )

        val nextDay = fixture.service.ensureNextDayPlan()
        assertEquals(LocalDate.of(2026, 12, 21), nextDay.date)
        val requestBody = fixture.gateway.requests.single().messages.joinToString("\n") { it.content }
        assertTrue(requestBody.contains("2026-12-21"))
        val reused = fixture.service.ensureNextDayPlan()
        assertEquals(nextDay, reused)
        assertEquals(1, fixture.gateway.calls)
        val stored = fixture.planStore.plans.first()
        assertEquals(listOf(LocalDate.of(2026, 12, 21)), stored.map { it.date })
    }

    @Test
    fun manualEditValidatesRulesAndPersistsValidChanges() = runTest {
        val fixture = fixture(apiKey = null)
        val plan = fixture.service.ensureTodayPlan()
        val firstId = plan.checkins.first().id
        assertNotNull(firstId)
        assertTrue(firstId > 0L)

        val overlap = fixture.service.updateCheckin(
            planDate = plan.date,
            checkinId = firstId,
            windowStart = LocalTime.of(20, 45),
            windowEnd = LocalTime.of(21, 15),
            intent = CheckinIntent.Plan,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.OverlappingWindows in overlap.errors)
        assertEquals(plan, fixture.planStore.loadPlan(plan.date))

        val tooShort = fixture.service.updateCheckin(
            planDate = plan.date,
            checkinId = firstId,
            windowStart = LocalTime.of(7, 30),
            windowEnd = LocalTime.of(7, 39),
            intent = CheckinIntent.Plan,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.WindowTooShort in tooShort.errors)

        val quiet = fixture.service.updateCheckin(
            planDate = plan.date,
            checkinId = firstId,
            windowStart = LocalTime.of(23, 10),
            windowEnd = LocalTime.of(23, 50),
            intent = CheckinIntent.Plan,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.QuietHours in quiet.errors)
        assertEquals(plan, fixture.planStore.loadPlan(plan.date))

        val updated = fixture.service.updateCheckin(
            planDate = plan.date,
            checkinId = firstId,
            windowStart = LocalTime.of(8, 0),
            windowEnd = LocalTime.of(9, 0),
            intent = CheckinIntent.Progress,
        ) as PlanEditResult.Updated
        val stored = fixture.planStore.loadPlan(plan.date)!!
        assertEquals(updated.plan, stored)
        val edited = stored.checkins.first { it.id == firstId }
        assertEquals(LocalTime.of(8, 0), edited.windowStart)
        assertEquals(LocalTime.of(9, 0), edited.windowEnd)
        assertEquals(CheckinIntent.Progress, edited.intent)
        assertEquals(instant.toEpochMilli(), edited.updatedAt)
    }
}
