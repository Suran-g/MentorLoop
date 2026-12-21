package io.github.surang.mentorloop.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.surang.mentorloop.MentorLoopApplication
import io.github.surang.mentorloop.domain.supervision.RescheduleReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives a check-in delivery alarm and runs the delivery decision through the application
 * container. The delivery engine re-evaluates pause, quiet hours, linked todos, chat activity,
 * the daily cap, and stale windows before sending anything.
 */
class CheckinAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DELIVER_CHECKIN) return
        val checkinId = intent.getStringExtra(EXTRA_CHECKIN_ID) ?: return
        val container = (context.applicationContext as? MentorLoopApplication)?.container ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                container.supervisionEngine.onCheckinAlarm(checkinId)
            } catch (_: Exception) {
                // Delivery is best-effort and must never crash the process from a background alarm.
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_DELIVER_CHECKIN =
            "io.github.surang.mentorloop.action.DELIVER_CHECKIN"
        const val EXTRA_CHECKIN_ID = "checkin_id"
    }
}

/**
 * Reschedules alarms and WorkManager jobs after reboot, timezone changes, manual clock changes,
 * and app updates.
 */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val reason = when (action) {
            Intent.ACTION_BOOT_COMPLETED -> RescheduleReason.Reboot
            Intent.ACTION_TIMEZONE_CHANGED -> RescheduleReason.TimezoneChanged
            Intent.ACTION_TIME_CHANGED -> RescheduleReason.ClockChanged
            Intent.ACTION_MY_PACKAGE_REPLACED -> RescheduleReason.AppStart
            else -> return
        }
        val container = (context.applicationContext as? MentorLoopApplication)?.container ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                container.supervisionEngine.rescheduleAll(reason)
            } catch (_: Exception) {
                // Best-effort reschedule; the next app open or periodic maintenance retries.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
