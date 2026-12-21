package io.github.surang.mentorloop.platform

import java.time.Instant

/**
 * Scheduling boundary for proactive supervision:
 * - check-in delivery is scheduled through exact alarms when permitted, with an inexact fallback;
 * - nightly next-day plan generation and periodic maintenance/follow-up evaluation use WorkManager
 *   in production.
 */
interface ReminderScheduler {
    fun scheduleCheckin(checkinId: String, triggerAt: Instant)
    fun cancelCheckin(checkinId: String)

    /** Cancels all pending check-in delivery alarms (not background WorkManager jobs). */
    fun cancelAll()

    fun scheduleFollowupCheck(checkinId: String, triggerAt: Instant) {}
    fun cancelFollowupCheck(checkinId: String) {}

    fun scheduleNightlyPlan(triggerAt: Instant) {}
    fun cancelNightlyPlan() {}

    fun schedulePeriodicMaintenance() {}
    fun cancelPeriodicMaintenance() {}

    /** Cancels every follow-up evaluation job registered for proactive check-ins. */
    fun cancelAllFollowupChecks() {}

    /**
     * Cancels all alarms and background work owned by supervision: check-in alarms, follow-up
     * jobs, nightly plan generation, and periodic maintenance.
     */
    fun cancelAllScheduling() {
        cancelAll()
        cancelAllFollowupChecks()
        cancelNightlyPlan()
        cancelPeriodicMaintenance()
    }
}

object NoOpReminderScheduler : ReminderScheduler {
    override fun scheduleCheckin(checkinId: String, triggerAt: Instant) = Unit
    override fun cancelCheckin(checkinId: String) = Unit
    override fun cancelAll() = Unit
}
