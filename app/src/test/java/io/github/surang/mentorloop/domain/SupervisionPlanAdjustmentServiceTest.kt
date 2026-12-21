package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.app.ImmediateAppTransactionRunner
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.supervision.LearnerActivityTracker
import io.github.surang.mentorloop.domain.supervision.PlanAdjustmentOutcome
import io.github.surang.mentorloop.domain.supervision.PlanUndoOutcome
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanAdjustmentService
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanSnapshot
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SupervisionPlanAdjustmentServiceTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 20)
    private val startInstant = Instant.parse("2026-12-20T00:10:00Z") // 08:10 local

    private class MutableClock(
        var instant: Instant = Instant.parse("2026-12-20T00:10:00Z"),
        override val zone: ZoneId = ZoneId.of("Asia/Shanghai"),
    ) : AppClock {
        override fun now(): Instant = instant
    }

    private class QueueRandom : RandomSource {
        private val queue = ArrayDeque<Int>()
        override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
            (queue.removeFirstOrNull() ?: fromInclusive).coerceIn(fromInclusive, untilExclusive - 1)
    }

    private class StubGateway : AiGateway {
        override suspend fun ping(apiKey: String?): Result<Unit> = Result.success(Unit)
        override suspend fun testConnection(
            baseUrl: String,
            model: String,
            apiKey: String?,
        ): ConnectionTestResult = ConnectionTestResult.Success

        override fun streamChat(request: ChatCompletionRequest): Flow<ChatStreamEvent> = flowOf()
    }

    private class TestNetwork : NetworkMonitor {
        override val isOnline: Flow<Boolean> = MutableStateFlow(true)
    }

    private class RecordingScheduler : ReminderScheduler {
        data class Alarm(val checkinId: String, val triggerAt: Instant)

        val alarms = mutableListOf<Alarm>()
        val cancelled = mutableListOf<String>()
        var nightlyTrigger: Instant? = null
        var nightlyCancelled = 0
        var periodicScheduled = false

        override fun scheduleCheckin(checkinId: String, triggerAt: Instant) {
            alarms.removeAll { it.checkinId == checkinId }
            alarms += Alarm(checkinId, triggerAt)
        }

        override fun cancelCheckin(checkinId: String) {
            cancelled += checkinId
            alarms.removeAll { it.checkinId == checkinId }
        }

        override fun cancelAll() {
            alarms.clear()
        }

        override fun scheduleFollowupCheck(checkinId: String, triggerAt: Instant) = Unit

        override fun cancelFollowupCheck(checkinId: String) = Unit

        override fun scheduleNightlyPlan(triggerAt: Instant) {
            nightlyTrigger = triggerAt
        }

        override fun cancelNightlyPlan() {
            nightlyTrigger = null
            nightlyCancelled += 1
        }

        override fun schedulePeriodicMaintenance() {
            periodicScheduled = true
        }

        override fun cancelPeriodicMaintenance() {
            periodicScheduled = false
        }
    }

    private class NoOpNotifier : Notifier {
        override fun ensureChannel() = Unit
        override fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String) = Unit
        override fun cancel(checkinId: String) = Unit
    }

    private class Permissions : PermissionState {
        override var notificationsGranted: Boolean = true
        override var exactAlarmsGranted: Boolean = true
        override var batteryOptimizationIgnored: Boolean = false
    }

    private inner class Fixture(
        seedPlan: Boolean = true,
        todos: List<Todo> = emptyList(),
    ) {
        val clock = MutableClock(startInstant, zone)
        val random = QueueRandom()
        val scheduleStore = InMemorySupervisionScheduleStore(SupervisionSchedule())
        val planStore = InMemorySupervisionPlanStore()
        val todoStore = InMemoryTodoStore(todos)
        val actionStore = InMemoryPendingActionStore()
        val messageStore = InMemoryMessageStore()
        val scheduler = RecordingScheduler()
        val permissions = Permissions()
        val engine = SupervisionEngine(
            clock = clock,
            random = random,
            scheduleStore = scheduleStore,
            planStore = planStore,
            todoStore = todoStore,
            messageStore = messageStore,
            profileStore = InMemoryMentorProfileStore(),
            providerSettingsStore = InMemoryProviderSettingsStore(),
            apiKeyStore = InMemoryApiKeyStore(),
            goalStore = InMemoryGoalStore(),
            aiGateway = StubGateway(),
            networkMonitor = TestNetwork(),
            reminderScheduler = scheduler,
            notifier = NoOpNotifier(),
            permissions = permissions,
            activityTracker = LearnerActivityTracker(clock),
        )
        val service = SupervisionPlanAdjustmentService(
            clock = clock,
            planStore = planStore,
            scheduleStore = scheduleStore,
            todoStore = todoStore,
            pendingActionStore = actionStore,
            transactionRunner = ImmediateAppTransactionRunner,
            supervisionEngine = engine,
        )
        lateinit var originalPlan: SupervisionPlan

        suspend fun seedScheduledPlan() {
            originalPlan = planStore.save(
                SupervisionPlan(
                    date = today,
                    generatedAt = 100L,
                    source = PlanSource.Fallback,
                    status = PlanStatus.Active,
                    checkins = listOf(
                        SupervisionCheckin(
                            id = 1L,
                            windowStart = LocalTime.of(7, 30),
                            windowEnd = LocalTime.of(9, 30),
                            scheduledTime = LocalTime.of(8, 15),
                            intent = CheckinIntent.Plan,
                            draft = "早上先定计划",
                            status = CheckinStatus.Scheduled,
                            createdAt = 100L,
                            updatedAt = 100L,
                        ),
                        SupervisionCheckin(
                            id = 2L,
                            windowStart = LocalTime.of(20, 30),
                            windowEnd = LocalTime.of(22, 30),
                            scheduledTime = LocalTime.of(21, 0),
                            intent = CheckinIntent.Review,
                            draft = "晚上回顾今天",
                            status = CheckinStatus.Scheduled,
                            createdAt = 100L,
                            updatedAt = 100L,
                        ),
                    ),
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
            engine.onAppStarted()
        }
    }

    @Test
    fun validAdjustmentAutoAppliesPersistsActionReschedulesAndUpdatesAlarms() = runTest {
        val fixture = Fixture(seedPlan = true)
        fixture.seedScheduledPlan()
        assertEquals(
            listOf(
                RecordingScheduler.Alarm("1", Instant.parse("2026-12-20T00:15:00Z")),
                RecordingScheduler.Alarm("2", Instant.parse("2026-12-20T13:00:00Z")),
            ),
            fixture.scheduler.alarms.sortedBy { it.checkinId },
        )

        val outcome = fixture.service.adjust(
            """{"changes":[{"checkinId":1,"windowStart":"08:30","windowEnd":"09:00","intent":"progress","draft":"新的早间草稿"}]}""",
        ) as PlanAdjustmentOutcome.Applied

        assertEquals(PendingActionStatus.Applied, outcome.action.status)
        assertEquals(startInstant.toEpochMilli(), outcome.action.createdAt)
        assertEquals(startInstant.toEpochMilli(), outcome.action.resolvedAt)
        assertNotNull(outcome.action.undoSnapshotJson)
        assertTrue(outcome.action.changes.isNotEmpty())

        val stored = fixture.planStore.loadPlan(today)!!
        val morning = stored.checkins.first { it.id == 1L }
        assertEquals(LocalTime.of(8, 30), morning.windowStart)
        assertEquals(LocalTime.of(9, 0), morning.windowEnd)
        assertEquals(CheckinIntent.Progress, morning.intent)
        assertEquals("新的早间草稿", morning.draft)
        assertEquals(CheckinStatus.Scheduled, morning.status)
        assertEquals(LocalTime.of(8, 30), morning.scheduledTime)
        assertEquals(LocalTime.of(21, 0), stored.checkins.first { it.id == 2L }.scheduledTime)
        assertEquals(outcome.action, fixture.actionStore.load(outcome.action.id))

        assertEquals(
            listOf(
                RecordingScheduler.Alarm("1", Instant.parse("2026-12-20T00:30:00Z")),
                RecordingScheduler.Alarm("2", Instant.parse("2026-12-20T13:00:00Z")),
            ),
            fixture.scheduler.alarms.sortedBy { it.checkinId },
        )
    }

    @Test
    fun undoRestoresPreviousPlanScheduledCheckinsAndAlarmsAndGuardsDoubleUndo() = runTest {
        val fixture = Fixture(seedPlan = true)
        fixture.seedScheduledPlan()
        val applied = fixture.service.adjust(
            """{"changes":[{"checkinId":1,"windowStart":"08:30","windowEnd":"09:00","intent":"progress","draft":"新的早间草稿"}]}""",
        ) as PlanAdjustmentOutcome.Applied

        fixture.clock.instant = fixture.clock.instant.plus(Duration.ofMinutes(1))
        val undone = fixture.service.undo(applied.action.id) as PlanUndoOutcome.Undone
        assertEquals(PendingActionStatus.Undone, undone.action.status)
        assertEquals(fixture.clock.instant.toEpochMilli(), undone.action.resolvedAt)
        assertEquals(fixture.originalPlan, fixture.planStore.loadPlan(today))
        assertEquals(fixture.originalPlan, undone.plan)
        assertEquals(
            listOf(
                RecordingScheduler.Alarm("1", Instant.parse("2026-12-20T00:15:00Z")),
                RecordingScheduler.Alarm("2", Instant.parse("2026-12-20T13:00:00Z")),
            ),
            fixture.scheduler.alarms.sortedBy { it.checkinId },
        )
        assertEquals(undone.action, fixture.actionStore.load(applied.action.id))

        val second = fixture.service.undo(applied.action.id)
        assertTrue(second is PlanUndoOutcome.AlreadyUndone)
        assertEquals(fixture.originalPlan, fixture.planStore.loadPlan(today))
        assertEquals(
            listOf(
                RecordingScheduler.Alarm("1", Instant.parse("2026-12-20T00:15:00Z")),
                RecordingScheduler.Alarm("2", Instant.parse("2026-12-20T13:00:00Z")),
            ),
            fixture.scheduler.alarms.sortedBy { it.checkinId },
        )
    }

    @Test
    fun invalidAdjustmentRecordsFailedActionAndLeavesPlanAndAlarmsUnchanged() = runTest {
        val fixture = Fixture(seedPlan = true)
        fixture.seedScheduledPlan()
        val planBefore = fixture.planStore.loadPlan(today)!!
        val alarmsBefore = fixture.scheduler.alarms.toList()

        val rejected = fixture.service.adjust(
            """{"changes":[{"checkinId":1,"windowStart":"10:00","windowEnd":"11:00"}]}""",
        ) as PlanAdjustmentOutcome.Rejected

        assertEquals(PendingActionStatus.Failed, rejected.action.status)
        assertEquals("无法调整今日督导计划", rejected.action.title)
        assertTrue(rejected.action.errorDetail!!.contains("允许时段"))
        assertEquals(rejected.action, fixture.actionStore.load(rejected.action.id))
        assertEquals(planBefore, fixture.planStore.loadPlan(today))
        assertEquals(alarmsBefore, fixture.scheduler.alarms)
    }

    @Test
    fun missingTodayPlanAndInvalidJsonAreRejectedWithoutWrites() = runTest {
        val fixture = Fixture(seedPlan = false)
        val noPlan = fixture.service.adjust(
            """{"changes":[{"checkinId":1,"draft":"x"}]}""",
        ) as PlanAdjustmentOutcome.Rejected
        assertTrue(noPlan.action.errorDetail!!.contains("今天还没有督导计划"))

        val fixtureWithPlan = Fixture(seedPlan = true)
        fixtureWithPlan.seedScheduledPlan()
        val planBefore = fixtureWithPlan.planStore.loadPlan(today)
        val malformed = fixtureWithPlan.service.adjust("{not json") as PlanAdjustmentOutcome.Rejected
        assertTrue(malformed.action.errorDetail!!.contains("JSON"))
        assertEquals(planBefore, fixtureWithPlan.planStore.loadPlan(today))
    }

    @Test
    fun concurrentUndoOnlyRestoresOnceAndUnknownActionIsNotUndoable() = runTest {
        val fixture = Fixture(seedPlan = true)
        fixture.seedScheduledPlan()
        val applied = fixture.service.adjust(
            """{"changes":[{"checkinId":2,"draft":"新的晚间草稿"}]}""",
        ) as PlanAdjustmentOutcome.Applied

        val results = listOf(
            async { fixture.service.undo(applied.action.id) },
            async { fixture.service.undo(applied.action.id) },
        ).awaitAll()
        assertEquals(1, results.count { it is PlanUndoOutcome.Undone })
        assertEquals(1, results.count { it is PlanUndoOutcome.AlreadyUndone })
        assertEquals(fixture.originalPlan, fixture.planStore.loadPlan(today))
        assertTrue(fixture.service.undo(Long.MAX_VALUE) is PlanUndoOutcome.NotUndoable)
    }

    @Test
    fun snapshotRoundTripsAllCheckinFields() {
        val plan = SupervisionPlan(
            id = 3L,
            date = today,
            generatedAt = 10L,
            source = PlanSource.Ai,
            status = PlanStatus.Active,
            checkins = listOf(
                SupervisionCheckin(
                    id = 11L,
                    windowStart = LocalTime.of(8, 0),
                    windowEnd = LocalTime.of(9, 0),
                    scheduledTime = LocalTime.of(8, 23),
                    intent = CheckinIntent.Progress,
                    draft = "带\"引号\"和\n换行的草稿",
                    status = CheckinStatus.Sent,
                    linkedTodoId = 7L,
                    skipReason = null,
                    sentMessageId = 99L,
                    isFollowUp = false,
                    createdAt = 10L,
                    updatedAt = 20L,
                ),
                SupervisionCheckin(
                    id = 12L,
                    windowStart = LocalTime.of(10, 0),
                    windowEnd = LocalTime.of(10, 15),
                    scheduledTime = LocalTime.of(10, 0),
                    intent = CheckinIntent.FollowUp,
                    draft = "跟进",
                    status = CheckinStatus.Skipped,
                    skipReason = "linked_todo_completed",
                    isFollowUp = true,
                    createdAt = 11L,
                    updatedAt = 21L,
                ),
            ),
            createdAt = 10L,
            updatedAt = 20L,
        )
        assertEquals(plan, SupervisionPlanSnapshot.decode(SupervisionPlanSnapshot.encode(plan)))
        assertEquals(null, SupervisionPlanSnapshot.decode("not json"))
    }
}
