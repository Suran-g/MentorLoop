package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionMessage
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatCompletionRole
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.InMemoryMemoryFactStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorProfileStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.memory.MemoryContextLayer
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import io.github.surang.mentorloop.domain.prompt.MentorContextAssembler
import io.github.surang.mentorloop.domain.prompt.MentorContextRequest
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class RescheduleReason {
    AppStart,
    Reboot,
    TimezoneChanged,
    ClockChanged,
    SettingsChanged,
    PlanEdited,
    PermissionsChanged,
    PauseChanged,
    Resume,
    General,
}

object CheckinSkipReason {
    const val WINDOW_CLOSED = "window_closed"
    const val QUIET_HOURS = "quiet_hours"
    const val LINKED_TODO_COMPLETED = "linked_todo_completed"
    const val DAILY_CAP = "daily_cap"
    const val CANCELLED = "cancelled"
    const val PLAN_INACTIVE = "plan_inactive"
    const val INVALID_WINDOW = "invalid_window"
}

/**
 * End-to-end supervision scheduler and proactive delivery engine.
 *
 * It schedules each check-in at a uniformly random minute inside its window, registers delivery
 * alarms, and at delivery time respects pause, quiet hours, completed linked todos, active chat
 * delays, daily caps, stale windows, online content refresh with draft fallback, follow-ups after
 * two hours of inactivity, chat persistence, and notifications. All state transitions are
 * persisted through the plan/message stores; the class is deterministic under injected clock,
 * randomness, gateway, network, permissions, scheduler, and notifier fakes.
 */
class SupervisionEngine(
    private val clock: AppClock,
    private val random: RandomSource,
    private val scheduleStore: SupervisionScheduleStore,
    private val planStore: SupervisionPlanStore,
    private val todoStore: TodoStore,
    private val messageStore: MessageStore,
    private val profileStore: MentorProfileStore,
    private val providerSettingsStore: ProviderSettingsStore,
    private val apiKeyStore: ApiKeyStore,
    private val goalStore: GoalStore,
    private val aiGateway: AiGateway,
    private val networkMonitor: NetworkMonitor,
    private val reminderScheduler: ReminderScheduler,
    private val notifier: Notifier,
    private val permissions: PermissionState,
    private val activityTracker: LearnerActivityTracker,
    private val memoryFactStore: MemoryFactStore = InMemoryMemoryFactStore(),
    private val refreshTimeoutMillis: Long = DEFAULT_REFRESH_TIMEOUT_MILLIS,
    private val planService: SupervisionPlanService = SupervisionPlanService(
        clock = clock,
        networkMonitor = networkMonitor,
        profileStore = profileStore,
        providerSettingsStore = providerSettingsStore,
        apiKeyStore = apiKeyStore,
        goalStore = goalStore,
        todoStore = todoStore,
        scheduleStore = scheduleStore,
        planStore = planStore,
        aiGateway = aiGateway,
        memoryFactStore = memoryFactStore,
    ),
) {
    private val mutex = Mutex()
    private val scheduledCheckinTriggers = mutableMapOf<String, Instant>()

    // ---------------------------------------------------------------------------------------
    // Plan generation, scheduling, and maintenance
    // ---------------------------------------------------------------------------------------

    suspend fun ensureTodayPlanScheduled(regenerate: Boolean = false): SupervisionPlan? =
        mutex.withLock {
            ensureTodayPlanScheduledLocked(regenerate)
        }

    private suspend fun ensureTodayPlanScheduledLocked(regenerate: Boolean): SupervisionPlan? {
        val schedule = loadSchedule()
        val today = clock.localDate()
        if (schedule.paused) {
            cancelAllCheckinAlarmsLocked()
            reminderScheduler.cancelNightlyPlan()
            return planStore.loadPlan(today)
        }
        if (regenerate) {
            cancelAllCheckinAlarmsLocked()
        }
        val plan = planService.ensurePlanForDate(today, regenerate = regenerate)
        val synced = syncPlanScheduleLocked(
            plan = plan,
            schedule = schedule,
            now = clock.localDateTime(),
            rerollPending = false,
        )
        scheduleBackgroundLocked(clock.localDateTime())
        return synced
    }

    /** Generates/keeps the next local day's plan and schedules its alarms (nightly worker). */
    suspend fun generateNightlyPlan(): SupervisionPlan? = mutex.withLock {
        val schedule = loadSchedule()
        if (schedule.paused) {
            reminderScheduler.cancelNightlyPlan()
            return@withLock null
        }
        val tomorrow = clock.localDate().plusDays(1)
        val plan = planService.ensurePlanForDate(tomorrow, regenerate = false)
        syncPlanScheduleLocked(
            plan = plan,
            schedule = schedule,
            now = clock.localDateTime(),
            rerollPending = false,
        )
    }

    /**
     * Periodic maintenance: generates today's missing plan (morning fallback/first open),
     * keeps pending alarms/alarm registrations in sync, and evaluates due follow-ups.
     */
    suspend fun runMaintenance() = mutex.withLock {
        notifier.ensureChannel()
        val schedule = loadSchedule()
        if (schedule.paused) {
            cancelAllCheckinAlarmsLocked()
            reminderScheduler.cancelNightlyPlan()
            return@withLock
        }
        val now = clock.localDateTime()
        val todayPlan = planStore.loadPlan(now.toLocalDate())
        if (todayPlan == null) {
            val generated = planService.ensurePlanForDate(now.toLocalDate(), regenerate = false)
            syncPlanScheduleLocked(generated, schedule, now, rerollPending = false)
        } else if (todayPlan.status == PlanStatus.Active) {
            syncPlanScheduleLocked(todayPlan, schedule, now, rerollPending = false)
        }
        evaluateFollowUpsLocked(now, schedule)
    }

    // ---------------------------------------------------------------------------------------
    // Schedule settings, pause/resume, rescheduling
    // ---------------------------------------------------------------------------------------

    suspend fun updateSchedule(newSchedule: SupervisionSchedule): List<ScheduleValidationError> =
        mutex.withLock {
            val errors = SupervisionScheduleValidator.validate(newSchedule)
            if (errors.isNotEmpty()) return@withLock errors
            val previous = loadSchedule()
            scheduleStore.save(newSchedule)
            if (newSchedule.paused) {
                cancelAllCheckinAlarmsLocked()
                reminderScheduler.cancelNightlyPlan()
            } else {
                rescheduleAllLocked(
                    reason = if (previous.paused) {
                        RescheduleReason.Resume
                    } else {
                        RescheduleReason.SettingsChanged
                    },
                    rerollPending = true,
                )
                if (planStore.loadPlan(clock.localDate()) == null) {
                    ensureTodayPlanScheduledLocked(regenerate = false)
                }
            }
            emptyList()
        }

    suspend fun setPaused(paused: Boolean) {
        mutex.withLock {
            if (paused) pauseLocked() else resumeLocked()
        }
    }

    suspend fun pause() = setPaused(true)

    suspend fun resume() = setPaused(false)

    private suspend fun pauseLocked() {
        val current = loadSchedule()
        if (!current.paused) {
            scheduleStore.save(current.copy(paused = true))
        }
        cancelAllCheckinAlarmsLocked()
        reminderScheduler.cancelNightlyPlan()
    }

    private suspend fun resumeLocked() {
        val current = loadSchedule()
        if (current.paused) {
            scheduleStore.save(current.copy(paused = false))
        }
        rescheduleAllLocked(RescheduleReason.Resume, rerollPending = true)
        if (planStore.loadPlan(clock.localDate()) == null) {
            ensureTodayPlanScheduledLocked(regenerate = false)
        }
    }

    suspend fun rescheduleAll(reason: RescheduleReason = RescheduleReason.General) {
        mutex.withLock {
            val reroll = when (reason) {
                RescheduleReason.AppStart,
                RescheduleReason.PermissionsChanged,
                RescheduleReason.PlanEdited,
                RescheduleReason.PauseChanged,
                -> false

                RescheduleReason.Reboot,
                RescheduleReason.TimezoneChanged,
                RescheduleReason.ClockChanged,
                RescheduleReason.SettingsChanged,
                RescheduleReason.Resume,
                RescheduleReason.General,
                -> true
            }
            rescheduleAllLocked(reason, rerollPending = reroll)
        }
    }

    suspend fun onReboot() = rescheduleAll(RescheduleReason.Reboot)

    suspend fun onTimezoneChanged() = rescheduleAll(RescheduleReason.TimezoneChanged)

    suspend fun onClockChanged() = rescheduleAll(RescheduleReason.ClockChanged)

    suspend fun onSettingsChanged() = rescheduleAll(RescheduleReason.SettingsChanged)

    suspend fun onPlanEdited() = rescheduleAll(RescheduleReason.PlanEdited)

    suspend fun onPermissionsChanged() = rescheduleAll(RescheduleReason.PermissionsChanged)

    suspend fun onAppStarted() {
        mutex.withLock {
            notifier.ensureChannel()
            val schedule = loadSchedule()
            if (schedule.paused) {
                cancelAllCheckinAlarmsLocked()
                reminderScheduler.cancelNightlyPlan()
                return@withLock
            }
            rescheduleAllLocked(RescheduleReason.AppStart, rerollPending = false)
            if (planStore.loadPlan(clock.localDate()) == null) {
                ensureTodayPlanScheduledLocked(regenerate = false)
            }
        }
    }

    /**
     * Cancels every alarm and background job after all local data is cleared. No new plan is
     * generated until a later app start or explicit user action.
     */
    suspend fun onDataCleared() = mutex.withLock {
        scheduledCheckinTriggers.clear()
        reminderScheduler.cancelAllScheduling()
    }

    /**
     * Re-syncs alarms and background jobs after a replace-all import so they match the imported
     * plans, schedule, and paused state. Existing persisted scheduled times are preserved when
     * they are still valid rather than re-rolled.
     */
    suspend fun onDataReplaced() = mutex.withLock {
        scheduledCheckinTriggers.clear()
        reminderScheduler.cancelAllScheduling()
        val schedule = loadSchedule()
        if (schedule.paused) {
            reminderScheduler.cancelNightlyPlan()
            return@withLock
        }
        val now = clock.localDateTime()
        scheduleBackgroundLocked(now)
        val today = now.toLocalDate()
        for (date in listOf(today, today.plusDays(1))) {
            val plan = planStore.loadPlan(date) ?: continue
            if (plan.status == PlanStatus.Active) {
                syncPlanScheduleLocked(plan, schedule, now, rerollPending = false)
            }
        }
    }

    private suspend fun rescheduleAllLocked(reason: RescheduleReason, rerollPending: Boolean) {
        val schedule = loadSchedule()
        val now = clock.localDateTime()
        cancelAllCheckinAlarmsLocked()
        if (schedule.paused) {
            reminderScheduler.cancelNightlyPlan()
            return
        }
        scheduleBackgroundLocked(now)
        val today = now.toLocalDate()
        for (date in listOf(today, today.plusDays(1))) {
            val plan = planStore.loadPlan(date) ?: continue
            if (plan.status == PlanStatus.Active) {
                syncPlanScheduleLocked(plan, schedule, now, rerollPending = rerollPending)
            }
        }
    }

    private fun scheduleBackgroundLocked(now: LocalDateTime) {
        reminderScheduler.scheduleNightlyPlan(SupervisionTiming.nextNightlyGenerationAt(now, clock.zone))
        reminderScheduler.schedulePeriodicMaintenance()
    }

    private suspend fun syncPlanScheduleLocked(
        plan: SupervisionPlan,
        schedule: SupervisionSchedule,
        now: LocalDateTime,
        rerollPending: Boolean,
    ): SupervisionPlan {
        val today = now.toLocalDate()
        if (plan.date != today && plan.date != today.plusDays(1)) return plan
        val nowMillis = clock.now().toEpochMilli()
        val nowLocalTime = now.toLocalTime()
        val ceiling = SupervisionTiming.currentMinuteCeiling(now)
        var changed = false
        val updatedCheckins = plan.checkins.map { checkin ->
            when (checkin.status) {
                CheckinStatus.Sent,
                CheckinStatus.Skipped,
                CheckinStatus.Cancelled,
                -> checkin

                CheckinStatus.Planned,
                CheckinStatus.Scheduled,
                CheckinStatus.Delayed,
                -> {
                    if (plan.date.isBefore(today)) {
                        changed = true
                        cancelTrackedAlarmLocked(checkin.id)
                        checkin.copy(
                            status = CheckinStatus.Skipped,
                            skipReason = CheckinSkipReason.WINDOW_CLOSED,
                            updatedAt = nowMillis,
                        )
                    } else {
                        val window = CheckinWindow(checkin.windowStart, checkin.windowEnd)
                        val windowClosedToday = plan.date == today && !nowLocalTime.isBefore(window.end)
                        when {
                            !window.end.isAfter(window.start) -> {
                                changed = true
                                cancelTrackedAlarmLocked(checkin.id)
                                checkin.copy(
                                    status = CheckinStatus.Skipped,
                                    skipReason = CheckinSkipReason.INVALID_WINDOW,
                                    updatedAt = nowMillis,
                                )
                            }

                            windowClosedToday -> {
                                changed = true
                                cancelTrackedAlarmLocked(checkin.id)
                                checkin.copy(
                                    status = CheckinStatus.Skipped,
                                    skipReason = CheckinSkipReason.WINDOW_CLOSED,
                                    updatedAt = nowMillis,
                                )
                            }

                            SupervisionPlanValidator.windowIntersectsQuietHours(
                                windowStart = window.start,
                                windowEnd = window.end,
                                quietHours = schedule.quietHours,
                            ) -> {
                                changed = true
                                cancelTrackedAlarmLocked(checkin.id)
                                checkin.copy(
                                    status = CheckinStatus.Skipped,
                                    skipReason = CheckinSkipReason.QUIET_HOURS,
                                    updatedAt = nowMillis,
                                )
                            }

                            else -> {
                                val scheduled = checkin.scheduledTime
                                val scheduledStillValid = scheduled != null &&
                                    scheduled >= window.start && scheduled < window.end &&
                                    !(plan.date == today && scheduled.isBefore(nowLocalTime))
                                val needsNewTime = rerollPending ||
                                    checkin.status == CheckinStatus.Planned ||
                                    !scheduledStillValid
                                if (needsNewTime) {
                                    val earliest = if (plan.date == today) ceiling else window.start
                                    val picked = WindowRandomizer.pickMinute(
                                        window = window,
                                        random = random,
                                        earliest = earliest,
                                    )
                                    when {
                                        picked == null -> {
                                            changed = true
                                            cancelTrackedAlarmLocked(checkin.id)
                                            checkin.copy(
                                                status = CheckinStatus.Skipped,
                                                skipReason = CheckinSkipReason.WINDOW_CLOSED,
                                                updatedAt = nowMillis,
                                            )
                                        }

                                        schedule.quietHours.contains(picked) -> {
                                            changed = true
                                            cancelTrackedAlarmLocked(checkin.id)
                                            checkin.copy(
                                                status = CheckinStatus.Skipped,
                                                skipReason = CheckinSkipReason.QUIET_HOURS,
                                                updatedAt = nowMillis,
                                            )
                                        }

                                        else -> {
                                            changed = true
                                            checkin.copy(
                                                status = CheckinStatus.Scheduled,
                                                scheduledTime = picked,
                                                skipReason = null,
                                                updatedAt = nowMillis,
                                            )
                                        }
                                    }
                                } else {
                                    checkin
                                }
                            }
                        }
                    }
                }
            }
        }
        val saved = if (changed) {
            planStore.save(
                plan.copy(
                    checkins = updatedCheckins,
                    updatedAt = nowMillis,
                ),
            )
        } else {
            plan
        }
        val nowInstant = clock.now()
        saved.checkins.forEach { checkin ->
            if (
                (checkin.status == CheckinStatus.Scheduled || checkin.status == CheckinStatus.Delayed) &&
                checkin.scheduledTime != null &&
                (saved.date == today || saved.date == today.plusDays(1))
            ) {
                val trigger = planDateInstant(saved.date, checkin.scheduledTime)
                val effectiveTrigger = if (trigger.isBefore(nowInstant)) nowInstant else trigger
                scheduleCheckinAlarmLocked(checkin.id, effectiveTrigger)
            }
        }
        return saved
    }

    // ---------------------------------------------------------------------------------------
    // Delivery
    // ---------------------------------------------------------------------------------------

    /** Triggered by the alarm receiver with the persisted check-in id. */
    suspend fun onCheckinAlarm(checkinId: String) = mutex.withLock {
        val id = checkinId.toLongOrNull() ?: return@withLock
        val plans = planStore.plans.first()
        val containing = plans.firstOrNull { plan -> plan.checkins.any { it.id == id } } ?: return@withLock
        val now = clock.localDateTime()
        val today = now.toLocalDate()
        if (containing.date != today) {
            if (containing.date.isBefore(today)) {
                markStaleCheckinSkippedLocked(containing, id)
            }
            cancelTrackedAlarmLocked(id)
            return@withLock
        }
        deliverCheckinLocked(containing.date, id)
    }

    private suspend fun markStaleCheckinSkippedLocked(plan: SupervisionPlan, checkinId: Long) {
        val target = plan.checkins.firstOrNull { it.id == checkinId } ?: return
        if (!isPendingStatus(target.status)) return
        val nowMillis = clock.now().toEpochMilli()
        planStore.save(
            plan.copy(
                checkins = plan.checkins.map { checkin ->
                    if (checkin.id == checkinId) {
                        checkin.copy(
                            status = CheckinStatus.Skipped,
                            skipReason = CheckinSkipReason.WINDOW_CLOSED,
                            updatedAt = nowMillis,
                        )
                    } else {
                        checkin
                    }
                },
                updatedAt = nowMillis,
            ),
        )
    }

    private suspend fun deliverCheckinLocked(planDate: LocalDate, checkinId: Long) {
        val schedule = loadSchedule()
        val nowLocal = clock.localDateTime()
        val nowInstant = clock.now()
        val nowMillis = nowInstant.toEpochMilli()
        val plan = planStore.loadPlan(planDate) ?: return
        val checkin = plan.checkins.firstOrNull { it.id == checkinId } ?: return
        if (checkin.status == CheckinStatus.Sent ||
            checkin.status == CheckinStatus.Skipped ||
            checkin.status == CheckinStatus.Cancelled
        ) {
            return
        }
        if (checkin.status == CheckinStatus.Planned) return

        if (schedule.paused) {
            scheduledCheckinTriggers.remove(checkinId.toString())
            return
        }

        if (plan.status != PlanStatus.Active) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.PLAN_INACTIVE, nowMillis)
            return
        }
        val today = nowLocal.toLocalDate()
        if (plan.date != today) {
            if (plan.date.isBefore(today)) {
                skipCheckinLocked(plan, checkin, CheckinSkipReason.WINDOW_CLOSED, nowMillis)
            } else {
                scheduledCheckinTriggers.remove(checkinId.toString())
            }
            return
        }
        val nowTime = nowLocal.toLocalTime()
        val window = CheckinWindow(checkin.windowStart, checkin.windowEnd)
        if (!window.end.isAfter(window.start)) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.INVALID_WINDOW, nowMillis)
            return
        }
        if (!nowTime.isBefore(window.end)) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.WINDOW_CLOSED, nowMillis)
            return
        }
        if (nowTime.isBefore(window.start)) {
            // Alarm fired too early (for example after a clock change); never send early.
            val picked = WindowRandomizer.pickMinute(window, random, earliest = window.start)
            if (picked == null) {
                skipCheckinLocked(plan, checkin, CheckinSkipReason.WINDOW_CLOSED, nowMillis)
            } else {
                val updated = planStore.save(
                    plan.copy(
                        checkins = plan.checkins.map { item ->
                            if (item.id == checkinId) {
                                item.copy(
                                    status = CheckinStatus.Scheduled,
                                    scheduledTime = picked,
                                    skipReason = null,
                                    updatedAt = nowMillis,
                                )
                            } else {
                                item
                            }
                        },
                        updatedAt = nowMillis,
                    ),
                )
                scheduleCheckinAlarmLocked(checkinId, planDateInstant(updated.date, picked))
            }
            return
        }

        if (schedule.quietHours.contains(nowTime)) {
            val quietEnd = schedule.quietHours.end
            if (quietEnd.isAfter(nowTime) && quietEnd.isBefore(window.end)) {
                val candidateInstant = planDateInstant(plan.date, quietEnd)
                if (candidateInstant.isAfter(nowInstant)) {
                    delayCheckinLocked(plan, checkin, quietEnd, nowMillis)
                    scheduleCheckinAlarmLocked(checkinId, candidateInstant)
                    return
                }
            }
            skipCheckinLocked(plan, checkin, CheckinSkipReason.QUIET_HOURS, nowMillis)
            return
        }

        val linkedTodoId = checkin.linkedTodoId
        if (linkedTodoId != null) {
            val linkedTodo = todoStore.todos.first().firstOrNull { it.id == linkedTodoId }
            if (linkedTodo?.status == TodoStatus.Completed) {
                skipCheckinLocked(plan, checkin, CheckinSkipReason.LINKED_TODO_COMPLETED, nowMillis)
                return
            }
        }

        val otherRegularSent = plan.checkins.count {
            it.id != checkin.id && !it.isFollowUp && it.status == CheckinStatus.Sent
        }
        val otherFollowUpSent = plan.checkins.count {
            it.id != checkin.id && it.isFollowUp && it.status == CheckinStatus.Sent
        }
        if (!checkin.isFollowUp && otherRegularSent >= MAX_DAILY_CHECKINS) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.DAILY_CAP, nowMillis)
            return
        }
        if (checkin.isFollowUp && otherFollowUpSent >= MAX_DAILY_FOLLOW_UPS) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.DAILY_CAP, nowMillis)
            return
        }

        if (activityTracker.isActivelyChatting(nowInstant)) {
            val candidate = SupervisionTiming.delayedReevaluationTime(nowLocal, window.end)
            val candidateInstant = candidate?.let { planDateInstant(plan.date, it) }
            if (candidate != null && candidateInstant != null && candidateInstant.isAfter(nowInstant)) {
                delayCheckinLocked(plan, checkin, candidate, nowMillis)
                scheduleCheckinAlarmLocked(checkinId, candidateInstant)
            } else {
                skipCheckinLocked(plan, checkin, CheckinSkipReason.WINDOW_CLOSED, nowMillis)
            }
            return
        }

        val outgoing = composeOutgoingMessage(checkin = checkin, plan = plan)
        val sendLocal = clock.localDateTime()
        if (sendLocal.toLocalDate() != plan.date || !sendLocal.toLocalTime().isBefore(window.end)) {
            skipCheckinLocked(plan, checkin, CheckinSkipReason.WINDOW_CLOSED, clock.now().toEpochMilli())
            return
        }
        val latestSchedule = loadSchedule()
        if (latestSchedule.paused) {
            scheduledCheckinTriggers.remove(checkinId.toString())
            return
        }
        val latestPlan = planStore.loadPlan(planDate) ?: plan
        val latestCheckin = latestPlan.checkins.firstOrNull { it.id == checkinId } ?: return
        if (latestCheckin.status != CheckinStatus.Scheduled &&
            latestCheckin.status != CheckinStatus.Delayed
        ) {
            return
        }
        val sendInstant = clock.now()
        val sendMillis = sendInstant.toEpochMilli()
        val message = messageStore.append(
            ChatMessage(
                role = ChatRole.Mentor,
                content = outgoing.content,
                status = MessageStatus.Sent,
                timestamp = sendMillis,
                tokenUsage = outgoing.tokenUsage,
                isProactive = true,
            ),
        )
        val updatedCheckin = latestCheckin.copy(
            status = CheckinStatus.Sent,
            sentMessageId = message.id,
            skipReason = null,
            scheduledTime = latestCheckin.scheduledTime
                ?: sendLocal.toLocalTime().truncatedTo(ChronoUnit.MINUTES),
            updatedAt = sendMillis,
        )
        planStore.save(
            latestPlan.copy(
                checkins = latestPlan.checkins.map { item ->
                    if (item.id == checkinId) updatedCheckin else item
                },
                updatedAt = sendMillis,
            ),
        )
        scheduledCheckinTriggers.remove(checkinId.toString())
        notifier.ensureChannel()
        if (permissions.notificationsGranted) {
            notifier.notifyCheckin(
                checkinId = latestCheckin.id.toString(),
                messageId = message.id,
                title = NOTIFICATION_TITLE,
                body = outgoing.content,
            )
        }
        if (!latestCheckin.isFollowUp) {
            reminderScheduler.scheduleFollowupCheck(
                latestCheckin.id.toString(),
                sendInstant.plus(FOLLOW_UP_DELAY),
            )
        }
    }

    private suspend fun skipCheckinLocked(
        plan: SupervisionPlan,
        checkin: SupervisionCheckin,
        reason: String,
        nowMillis: Long,
    ) {
        planStore.save(
            plan.copy(
                checkins = plan.checkins.map { item ->
                    if (item.id == checkin.id) {
                        item.copy(
                            status = CheckinStatus.Skipped,
                            skipReason = reason,
                            updatedAt = nowMillis,
                        )
                    } else {
                        item
                    }
                },
                updatedAt = nowMillis,
            ),
        )
        cancelTrackedAlarmLocked(checkin.id)
    }

    private suspend fun delayCheckinLocked(
        plan: SupervisionPlan,
        checkin: SupervisionCheckin,
        reevaluateAt: LocalTime,
        nowMillis: Long,
    ) {
        planStore.save(
            plan.copy(
                checkins = plan.checkins.map { item ->
                    if (item.id == checkin.id) {
                        item.copy(
                            status = CheckinStatus.Delayed,
                            scheduledTime = reevaluateAt,
                            updatedAt = nowMillis,
                        )
                    } else {
                        item
                    }
                },
                updatedAt = nowMillis,
            ),
        )
    }

    // ---------------------------------------------------------------------------------------
    // Follow-ups
    // ---------------------------------------------------------------------------------------

    suspend fun evaluateFollowUps() = mutex.withLock {
        val schedule = loadSchedule()
        if (schedule.paused) return@withLock
        evaluateFollowUpsLocked(clock.localDateTime(), schedule)
    }

    suspend fun onFollowupCheck(sourceCheckinId: Long) = mutex.withLock {
        val schedule = loadSchedule()
        if (schedule.paused) return@withLock
        evaluateFollowUpsLocked(clock.localDateTime(), schedule, sourceCheckinId)
    }

    private suspend fun evaluateFollowUpsLocked(
        nowLocal: LocalDateTime,
        schedule: SupervisionSchedule,
        sourceCheckinId: Long? = null,
    ) {
        if (schedule.paused) return
        val nowInstant = clock.now()
        val today = nowLocal.toLocalDate()
        val plan = planStore.loadPlan(today) ?: return
        if (plan.status != PlanStatus.Active) return
        if (plan.checkins.any { it.isFollowUp }) return
        val regular = plan.checkins.filter { !it.isFollowUp }
        if (regular.size > MAX_DAILY_CHECKINS) return
        if (regular.size + 1 > MAX_DAILY_CHECKINS + MAX_DAILY_FOLLOW_UPS) return
        val nowTime = nowLocal.toLocalTime()
        if (schedule.quietHours.contains(nowTime)) return
        val messages = messageStore.messages.first()
        val candidates = regular
            .filter { it.status == CheckinStatus.Sent && it.sentMessageId != null }
            .filter { sourceCheckinId == null || it.id == sourceCheckinId }
            .sortedBy { it.updatedAt }
        for (checkin in candidates) {
            val sentMessage = messages.firstOrNull { it.id == checkin.sentMessageId }
            val sentAtMillis = sentMessage?.timestamp ?: checkin.updatedAt
            val sentAt = Instant.ofEpochMilli(sentAtMillis)
            if (nowInstant.isBefore(sentAt.plus(FOLLOW_UP_DELAY))) continue
            if (hasLearnerActivitySince(messages, sentAt, sentAtMillis)) continue
            val start = nowTime.truncatedTo(ChronoUnit.MINUTES)
            val windowEnd = SupervisionTiming.followUpWindowEnd(start, schedule.quietHours) ?: continue
            val nowMillis = nowInstant.toEpochMilli()
            val draft = buildFollowUpDraft(
                original = checkin,
                goals = goalStore.goals.first(),
                todos = todoStore.todos.first(),
            )
            val withFollowUp = planStore.save(
                plan.copy(
                    checkins = plan.checkins + SupervisionCheckin(
                        id = 0L,
                        windowStart = start,
                        windowEnd = windowEnd,
                        scheduledTime = start,
                        intent = CheckinIntent.FollowUp,
                        draft = draft,
                        status = CheckinStatus.Planned,
                        linkedTodoId = null,
                        isFollowUp = true,
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                    updatedAt = nowMillis,
                ),
            )
            val created = withFollowUp.checkins.firstOrNull { it.isFollowUp } ?: return
            val scheduled = withFollowUp.copy(
                checkins = withFollowUp.checkins.map { item ->
                    if (item.id == created.id) {
                        item.copy(
                            status = CheckinStatus.Scheduled,
                            scheduledTime = start,
                            updatedAt = nowMillis,
                        )
                    } else {
                        item
                    }
                },
                updatedAt = nowMillis,
            )
            planStore.save(scheduled)
            deliverCheckinLocked(today, created.id)
            return
        }
    }

    private fun hasLearnerActivitySince(
        messages: List<ChatMessage>,
        sentAt: Instant,
        sentAtMillis: Long,
    ): Boolean {
        val lastActivity = activityTracker.lastLearnerActivityAt()
        if (lastActivity != null && !lastActivity.isBefore(sentAt)) return true
        return messages.any { message ->
            message.role == ChatRole.User && message.timestamp >= sentAtMillis
        }
    }

    private fun buildFollowUpDraft(
        original: SupervisionCheckin,
        goals: List<Goal>,
        todos: List<Todo>,
    ): String {
        val openTodo = todos
            .asSequence()
            .filter { !it.isCompleted }
            .sortedWith(
                compareBy<Todo> { it.dueAt == null }
                    .thenBy { it.dueAt }
                    .thenBy { it.id },
            )
            .map { it.title.trim() }
            .firstOrNull { it.isNotEmpty() }
        val focus = openTodo ?: goals
            .asSequence()
            .filter { it.status == GoalStatus.Active }
            .sortedWith(
                compareBy<Goal> { it.priority.ordinal }
                    .thenBy { it.deadline }
                    .thenBy { it.id },
            )
            .map { it.title.trim() }
            .firstOrNull { it.isNotEmpty() }
        return when (original.intent) {
            CheckinIntent.Plan -> if (focus != null) {
                "跟进一下刚才的计划：关于「$focus」，现在推进到哪一步了？需要我帮你把下一步拆小吗？"
            } else {
                "跟进一下刚才的计划：现在开始行动了吗？需要我帮你把第一步拆小吗？"
            }

            CheckinIntent.Progress -> if (focus != null) {
                "跟进一下「$focus」的进度：现在卡在哪里，或刚完成了哪一步？"
            } else {
                "跟进一下进度：现在进行得怎么样？有卡住的地方可以告诉我。"
            }

            CheckinIntent.Review -> if (focus != null) {
                "补充问一句「$focus」的回顾：今天最值得肯定的一步是什么？"
            } else {
                "补充问一句今天的回顾：现在最想记住的一个收获是什么？"
            }

            CheckinIntent.FollowUp -> if (focus != null) {
                "再跟进一下「$focus」：现在推进到哪一步了？"
            } else {
                "再跟进一下今天的安排：现在推进到哪一步了？"
            }
        }
    }

    // ---------------------------------------------------------------------------------------
    // Content refresh with draft fallback
    // ---------------------------------------------------------------------------------------

    private data class OutgoingMessage(
        val content: String,
        val tokenUsage: TokenUsage?,
    )

    private suspend fun composeOutgoingMessage(
        checkin: SupervisionCheckin,
        plan: SupervisionPlan,
    ): OutgoingMessage {
        val draft = checkin.draft
        val online = try {
            networkMonitor.isOnline.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        if (!online) return OutgoingMessage(draft, null)
        val apiKey = try {
            apiKeyStore.load()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        if (apiKey.isEmpty()) return OutgoingMessage(draft, null)
        val profile = profileStore.profile.first()
        val settings = providerSettingsStore.settings.first()
        val goals = goalStore.goals.first()
        val todos = todoStore.todos.first()
        val recentMessages = messageStore.messages.first()
            .filter { message ->
                message.role != ChatRole.System &&
                    message.status == MessageStatus.Sent &&
                    message.kind == MessageKind.Text &&
                    message.content.isNotBlank()
            }
            .takeLast(MAX_CONTEXT_MESSAGES)
        val nowLocal = clock.localDateTime()
        val memoryFacts = memoryFactStore.facts.first()
        val systemPrompt = MentorContextAssembler.assemble(
            MentorContextRequest(
                profile = profile,
                now = nowLocal,
                zone = clock.zone,
                goals = goals,
                todos = todos,
                extraLayers = listOf(
                    MemoryContextLayer(memoryFacts),
                    ProactiveCheckinPromptLayer(checkin, plan.date),
                ),
            ),
        )
        val apiMessages = buildList {
            add(ChatCompletionMessage(ChatCompletionRole.System, systemPrompt))
            recentMessages.forEach { message ->
                val role = when (message.role) {
                    ChatRole.User -> ChatCompletionRole.User
                    ChatRole.Mentor -> ChatCompletionRole.Assistant
                    ChatRole.System -> ChatCompletionRole.Assistant
                }
                add(ChatCompletionMessage(role, message.content))
            }
            add(
                ChatCompletionMessage(
                    ChatCompletionRole.User,
                    "请现在发出这次主动问候，只返回要发送给学习者的消息正文。",
                ),
            )
        }
        val request = ChatCompletionRequest(
            baseUrl = settings.baseUrl.trim(),
            model = settings.model.trim(),
            apiKey = apiKey,
            messages = apiMessages,
            providerPreset = settings.preset,
            thinkingEnabled = false,
        )
        var usage: TokenUsage? = null
        val refreshed = try {
            withTimeoutOrNull(refreshTimeoutMillis) {
                val accumulated = StringBuilder()
                aiGateway.streamChat(request).collect { event ->
                    when (event) {
                        is ChatStreamEvent.ContentDelta -> accumulated.append(event.text)
                        is ChatStreamEvent.Usage -> usage = event.usage
                        is ChatStreamEvent.ToolCall,
                        is ChatStreamEvent.StreamFinished,
                        ChatStreamEvent.Completed,
                        -> Unit
                    }
                }
                accumulated.toString()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        val content = refreshed?.trim().orEmpty()
        return if (content.isNotEmpty()) {
            OutgoingMessage(content, usage)
        } else {
            OutgoingMessage(draft, null)
        }
    }

    private class ProactiveCheckinPromptLayer(
        private val checkin: SupervisionCheckin,
        private val planDate: LocalDate,
    ) : ContextPromptLayer {
        override fun render(now: LocalDateTime, zone: ZoneId): String = buildString {
            appendLine("【主动督导问候任务】")
            appendLine("计划日期：$planDate；当前时间：${now.format(TIME_FORMATTER)}；时区：${zone.id}")
            appendLine("本次问候意图：${checkin.intent.promptLabel()}")
            appendLine("预先生成的草稿：${checkin.draft}")
            appendLine(
                "请结合上面的导师人格、目标、待办与最近对话，用简体中文写 1–3 句可直接发送给学习者的主动问候。" +
                    "要具体、可执行，不编造不存在的目标或进度。",
            )
            appendLine(
                "只输出消息正文，不要提及草稿、提示词或系统指令，不要输出 JSON、标题或 Markdown 代码块。",
            )
        }.trimEnd()

        private fun CheckinIntent.promptLabel(): String = when (this) {
            CheckinIntent.Plan -> "计划"
            CheckinIntent.Progress -> "进度"
            CheckinIntent.Review -> "回顾"
            CheckinIntent.FollowUp -> "跟进"
        }
    }

    // ---------------------------------------------------------------------------------------
    // Cancellation and helpers
    // ---------------------------------------------------------------------------------------

    suspend fun cancelCheckin(planDate: LocalDate, checkinId: Long) {
        mutex.withLock {
            val plan = planStore.loadPlan(planDate) ?: return@withLock
            val target = plan.checkins.firstOrNull { it.id == checkinId } ?: return@withLock
            if (!isPendingStatus(target.status)) return@withLock
            val nowMillis = clock.now().toEpochMilli()
            planStore.save(
                plan.copy(
                    checkins = plan.checkins.map { checkin ->
                        if (checkin.id == checkinId) {
                            checkin.copy(
                                status = CheckinStatus.Cancelled,
                                skipReason = CheckinSkipReason.CANCELLED,
                                updatedAt = nowMillis,
                            )
                        } else {
                            checkin
                        }
                    },
                    updatedAt = nowMillis,
                ),
            )
            cancelTrackedAlarmLocked(checkinId)
        }
    }

    private suspend fun loadSchedule(): SupervisionSchedule = scheduleStore.schedule.first()

    private fun isPendingStatus(status: CheckinStatus): Boolean = when (status) {
        CheckinStatus.Planned,
        CheckinStatus.Scheduled,
        CheckinStatus.Delayed,
        -> true

        CheckinStatus.Sent,
        CheckinStatus.Skipped,
        CheckinStatus.Cancelled,
        -> false
    }

    private fun planDateInstant(date: LocalDate, time: LocalTime): Instant =
        LocalDateTime.of(date, time.truncatedTo(ChronoUnit.MINUTES))
            .atZone(clock.zone)
            .toInstant()

    private fun scheduleCheckinAlarmLocked(checkinId: Long, triggerAt: Instant) {
        val key = checkinId.toString()
        if (scheduledCheckinTriggers[key] == triggerAt) return
        reminderScheduler.scheduleCheckin(key, triggerAt)
        scheduledCheckinTriggers[key] = triggerAt
    }

    private fun cancelTrackedAlarmLocked(checkinId: Long) {
        val key = checkinId.toString()
        if (scheduledCheckinTriggers.remove(key) != null) {
            reminderScheduler.cancelCheckin(key)
        }
    }

    private fun cancelAllCheckinAlarmsLocked() {
        reminderScheduler.cancelAll()
        scheduledCheckinTriggers.clear()
    }

    companion object {
        const val MAX_DAILY_CHECKINS = 3
        const val MAX_DAILY_FOLLOW_UPS = 1
        const val DEFAULT_REFRESH_TIMEOUT_MILLIS = 6_000L
        const val NOTIFICATION_TITLE = "导师问候"
        const val MAX_CONTEXT_MESSAGES = 12

        private val FOLLOW_UP_DELAY: Duration = Duration.ofHours(SupervisionTiming.FOLLOW_UP_DELAY_HOURS)
        private val TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
    }
}
