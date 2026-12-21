package io.github.surang.mentorloop.platform

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.surang.mentorloop.MentorLoopApplication
import kotlinx.coroutines.CancellationException

/**
 * WorkManager worker for nightly next-day plan generation (~22:00 local time).
 */
class NightlyPlanWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? MentorLoopApplication)?.container
            ?: return Result.success()
        return try {
            container.supervisionEngine.generateNightlyPlan()
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/**
 * Periodic maintenance worker: generates today's missing plan (morning/first-open fallback),
 * evaluates due follow-ups, and re-syncs pending check-ins.
 */
class MaintenanceWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? MentorLoopApplication)?.container
            ?: return Result.success()
        return try {
            container.supervisionEngine.runMaintenance()
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

/**
 * One-time worker scheduled two hours after a proactive check-in to evaluate whether a single
 * follow-up is allowed (no learner activity, outside quiet hours, within the daily cap).
 */
class FollowupCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val rawId = inputData.getString(KEY_SOURCE_CHECKIN_ID) ?: return Result.success()
        val sourceCheckinId = rawId.toLongOrNull() ?: return Result.success()
        val container = (applicationContext as? MentorLoopApplication)?.container
            ?: return Result.success()
        return try {
            container.supervisionEngine.onFollowupCheck(sourceCheckinId)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_SOURCE_CHECKIN_ID = "source_checkin_id"
    }
}
