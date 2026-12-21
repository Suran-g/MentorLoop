package io.github.surang.mentorloop

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.supervision.CheckinSkipReason
import io.github.surang.mentorloop.testing.TestAppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class SupervisionEngineSeamTest {
    private val containers = mutableListOf<TestAppContainer>()

    @After
    fun tearDown() {
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        planStore: InMemorySupervisionPlanStore = InMemorySupervisionPlanStore(),
        messageStore: InMemoryMessageStore? = null,
        todoStore: InMemoryTodoStore? = null,
    ): TestAppContainer = TestAppContainer(
        planStore = planStore,
        messageStore = messageStore,
        todoStore = todoStore,
    ).also { containers += it }

    private val today = LocalDate.of(2026, 12, 20)

    private fun checkin(
        windowStart: LocalTime = LocalTime.of(8, 0),
        windowEnd: LocalTime = LocalTime.of(9, 0),
        scheduledTime: LocalTime? = LocalTime.of(8, 10),
        draft: String = "早间问候",
        status: CheckinStatus = CheckinStatus.Scheduled,
        linkedTodoId: Long? = null,
        isFollowUp: Boolean = false,
    ) = SupervisionCheckin(
        windowStart = windowStart,
        windowEnd = windowEnd,
        scheduledTime = scheduledTime,
        intent = if (isFollowUp) CheckinIntent.FollowUp else CheckinIntent.Plan,
        draft = draft,
        status = status,
        linkedTodoId = linkedTodoId,
        isFollowUp = isFollowUp,
        createdAt = 1000L,
        updatedAt = 1000L,
    )

    private fun planOf(vararg checkins: SupervisionCheckin): SupervisionPlan = SupervisionPlan(
        date = today,
        generatedAt = 1000L,
        source = PlanSource.Fallback,
        status = PlanStatus.Active,
        checkins = checkins.toList(),
        createdAt = 1000L,
        updatedAt = 1000L,
    )

    @Test
    fun seamSchedulesRandomMinutesRegistersBackgroundWorkAndRespectsPauseResume() = runBlocking {
        val container = newContainer()
        container.random.enqueue(555, 1260) // 09:15 and 21:00 absolute minutes
        val plan = container.supervisionEngine.ensureTodayPlanScheduled()!!
        assertEquals(
            listOf(LocalTime.of(9, 15), LocalTime.of(21, 0)),
            plan.checkins.map { it.scheduledTime },
        )
        assertTrue(plan.checkins.all { it.status == CheckinStatus.Scheduled })
        assertEquals(2, container.reminderScheduler.scheduled.size)
        assertEquals(
            today.atTime(9, 15).atZone(container.clock.zone).toInstant(),
            container.reminderScheduler.scheduled
                .first { it.checkinId == plan.checkins[0].id.toString() }
                .triggerAt,
        )
        assertEquals(
            Instant.parse("2026-12-20T14:00:00Z"),
            container.reminderScheduler.nightlyTriggerAt,
        )
        assertTrue(container.reminderScheduler.periodicMaintenanceScheduled)

        val checkin = plan.checkins.first()
        container.supervisionEngine.pause()
        assertTrue(container.supervisionScheduleStore.schedule.first().paused)
        assertTrue(container.reminderScheduler.scheduled.isEmpty())
        assertNull(container.reminderScheduler.nightlyTriggerAt)
        container.supervisionEngine.onCheckinAlarm(checkin.id.toString())
        assertTrue(container.messageStore.messages.first().isEmpty())

        container.supervisionEngine.resume()
        assertFalse(container.supervisionScheduleStore.schedule.first().paused)
        assertTrue(container.reminderScheduler.scheduled.isNotEmpty())
        assertNotNull(container.reminderScheduler.nightlyTriggerAt)
        container.supervisionEngine.onCheckinAlarm(checkin.id.toString())
        val messages = container.messageStore.messages.first()
        assertEquals(1, messages.size)
        assertTrue(messages.single().isProactive)
        assertEquals(1, container.notifier.notifications.size)
        assertEquals(messages.single().content, container.notifier.notifications.single().body)
        assertEquals(messages.single().id, container.notifier.notifications.single().messageId)
    }

    @Test
    fun seamFollowUpOnceAfterTwoHoursAndDailyCapThreePlusOne() = runBlocking {
        val planStore = InMemorySupervisionPlanStore(
            listOf(planOf(checkin(draft = "早间问候"))),
        )
        val container = newContainer(planStore = planStore)
        val original = container.supervisionPlanStore.loadPlan(today)!!.checkins.single()
        container.supervisionEngine.onCheckinAlarm(original.id.toString())
        assertEquals(1, container.notifier.notifications.size)

        container.clock.advanceBy(Duration.ofHours(2))
        container.supervisionEngine.evaluateFollowUps()
        val afterFollowUp = container.supervisionPlanStore.loadPlan(today)!!
        assertEquals(2, afterFollowUp.checkins.size)
        val followUp = afterFollowUp.checkins.single { it.isFollowUp }
        assertEquals(CheckinStatus.Sent, followUp.status)
        assertEquals(CheckinIntent.FollowUp, followUp.intent)
        assertEquals(2, container.messageStore.messages.first().size)
        assertEquals(2, container.notifier.notifications.size)
        container.supervisionEngine.evaluateFollowUps()
        container.supervisionEngine.onFollowupCheck(original.id)
        assertEquals(2, container.supervisionPlanStore.loadPlan(today)!!.checkins.size)
        assertEquals(2, container.messageStore.messages.first().size)

        // A plan with four regular check-ins never creates a fifth (3 check-ins + 1 follow-up cap).
        val capPlanStore = InMemorySupervisionPlanStore(
            listOf(
                planOf(
                    checkin(status = CheckinStatus.Sent, draft = "一"),
                    checkin(status = CheckinStatus.Sent, draft = "二"),
                    checkin(status = CheckinStatus.Sent, draft = "三"),
                    checkin(status = CheckinStatus.Scheduled, draft = "四"),
                ),
            ),
        )
        val capContainer = newContainer(planStore = capPlanStore)
        val capMessages = (0..2).map { index ->
            capContainer.messageStore.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "已发送$index",
                    status = MessageStatus.Sent,
                    timestamp = capContainer.clock.now().minus(Duration.ofHours(3)).toEpochMilli(),
                    isProactive = true,
                ),
            )
        }
        val capPlan = capContainer.supervisionPlanStore.loadPlan(today)!!
        capContainer.supervisionPlanStore.save(
            capPlan.copy(
                checkins = capPlan.checkins.mapIndexed { index, item ->
                    if (item.status == CheckinStatus.Sent) {
                        item.copy(sentMessageId = capMessages[index].id, updatedAt = capMessages[index].timestamp)
                    } else {
                        item
                    }
                },
            ),
        )
        val fourth = capContainer.supervisionPlanStore.loadPlan(today)!!.checkins.single {
            it.status == CheckinStatus.Scheduled
        }
        capContainer.supervisionEngine.onCheckinAlarm(fourth.id.toString())
        assertEquals(
            CheckinSkipReason.DAILY_CAP,
            capContainer.supervisionPlanStore.loadPlan(today)!!.checkins
                .single { it.id == fourth.id }.skipReason,
        )
        capContainer.clock.setTo(LocalDateTime.of(2026, 12, 20, 10, 20))
        capContainer.supervisionEngine.evaluateFollowUps()
        assertEquals(4, capContainer.supervisionPlanStore.loadPlan(today)!!.checkins.size)
        assertEquals(
            0,
            capContainer.supervisionPlanStore.loadPlan(today)!!.checkins.count { it.isFollowUp },
        )
    }

    @Test
    fun seamNotificationDeniedStillStoresMessageInChat() = runBlocking {
        val planStore = InMemorySupervisionPlanStore(
            listOf(planOf(checkin(draft = "被拒绝通知的消息"))),
        )
        val container = newContainer(planStore = planStore)
        container.permissions.notificationsGranted = false
        val checkin = container.supervisionPlanStore.loadPlan(today)!!.checkins.single()
        container.supervisionEngine.onCheckinAlarm(checkin.id.toString())
        val message = container.messageStore.messages.first().single()
        assertTrue(message.isProactive)
        assertEquals("被拒绝通知的消息", message.content)
        assertEquals(
            CheckinStatus.Sent,
            container.supervisionPlanStore.loadPlan(today)!!.checkins.single().status,
        )
        assertTrue(container.notifier.notifications.isEmpty())
        assertTrue(container.notifier.channelEnsured)
    }

    @Test
    fun seamDelayWhileChattingAndSkipLinkedCompletedTodo() = runBlocking {
        val todoStore = InMemoryTodoStore(
            listOf(Todo(id = 9, title = "已完成待办", status = TodoStatus.Completed)),
        )
        val planStore = InMemorySupervisionPlanStore(
            listOf(
                planOf(
                    checkin(draft = "关联已完成待办", linkedTodoId = 9),
                    checkin(draft = "聊天中延后"),
                ),
            ),
        )
        val container = newContainer(planStore = planStore, todoStore = todoStore)
        val checkins = container.supervisionPlanStore.loadPlan(today)!!.checkins
        val linked = checkins.first { it.linkedTodoId == 9L }
        val chatting = checkins.first { it.linkedTodoId == null }

        container.learnerActivity.recordChatActivity()
        container.supervisionEngine.onCheckinAlarm(linked.id.toString())
        assertEquals(
            CheckinStatus.Skipped,
            container.supervisionPlanStore.loadPlan(today)!!.checkins.single { it.id == linked.id }.status,
        )
        assertEquals(
            CheckinSkipReason.LINKED_TODO_COMPLETED,
            container.supervisionPlanStore.loadPlan(today)!!.checkins.single { it.id == linked.id }.skipReason,
        )

        container.supervisionEngine.onCheckinAlarm(chatting.id.toString())
        val delayed = container.supervisionPlanStore.loadPlan(today)!!.checkins.single { it.id == chatting.id }
        assertEquals(CheckinStatus.Delayed, delayed.status)
        assertEquals(LocalTime.of(8, 40), delayed.scheduledTime)
        assertTrue(container.messageStore.messages.first().isEmpty())

        container.clock.setTo(LocalDateTime.of(2026, 12, 20, 8, 50))
        container.supervisionEngine.onCheckinAlarm(chatting.id.toString())
        assertEquals(
            CheckinStatus.Sent,
            container.supervisionPlanStore.loadPlan(today)!!.checkins.single { it.id == chatting.id }.status,
        )
        assertEquals(1, container.messageStore.messages.first().size)
    }

    @Test
    fun seamNightlyMorningGenerationAndBackgroundStartupWithoutDuplicates() = runBlocking {
        val nightlyContainer = newContainer()
        nightlyContainer.clock.setTo(LocalDateTime.of(2026, 12, 20, 21, 0))
        val tomorrowPlan = nightlyContainer.supervisionEngine.generateNightlyPlan()!!
        assertEquals(today.plusDays(1), tomorrowPlan.date)
        assertTrue(tomorrowPlan.checkins.all { it.status == CheckinStatus.Scheduled && it.scheduledTime != null })
        assertEquals(2, nightlyContainer.reminderScheduler.scheduled.size)
        nightlyContainer.supervisionEngine.generateNightlyPlan()
        assertEquals(1, nightlyContainer.supervisionPlanStore.plans.first().size)

        val morningContainer = newContainer()
        morningContainer.clock.setTo(LocalDateTime.of(2026, 12, 20, 8, 10))
        morningContainer.supervisionEngine.runMaintenance()
        val todayPlan = morningContainer.supervisionPlanStore.loadPlan(today)
        assertNotNull(todayPlan)
        assertTrue(todayPlan!!.checkins.all { it.status == CheckinStatus.Scheduled })
        morningContainer.supervisionEngine.onAppStarted()
        assertEquals(1, morningContainer.supervisionPlanStore.plans.first().size)
        assertTrue(morningContainer.reminderScheduler.periodicMaintenanceScheduled)
        assertNotNull(morningContainer.reminderScheduler.nightlyTriggerAt)
        morningContainer.supervisionEngine.runMaintenance()
        assertEquals(1, morningContainer.supervisionPlanStore.plans.first().size)
    }

    @Test
    fun seamRebootTimezoneAndClockChangesRescheduleAndSkipStaleWindows() = runBlocking {
        val planStore = InMemorySupervisionPlanStore(
            listOf(
                planOf(
                    checkin(
                        scheduledTime = LocalTime.of(8, 20),
                        status = CheckinStatus.Scheduled,
                    ),
                ),
            ),
        )
        val container = newContainer(planStore = planStore)
        val checkin = container.supervisionPlanStore.loadPlan(today)!!.checkins.single()
        container.random.enqueue(520) // 08:40
        container.supervisionEngine.onReboot()
        assertEquals(
            LocalTime.of(8, 40),
            container.supervisionPlanStore.loadPlan(today)!!.checkins.single().scheduledTime,
        )
        assertEquals(
            today.atTime(8, 40).atZone(container.clock.zone).toInstant(),
            container.reminderScheduler.scheduled.single().triggerAt,
        )

        container.clock.zone = ZoneId.of("UTC")
        container.random.enqueue(495) // 08:15
        container.supervisionEngine.onTimezoneChanged()
        assertEquals(
            today.atTime(8, 15).atZone(ZoneId.of("UTC")).toInstant(),
            container.reminderScheduler.scheduled.single().triggerAt,
        )

        container.clock.zone = ZoneId.of("Asia/Shanghai")
        container.clock.setTo(LocalDateTime.of(2026, 12, 20, 9, 30))
        container.supervisionEngine.onClockChanged()
        val updated = container.supervisionPlanStore.loadPlan(today)!!.checkins.single()
        assertEquals(CheckinStatus.Skipped, updated.status)
        assertEquals(CheckinSkipReason.WINDOW_CLOSED, updated.skipReason)
        assertTrue(container.reminderScheduler.scheduled.isEmpty())
        container.supervisionEngine.onCheckinAlarm(checkin.id.toString())
        assertTrue(container.messageStore.messages.first().isEmpty())
    }
}
