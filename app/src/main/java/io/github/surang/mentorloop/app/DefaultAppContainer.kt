package io.github.surang.mentorloop.app

import android.content.Context
import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.AiProviderConfig
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.backup.DataBackupManager
import io.github.surang.mentorloop.backup.DefaultDataBackupManager
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.ConversationSummaryStore
import io.github.surang.mentorloop.data.DataStoreProviderSettingsStore
import io.github.surang.mentorloop.data.DataStoreSupervisionScheduleStore
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.data.KeystoreApiKeyStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.MentorProfileStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.data.RoomConversationSummaryStore
import io.github.surang.mentorloop.data.RoomGoalStore
import io.github.surang.mentorloop.data.RoomImageStore
import io.github.surang.mentorloop.data.RoomMemoryFactStore
import io.github.surang.mentorloop.data.RoomMentorProfileStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomPendingActionStore
import io.github.surang.mentorloop.data.RoomSupervisionPlanStore
import io.github.surang.mentorloop.data.RoomTodoStore
import io.github.surang.mentorloop.data.RoomTransactionRunner
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.supervision.LearnerActivityTracker
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.platform.AndroidImageImporter
import io.github.surang.mentorloop.platform.AndroidImagePicker
import io.github.surang.mentorloop.platform.AndroidNetworkMonitor
import io.github.surang.mentorloop.platform.AndroidNotifier
import io.github.surang.mentorloop.platform.AndroidPermissionActions
import io.github.surang.mentorloop.platform.AndroidPermissionState
import io.github.surang.mentorloop.platform.AndroidBackupFileGateway
import io.github.surang.mentorloop.platform.AndroidReminderScheduler
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.BackupFileGateway
import io.github.surang.mentorloop.platform.ImageImporter
import io.github.surang.mentorloop.platform.ImagePicker
import io.github.surang.mentorloop.platform.NetworkMonitor
import io.github.surang.mentorloop.platform.Notifier
import io.github.surang.mentorloop.platform.PermissionActions
import io.github.surang.mentorloop.platform.PermissionState
import io.github.surang.mentorloop.platform.RandomSource
import io.github.surang.mentorloop.platform.RealRandomSource
import io.github.surang.mentorloop.platform.ReminderScheduler
import io.github.surang.mentorloop.platform.SystemAppClock

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext
    private val database = MentorLoopDatabase.get(appContext)

    override val clock: AppClock = SystemAppClock()
    override val random: RandomSource = RealRandomSource()
    override val permissions: PermissionState = AndroidPermissionState(appContext)
    override val permissionActions: PermissionActions = AndroidPermissionActions()
    override val reminderScheduler: ReminderScheduler =
        AndroidReminderScheduler(appContext, permissions)
    override val notifier: Notifier = AndroidNotifier(appContext)
    override val networkMonitor: NetworkMonitor = AndroidNetworkMonitor(appContext)
    override val providerSettingsStore: ProviderSettingsStore =
        DataStoreProviderSettingsStore(appContext)
    override val apiKeyStore: ApiKeyStore = KeystoreApiKeyStore(appContext)
    override val mentorProfileStore: MentorProfileStore = RoomMentorProfileStore(database)
    override val imageStore: ImageStore = RoomImageStore(database, appContext)
    override val messageStore: MessageStore = RoomMessageStore(database, imageStore)
    override val conversationSummaryStore: ConversationSummaryStore =
        RoomConversationSummaryStore(database)
    override val memoryFactStore: MemoryFactStore = RoomMemoryFactStore(database)
    override val imageImporter: ImageImporter = AndroidImageImporter(
        context = appContext,
        imageStore = imageStore,
        nowMillis = { clock.now().toEpochMilli() },
    )
    override val imagePicker: ImagePicker = AndroidImagePicker(appContext)
    override val goalStore: GoalStore = RoomGoalStore(database)
    override val todoStore: TodoStore = RoomTodoStore(appContext)
    override val pendingActionStore: PendingActionStore = RoomPendingActionStore(appContext)
    override val supervisionPlanStore: SupervisionPlanStore = RoomSupervisionPlanStore(appContext)
    override val supervisionScheduleStore: SupervisionScheduleStore =
        DataStoreSupervisionScheduleStore(appContext)
    override val transactionRunner: AppTransactionRunner =
        RoomTransactionRunner(database)
    override val backupFiles: BackupFileGateway = AndroidBackupFileGateway(appContext)
    override val learnerActivity: LearnerActivityTracker = LearnerActivityTracker(clock)
    override val aiProviderConfig: AiProviderConfig = AiProviderConfig(
        baseUrl = DEFAULT_BASE_URL,
        model = DEFAULT_MODEL,
    )
    override val aiGateway: AiGateway = OpenAiCompatibleGateway(aiProviderConfig)
    override val supervisionEngine: SupervisionEngine = SupervisionEngine(
        clock = clock,
        random = random,
        scheduleStore = supervisionScheduleStore,
        planStore = supervisionPlanStore,
        todoStore = todoStore,
        messageStore = messageStore,
        profileStore = mentorProfileStore,
        providerSettingsStore = providerSettingsStore,
        apiKeyStore = apiKeyStore,
        goalStore = goalStore,
        aiGateway = aiGateway,
        networkMonitor = networkMonitor,
        reminderScheduler = reminderScheduler,
        notifier = notifier,
        permissions = permissions,
        activityTracker = learnerActivity,
        memoryFactStore = memoryFactStore,
    )
    override val dataBackup: DataBackupManager = DefaultDataBackupManager(
        clock = clock,
        profileStore = mentorProfileStore,
        goalStore = goalStore,
        todoStore = todoStore,
        messageStore = messageStore,
        pendingActionStore = pendingActionStore,
        planStore = supervisionPlanStore,
        memoryFactStore = memoryFactStore,
        summaryStore = conversationSummaryStore,
        providerSettingsStore = providerSettingsStore,
        scheduleStore = supervisionScheduleStore,
        imageStore = imageStore,
        apiKeyStore = apiKeyStore,
        transactionRunner = transactionRunner,
        supervisionEngine = supervisionEngine,
        notifier = notifier,
    )

    companion object {
        const val DEFAULT_BASE_URL = "https://api.deepseek.com"
        const val DEFAULT_MODEL = "deepseek-flash"
    }
}
