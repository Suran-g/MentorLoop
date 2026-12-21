package io.github.surang.mentorloop.testing

import android.app.Activity
import android.content.Context
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.BackupFileEvent
import io.github.surang.mentorloop.platform.BackupFileGateway
import io.github.surang.mentorloop.platform.ImagePickResult
import io.github.surang.mentorloop.platform.ImagePicker
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionActions
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class FakeClock(
    private var current: Instant,
    override var zone: ZoneId = ZoneId.of("Asia/Shanghai"),
) : AppClock {
    override fun now(): Instant = current

    fun advanceBy(duration: Duration) {
        current = current.plus(duration)
    }

    fun setTo(localDateTime: LocalDateTime) {
        current = localDateTime.atZone(zone).toInstant()
    }

    fun setInstant(instant: Instant) {
        current = instant
    }
}

class FakeRandomSource : RandomSource {
    private val queuedValues = ArrayDeque<Int>()
    val requestedRanges = mutableListOf<IntRange>()

    fun enqueue(vararg values: Int) {
        queuedValues.addAll(values.toList())
    }

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        requestedRanges += fromInclusive until untilExclusive
        val value = queuedValues.removeFirstOrNull() ?: fromInclusive
        return value.coerceIn(fromInclusive, untilExclusive - 1)
    }
}

class FakeReminderScheduler : ReminderScheduler {
    data class ScheduledCheckin(val checkinId: String, val triggerAt: Instant)
    data class ScheduledFollowupCheck(val checkinId: String, val triggerAt: Instant)

    val scheduled = mutableListOf<ScheduledCheckin>()
    val cancelled = mutableListOf<String>()
    val followupChecks = mutableListOf<ScheduledFollowupCheck>()
    var nightlyTriggerAt: Instant? = null
        private set
    var nightlyScheduleCount: Int = 0
        private set
    var nightlyCancelledCount: Int = 0
        private set
    var periodicMaintenanceScheduled: Boolean = false
        private set
    var cancelAllCount: Int = 0
        private set
    var cancelAllSchedulingCount: Int = 0
        private set

    override fun scheduleCheckin(checkinId: String, triggerAt: Instant) {
        scheduled.removeAll { it.checkinId == checkinId }
        scheduled += ScheduledCheckin(checkinId, triggerAt)
    }

    override fun cancelCheckin(checkinId: String) {
        cancelled += checkinId
        scheduled.removeAll { it.checkinId == checkinId }
    }

    override fun cancelAll() {
        cancelAllCount += 1
        scheduled.clear()
    }

    override fun scheduleFollowupCheck(checkinId: String, triggerAt: Instant) {
        followupChecks.removeAll { it.checkinId == checkinId }
        followupChecks += ScheduledFollowupCheck(checkinId, triggerAt)
    }

    override fun cancelFollowupCheck(checkinId: String) {
        followupChecks.removeAll { it.checkinId == checkinId }
    }

    override fun scheduleNightlyPlan(triggerAt: Instant) {
        nightlyTriggerAt = triggerAt
        nightlyScheduleCount += 1
    }

    override fun cancelNightlyPlan() {
        nightlyTriggerAt = null
        nightlyCancelledCount += 1
    }

    override fun schedulePeriodicMaintenance() {
        periodicMaintenanceScheduled = true
    }

    override fun cancelPeriodicMaintenance() {
        periodicMaintenanceScheduled = false
    }

    override fun cancelAllFollowupChecks() {
        followupChecks.clear()
    }

    override fun cancelAllScheduling() {
        cancelAllSchedulingCount += 1
        cancelAllCount += 1
        scheduled.clear()
        followupChecks.clear()
        nightlyTriggerAt = null
        nightlyCancelledCount += 1
        periodicMaintenanceScheduled = false
    }
}

class FakeImagePicker : ImagePicker {
    private val channel = Channel<ImagePickResult>(Channel.BUFFERED)
    override val results: Flow<ImagePickResult> = channel.receiveAsFlow()
    var nextGalleryResult: ImagePickResult? = null
    var nextCameraResult: ImagePickResult? = null
    var galleryRequests: Int = 0
        private set
    var cameraRequests: Int = 0
        private set

    override fun pickFromGallery() {
        galleryRequests += 1
        nextGalleryResult?.let { result ->
            nextGalleryResult = null
            channel.trySend(result)
        }
    }

    override fun captureWithCamera() {
        cameraRequests += 1
        nextCameraResult?.let { result ->
            nextCameraResult = null
            channel.trySend(result)
        }
    }

    fun enqueueResult(result: ImagePickResult) {
        channel.trySend(result)
    }
}

class FakeNotifier : Notifier {
    data class Notification(
        val checkinId: String,
        val title: String,
        val body: String,
        val messageId: Long = 0L,
    )

    val notifications = mutableListOf<Notification>()
    val cancelled = mutableListOf<String>()
    var cancelAllCount: Int = 0
        private set
    var channelEnsured: Boolean = false
        private set

    override fun ensureChannel() {
        channelEnsured = true
    }

    override fun notifyCheckin(checkinId: String, messageId: Long, title: String, body: String) {
        notifications += Notification(checkinId, title, body, messageId)
    }

    override fun cancel(checkinId: String) {
        cancelled += checkinId
    }

    override fun cancelAll() {
        cancelAllCount += 1
        notifications.clear()
    }
}

class FakeBackupFileGateway : BackupFileGateway {
    private val channel = Channel<BackupFileEvent>(Channel.BUFFERED)
    override val events: Flow<BackupFileEvent> = channel.receiveAsFlow()

    val exportRequests = mutableListOf<Pair<String, String>>()
    var importRequests: Int = 0
        private set
    private val queuedExportEvents = ArrayDeque<BackupFileEvent>()
    private val queuedImportEvents = ArrayDeque<BackupFileEvent>()

    fun queueExportEvent(event: BackupFileEvent) {
        queuedExportEvents.addLast(event)
    }

    fun queueImportEvent(event: BackupFileEvent) {
        queuedImportEvents.addLast(event)
    }

    fun emit(event: BackupFileEvent) {
        channel.trySend(event)
    }

    override fun createExportDocument(fileName: String, content: String) {
        exportRequests += fileName to content
        val event = queuedExportEvents.removeFirstOrNull()
            ?: BackupFileEvent.ExportSucceeded(fileName)
        channel.trySend(event)
    }

    override fun openImportDocument() {
        importRequests += 1
        val event = queuedImportEvents.removeFirstOrNull()
            ?: BackupFileEvent.ImportCancelled
        channel.trySend(event)
    }
}

class FakePermissionState(
    override var notificationsGranted: Boolean = true,
    override var exactAlarmsGranted: Boolean = true,
    override var batteryOptimizationIgnored: Boolean = false,
) : PermissionState

/**
 * Test permission actions mutate [permissionState] synchronously so UI tests can observe grant
 * and settings flows without launching OS dialogs.
 */
class FakePermissionActions(
    private val permissionState: FakePermissionState,
) : PermissionActions {
    val requestedNotifications = mutableListOf<Boolean>()
    var notificationSettingsOpened: Int = 0
    var exactAlarmSettingsOpened: Int = 0
    var batterySettingsOpened: Int = 0
    var appDetailsOpened: Int = 0
    var oemAutostartOpened: Int = 0
    var notificationsGrantedOnRequest: Boolean = true
    var exactAlarmsGrantedOnOpen: Boolean = true
    var batteryIgnoredOnOpen: Boolean = true

    override fun requestNotificationPermission(activity: Activity?) {
        permissionState.notificationsGranted = notificationsGrantedOnRequest
        requestedNotifications += permissionState.notificationsGranted
    }

    override fun openNotificationSettings(context: Context) {
        notificationSettingsOpened += 1
        permissionState.notificationsGranted = true
    }

    override fun openExactAlarmSettings(context: Context) {
        exactAlarmSettingsOpened += 1
        permissionState.exactAlarmsGranted = exactAlarmsGrantedOnOpen
    }

    override fun openBatteryOptimizationSettings(context: Context) {
        batterySettingsOpened += 1
        permissionState.batteryOptimizationIgnored = batteryIgnoredOnOpen
    }

    override fun openAppDetailsSettings(context: Context) {
        appDetailsOpened += 1
    }

    override fun openOemAutostartSettings(context: Context): Boolean {
        oemAutostartOpened += 1
        return true
    }
}
