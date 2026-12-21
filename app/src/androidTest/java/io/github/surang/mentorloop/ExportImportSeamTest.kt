package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.backup.BackupData
import io.github.surang.mentorloop.backup.ExportCodec
import io.github.surang.mentorloop.backup.ExportParseResult
import io.github.surang.mentorloop.backup.IMAGE_OMITTED_PLACEHOLDER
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
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorProfile
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.ProcessedImage
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.platform.BackupFileError
import io.github.surang.mentorloop.platform.BackupFileEvent
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ExportImportSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val containers = mutableListOf<TestAppContainer>()

    @After
    fun tearDown() {
        containers.forEach { runCatching { it.shutdown() } }
        containers.clear()
    }

    private fun newContainer(
        settingsStore: InMemoryProviderSettingsStore? = null,
        profileStore: InMemoryMentorProfileStore? = null,
        messageStore: InMemoryMessageStore? = null,
        summaryStore: InMemoryConversationSummaryStore? = null,
        memoryStore: InMemoryMemoryFactStore? = null,
        imageStore: InMemoryImageStore? = null,
        goalStore: InMemoryGoalStore? = null,
        todoStore: InMemoryTodoStore? = null,
        pendingActionStore: InMemoryPendingActionStore? = null,
        planStore: InMemorySupervisionPlanStore? = null,
        scheduleStore: InMemorySupervisionScheduleStore? = null,
        apiKeyStore: InMemoryApiKeyStore? = null,
        goalStoreOverride: io.github.surang.mentorloop.data.GoalStore? = null,
    ): TestAppContainer = TestAppContainer(
        settingsStore = settingsStore,
        profileStore = profileStore,
        messageStore = messageStore,
        conversationSummaryStore = summaryStore,
        memoryFactStore = memoryStore,
        imageStore = imageStore,
        goalStore = goalStoreOverride ?: goalStore,
        todoStore = todoStore,
        pendingActionStore = pendingActionStore,
        planStore = planStore,
        scheduleStore = scheduleStore,
        apiKeyStore = apiKeyStore ?: InMemoryApiKeyStore(),
    ).also { containers += it }

    private fun openSettings() {
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForText(text: String, substring: Boolean = true, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun exportViaUi(container: TestAppContainer): Pair<String, String> {
        val before = container.backupFiles.exportRequests.size
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_JSON)
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_DIALOG)
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_CONFIRM)
            .performClick()
        composeRule.waitUntil(10_000) {
            container.backupFiles.exportRequests.size > before
        }
        return container.backupFiles.exportRequests.last()
    }

    private fun importJsonViaUi(container: TestAppContainer, json: String, fileName: String = "backup.json") {
        container.backupFiles.queueImportEvent(
            BackupFileEvent.ImportSucceeded(content = json, fileName = fileName),
        )
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_JSON)
            .performScrollTo()
            .performClick()
    }

    private fun waitForStore(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching { condition() }.getOrDefault(false)
        }
    }

    private fun editableText(tag: String): String {
        val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config[SemanticsProperties.EditableText].text
    }

    @Test
    fun exportContainsAllDataExcludesKeyAndImagesShowsPlaintextWarningAndReflectsDeletion() = runBlocking {
        val imageStore = InMemoryImageStore()
        val attachment = imageStore.storeProcessed(
            ProcessedImage(
                bytes = "fake-jpeg-binary-should-not-export".toByteArray(),
                mimeType = "image/jpeg",
                width = 100,
                height = 80,
            ),
            createdAt = 100L,
        )
        val profile = InMemoryMentorProfileStore(
            initial = MentorProfile(
                name = "导出测试导师",
                relationship = "学习教练",
                strictness = 4,
                presetOrigin = MentorPresetOrigin.StrictCoach,
                updatedAt = 111L,
            ),
        )
        val goals = InMemoryGoalStore(
            initial = listOf(
                Goal(
                    id = 7L,
                    title = "概率论期末复习",
                    description = "系统复习",
                    category = "数学",
                    deadline = LocalDate.of(2027, 1, 12),
                    priority = GoalPriority.High,
                    status = GoalStatus.Active,
                    createdAt = 200L,
                    updatedAt = 201L,
                ),
            ),
        )
        val todos = InMemoryTodoStore(
            initial = listOf(
                Todo(
                    id = 20L,
                    goalId = 7L,
                    title = "复习条件概率",
                    notes = "第三章",
                    dueAt = LocalDateTime.of(2026, 12, 20, 14, 0),
                    estimatedMinutes = 30,
                    createdAt = 210L,
                    updatedAt = 211L,
                ),
            ),
        )
        val messages = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 10L,
                    role = ChatRole.User,
                    content = "旧消息内容",
                    status = MessageStatus.Sent,
                    timestamp = 1000L,
                ),
                ChatMessage(
                    id = 11L,
                    role = ChatRole.User,
                    content = "图片说明",
                    status = MessageStatus.Sent,
                    timestamp = 2000L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            ),
            imageStore = imageStore,
        )
        val actions = InMemoryPendingActionStore(
            initial = listOf(
                PendingAction(
                    id = 3L,
                    toolName = "create_todo",
                    argumentsJson = "{}",
                    title = "创建待办",
                    summary = "新增待办",
                    changes = listOf(PendingActionChange(label = "标题", after = "新待办")),
                    status = PendingActionStatus.Applied,
                    createdAt = 300L,
                    resolvedAt = 301L,
                ),
            ),
        )
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(
                SupervisionPlan(
                    id = 2L,
                    date = LocalDate.of(2026, 12, 20),
                    generatedAt = 400L,
                    source = PlanSource.Fallback,
                    status = PlanStatus.Active,
                    checkins = listOf(
                        SupervisionCheckin(
                            id = 5L,
                            windowStart = LocalTime.of(7, 30),
                            windowEnd = LocalTime.of(9, 30),
                            scheduledTime = LocalTime.of(8, 10),
                            intent = CheckinIntent.Plan,
                            draft = "早上先复习概率论",
                            status = CheckinStatus.Scheduled,
                            createdAt = 401L,
                            updatedAt = 402L,
                        ),
                    ),
                    createdAt = 400L,
                    updatedAt = 402L,
                ),
            ),
        )
        val memory = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 1L,
                    category = MemoryCategory.ExamDate,
                    content = "2027 年 1 月 12 日期末考试",
                    createdAt = 500L,
                    updatedAt = 500L,
                ),
            ),
        )
        val summary = InMemoryConversationSummaryStore(
            initial = ConversationSummary(
                content = "学习者正在复习概率论。",
                lastCoveredMessageId = 10L,
                updatedAt = 600L,
            ),
        )
        val settingsStore = InMemoryProviderSettingsStore(
            initial = ProviderSettings(
                preset = ProviderPreset.Qwen,
                baseUrl = "https://example.test/v1",
                model = "qwen-plus",
            ),
        )
        val scheduleStore = InMemorySupervisionScheduleStore(
            initial = SupervisionSchedule(
                checkinsPerDay = 2,
                middayEnabled = false,
                paused = false,
            ),
        )
        val apiKeyStore = InMemoryApiKeyStore("sk-secret-key-should-not-be-exported")
        val container = newContainer(
            settingsStore = settingsStore,
            profileStore = profile,
            messageStore = messages,
            summaryStore = summary,
            memoryStore = memory,
            imageStore = imageStore,
            goalStore = goals,
            todoStore = todos,
            pendingActionStore = actions,
            planStore = planStore,
            scheduleStore = scheduleStore,
            apiKeyStore = apiKeyStore,
        )

        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_JSON)
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_DIALOG)
        composeRule.onNodeWithText("导出为明文 JSON").assertExists()
        composeRule.onNodeWithText("导出的文件是明文 JSON", substring = true).assertExists()
        composeRule.onNodeWithText("不包含 API Key 与图片文件", substring = true).assertExists()
        composeRule.onNodeWithText("请自行妥善保管", substring = true).assertExists()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_CONFIRM)
            .performClick()

        composeRule.waitUntil(10_000) { container.backupFiles.exportRequests.isNotEmpty() }
        val (fileName, json) = container.backupFiles.exportRequests.single()
        assertTrue(fileName.matches(Regex("mentorloop-backup-20261220-081000\\.json")))
        waitForText("已导出：$fileName")

        val root = MiniJson.parse(json) as Map<*, *>
        assertEquals(1L, root["schemaVersion"])
        assertEquals("2026-12-20T00:10:00Z", root["exportedAt"])
        assertEquals("0.1.0", root["appVersion"])
        assertTrue(json.contains("导出测试导师"))
        assertTrue(json.contains("概率论期末复习"))
        assertTrue(json.contains("复习条件概率"))
        assertTrue(json.contains("旧消息内容"))
        assertTrue(json.contains("创建待办"))
        assertTrue(json.contains("早上先复习概率论"))
        assertTrue(json.contains("2027 年 1 月 12 日期末考试"))
        assertTrue(json.contains("学习者正在复习概率论"))
        assertTrue(json.contains(IMAGE_OMITTED_PLACEHOLDER))
        assertTrue(json.contains("\"imageOmitted\":true"))
        assertTrue(json.contains("\"preset\":\"qwen\""))
        assertFalse(json.contains("sk-secret-key-should-not-be-exported"))
        assertFalse(json.contains(attachment.fileName))
        assertFalse(json.contains("fake-jpeg-binary-should-not-export"))
        assertFalse(json.contains("imageId"))
        assertFalse(json.lowercase().contains("apikey"))

        // Deleting a message through the chat UI must be reflected in the next export.
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("旧消息内容")
        composeRule.onNodeWithTag(MentorLoopTestTags.chatDeleteTag(10L)).performClick()
        waitForTag(MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM)
        composeRule.onNodeWithTag(MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM).performClick()
        waitForStore { runBlocking { messages.messages.first().none { it.id == 10L } } }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        val (_, secondJson) = exportViaUi(container)
        assertFalse(secondJson.contains("旧消息内容"))
        assertTrue(secondJson.contains("图片说明"))
        assertTrue(secondJson.contains(IMAGE_OMITTED_PLACEHOLDER))
        assertFalse(secondJson.contains("sk-secret-key-should-not-be-exported"))
    }

    @Test
    fun importShowsSummaryRequiresReplaceConfirmationRestoresDataAndReschedulesAcrossRestart() = runBlocking {
        val oldImageStore = InMemoryImageStore()
        val oldAttachment = oldImageStore.storeProcessed(
            ProcessedImage(byteArrayOf(1, 2, 3), "image/jpeg", 10, 10),
            createdAt = 50L,
        )
        val settingsStore = InMemoryProviderSettingsStore(
            initial = ProviderSettings(ProviderPreset.DeepSeek, "https://old.test", "old-model"),
        )
        val profileStore = InMemoryMentorProfileStore(
            initial = MentorProfile(name = "旧导师", presetOrigin = MentorPresetOrigin.Custom),
        )
        val goalStore = InMemoryGoalStore(
            initial = listOf(
                Goal(
                    id = 1L,
                    title = "旧目标",
                    deadline = LocalDate.of(2027, 1, 1),
                ),
            ),
        )
        val todoStore = InMemoryTodoStore(
            initial = listOf(Todo(id = 2L, goalId = 1L, title = "旧待办")),
        )
        val messageStore = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 3L,
                    role = ChatRole.User,
                    content = "旧消息",
                    status = MessageStatus.Sent,
                    timestamp = 10L,
                    kind = MessageKind.Image,
                    imageId = oldAttachment.id,
                ),
            ),
            imageStore = oldImageStore,
        )
        val actionStore = InMemoryPendingActionStore(
            initial = listOf(
                PendingAction(
                    id = 4L,
                    toolName = "create_goal",
                    argumentsJson = "{}",
                    title = "旧操作",
                    summary = "旧摘要",
                    createdAt = 11L,
                ),
            ),
        )
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(oldPlan(date = LocalDate.of(2026, 12, 20), checkinId = 5L, draft = "旧计划草稿")),
        )
        val memoryStore = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 6L,
                    category = MemoryCategory.Other,
                    content = "旧记忆",
                    createdAt = 12L,
                    updatedAt = 12L,
                ),
            ),
        )
        val summaryStore = InMemoryConversationSummaryStore(
            initial = ConversationSummary("旧摘要", 3L, 13L),
        )
        val scheduleStore = InMemorySupervisionScheduleStore(
            initial = SupervisionSchedule(checkinsPerDay = 1, paused = true),
        )
        val apiKeyStore = InMemoryApiKeyStore("sk-keep-current-key-000015")

        val container = newContainer(
            settingsStore = settingsStore,
            profileStore = profileStore,
            messageStore = messageStore,
            summaryStore = summaryStore,
            memoryStore = memoryStore,
            imageStore = oldImageStore,
            goalStore = goalStore,
            todoStore = todoStore,
            pendingActionStore = actionStore,
            planStore = planStore,
            scheduleStore = scheduleStore,
            apiKeyStore = apiKeyStore,
        )

        // Simulate stale pre-import scheduling and notifications that must be replaced.
        container.reminderScheduler.scheduleCheckin("old-checkin", Instant.parse("2026-12-20T01:00:00Z"))
        container.reminderScheduler.scheduleFollowupCheck("old-checkin", Instant.parse("2026-12-20T03:00:00Z"))
        container.reminderScheduler.scheduleNightlyPlan(Instant.parse("2026-12-20T14:00:00Z"))
        container.reminderScheduler.schedulePeriodicMaintenance()
        container.notifier.notifyCheckin("old-checkin", 3L, "旧通知", "旧通知内容")

        val imported = importedBackupData(paused = false)
        val importedJson = ExportCodec.encode(imported, EXPORT_MILLIS)

        var active by mutableStateOf(container)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }
        openSettings()
        importJsonViaUi(container, importedJson, "mentorloop-import.json")

        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG)
        composeRule.onNodeWithText("导入摘要").assertExists()
        composeRule.onNodeWithText("目标：1 个").assertExists()
        composeRule.onNodeWithText("待办：1 个").assertExists()
        composeRule.onNodeWithText("消息：2 条").assertExists()
        composeRule.onNodeWithText("其中图片已省略：1 条（仅保留文字占位）").assertExists()
        composeRule.onNodeWithText("督导计划：1 个（共 1 次问候）").assertExists()
        composeRule.onNodeWithText("记忆：1 条").assertExists()
        composeRule.onNodeWithText("对话摘要：有").assertExists()
        composeRule.onNodeWithText("API Key 会被保留", substring = true).assertExists()
        // Nothing has changed before explicit confirmation.
        assertEquals(listOf("旧目标"), runBlocking { goalStore.loadAll().map { it.title } })
        assertEquals("旧消息", runBlocking { messageStore.messages.first().single().content })
        assertEquals("sk-keep-current-key-000015", runBlocking { apiKeyStore.load() })

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_CONFIRM).performClick()
        waitForStore {
            runBlocking { goalStore.loadAll().map { it.title } == listOf("导入目标") }
        }
        waitForText("导入完成：已恢复全部备份数据。")

        assertTrue(runBlocking { profileStore.profile.first().name == "导入导师" })
        val restoredGoals = runBlocking { goalStore.loadAll() }
        assertEquals(1, restoredGoals.size)
        assertEquals(100L, restoredGoals.single().id)
        assertEquals(listOf("导入待办"), runBlocking { todoStore.loadAll().map { it.title } })
        val restoredMessages = runBlocking { messageStore.messages.first() }
        assertEquals(2, restoredMessages.size)
        assertEquals("导入后的消息", restoredMessages[0].content)
        assertEquals(MessageKind.Image, restoredMessages[1].kind)
        assertNull(restoredMessages[1].imageId)
        assertTrue(restoredMessages[1].content.contains(IMAGE_OMITTED_PLACEHOLDER))
        assertEquals(PendingActionStatus.Applied, runBlocking { actionStore.loadAll().single().status })
        assertEquals(listOf(601L), runBlocking { planStore.plans.first().flatMap { it.checkins }.map { it.id } })
        assertEquals(listOf("导入记忆"), runBlocking { memoryStore.loadAll().map { it.content } })
        assertEquals("导入后的摘要", runBlocking { summaryStore.load()?.content })
        assertEquals(
            ProviderSettings(ProviderPreset.OpenAi, "https://imported.test/v1", "gpt-imported"),
            runBlocking { settingsStore.settings.first() },
        )
        assertEquals(false, runBlocking { scheduleStore.schedule.first().paused })
        assertEquals(2, runBlocking { scheduleStore.schedule.first().checkinsPerDay })

        // API key is preserved; old images are cleared (images are excluded from exports).
        assertEquals("sk-keep-current-key-000015", runBlocking { apiKeyStore.load() })
        assertEquals(0, oldImageStore.attachmentCount())
        assertTrue(oldImageStore.fileNames().isEmpty())

        // Stale scheduling/notifications are cancelled and imported plan is scheduled.
        assertTrue(container.reminderScheduler.cancelAllSchedulingCount > 0)
        assertTrue(container.reminderScheduler.scheduled.any { it.checkinId == "601" })
        assertTrue(container.reminderScheduler.scheduled.none { it.checkinId == "old-checkin" })
        assertTrue(container.reminderScheduler.followupChecks.none { it.checkinId == "old-checkin" })
        assertNotNull(container.reminderScheduler.nightlyTriggerAt)
        assertTrue(container.reminderScheduler.periodicMaintenanceScheduled)
        assertTrue(container.notifier.cancelAllCount > 0)
        assertTrue(container.notifier.notifications.isEmpty())

        // UI reflects imported data; provider/persona controllers update from store flows.
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("导入后的消息")
        waitForText(IMAGE_OMITTED_PLACEHOLDER)
        composeRule.onNodeWithText("旧消息").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        waitForText("导入目标")
        composeRule.onNodeWithText("旧目标").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        waitForText("导入记忆")
        waitForText("导入导师")

        // Recreate the root with a new container over the same persisted stores (restart seam).
        val recreated = newContainer(
            settingsStore = settingsStore,
            profileStore = profileStore,
            messageStore = messageStore,
            summaryStore = summaryStore,
            memoryStore = memoryStore,
            imageStore = oldImageStore,
            goalStore = goalStore,
            todoStore = todoStore,
            pendingActionStore = actionStore,
            planStore = planStore,
            scheduleStore = scheduleStore,
            apiKeyStore = apiKeyStore,
        )
        composeRule.runOnUiThread {
            active = recreated
            generation += 1
        }
        composeRule.waitForIdle()
        runCatching { container.shutdown() }

        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_SETTINGS).performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_SCREEN)
        waitForText("导入记忆")
        composeRule.waitUntil(5_000) {
            runCatching { editableText("settings-model") == "gpt-imported" }.getOrDefault(false)
        }
        assertEquals("gpt-imported", editableText("settings-model"))
        assertEquals(
            "导入后的消息",
            runBlocking { recreated.messageStore.messages.first().first().content },
        )
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForText("导入后的消息")
        // Imported settings/paused state persisted in shared stores.
        assertEquals(false, runBlocking { recreated.supervisionScheduleStore.schedule.first().paused })
        assertEquals("sk-keep-current-key-000015", runBlocking { recreated.apiKeyStore.load() })
    }

    @Test
    fun importPausedScheduleCancelsAllSchedulingAndWorkAndClearsNotifications() = runBlocking {
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(oldPlan(date = LocalDate.of(2026, 12, 20), checkinId = 5L, draft = "旧计划")),
        )
        val container = newContainer(planStore = planStore)
        container.reminderScheduler.scheduleCheckin("old", Instant.parse("2026-12-20T01:00:00Z"))
        container.reminderScheduler.scheduleFollowupCheck("old", Instant.parse("2026-12-20T03:00:00Z"))
        container.reminderScheduler.scheduleNightlyPlan(Instant.parse("2026-12-20T14:00:00Z"))
        container.reminderScheduler.schedulePeriodicMaintenance()
        container.notifier.notifyCheckin("old", 5L, "旧通知", "旧内容")

        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()
        val pausedJson = ExportCodec.encode(importedBackupData(paused = true), EXPORT_MILLIS)
        importJsonViaUi(container, pausedJson, "paused.json")
        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG)
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_CONFIRM).performClick()
        waitForText("导入完成：已恢复全部备份数据。")

        assertTrue(runBlocking { container.supervisionScheduleStore.schedule.first().paused })
        assertTrue(container.reminderScheduler.cancelAllSchedulingCount > 0)
        assertTrue(container.reminderScheduler.scheduled.isEmpty())
        assertTrue(container.reminderScheduler.followupChecks.isEmpty())
        assertNull(container.reminderScheduler.nightlyTriggerAt)
        assertFalse(container.reminderScheduler.periodicMaintenanceScheduled)
        assertTrue(container.notifier.cancelAllCount > 0)
        assertTrue(container.notifier.notifications.isEmpty())
        // The imported plan is still stored even though scheduling stays paused.
        assertEquals(listOf("导入的问候草稿"), runBlocking { planStore.plans.first().single().checkins.map { it.draft } })
    }

    @Test
    fun malformedInvalidAndNewerVersionImportsAreRejectedWithoutDataLoss() = runBlocking {
        val goalStore = InMemoryGoalStore(
            initial = listOf(Goal(id = 1L, title = "保留目标", deadline = LocalDate.of(2027, 1, 1))),
        )
        val messageStore = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 2L,
                    role = ChatRole.User,
                    content = "保留消息",
                    status = MessageStatus.Sent,
                    timestamp = 1L,
                ),
            ),
        )
        val apiKeyStore = InMemoryApiKeyStore("sk-existing-key")
        val container = newContainer(
            goalStore = goalStore,
            messageStore = messageStore,
            apiKeyStore = apiKeyStore,
        )

        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()

        // Malformed JSON.
        importJsonViaUi(container, "{ not json", "broken.json")
        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        composeRule.onNodeWithText("文件不是有效的 JSON", substring = true).assertExists()
        composeRule.onNodeWithText("知道了").performClick()
        waitForNoTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        assertEquals(listOf("保留目标"), runBlocking { goalStore.loadAll().map { it.title } })
        assertEquals("保留消息", runBlocking { messageStore.messages.first().single().content })

        // Newer unsupported schema version.
        val validJson = ExportCodec.encode(importedBackupData(paused = false), EXPORT_MILLIS)
        val newerJson = validJson.replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":2")
        importJsonViaUi(container, newerJson, "future.json")
        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        composeRule.onNodeWithText("schemaVersion=2", substring = true).assertExists()
        composeRule.onNodeWithText("更新版本", substring = true).assertExists()
        composeRule.onNodeWithText("知道了").performClick()
        waitForNoTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        assertEquals("保留消息", runBlocking { messageStore.messages.first().single().content })
        assertEquals("sk-existing-key", runBlocking { apiKeyStore.load() })

        // Missing required field.
        @Suppress("UNCHECKED_CAST")
        val map = (MiniJson.parse(validJson) as Map<String, Any?>).toMutableMap()
        map.remove("goals")
        val missingFieldJson = MiniJson.stringify(map)
        importJsonViaUi(container, missingFieldJson, "missing.json")
        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        composeRule.onNodeWithText("缺少必需字段", substring = true).assertExists()
        composeRule.onNodeWithText("知道了").performClick()
        waitForNoTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        assertEquals(listOf("保留目标"), runBlocking { goalStore.loadAll().map { it.title } })
        assertEquals("保留消息", runBlocking { messageStore.messages.first().single().content })

        // No summary dialog was ever shown for rejected files.
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG).assertDoesNotExist()
    }

    @Test
    fun applyFailureRollsBackEveryStoreImageAndSchedulingWithNoPartialData() = runBlocking {
        val imageStore = InMemoryImageStore()
        val attachment = imageStore.storeProcessed(
            ProcessedImage(byteArrayOf(9, 8, 7), "image/jpeg", 10, 10),
            createdAt = 10L,
        )
        val baseGoalStore = InMemoryGoalStore(
            initial = listOf(Goal(id = 1L, title = "旧目标", deadline = LocalDate.of(2027, 1, 1))),
        )
        val failingGoalStore = FailingOnceGoalStore(baseGoalStore)
        val todoStore = InMemoryTodoStore(
            initial = listOf(Todo(id = 2L, goalId = 1L, title = "旧待办")),
        )
        val messageStore = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 3L,
                    role = ChatRole.User,
                    content = "旧消息",
                    status = MessageStatus.Sent,
                    timestamp = 1L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            ),
            imageStore = imageStore,
        )
        val actionStore = InMemoryPendingActionStore(
            initial = listOf(
                PendingAction(
                    id = 4L,
                    toolName = "create_goal",
                    argumentsJson = "{}",
                    title = "旧操作",
                    summary = "旧摘要",
                    createdAt = 1L,
                ),
            ),
        )
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(oldPlan(date = LocalDate.of(2026, 12, 20), checkinId = 5L, draft = "旧计划")),
        )
        val memoryStore = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 6L,
                    category = MemoryCategory.Other,
                    content = "旧记忆",
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            ),
        )
        val summaryStore = InMemoryConversationSummaryStore(
            initial = ConversationSummary("旧摘要", 3L, 1L),
        )
        val profileStore = InMemoryMentorProfileStore(
            initial = MentorProfile(name = "旧导师", presetOrigin = MentorPresetOrigin.Custom),
        )
        val settingsStore = InMemoryProviderSettingsStore(
            initial = ProviderSettings(ProviderPreset.DeepSeek, "https://old.test", "old-model"),
        )
        val scheduleStore = InMemorySupervisionScheduleStore(
            initial = SupervisionSchedule(checkinsPerDay = 1, paused = true),
        )
        val apiKeyStore = InMemoryApiKeyStore("sk-rollback-key")
        val container = newContainer(
            settingsStore = settingsStore,
            profileStore = profileStore,
            messageStore = messageStore,
            summaryStore = summaryStore,
            memoryStore = memoryStore,
            imageStore = imageStore,
            goalStore = baseGoalStore,
            goalStoreOverride = failingGoalStore,
            todoStore = todoStore,
            pendingActionStore = actionStore,
            planStore = planStore,
            scheduleStore = scheduleStore,
            apiKeyStore = apiKeyStore,
        )
        val before = container.dataBackup.snapshot()

        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()
        val importedJson = ExportCodec.encode(importedBackupData(paused = false), EXPORT_MILLIS)
        importJsonViaUi(container, importedJson, "will-fail.json")
        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG)
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_CONFIRM).performClick()

        waitForTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG)
        composeRule.onNodeWithText("现有数据未改变", substring = true).assertExists()
        assertTrue(failingGoalStore.replaceAttempts >= 1)

        val after = container.dataBackup.snapshot()
        assertEquals(before, after)
        assertEquals(listOf("旧目标"), runBlocking { baseGoalStore.loadAll().map { it.title } })
        assertEquals(listOf("旧待办"), runBlocking { todoStore.loadAll().map { it.title } })
        assertEquals("旧消息", runBlocking { messageStore.messages.first().single().content })
        assertEquals(1, imageStore.attachmentCount())
        assertTrue(imageStore.exists(attachment.fileName))
        assertEquals(listOf("旧记忆"), runBlocking { memoryStore.loadAll().map { it.content } })
        assertEquals("旧摘要", runBlocking { summaryStore.load()?.content })
        assertEquals("旧导师", runBlocking { profileStore.profile.first().name })
        assertEquals(ProviderSettings(ProviderPreset.DeepSeek, "https://old.test", "old-model"), runBlocking { settingsStore.settings.first() })
        assertEquals(true, runBlocking { scheduleStore.schedule.first().paused })
        assertEquals("sk-rollback-key", runBlocking { apiKeyStore.load() })
        assertEquals(0, container.reminderScheduler.cancelAllSchedulingCount)
        assertEquals(0, container.notifier.cancelAllCount)
    }

    @Test
    fun clearAllWipesStoresSettingsImagesKeySchedulingAndNotificationsAndRefreshesUi() = runBlocking {
        val imageStore = InMemoryImageStore()
        val attachment = imageStore.storeProcessed(
            ProcessedImage(byteArrayOf(4, 5, 6), "image/jpeg", 12, 12),
            createdAt = 10L,
        )
        val settingsStore = InMemoryProviderSettingsStore(
            initial = ProviderSettings(ProviderPreset.Qwen, "https://old.test/v1", "qwen-custom"),
        )
        val profileStore = InMemoryMentorProfileStore(
            initial = MentorProfile(name = "将被清除的导师", presetOrigin = MentorPresetOrigin.Custom),
        )
        val goalStore = InMemoryGoalStore(
            initial = listOf(Goal(id = 1L, title = "将被清除的目标", deadline = LocalDate.of(2027, 1, 1))),
        )
        val todoStore = InMemoryTodoStore(
            initial = listOf(Todo(id = 2L, goalId = 1L, title = "将被清除的待办")),
        )
        val messageStore = InMemoryMessageStore(
            initial = listOf(
                ChatMessage(
                    id = 3L,
                    role = ChatRole.User,
                    content = "将被清除的消息",
                    status = MessageStatus.Sent,
                    timestamp = 1L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            ),
            imageStore = imageStore,
        )
        val actionStore = InMemoryPendingActionStore(
            initial = listOf(
                PendingAction(
                    id = 4L,
                    toolName = "create_goal",
                    argumentsJson = "{}",
                    title = "旧操作",
                    summary = "旧摘要",
                    createdAt = 1L,
                ),
            ),
        )
        val planStore = InMemorySupervisionPlanStore(
            initialPlans = listOf(oldPlan(date = LocalDate.of(2026, 12, 20), checkinId = 5L, draft = "旧督导草稿")),
        )
        val memoryStore = InMemoryMemoryFactStore(
            initial = listOf(
                MemoryFact(
                    id = 6L,
                    category = MemoryCategory.Subject,
                    content = "将被清除的记忆",
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            ),
        )
        val summaryStore = InMemoryConversationSummaryStore(
            initial = ConversationSummary("旧摘要", 3L, 1L),
        )
        val scheduleStore = InMemorySupervisionScheduleStore(
            initial = SupervisionSchedule(
                checkinsPerDay = 3,
                quietHours = QuietHours(LocalTime.of(22, 0), LocalTime.of(6, 0)),
                paused = true,
            ),
        )
        val apiKeyStore = InMemoryApiKeyStore("sk-clear-me-key")
        val container = newContainer(
            settingsStore = settingsStore,
            profileStore = profileStore,
            messageStore = messageStore,
            summaryStore = summaryStore,
            memoryStore = memoryStore,
            imageStore = imageStore,
            goalStore = goalStore,
            todoStore = todoStore,
            pendingActionStore = actionStore,
            planStore = planStore,
            scheduleStore = scheduleStore,
            apiKeyStore = apiKeyStore,
        )
        container.reminderScheduler.scheduleCheckin("old", Instant.parse("2026-12-20T01:00:00Z"))
        container.reminderScheduler.scheduleFollowupCheck("old", Instant.parse("2026-12-20T03:00:00Z"))
        container.reminderScheduler.scheduleNightlyPlan(Instant.parse("2026-12-20T14:00:00Z"))
        container.reminderScheduler.schedulePeriodicMaintenance()
        container.notifier.notifyCheckin("old", 3L, "旧通知", "旧内容")

        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_CLEAR_DATA)
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithText("清除所有数据？").assertExists()
        composeRule.onNodeWithText("当前为占位界面", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("不会真的删除数据", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("取消已排程的提醒与通知", substring = true).assertExists()
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_CLEAR_CONFIRM).performClick()

        waitForTag(MentorLoopTestTags.SETTINGS_CLEAR_STATUS)
        waitForText("已清除所有本地数据与 API Key")
        waitForStore(timeoutMillis = 10_000) { runBlocking { apiKeyStore.load() == null } }

        assertTrue(runBlocking { profileStore.profile.first() == io.github.surang.mentorloop.domain.model.MentorPresets.strictCoach() })
        assertTrue(runBlocking { goalStore.loadAll().isEmpty() })
        assertTrue(runBlocking { todoStore.loadAll().isEmpty() })
        assertTrue(runBlocking { messageStore.messages.first().isEmpty() })
        assertTrue(runBlocking { actionStore.loadAll().isEmpty() })
        assertTrue(runBlocking { planStore.plans.first().isEmpty() })
        assertTrue(runBlocking { memoryStore.loadAll().isEmpty() })
        assertNull(runBlocking { summaryStore.load() })
        assertEquals(ProviderSettings(), runBlocking { settingsStore.settings.first() })
        assertEquals(SupervisionSchedule(), runBlocking { scheduleStore.schedule.first() })
        assertNull(runBlocking { apiKeyStore.load() })
        assertEquals(0, imageStore.attachmentCount())
        assertTrue(imageStore.fileNames().isEmpty())
        assertTrue(container.reminderScheduler.cancelAllSchedulingCount > 0)
        assertTrue(container.reminderScheduler.scheduled.isEmpty())
        assertTrue(container.reminderScheduler.followupChecks.isEmpty())
        assertNull(container.reminderScheduler.nightlyTriggerAt)
        assertFalse(container.reminderScheduler.periodicMaintenanceScheduled)
        assertTrue(container.notifier.cancelAllCount > 0)
        assertTrue(container.notifier.notifications.isEmpty())

        // Fresh UI state: no stale memory/settings/key status, empty chat and goals.
        waitForText("尚未保存")
        composeRule.waitUntil(5_000) {
            runCatching { editableText("settings-model") == "deepseek-flash" }.getOrDefault(false)
        }
        assertEquals("deepseek-flash", editableText("settings-model"))
        composeRule.onNodeWithText("将被清除的记忆").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_CHAT).performClick()
        waitForTag(MentorLoopTestTags.CHAT_EMPTY_STATE)
        composeRule.onNodeWithText("将被清除的消息").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        waitForTag(MentorLoopTestTags.GOALS_EMPTY)
        composeRule.onNodeWithText("将被清除的目标").assertDoesNotExist()
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_TODAY).performClick()
        waitForTag(MentorLoopTestTags.TODAY_SCREEN)
        waitForStore {
            runCatching {
                composeRule.onNodeWithText("旧督导草稿").assertDoesNotExist()
                true
            }.getOrDefault(false)
        }
    }

    @Test
    fun exportEmptyStateWorksAndCancelledOrFailedFileOperationsAreHandledGracefully() = runBlocking {
        val emptyPlanStore = InMemorySupervisionPlanStore(initialPlans = emptyList())
        val container = newContainer(planStore = emptyPlanStore)
        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()

        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_JSON)
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_DIALOG)
        composeRule.onNodeWithText("取消").performClick()
        waitForNoTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_DIALOG)
        assertTrue(container.backupFiles.exportRequests.isEmpty())

        val (_, json) = exportViaUi(container)
        val parsed = (ExportCodec.parse(json) as ExportParseResult.Success).parsed
        assertEquals(0, parsed.summary.goals)
        assertEquals(0, parsed.summary.todos)
        assertEquals(0, parsed.summary.messages)
        // First-open may have generated today's fallback plan, but no user content exists.
        assertTrue(parsed.summary.plans in 0..1)
        assertEquals(0, parsed.summary.pendingActions)
        assertEquals(0, parsed.summary.memoryFacts)
        assertFalse(parsed.summary.hasConversationSummary)
        assertEquals(ProviderSettings(), parsed.data.providerSettings)
        assertEquals(SupervisionSchedule(), parsed.data.supervisionSchedule)
        assertFalse(json.contains("apiKey"))

        // Export cancellation.
        container.backupFiles.queueExportEvent(BackupFileEvent.ExportCancelled)
        val (_, _) = exportViaUi(container)
        waitForText("已取消导出。")
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_EXPORT_STATUS)
            .assertExists()

        // Export IO failure.
        container.backupFiles.queueExportEvent(
            BackupFileEvent.ExportFailed(BackupFileError.WriteFailed),
        )
        exportViaUi(container)
        waitForText("导出失败：无法写入所选位置")

        // Import cancellation and IO/limit failures.
        container.backupFiles.queueImportEvent(BackupFileEvent.ImportCancelled)
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_JSON)
            .performScrollTo()
            .performClick()
        waitForText("已取消导入。")

        container.backupFiles.queueImportEvent(
            BackupFileEvent.ImportFailed(BackupFileError.ReadFailed),
        )
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_JSON).performClick()
        waitForText("导入失败：无法读取所选文件")

        container.backupFiles.queueImportEvent(
            BackupFileEvent.ImportFailed(BackupFileError.FileTooLarge),
        )
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_JSON).performClick()
        waitForText("文件过大")
        composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG)
            .assertDoesNotExist()
    }

    @Test
    fun privacyDisclosureIsRealReopenableAndCoversProviderLocalStorageKeyAndPlaintextExport() {
        val container = newContainer()
        composeRule.setContent { MentorLoopRoot(container = container) }
        openSettings()

        repeat(2) {
            composeRule.onNodeWithTag(MentorLoopTestTags.SETTINGS_PRIVACY)
                .performScrollTo()
                .performClick()
            waitForTag(MentorLoopTestTags.SETTINGS_PRIVACY_DIALOG)
            assertAnyText("聊天文字与你主动发送的图片")
            assertAnyText("例如 DeepSeek")
            assertAnyText("没有账号、后端、统计分析或遥测")
            assertAnyText("API Key 使用 Android Keystore 加密保存在本机")
            assertAnyText("导出的 JSON 备份是明文文件")
            assertAnyText("清除所有本地数据与 API Key")
            composeRule.onNodeWithText("知道了").performClick()
            waitForNoTag(MentorLoopTestTags.SETTINGS_PRIVACY_DIALOG)
        }
    }

    private fun assertAnyText(text: String) {
        composeRule.onAllNodesWithText(text, substring = true)
            .fetchSemanticsNodes()
            .also { nodes -> assertTrue("Expected text: $text", nodes.isNotEmpty()) }
    }

    private suspend fun oldPlan(date: LocalDate, checkinId: Long, draft: String): SupervisionPlan =
        SupervisionPlan(
            id = 5L,
            date = date,
            generatedAt = 100L,
            source = PlanSource.Fallback,
            status = PlanStatus.Active,
            checkins = listOf(
                SupervisionCheckin(
                    id = checkinId,
                    windowStart = LocalTime.of(7, 30),
                    windowEnd = LocalTime.of(9, 30),
                    scheduledTime = LocalTime.of(8, 10),
                    intent = CheckinIntent.Plan,
                    draft = draft,
                    status = CheckinStatus.Scheduled,
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            ),
            createdAt = 100L,
            updatedAt = 100L,
        )

    private fun importedBackupData(paused: Boolean): BackupData = BackupData(
        mentorProfile = MentorProfile(
            name = "导入导师",
            relationship = "学习教练",
            personality = "温和坚定",
            strictness = 3,
            speakingStyle = "简洁",
            catchphrases = "一步一步来",
            bannedWords = "放弃",
            sampleMessages = "今天准备先做什么？",
            identityNote = "",
            rawPromptOverride = "",
            safetyBoundaries = "不羞辱",
            presetOrigin = MentorPresetOrigin.GentleSenior,
            updatedAt = 700L,
        ),
        goals = listOf(
            Goal(
                id = 100L,
                title = "导入目标",
                description = "从备份恢复",
                category = "数学",
                deadline = LocalDate.of(2027, 3, 1),
                priority = GoalPriority.High,
                status = GoalStatus.Active,
                createdAt = 701L,
                updatedAt = 702L,
            ),
        ),
        todos = listOf(
            Todo(
                id = 200L,
                goalId = 100L,
                title = "导入待办",
                notes = "备注",
                dueAt = LocalDateTime.of(2026, 12, 20, 18, 0),
                estimatedMinutes = 25,
                status = TodoStatus.Open,
                createdAt = 703L,
                updatedAt = 704L,
            ),
        ),
        messages = listOf(
            ChatMessage(
                id = 300L,
                role = ChatRole.User,
                content = "导入后的消息",
                status = MessageStatus.Sent,
                timestamp = 1_797_725_500_000L,
                kind = MessageKind.Text,
            ),
            ChatMessage(
                id = 301L,
                role = ChatRole.User,
                content = "导入图片\n$IMAGE_OMITTED_PLACEHOLDER",
                status = MessageStatus.Sent,
                timestamp = 1_797_725_600_000L,
                kind = MessageKind.Image,
            ),
        ),
        pendingActions = listOf(
            PendingAction(
                id = 400L,
                toolName = "create_todo",
                argumentsJson = "{}",
                title = "导入操作",
                summary = "导入摘要",
                changes = listOf(PendingActionChange(label = "待办", after = "导入待办")),
                status = PendingActionStatus.Applied,
                createdAt = 705L,
                resolvedAt = 706L,
            ),
        ),
        supervisionPlans = listOf(
            SupervisionPlan(
                id = 600L,
                date = LocalDate.of(2026, 12, 20),
                generatedAt = 707L,
                source = PlanSource.Ai,
                status = PlanStatus.Active,
                checkins = listOf(
                    SupervisionCheckin(
                        id = 601L,
                        windowStart = LocalTime.of(7, 30),
                        windowEnd = LocalTime.of(9, 30),
                        scheduledTime = LocalTime.of(9, 15),
                        intent = CheckinIntent.Progress,
                        draft = "导入的问候草稿",
                        status = CheckinStatus.Scheduled,
                        createdAt = 708L,
                        updatedAt = 709L,
                    ),
                ),
                createdAt = 707L,
                updatedAt = 709L,
            ),
        ),
        memoryFacts = listOf(
            MemoryFact(
                id = 500L,
                category = MemoryCategory.Preference,
                content = "导入记忆",
                createdAt = 710L,
                updatedAt = 711L,
            ),
        ),
        conversationSummary = ConversationSummary(
            content = "导入后的摘要",
            lastCoveredMessageId = 301L,
            updatedAt = 712L,
        ),
        providerSettings = ProviderSettings(
            preset = ProviderPreset.OpenAi,
            baseUrl = "https://imported.test/v1",
            model = "gpt-imported",
        ),
        supervisionSchedule = SupervisionSchedule(
            checkinsPerDay = 2,
            morningWindow = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(9, 30)),
            eveningWindow = CheckinWindow(LocalTime.of(20, 30), LocalTime.of(22, 30)),
            middayEnabled = false,
            quietHours = QuietHours(LocalTime.of(23, 0), LocalTime.of(7, 30)),
            paused = paused,
        ),
    )

    private class FailingOnceGoalStore(
        private val delegate: InMemoryGoalStore,
    ) : io.github.surang.mentorloop.data.GoalStore by delegate {
        var failNextReplace: Boolean = true
        var replaceAttempts: Int = 0
            private set

        override suspend fun replaceAll(goals: List<Goal>) {
            replaceAttempts += 1
            if (failNextReplace) {
                failNextReplace = false
                throw IOException("injected replaceAll failure")
            }
            delegate.replaceAll(goals)
        }
    }

    private companion object {
        const val EXPORT_MILLIS = 1_797_725_400_000L // 2026-12-20T00:10:00Z
    }
}
