package io.github.surang.mentorloop.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Production scheduler:
 * - check-in delivery uses exact AlarmManager alarms when exact-alarm special access is granted,
 *   otherwise falls back to inexact allow-while-idle alarms (the UI explains the reduced
 *   reliability);
 * - nightly plan generation and periodic maintenance use WorkManager;
 * - follow-up evaluation uses a one-time WorkManager job due two hours after delivery.
 */
class AndroidReminderScheduler(
    context: Context,
    private val permissionState: PermissionState,
) : ReminderScheduler {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val workManager: WorkManager? = runCatching { WorkManager.getInstance(appContext) }.getOrNull()
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun scheduleCheckin(checkinId: String, triggerAt: Instant) {
        val manager = alarmManager ?: return
        val pending = checkinPendingIntent(checkinId, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val triggerMillis = triggerAt.toEpochMilli()
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (permissionState.exactAlarmsGranted && runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false))
        val scheduled = runCatching {
            if (canExact) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            }
        }.isSuccess
        if (!scheduled) {
            runCatching { manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending) }
        }
        rememberId(KEY_CHECKIN_IDS, checkinId)
    }

    override fun cancelCheckin(checkinId: String) {
        val pending = checkinPendingIntent(checkinId, PendingIntent.FLAG_NO_CREATE)
        if (pending != null) {
            runCatching { alarmManager?.cancel(pending) }
            pending.cancel()
        }
        forgetId(KEY_CHECKIN_IDS, checkinId)
    }

    override fun cancelAll() {
        val ids = prefs.getStringSet(KEY_CHECKIN_IDS, emptySet()).orEmpty().toList()
        ids.forEach { id ->
            val pending = checkinPendingIntent(id, PendingIntent.FLAG_NO_CREATE)
            if (pending != null) {
                runCatching { alarmManager?.cancel(pending) }
                pending.cancel()
            }
        }
        prefs.edit().remove(KEY_CHECKIN_IDS).apply()
    }

    override fun scheduleFollowupCheck(checkinId: String, triggerAt: Instant) {
        val delay = (triggerAt.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<FollowupCheckWorker>()
            .setInputData(
                Data.Builder()
                    .putString(FollowupCheckWorker.KEY_SOURCE_CHECKIN_ID, checkinId)
                    .build(),
            )
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(TAG_FOLLOWUP)
            .build()
        workManager?.enqueueUniqueWork(
            "$UNIQUE_FOLLOWUP_PREFIX$checkinId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override fun cancelFollowupCheck(checkinId: String) {
        workManager?.cancelUniqueWork("$UNIQUE_FOLLOWUP_PREFIX$checkinId")
    }

    override fun scheduleNightlyPlan(triggerAt: Instant) {
        val delay = (triggerAt.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = PeriodicWorkRequestBuilder<NightlyPlanWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(TAG_NIGHTLY)
            .build()
        workManager?.enqueueUniquePeriodicWork(
            UNIQUE_NIGHTLY,
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            request,
        )
    }

    override fun cancelNightlyPlan() {
        workManager?.cancelUniqueWork(UNIQUE_NIGHTLY)
    }

    override fun schedulePeriodicMaintenance() {
        val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(15, TimeUnit.MINUTES)
            .addTag(TAG_MAINTENANCE)
            .build()
        workManager?.enqueueUniquePeriodicWork(
            UNIQUE_MAINTENANCE,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    override fun cancelPeriodicMaintenance() {
        workManager?.cancelUniqueWork(UNIQUE_MAINTENANCE)
    }

    override fun cancelAllFollowupChecks() {
        workManager?.cancelAllWorkByTag(TAG_FOLLOWUP)
    }

    override fun cancelAllScheduling() {
        cancelAll()
        workManager?.cancelAllWorkByTag(TAG_FOLLOWUP)
        workManager?.cancelAllWorkByTag(TAG_NIGHTLY)
        workManager?.cancelAllWorkByTag(TAG_MAINTENANCE)
        cancelNightlyPlan()
        cancelPeriodicMaintenance()
    }

    private fun checkinPendingIntent(checkinId: String, flags: Int): PendingIntent? {
        val intent = Intent(appContext, CheckinAlarmReceiver::class.java).apply {
            action = CheckinAlarmReceiver.ACTION_DELIVER_CHECKIN
            putExtra(CheckinAlarmReceiver.EXTRA_CHECKIN_ID, checkinId)
        }
        val requestCode = checkinId.hashCode()
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            flags or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun rememberId(key: String, id: String) {
        val current = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        if (current.add(id)) {
            prefs.edit().putStringSet(key, current).apply()
        }
    }

    private fun forgetId(key: String, id: String) {
        val current = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        if (current.remove(id)) {
            prefs.edit().putStringSet(key, current).apply()
        }
    }

    companion object {
        const val UNIQUE_NIGHTLY = "mentorloop-nightly-plan"
        const val UNIQUE_MAINTENANCE = "mentorloop-maintenance"
        const val UNIQUE_FOLLOWUP_PREFIX = "mentorloop-followup-"
        const val TAG_NIGHTLY = "mentorloop-nightly"
        const val TAG_MAINTENANCE = "mentorloop-maintenance"
        const val TAG_FOLLOWUP = "mentorloop-followup"
        private const val PREFS_NAME = "mentorloop_reminders"
        private const val KEY_CHECKIN_IDS = "checkin_alarm_ids"
    }
}
