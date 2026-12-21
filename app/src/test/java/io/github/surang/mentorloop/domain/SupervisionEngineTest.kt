package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ChatStreamException
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.ai.ConnectionTestResult
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.supervision.CheckinSkipReason
import io.github.surang.mentorloop.domain.supervision.LearnerActivityTracker
import io.github.surang.mentorloop.domain.supervision.RescheduleReason
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SupervisionEngineTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 20)
    private val defaultInstant = Instant.parse("2026-12-20T00:10:00Z") // 08:10 local

    private class MutableClock(
        var current: Instant = Instant.parse("2026-12-20T00:10:00Z"),
        override var zone: ZoneId = ZoneId.of("Asia/Shanghai"),
    ) : AppClock {
        override fun now(): Instant = current

        fun setLocal(dateTime: LocalDateTime) {
            current = dateTime.atZone(zone).toInstant()
        }

        fun advance(duration: Duration) {
            current = current.plus(duration)
        }
    }

    private class QueueRandom : RandomSource {
        val queued = ArrayDeque<Int>()
        val ranges = mutableListOf<IntRange>()

        fun enqueue(vararg values: Int) {
            queued.addAll(values.toList())
        }

        override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
            ranges += fromInclusive until untilExclusive
            val value = queued.removeFirstOrNull() ?: fromInclusive
            return value.coerceIn(fromInclusive, untilExclusive - 1)
        }
    }

    private class ScriptedGateway : AiGateway {
        val requests = mutableListOf<ChatCompletionRequest>()
        var calls = 0
        var handler: (ChatCompletionRequest) -> Flow<ChatStreamEvent> = { flowOf() }

        fun respond(content: String, usage: TokenUsage? = null) {
            handler = {
                buildList {
                    add(ChatStreamEvent.ContentDelta(content))
                    if (usage != null) add(ChatStreamEvent.Usage(usage))
                    add(ChatStreamEvent.Completed)
                }.let { flowOf(*it.toTypedArray()) }
            }
        }

        fun fail() {
            handler = {
                flow {
                    throw ChatStreamException(ConnectionErrorCategory.ProviderError, 500)
                }
            }
        }

        fun hang() {
            handler = {
                flow { awaitCancellation() }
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

    private class TestNetwork(initialOnline: Boolean = true) : NetworkMonitor {
        val online = MutableStateFlow(initialOnline)
        override val isOnline: Flow<Boolean> = online
    }

    private class RecordingScheduler : ReminderScheduler {
        data class Alarm(val checkinId: String, val triggerAt: Instant)

        val alarms = mutableListOf<Alarm>()
        val cancelled = mutableListOf<String>()
        val followups = mutableListOf<Alarm>()
        var nightlyTrigger: Instant? = null
        var nightlyScheduledCount = 0
        var nightlyCancelled = 0
        var periodicScheduled = false
        var periodicCancelled = false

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

        override fun scheduleFollowupCheck(checkinId: String, triggerAt: Instant) {
            followups.removeAll { it.checkinId == checkinId }
            followups += Alarm(checkinId, triggerAt)
        }

        override fun cancelFollowupCheck(checkinId: String) {
            followups.removeAll { it.checkinId == checkinId }
        }

        override fun scheduleNightlyPlan(triggerAt: Instant) {
            nightlyTrigger = triggerAt
            nightlyScheduledCount += 1
        }

        override fun cancelNightlyPlan() {
            nightlyTrigger = null
            nightlyCancelled += 1
        }

        override fun schedulePeriodicMaintenance() {
            periodicScheduled = true
        }

        override fun cancelPeriodicMaintenance() {
            periodicCancelled = true
        }
    }

    private class RecordingNotifier : Notifier {
        data class Posted(val checkinId: String, val title: String, val body: String, val messageId: Long)

        val posts = mutableListOf<Posted>()
        var channelEnsured = false

        override fun ensureChannel() {
            channelEnsured = true
        }

        override fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String) {
            posts += Posted(checkinId, title, body, messageId)
        }

        override fun cancel(checkinId: String) = Unit
    }

    private class Permissions(
        override var notificationsGranted: Boolean = true,
        override var exactAlarmsGranted: Boolean = true,
        override var batteryOptimizationIgnored: Boolean = false,
    ) : PermissionState

    private inner class Fixture(
        schedule: SupervisionSchedule = SupervisionSchedule(),
        online: Boolean = true,
        apiKey: String? = "test-key",
        goals: List<Goal> = emptyList(),
        todos: List<Todo> = emptyList(),
        initialMessages: List<ChatMessage> = emptyList(),
        refreshTimeoutMillis: Long = 6_000L,
    ) {
        val clock = MutableClock(defaultInstant, zone)
        val random = QueueRandom()
        val scheduleStore = InMemorySupervisionScheduleStore(schedule)
        val planStore = InMemorySupervisionPlanStore()
        val todoStore = InMemoryTodoStore(todos)
        val messageStore = InMemoryMessageStore(initialMessages)
        val profileStore = InMemoryMentorProfileStore(
            MentorPresets.strictCoach().copy(name = "陈教练"),
        )
        val settingsStore = InMemoryProviderSettingsStore(
            ProviderSettings(
                preset = ProviderPreset.DeepSeek,
                baseUrl = "https://example.test",
                model = "deepseek-flash",
            ),
        )
        val apiKeyStore = InMemoryApiKeyStore(apiKey)
        val goalStore = InMemoryGoalStore(goals)
        val gateway = ScriptedGateway()
        val network = TestNetwork(online)
        val scheduler = RecordingScheduler()
        val notifier = RecordingNotifier()
        val permissions = Permissions()
        val activity = LearnerActivityTracker(clock)
        val engine = SupervisionEngine(
            clock = clock,
            random = random,
            scheduleStore = scheduleStore,
            planStore = planStore,
            todoStore = todoStore,
            messageStore = messageStore,
            profileStore = profileStore,
            providerSettingsStore = settingsStore,
            apiKeyStore = apiKeyStore,
            goalStore = goalStore,
            aiGateway = gateway,
            networkMonitor = network,
            reminderScheduler = scheduler,
            notifier = notifier,
            permissions = permissions,
            activityTracker = activity,
            refreshTimeoutMillis = refreshTimeoutMillis,
        )

        suspend fun seedPlan(vararg checkins: SupervisionCheckin, date: LocalDate = today): SupervisionPlan {
            return planStore.save(
                SupervisionPlan(
                    date = date,
                    generatedAt = 1000L,
                    source = PlanSource.Fallback,
                    status = PlanStatus.Active,
                    checkins = checkins.toList(),
                    createdAt = 1000L,
                    updatedAt = 1000L,
                ),
            )
        }

        suspend fun todayCheckins(): List<SupervisionCheckin> =
            planStore.loadPlan(clock.localDate())?.checkins.orEmpty()

        fun checkin(
            windowStart: LocalTime = LocalTime.of(8, 0),
            windowEnd: LocalTime = LocalTime.of(9, 0),
            scheduledTime: LocalTime? = LocalTime.of(8, 10),
            intent: CheckinIntent = CheckinIntent.Plan,
            draft: String = "早上好，先完成一个小目标。",
            status: CheckinStatus = CheckinStatus.Scheduled,
            linkedTodoId: Long? = null,
            isFollowUp: Boolean = false,
        ) = SupervisionCheckin(
            windowStart = windowStart,
            windowEnd = windowEnd,
            scheduledTime = scheduledTime,
            intent = intent,
            draft = draft,
            status = status,
            linkedTodoId = linkedTodoId,
            isFollowUp = isFollowUp,
            createdAt = 1000L,
            updatedAt = 1000L,
        )
    }

    // ---------------------------------------------------------------------------------------

    @Test
    fun schedulingPicksRandomMinuteInsideWindowPersistsStatusAndRegistersAlarm() = runTest {
        val fixture = Fixture()
        fixture.random.enqueue(555) // 09:15 absolute minute-of-day
        fixture.seedPlan(
            fixture.checkin(
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 30),
                scheduledTime = null,
                status = CheckinStatus.Planned,
            ),
        )

        val result = fixture.engine.ensureTodayPlanScheduled()!!
        val checkin = result.checkins.single()

        assertEquals(CheckinStatus.Scheduled, checkin.status)
        assertEquals(LocalTime.of(9, 15), checkin.scheduledTime)
        assertTrue(checkin.scheduledTime!! >= LocalTime.of(8, 0))
        assertTrue(checkin.scheduledTime!! < LocalTime.of(9, 30))
        assertEquals(listOf(490 until 570), fixture.random.ranges)
        val alarm = fixture.scheduler.alarms.single()
        assertEquals(checkin.id.toString(), alarm.checkinId)
        assertEquals(
            today.atTime(9, 15).atZone(zone).toInstant(),
            alarm.triggerAt,
        )
        assertEquals(CheckinStatus.Scheduled, fixture.todayCheckins().single().status)
    }

    @Test
    fun pastWindowIsSkippedNotDeliveredAndGetsNoAlarm() = runTest {
        val fixture = Fixture()
        fixture.seedPlan(
            fixture.checkin(
                windowStart = LocalTime.of(7, 0),
                windowEnd = LocalTime.of(8, 0),
                scheduledTime = null,
                status = CheckinStatus.Planned,
            ),
        )

        val result = fixture.engine.ensureTodayPlanScheduled()!!
        val checkin = result.checkins.single()
        assertEquals(CheckinStatus.Skipped, checkin.status)
        assertEquals(CheckinSkipReason.WINDOW_CLOSED, checkin.skipReason)
        assertTrue(fixture.scheduler.alarms.isEmpty())
        assertTrue(fixture.messageStore.messages.first().isEmpty())

        fixture.engine.onCheckinAlarm(checkin.id.toString())
        assertTrue(fixture.messageStore.messages.first().isEmpty())
        assertTrue(fixture.notifier.posts.isEmpty())
    }

    @Test
    fun deliveryRespectsQuietHoursAndPausedState() = runTest {
        val quietFixture = Fixture(
            schedule = SupervisionSchedule(
                quietHours = QuietHours(LocalTime.of(23, 0), LocalTime.of(7, 30)),
            ),
        )
        quietFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 23, 10))
        quietFixture.seedPlan(
            quietFixture.checkin(
                windowStart = LocalTime.of(22, 50),
                windowEnd = LocalTime.of(23, 40),
                scheduledTime = LocalTime.of(23, 10),
                status = CheckinStatus.Scheduled,
            ),
        )
        val quietCheckin = quietFixture.todayCheckins().single()
        quietFixture.engine.onCheckinAlarm(quietCheckin.id.toString())
        assertEquals(CheckinStatus.Skipped, quietFixture.todayCheckins().single().status)
        assertEquals(CheckinSkipReason.QUIET_HOURS, quietFixture.todayCheckins().single().skipReason)
        assertTrue(quietFixture.messageStore.messages.first().isEmpty())
        assertTrue(quietFixture.notifier.posts.isEmpty())

        val pausedFixture = Fixture()
        pausedFixture.seedPlan(
            pausedFixture.checkin(status = CheckinStatus.Scheduled),
        )
        val pausedCheckin = pausedFixture.todayCheckins().single()
        pausedFixture.engine.pause()
        assertTrue(pausedFixture.scheduleStore.schedule.first().paused)
        pausedFixture.engine.onCheckinAlarm(pausedCheckin.id.toString())
        assertTrue(pausedFixture.messageStore.messages.first().isEmpty())
        assertEquals(CheckinStatus.Scheduled, pausedFixture.todayCheckins().single().status)

        pausedFixture.engine.resume()
        assertFalse(pausedFixture.scheduleStore.schedule.first().paused)
        assertTrue(pausedFixture.scheduler.alarms.isNotEmpty())
        pausedFixture.engine.onCheckinAlarm(pausedCheckin.id.toString())
        assertEquals(CheckinStatus.Sent, pausedFixture.todayCheckins().single().status)
        assertEquals(1, pausedFixture.messageStore.messages.first().size)
    }

    @Test
    fun pausingSuppressesPlanGenerationUntilResumed() = runTest {
        val fixture = Fixture()
        fixture.engine.pause()
        assertNull(fixture.engine.ensureTodayPlanScheduled())
        assertNull(fixture.planStore.loadPlan(today))
        assertNull(fixture.engine.generateNightlyPlan())
        assertNull(fixture.planStore.loadPlan(today.plusDays(1)))
        assertTrue(fixture.scheduler.alarms.isEmpty())

        fixture.engine.resume()
        val plan = fixture.planStore.loadPlan(today)
        assertNotNull(plan)
        assertTrue(plan!!.checkins.isNotEmpty())
        assertTrue(plan.checkins.all { it.status == CheckinStatus.Scheduled && it.scheduledTime != null })
    }

    @Test
    fun linkedCompletedTodoSkipsCheckinWithoutMessage() = runTest {
        val fixture = Fixture(
            todos = listOf(
                Todo(
                    id = 7,
                    title = "复习条件概率",
                    status = TodoStatus.Completed,
                ),
            ),
        )
        fixture.seedPlan(fixture.checkin(linkedTodoId = 7))
        val checkin = fixture.todayCheckins().single()

        fixture.engine.onCheckinAlarm(checkin.id.toString())

        val updated = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Skipped, updated.status)
        assertEquals(CheckinSkipReason.LINKED_TODO_COMPLETED, updated.skipReason)
        assertTrue(fixture.messageStore.messages.first().isEmpty())
        assertTrue(fixture.notifier.posts.isEmpty())
        assertEquals(0, fixture.gateway.calls)
    }

    @Test
    fun activeChatDelaysWithinThirtyMinutesAndBeforeWindowEndThenSends() = runTest {
        val fixture = Fixture()
        fixture.activity.recordChatActivity()
        fixture.seedPlan(fixture.checkin())
        val checkin = fixture.todayCheckins().single()

        fixture.engine.onCheckinAlarm(checkin.id.toString())

        var updated = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Delayed, updated.status)
        assertEquals(LocalTime.of(8, 40), updated.scheduledTime)
        assertTrue(fixture.messageStore.messages.first().isEmpty())
        assertEquals(
            today.atTime(8, 40).atZone(zone).toInstant(),
            fixture.scheduler.alarms.single().triggerAt,
        )

        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 8, 50))
        fixture.engine.onCheckinAlarm(checkin.id.toString())
        updated = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Sent, updated.status)
        assertEquals(1, fixture.messageStore.messages.first().size)
    }

    @Test
    fun activeChatNearWindowCloseSkipsInsteadOfSendingOutsideWindow() = runTest {
        val fixture = Fixture()
        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 8, 59, 30))
        fixture.activity.recordChatActivity()
        fixture.seedPlan(
            fixture.checkin(scheduledTime = LocalTime.of(8, 59), status = CheckinStatus.Scheduled),
        )
        val checkin = fixture.todayCheckins().single()

        fixture.engine.onCheckinAlarm(checkin.id.toString())
        val updated = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Skipped, updated.status)
        assertTrue(fixture.messageStore.messages.first().isEmpty())
    }

    @Test
    fun onlineRefreshUsesLatestContextAndStoresUsageProactiveMessageAndNotification() = runTest {
        val goal = Goal(
            id = 1,
            title = "概率论冲刺",
            deadline = LocalDate.of(2027, 1, 10),
            priority = GoalPriority.High,
            status = GoalStatus.Active,
        )
        val todo = Todo(id = 2, goalId = 1, title = "复习条件概率", status = TodoStatus.Open)
        val fixture = Fixture(
            goals = listOf(goal),
            todos = listOf(todo),
            initialMessages = listOf(
                ChatMessage(
                    id = 1,
                    role = ChatRole.User,
                    content = "我今天做了两套例题",
                    status = MessageStatus.Sent,
                    timestamp = 500L,
                ),
            ),
        )
        fixture.gateway.respond(
            content = "早上好！我看到你昨天做了两套例题，今天先复习条件概率吧。",
            usage = TokenUsage(11, 22, 33),
        )
        fixture.seedPlan(fixture.checkin(draft = "原始草稿内容"))
        val checkin = fixture.todayCheckins().single()

        fixture.engine.onCheckinAlarm(checkin.id.toString())

        val message = fixture.messageStore.messages.first().last()
        assertEquals(ChatRole.Mentor, message.role)
        assertTrue(message.isProactive)
        assertEquals("早上好！我看到你昨天做了两套例题，今天先复习条件概率吧。", message.content)
        assertEquals(TokenUsage(11, 22, 33), message.tokenUsage)
        val updated = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Sent, updated.status)
        assertEquals(message.id, updated.sentMessageId)
        assertNull(updated.skipReason)

        val notification = fixture.notifier.posts.single()
        assertEquals(message.content, notification.body)
        assertEquals(message.id, notification.messageId)
        assertEquals("导师问候", notification.title)
        assertTrue(fixture.notifier.channelEnsured)

        val request = fixture.gateway.requests.single()
        val combined = request.messages.joinToString("\n") { it.content }
        assertTrue(combined.contains("陈教练"))
        assertTrue(combined.contains("概率论冲刺"))
        assertTrue(combined.contains("复习条件概率"))
        assertTrue(combined.contains("我今天做了两套例题"))
        assertTrue(combined.contains("原始草稿内容"))
        assertTrue(combined.contains("计划"))
        assertEquals("test-key", request.apiKey)
        assertFalse(request.thinkingEnabled)
        assertTrue(request.tools.isEmpty())

        val followup = fixture.scheduler.followups.single()
        assertEquals(checkin.id.toString(), followup.checkinId)
        assertEquals(
            fixture.clock.now().plus(Duration.ofHours(2)),
            followup.triggerAt,
        )
    }

    @Test
    fun offlineFailureAndTimeoutFallBackToStoredDraft() = runTest {
        val offline = Fixture(online = false)
        offline.seedPlan(offline.checkin(draft = "离线草稿"))
        offline.engine.onCheckinAlarm(offline.todayCheckins().single().id.toString())
        assertEquals("离线草稿", offline.messageStore.messages.first().single().content)
        assertNull(offline.messageStore.messages.first().single().tokenUsage)
        assertEquals(0, offline.gateway.calls)

        val failing = Fixture()
        failing.gateway.fail()
        failing.seedPlan(failing.checkin(draft = "失败草稿"))
        failing.engine.onCheckinAlarm(failing.todayCheckins().single().id.toString())
        assertEquals("失败草稿", failing.messageStore.messages.first().single().content)
        assertNull(failing.messageStore.messages.first().single().tokenUsage)

        val timingOut = Fixture(refreshTimeoutMillis = 50L)
        timingOut.gateway.hang()
        timingOut.seedPlan(timingOut.checkin(draft = "超时草稿"))
        timingOut.engine.onCheckinAlarm(timingOut.todayCheckins().single().id.toString())
        assertEquals("超时草稿", timingOut.messageStore.messages.first().single().content)

        val noKey = Fixture(apiKey = null)
        noKey.seedPlan(noKey.checkin(draft = "无密钥草稿"))
        noKey.engine.onCheckinAlarm(noKey.todayCheckins().single().id.toString())
        assertEquals("无密钥草稿", noKey.messageStore.messages.first().single().content)
        assertEquals(0, noKey.gateway.calls)
    }

    @Test
    fun notificationDeniedStillPersistsProactiveMessageInChat() = runTest {
        val fixture = Fixture(online = false)
        fixture.permissions.notificationsGranted = false
        fixture.seedPlan(fixture.checkin(draft = "通知被拒绝也要保存"))
        fixture.engine.onCheckinAlarm(fixture.todayCheckins().single().id.toString())

        val message = fixture.messageStore.messages.first().single()
        assertTrue(message.isProactive)
        assertEquals("通知被拒绝也要保存", message.content)
        assertEquals(CheckinStatus.Sent, fixture.todayCheckins().single().status)
        assertTrue(fixture.notifier.posts.isEmpty())
        assertTrue(fixture.notifier.channelEnsured)
    }

    @Test
    fun followUpIsCreatedOnceAfterTwoHoursWithoutActivity() = runTest {
        val fixture = Fixture(online = false)
        fixture.seedPlan(fixture.checkin(draft = "早间问候"))
        val originalId = fixture.todayCheckins().single().id
        fixture.engine.onCheckinAlarm(originalId.toString())

        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 9, 59))
        fixture.engine.evaluateFollowUps()
        assertEquals(1, fixture.todayCheckins().size)

        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 10))
        fixture.engine.evaluateFollowUps()

        val checkins = fixture.todayCheckins()
        assertEquals(2, checkins.size)
        val followUp = checkins.single { it.isFollowUp }
        assertEquals(CheckinIntent.FollowUp, followUp.intent)
        assertEquals(CheckinStatus.Sent, followUp.status)
        assertEquals(LocalTime.of(10, 10), followUp.windowStart)
        assertEquals(LocalTime.of(10, 25), followUp.windowEnd)
        assertNotNull(followUp.sentMessageId)
        assertEquals(2, fixture.messageStore.messages.first().size)
        assertTrue(fixture.messageStore.messages.first().last().isProactive)
        assertEquals(2, fixture.notifier.posts.size)

        // Repeated evaluation and the scheduled worker never create more than one follow-up.
        fixture.engine.evaluateFollowUps()
        fixture.engine.onFollowupCheck(originalId)
        assertEquals(2, fixture.todayCheckins().size)
        assertEquals(2, fixture.messageStore.messages.first().size)
    }

    @Test
    fun followUpIsSuppressedAfterLearnerReplyOrActivity() = runTest {
        val fixture = Fixture(online = false)
        fixture.seedPlan(fixture.checkin())
        val originalId = fixture.todayCheckins().single().id
        fixture.engine.onCheckinAlarm(originalId.toString())

        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 8, 30))
        fixture.messageStore.append(
            ChatMessage(
                role = ChatRole.User,
                content = "我回来了，刚做完题",
                status = MessageStatus.Sent,
                timestamp = fixture.clock.now().toEpochMilli(),
            ),
        )
        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 10))
        fixture.engine.evaluateFollowUps()
        assertEquals(1, fixture.todayCheckins().size)
        assertEquals(2, fixture.messageStore.messages.first().size)
        assertEquals(ChatRole.User, fixture.messageStore.messages.first().last().role)

        val trackerFixture = Fixture(online = false)
        trackerFixture.seedPlan(trackerFixture.checkin())
        trackerFixture.engine.onCheckinAlarm(trackerFixture.todayCheckins().single().id.toString())
        trackerFixture.activity.recordChatActivity(
            trackerFixture.clock.now().plus(Duration.ofMinutes(30)),
        )
        trackerFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 10))
        trackerFixture.engine.evaluateFollowUps()
        assertEquals(1, trackerFixture.todayCheckins().size)
    }

    @Test
    fun followUpRespectsQuietHoursAndPause() = runTest {
        val quietFixture = Fixture(online = false)
        quietFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 21, 0))
        quietFixture.seedPlan(
            quietFixture.checkin(
                windowStart = LocalTime.of(20, 30),
                windowEnd = LocalTime.of(22, 30),
                scheduledTime = LocalTime.of(21, 0),
            ),
        )
        quietFixture.engine.onCheckinAlarm(quietFixture.todayCheckins().single().id.toString())
        quietFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 23, 30))
        quietFixture.engine.evaluateFollowUps()
        assertEquals(1, quietFixture.todayCheckins().size)
        assertEquals(1, quietFixture.messageStore.messages.first().size)

        val pausedFixture = Fixture(online = false)
        pausedFixture.seedPlan(pausedFixture.checkin())
        pausedFixture.engine.onCheckinAlarm(pausedFixture.todayCheckins().single().id.toString())
        pausedFixture.engine.pause()
        pausedFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 10))
        pausedFixture.engine.evaluateFollowUps()
        assertEquals(1, pausedFixture.todayCheckins().size)
    }

    @Test
    fun hardDailyCapAllowsThreeCheckinsPlusOneFollowUpAndNeverMore() = runTest {
        val fixture = Fixture(online = false)
        val seeded = fixture.seedPlan(
            fixture.checkin(
                windowStart = LocalTime.of(7, 0),
                windowEnd = LocalTime.of(8, 0),
                scheduledTime = LocalTime.of(7, 10),
                status = CheckinStatus.Sent,
            ),
            fixture.checkin(
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 0),
                scheduledTime = LocalTime.of(8, 10),
                status = CheckinStatus.Sent,
            ),
            fixture.checkin(
                windowStart = LocalTime.of(9, 0),
                windowEnd = LocalTime.of(10, 0),
                scheduledTime = LocalTime.of(9, 10),
                status = CheckinStatus.Sent,
            ),
            fixture.checkin(
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 0),
                scheduledTime = LocalTime.of(8, 10),
                status = CheckinStatus.Scheduled,
            ),
        )
        // Add sent messages linking the first three so they count as sent check-ins.
        seeded.checkins.filter { it.status == CheckinStatus.Sent }.forEachIndexed { index, checkin ->
            val message = fixture.messageStore.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "已发送$index",
                    status = MessageStatus.Sent,
                    timestamp = fixture.clock.now().minus(Duration.ofHours(3)).toEpochMilli(),
                    isProactive = true,
                ),
            )
            val current = fixture.planStore.loadPlan(today)!!
            fixture.planStore.save(
                current.copy(
                    checkins = current.checkins.map {
                        if (it.id == checkin.id) it.copy(sentMessageId = message.id, updatedAt = message.timestamp) else it
                    },
                ),
            )
        }
        val scheduledCheckin = fixture.todayCheckins().single { it.status == CheckinStatus.Scheduled }
        fixture.engine.onCheckinAlarm(scheduledCheckin.id.toString())
        val afterFourth = fixture.todayCheckins().single { it.id == scheduledCheckin.id }
        assertEquals(CheckinStatus.Skipped, afterFourth.status)
        assertEquals(CheckinSkipReason.DAILY_CAP, afterFourth.skipReason)
        assertEquals(3, fixture.messageStore.messages.first().size)

        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 20))
        fixture.engine.evaluateFollowUps()
        val checkins = fixture.todayCheckins()
        assertEquals(4, checkins.size)
        assertEquals(0, checkins.count { it.isFollowUp })
        assertEquals(3, fixture.messageStore.messages.first().size)

        // Exactly three sent check-ins may create one follow-up (3 + 1 hard cap).
        val capFixture = Fixture(online = false)
        val baseTime = capFixture.clock.now().minus(Duration.ofHours(3)).toEpochMilli()
        val sentMessages = (0..2).map { index ->
            capFixture.messageStore.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "已发送$index",
                    status = MessageStatus.Sent,
                    timestamp = baseTime,
                    isProactive = true,
                ),
            )
        }
        capFixture.seedPlan(
            *sentMessages.mapIndexed { index, message ->
                capFixture.checkin(
                    windowStart = LocalTime.of(7 + index, 0),
                    windowEnd = LocalTime.of(7 + index + 1, 0),
                    scheduledTime = LocalTime.of(7 + index, 10),
                    status = CheckinStatus.Sent,
                ).let { it.copy(sentMessageId = message.id, updatedAt = message.timestamp) }
            }.toTypedArray(),
        )
        capFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 10, 20))
        capFixture.engine.evaluateFollowUps()
        val cappedCheckins = capFixture.todayCheckins()
        assertEquals(4, cappedCheckins.size)
        assertEquals(1, cappedCheckins.count { it.isFollowUp && it.status == CheckinStatus.Sent })
        assertEquals(4, capFixture.messageStore.messages.first().size)

        capFixture.engine.evaluateFollowUps()
        assertEquals(1, capFixture.todayCheckins().count { it.isFollowUp })
        assertEquals(4, capFixture.messageStore.messages.first().size)
    }

    @Test
    fun statusTransitionsIncludeScheduledSentDelayedCancelledAndStaleSkip() = runTest {
        val fixture = Fixture(online = false)
        fixture.random.enqueue(510) // 08:30 absolute minute-of-day
        fixture.seedPlan(
            fixture.checkin(
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 0),
                scheduledTime = null,
                status = CheckinStatus.Planned,
            ),
        )
        val scheduled = fixture.engine.ensureTodayPlanScheduled()!!.checkins.single()
        assertEquals(CheckinStatus.Scheduled, scheduled.status)
        assertEquals(LocalTime.of(8, 30), scheduled.scheduledTime)

        fixture.engine.cancelCheckin(today, scheduled.id)
        val cancelled = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Cancelled, cancelled.status)
        assertEquals(CheckinSkipReason.CANCELLED, cancelled.skipReason)
        assertTrue(fixture.scheduler.alarms.isEmpty())
        fixture.engine.onCheckinAlarm(scheduled.id.toString())
        assertTrue(fixture.messageStore.messages.first().isEmpty())

        val staleFixture = Fixture(online = false)
        staleFixture.seedPlan(
            staleFixture.checkin(status = CheckinStatus.Scheduled),
            date = today.minusDays(1),
        )
        val stale = staleFixture.planStore.loadPlan(today.minusDays(1))!!.checkins.single()
        staleFixture.engine.onCheckinAlarm(stale.id.toString())
        val staleUpdated = staleFixture.planStore.loadPlan(today.minusDays(1))!!.checkins.single()
        assertEquals(CheckinStatus.Skipped, staleUpdated.status)
        assertEquals(CheckinSkipReason.WINDOW_CLOSED, staleUpdated.skipReason)
        assertTrue(staleFixture.messageStore.messages.first().isEmpty())
    }

    @Test
    fun nightlyPlanGenerationAndMorningMaintenanceCreateNoDuplicatePlans() = runTest {
        val fixture = Fixture(apiKey = null)
        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 21, 0))
        val tomorrowPlan = fixture.engine.generateNightlyPlan()!!
        assertEquals(today.plusDays(1), tomorrowPlan.date)
        assertTrue(tomorrowPlan.checkins.all { it.status == CheckinStatus.Scheduled && it.scheduledTime != null })
        assertEquals(2, fixture.scheduler.alarms.size)
        fixture.engine.generateNightlyPlan()
        assertEquals(1, fixture.planStore.plans.first().count { it.date == today.plusDays(1) })
        assertEquals(0, fixture.gateway.calls)

        val morningFixture = Fixture(apiKey = null)
        morningFixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 8, 10))
        morningFixture.engine.runMaintenance()
        val todayPlan = morningFixture.planStore.loadPlan(today)
        assertNotNull(todayPlan)
        assertEquals(PlanSource.Fallback, todayPlan!!.source)
        assertTrue(todayPlan.checkins.size in 1..3)
        val scheduledTimes = todayPlan.checkins.map { it.scheduledTime }
        assertEquals(2, scheduledTimes.size)
        assertTrue(scheduledTimes.all { it != null })
        morningFixture.engine.runMaintenance()
        assertEquals(1, morningFixture.planStore.plans.first().size)
        assertEquals(todayPlan.checkins.map { it.id }, morningFixture.planStore.loadPlan(today)!!.checkins.map { it.id })
    }

    @Test
    fun rebootTimezoneAndClockChangesRescheduleWithoutStaleDelivery() = runTest {
        val fixture = Fixture(online = false)
        fixture.seedPlan(
            fixture.checkin(
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 0),
                scheduledTime = LocalTime.of(8, 20),
                status = CheckinStatus.Scheduled,
            ),
        )
        val checkin = fixture.todayCheckins().single()
        fixture.random.enqueue(520) // 08:40 absolute minute-of-day
        fixture.engine.onReboot()
        val afterReboot = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Scheduled, afterReboot.status)
        assertEquals(LocalTime.of(8, 40), afterReboot.scheduledTime)
        assertEquals(
            today.atTime(8, 40).atZone(zone).toInstant(),
            fixture.scheduler.alarms.single().triggerAt,
        )
        assertEquals(
            Instant.parse("2026-12-20T14:00:00Z"),
            fixture.scheduler.nightlyTrigger,
        )
        assertTrue(fixture.scheduler.periodicScheduled)

        // Timezone change recomputes the trigger instant using the same local window/time.
        fixture.clock.zone = ZoneId.of("UTC")
        fixture.random.enqueue(495) // 08:15 absolute minute-of-day
        fixture.engine.onTimezoneChanged()
        assertEquals(
            today.atTime(8, 15).atZone(ZoneId.of("UTC")).toInstant(),
            fixture.scheduler.alarms.single().triggerAt,
        )

        // Clock change past the window marks the check-in skipped and delivers nothing stale.
        fixture.clock.zone = zone
        fixture.clock.setLocal(LocalDateTime.of(2026, 12, 20, 9, 30))
        fixture.engine.onClockChanged()
        val skipped = fixture.todayCheckins().single()
        assertEquals(CheckinStatus.Skipped, skipped.status)
        assertEquals(CheckinSkipReason.WINDOW_CLOSED, skipped.skipReason)
        assertTrue(fixture.scheduler.alarms.isEmpty())
        fixture.engine.onCheckinAlarm(checkin.id.toString())
        assertTrue(fixture.messageStore.messages.first().isEmpty())
    }

    @Test
    fun updateScheduleValidatesPersistsAndReschedulesWhenNotPaused() = runTest {
        val fixture = Fixture()
        val invalid = SupervisionSchedule(
            checkinsPerDay = 2,
            morningWindow = io.github.surang.mentorloop.domain.model.CheckinWindow(
                LocalTime.of(20, 0),
                LocalTime.of(21, 0),
            ),
        )
        val errors = fixture.engine.updateSchedule(invalid)
        assertTrue(errors.isNotEmpty())
        assertEquals(SupervisionSchedule(), fixture.scheduleStore.schedule.first())

        val valid = SupervisionSchedule(
            checkinsPerDay = 3,
            middayEnabled = true,
            morningWindow = io.github.surang.mentorloop.domain.model.CheckinWindow(
                LocalTime.of(7, 0),
                LocalTime.of(8, 0),
            ),
            middayWindow = io.github.surang.mentorloop.domain.model.CheckinWindow(
                LocalTime.of(12, 0),
                LocalTime.of(13, 0),
            ),
            eveningWindow = io.github.surang.mentorloop.domain.model.CheckinWindow(
                LocalTime.of(20, 0),
                LocalTime.of(21, 0),
            ),
            quietHours = QuietHours(LocalTime.of(22, 0), LocalTime.of(6, 30)),
        )
        assertTrue(fixture.engine.updateSchedule(valid).isEmpty())
        assertEquals(valid, fixture.scheduleStore.schedule.first())
        assertTrue(fixture.scheduler.periodicScheduled)

        val paused = valid.copy(paused = true)
        assertTrue(fixture.engine.updateSchedule(paused).isEmpty())
        assertTrue(fixture.scheduleStore.schedule.first().paused)
        assertNull(fixture.scheduler.nightlyTrigger)
        assertTrue(fixture.scheduler.alarms.isEmpty())

        val resumed = valid.copy(paused = false)
        assertTrue(fixture.engine.updateSchedule(resumed).isEmpty())
        assertFalse(fixture.scheduleStore.schedule.first().paused)
        assertNotNull(fixture.planStore.loadPlan(today))
    }
}
