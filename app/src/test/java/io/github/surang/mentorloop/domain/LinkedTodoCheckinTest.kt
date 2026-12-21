package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.supervision.FallbackPlanFactory
import io.github.surang.mentorloop.domain.supervision.PlanParseResult
import io.github.surang.mentorloop.domain.supervision.PlanResponseParser
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanService
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class LinkedTodoCheckinTest {
    private class FixedClock(private val current: Instant) : AppClock {
        override val zone: ZoneId = ZoneId.of("Asia/Shanghai")
        override fun now(): Instant = current
    }

    private class OnlineNetwork : NetworkMonitor {
        override val isOnline: Flow<Boolean> = MutableStateFlow(true)
    }

    private class Gateway(private val content: String) : AiGateway {
        override suspend fun ping(apiKey: String?): Result<Unit> = Result.success(Unit)
        override suspend fun testConnection(
            baseUrl: String,
            model: String,
            apiKey: String?,
        ): ConnectionTestResult = ConnectionTestResult.Success

        override fun streamChat(request: ChatCompletionRequest): Flow<ChatStreamEvent> = flowOf(
            ChatStreamEvent.ContentDelta(content),
            ChatStreamEvent.Completed,
        )
    }

    @Test
    fun parserReadsOptionalLinkedTodoIdAndIgnoresInvalidValues() {
        val parsed = PlanResponseParser.parse(
            """{"checkins":[{"windowStart":"07:30","windowEnd":"08:30","intent":"plan","draft":"早上好","linkedTodoId":42}]}""",
        ) as PlanParseResult.Success
        assertEquals(42L, parsed.checkins.single().linkedTodoId)

        val stringId = PlanResponseParser.parse(
            """{"checkins":[{"windowStart":"07:30","windowEnd":"08:30","intent":"progress","draft":"进度","linkedTodoId":"7"}]}""",
        ) as PlanParseResult.Success
        assertEquals(7L, stringId.checkins.single().linkedTodoId)

        val invalid = PlanResponseParser.parse(
            """{"checkins":[{"windowStart":"07:30","windowEnd":"08:30","intent":"review","draft":"回顾","linkedTodoId":"abc"}]}""",
        ) as PlanParseResult.Success
        assertNull(invalid.checkins.single().linkedTodoId)
    }

    @Test
    fun fallbackPlanLinksTopOpenTodoWhenFocusComesFromTodo() {
        val todo = Todo(id = 5, title = "复习条件概率", status = TodoStatus.Open)
        val withTodo = FallbackPlanFactory.create(
            targetDate = LocalDate.of(2026, 12, 20),
            schedule = SupervisionSchedule(),
            todos = listOf(todo),
            nowMillis = 1000L,
        )
        assertEquals(listOf(5L, 5L), withTodo.checkins.map { it.linkedTodoId })

        val withoutTodo = FallbackPlanFactory.create(
            targetDate = LocalDate.of(2026, 12, 20),
            schedule = SupervisionSchedule(),
            nowMillis = 1000L,
        )
        assertEquals(listOf<Long?>(null, null), withoutTodo.checkins.map { it.linkedTodoId })
    }

    @Test
    fun aiPlanKeepsOnlyExistingLinkedTodoIds() = runTest {
        val todo = Todo(id = 9, title = "重做例题", status = TodoStatus.Open)
        val content = """{"checkins":[{"windowStart":"07:30","windowEnd":"08:30","intent":"plan","draft":${MiniJson.quote("早上好")},"linkedTodoId":9},{"windowStart":"20:30","windowEnd":"21:30","intent":"review","draft":${MiniJson.quote("晚上好")},"linkedTodoId":123}]}"""
        val planStore = InMemorySupervisionPlanStore()
        val service = SupervisionPlanService(
            clock = FixedClock(Instant.parse("2026-12-20T00:10:00Z")),
            networkMonitor = OnlineNetwork(),
            profileStore = InMemoryMentorProfileStore(MentorPresets.strictCoach()),
            providerSettingsStore = InMemoryProviderSettingsStore(),
            apiKeyStore = InMemoryApiKeyStore("test-key"),
            goalStore = InMemoryGoalStore(),
            todoStore = InMemoryTodoStore(listOf(todo)),
            scheduleStore = InMemorySupervisionScheduleStore(),
            planStore = planStore,
            aiGateway = Gateway(content),
        )

        val plan = service.ensureTodayPlan()

        assertEquals(9L, plan.checkins.first { it.windowStart.hour == 7 }.linkedTodoId)
        assertNull(plan.checkins.first { it.windowStart.hour == 20 }.linkedTodoId)
        assertEquals(plan, planStore.loadPlan(LocalDate.of(2026, 12, 20)))
    }
}
