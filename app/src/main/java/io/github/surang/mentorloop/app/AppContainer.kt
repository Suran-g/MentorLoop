package io.github.surang.mentorloop.app

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.AiProviderConfig
import io.github.surang.mentorloop.backup.DataBackupManager
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.ConversationSummaryStore
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorProfileStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.supervision.LearnerActivityTracker
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.BackupFileGateway
import io.github.surang.mentorloop.platform.ImageImporter
import io.github.surang.mentorloop.platform.ImagePicker
import io.github.surang.mentorloop.platform.NetworkMonitor
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionActions
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler

/**
 * Manual dependency-injection root and the confirmed test seam from the MVP spec.
 * Tests construct the app with a container whose external boundaries are fakes.
 */
interface AppContainer {
    val clock: AppClock
    val random: RandomSource
    val reminderScheduler: ReminderScheduler
    val notifier: Notifier
    val permissions: PermissionState
    val permissionActions: PermissionActions
    val networkMonitor: NetworkMonitor
    val learnerActivity: LearnerActivityTracker
    val supervisionEngine: SupervisionEngine
    val aiProviderConfig: AiProviderConfig
    val aiGateway: AiGateway
    val providerSettingsStore: ProviderSettingsStore
    val apiKeyStore: ApiKeyStore
    val mentorProfileStore: MentorProfileStore
    val messageStore: MessageStore
    val conversationSummaryStore: ConversationSummaryStore
    val memoryFactStore: MemoryFactStore
    val imageStore: ImageStore
    val imageImporter: ImageImporter
    val imagePicker: ImagePicker
    val goalStore: GoalStore
    val todoStore: TodoStore
    val pendingActionStore: PendingActionStore
    val supervisionPlanStore: SupervisionPlanStore
    val supervisionScheduleStore: SupervisionScheduleStore
    val transactionRunner: AppTransactionRunner
    val backupFiles: BackupFileGateway
    val dataBackup: DataBackupManager
}
