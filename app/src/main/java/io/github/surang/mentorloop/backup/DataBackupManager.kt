package io.github.surang.mentorloop.backup

import io.github.surang.mentorloop.app.AppTransactionRunner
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
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Application-level backup boundary used by Settings and seam tests. Export is a complete
 * non-secret snapshot serialized by [ExportCodec]; import replaces every local data collection
 * transactionally (with rollback on failure), preserves the current API key, clears unreferenced
 * old image files, and re-syncs supervision scheduling. Clear-all wipes all stores, settings,
 * images, the encrypted API key, alarms/work, and notifications.
 */
interface DataBackupManager {
    suspend fun buildExportJson(): String

    suspend fun snapshot(): BackupData

    suspend fun replaceAll(data: BackupData)

    suspend fun clearAll()
}

class DefaultDataBackupManager(
    private val clock: AppClock,
    private val profileStore: MentorProfileStore,
    private val goalStore: GoalStore,
    private val todoStore: TodoStore,
    private val messageStore: MessageStore,
    private val pendingActionStore: PendingActionStore,
    private val planStore: SupervisionPlanStore,
    private val memoryFactStore: MemoryFactStore,
    private val summaryStore: ConversationSummaryStore,
    private val providerSettingsStore: ProviderSettingsStore,
    private val scheduleStore: SupervisionScheduleStore,
    private val imageStore: ImageStore,
    private val apiKeyStore: ApiKeyStore,
    private val transactionRunner: AppTransactionRunner,
    private val supervisionEngine: SupervisionEngine,
    private val notifier: Notifier,
) : DataBackupManager {
    private val mutex = Mutex()

    override suspend fun buildExportJson(): String =
        ExportCodec.encode(
            data = snapshot(),
            exportedAtMillis = clock.now().toEpochMilli(),
            appVersion = APP_VERSION,
        )

    override suspend fun snapshot(): BackupData = readSnapshot()

    private suspend fun readSnapshot(): BackupData = BackupData(
        mentorProfile = profileStore.profile.first(),
        goals = goalStore.loadAll(),
        todos = todoStore.loadAll(),
        messages = messageStore.messages.first(),
        pendingActions = pendingActionStore.loadAll(),
        supervisionPlans = planStore.plans.first(),
        memoryFacts = memoryFactStore.loadAll(),
        conversationSummary = summaryStore.load(),
        providerSettings = providerSettingsStore.settings.first(),
        supervisionSchedule = scheduleStore.schedule.first(),
    )

    override suspend fun replaceAll(data: BackupData) = mutex.withLock {
        val previous = readSnapshot()
        try {
            transactionRunner.run {
                applyAll(data)
            }
        } catch (error: CancellationException) {
            withContext(NonCancellable) {
                rollbackTo(previous)
            }
            throw error
        } catch (error: Exception) {
            rollbackTo(previous)
            throw error
        }
        // API key is intentionally untouched (exports exclude it). Images are not part of the
        // document, so all old local image files are unreferenced after a replace-all import.
        notifier.cancelAll()
        imageStore.clearAll()
        supervisionEngine.onDataReplaced()
    }

    private suspend fun applyAll(data: BackupData) {
        messageStore.replaceAll(data.messages)
        pendingActionStore.replaceAll(data.pendingActions)
        memoryFactStore.replaceAll(data.memoryFacts)
        planStore.replaceAll(data.supervisionPlans)
        summaryStore.clear()
        data.conversationSummary?.let { summaryStore.save(it) }
        // Todos reference goals via a foreign key: clear old todos before replacing goals, then
        // insert the imported todos against the imported goals.
        todoStore.replaceAll(emptyList())
        goalStore.replaceAll(data.goals)
        todoStore.replaceAll(data.todos)
        profileStore.save(data.mentorProfile)
        providerSettingsStore.save(data.providerSettings)
        scheduleStore.save(data.supervisionSchedule)
    }

    private suspend fun rollbackTo(previous: BackupData) {
        try {
            transactionRunner.run {
                applyAll(previous)
            }
        } catch (_: Exception) {
            runCatching { applyAll(previous) }
        }
    }

    override suspend fun clearAll() = mutex.withLock {
        supervisionEngine.onDataCleared()
        notifier.cancelAll()
        transactionRunner.run {
            messageStore.clear()
            pendingActionStore.clear()
            memoryFactStore.clear()
            planStore.clear()
            summaryStore.clear()
            todoStore.clear()
            goalStore.clear()
            profileStore.clear()
        }
        providerSettingsStore.clear()
        scheduleStore.clear()
        apiKeyStore.clear()
        imageStore.clearAll()
    }
}
