package io.github.surang.mentorloop.testing

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.AiProviderConfig
import io.github.surang.mentorloop.ai.OpenAiCompatibleGateway
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.app.AppTransactionRunner
import io.github.surang.mentorloop.app.ImmediateAppTransactionRunner
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.backup.DataBackupManager
import io.github.surang.mentorloop.backup.DefaultDataBackupManager
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.ConversationSummaryStore
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.data.InMemoryApiKeyStore
import io.github.surang.mentorloop.data.InMemoryConversationSummaryStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryImageStore
import io.github.surang.mentorloop.data.InMemoryMemoryFactStore
import io.github.surang.mentorloop.data.InMemoryMentorProfileStore
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryProviderSettingsStore
import io.github.surang.mentorloop.data.InMemorySupervisionPlanStore
import io.github.surang.mentorloop.data.InMemorySupervisionScheduleStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorProfileStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.FallbackPlanFactory
import io.github.surang.mentorloop.domain.supervision.LearnerActivityTracker
import io.github.surang.mentorloop.domain.supervision.SupervisionEngine
import io.github.surang.mentorloop.platform.AndroidImageImporter
import io.github.surang.mentorloop.platform.FakeNetworkMonitor
import io.github.surang.mentorloop.platform.ImageImporter
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import java.time.Instant
import java.time.ZoneId

/**
 * Test container wiring every external boundary to fakes, including a local
 * OpenAI-compatible HTTP server (MockWebServer) acting as the model provider.
 */
class TestAppContainer(
    val server: MockWebServer = MockWebServer(),
    settingsStore: ProviderSettingsStore? = null,
    profileStore: MentorProfileStore? = null,
    messageStore: MessageStore? = null,
    conversationSummaryStore: ConversationSummaryStore? = null,
    memoryFactStore: MemoryFactStore? = null,
    imageStore: ImageStore? = null,
    imageImporter: ImageImporter? = null,
    goalStore: GoalStore? = null,
    todoStore: TodoStore? = null,
    pendingActionStore: PendingActionStore? = null,
    planStore: SupervisionPlanStore? = null,
    scheduleStore: SupervisionScheduleStore? = null,
    override val apiKeyStore: ApiKeyStore = InMemoryApiKeyStore(),
    httpClient: OkHttpClient = OpenAiCompatibleGateway.defaultHttpClient(),
) : AppContainer {
    override val clock = FakeClock(
        current = Instant.parse("2026-12-20T00:10:00Z"), // 08:10 in Asia/Shanghai
        zone = ZoneId.of("Asia/Shanghai"),
    )
    override val random = FakeRandomSource()
    override val reminderScheduler = FakeReminderScheduler()
    override val notifier = FakeNotifier()
    override val permissions = FakePermissionState()
    override val permissionActions = FakePermissionActions(permissions)
    override val networkMonitor = FakeNetworkMonitor()
    override val providerSettingsStore: ProviderSettingsStore
    override val mentorProfileStore: MentorProfileStore
    override val messageStore: MessageStore
    override val conversationSummaryStore: ConversationSummaryStore
    override val memoryFactStore: MemoryFactStore
    override val imageStore: ImageStore
    override val imageImporter: ImageImporter
    override val imagePicker: FakeImagePicker = FakeImagePicker()
    override val goalStore: GoalStore
    override val todoStore: TodoStore
    override val pendingActionStore: PendingActionStore
    override val supervisionPlanStore: SupervisionPlanStore
    override val supervisionScheduleStore: SupervisionScheduleStore
    override val transactionRunner: AppTransactionRunner = ImmediateAppTransactionRunner
    override val backupFiles: FakeBackupFileGateway = FakeBackupFileGateway()
    override val learnerActivity: LearnerActivityTracker
    override val aiProviderConfig: AiProviderConfig
    override val aiGateway: AiGateway
    override val supervisionEngine: SupervisionEngine
    override val dataBackup: DataBackupManager

    init {
        server.start()
        providerSettingsStore = settingsStore ?: InMemoryProviderSettingsStore()
        mentorProfileStore = profileStore ?: InMemoryMentorProfileStore()
        val resolvedImageStore = imageStore ?: InMemoryImageStore()
        this.imageStore = resolvedImageStore
        this.messageStore = messageStore ?: InMemoryMessageStore(imageStore = resolvedImageStore)
        this.conversationSummaryStore =
            conversationSummaryStore ?: InMemoryConversationSummaryStore()
        this.memoryFactStore = memoryFactStore ?: InMemoryMemoryFactStore()
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        this.imageImporter = imageImporter ?: AndroidImageImporter(
            context = appContext,
            imageStore = resolvedImageStore,
            nowMillis = { clock.now().toEpochMilli() },
        )
        this.goalStore = goalStore ?: InMemoryGoalStore()
        this.todoStore = todoStore ?: InMemoryTodoStore()
        this.pendingActionStore = pendingActionStore ?: InMemoryPendingActionStore()
        this.supervisionScheduleStore = scheduleStore ?: InMemorySupervisionScheduleStore()
        // Seeded tests start with a real persisted fallback plan for the fake clock's local day.
        // Passing an explicit planStore (including an empty one) opts into first-open generation.
        this.supervisionPlanStore = planStore ?: InMemorySupervisionPlanStore(
            initialPlans = listOf(
                FallbackPlanFactory.create(
                    targetDate = clock.localDate(),
                    schedule = SupervisionSchedule(),
                    nowMillis = clock.now().toEpochMilli(),
                ),
            ),
        )
        learnerActivity = LearnerActivityTracker(clock)
        aiProviderConfig = AiProviderConfig(
            baseUrl = server.url("/").toString().trimEnd('/'),
            model = "deepseek-flash",
        )
        aiGateway = OpenAiCompatibleGateway(aiProviderConfig, httpClient)
        supervisionEngine = SupervisionEngine(
            clock = clock,
            random = random,
            scheduleStore = supervisionScheduleStore,
            planStore = supervisionPlanStore,
            todoStore = this.todoStore,
            messageStore = this.messageStore,
            profileStore = mentorProfileStore,
            providerSettingsStore = providerSettingsStore,
            apiKeyStore = apiKeyStore,
            goalStore = this.goalStore,
            aiGateway = aiGateway,
            networkMonitor = networkMonitor,
            reminderScheduler = reminderScheduler,
            notifier = notifier,
            permissions = permissions,
            activityTracker = learnerActivity,
            memoryFactStore = this.memoryFactStore,
        )
        dataBackup = DefaultDataBackupManager(
            clock = clock,
            profileStore = mentorProfileStore,
            goalStore = this.goalStore,
            todoStore = this.todoStore,
            messageStore = this.messageStore,
            pendingActionStore = this.pendingActionStore,
            planStore = this.supervisionPlanStore,
            memoryFactStore = this.memoryFactStore,
            summaryStore = this.conversationSummaryStore,
            providerSettingsStore = providerSettingsStore,
            scheduleStore = supervisionScheduleStore,
            imageStore = resolvedImageStore,
            apiKeyStore = apiKeyStore,
            transactionRunner = transactionRunner,
            supervisionEngine = supervisionEngine,
            notifier = notifier,
        )
    }

    fun shutdown() {
        server.shutdown()
    }
}
