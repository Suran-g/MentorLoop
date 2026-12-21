package io.github.surang.mentorloop.backup

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.ProviderPreset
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
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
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
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.model.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ExportCodecTest {
    @Test
    fun exportIncludesAllCollectionsSettingsAndImagePlaceholdersWithoutSecretFields() {
        val data = sampleData()
        val json = ExportCodec.encode(data, EXPORT_MILLIS)

        val root = MiniJson.parse(json) as Map<*, *>
        assertEquals(1L, root["schemaVersion"])
        assertEquals("2026-12-20T00:10:00Z", root["exportedAt"])
        assertEquals("0.1.0", root["appVersion"])
        assertNotNull(root["mentorProfile"])
        assertEquals(2, (root["goals"] as List<*>).size)
        assertEquals(2, (root["todos"] as List<*>).size)
        assertEquals(3, (root["messages"] as List<*>).size)
        assertEquals(1, (root["pendingActions"] as List<*>).size)
        assertEquals(2, (root["supervisionPlans"] as List<*>).size)
        assertEquals(2, (root["memoryFacts"] as List<*>).size)
        assertNotNull(root["conversationSummary"])

        val messages = root["messages"] as List<*>
        val imageMessage = messages[1] as Map<*, *>
        assertEquals(true, imageMessage["imageOmitted"])
        assertTrue((imageMessage["content"] as String).contains(IMAGE_OMITTED_PLACEHOLDER))
        assertTrue((imageMessage["content"] as String).startsWith("图片说明"))
        val textMessage = messages[0] as Map<*, *>
        assertEquals(false, textMessage["imageOmitted"])
        assertFalse((textMessage["content"] as String).contains(IMAGE_OMITTED_PLACEHOLDER))
        assertFalse(imageMessage.containsKey("imageId"))

        val settings = root["settings"] as Map<*, *>
        val provider = settings["provider"] as Map<*, *>
        assertEquals("qwen", provider["preset"])
        assertEquals("https://example.test/v1", provider["baseUrl"])
        assertEquals("qwen-plus", provider["model"])
        assertFalse(provider.containsKey("apiKey"))
        val supervision = settings["supervision"] as Map<*, *>
        assertEquals(true, supervision["paused"])
        assertEquals(3L, supervision["checkinsPerDay"])
        assertFalse(json.lowercase().contains("apikey"))
        assertFalse(json.contains("imageId"))
        assertFalse(json.contains("sk-secret"))
        assertFalse(json.contains("img_1.jpg"))
    }

    @Test
    fun roundTripPreservesNonImageDataAndReplacesImageReferenceWithPlaceholder() {
        val original = sampleData()
        val encoded = ExportCodec.encode(original, EXPORT_MILLIS)
        val result = ExportCodec.parse(encoded)
        assertTrue(result is ExportParseResult.Success)
        val parsed = (result as ExportParseResult.Success).parsed
        assertEquals(1, parsed.schemaVersion)
        assertEquals("2026-12-20T00:10:00Z", parsed.exportedAt)
        assertEquals("0.1.0", parsed.appVersion)

        val expectedImageMessage = original.messages[1].copy(
            id = 11L,
            content = ensureImageOmittedPlaceholder("图片说明"),
            imageId = null,
        )
        val expected = original.copy(
            messages = listOf(
                original.messages[0],
                expectedImageMessage,
                original.messages[2],
            ),
        )
        assertEquals(expected, parsed.data)

        // Re-exporting imported data must not duplicate placeholders and stays stable.
        val reencoded = ExportCodec.encode(parsed.data, EXPORT_MILLIS)
        val reparsed = ExportCodec.parse(reencoded) as ExportParseResult.Success
        assertEquals(parsed.data, reparsed.parsed.data)
        assertEquals(1, reparsed.parsed.data.messages[1].content.split(IMAGE_OMITTED_PLACEHOLDER).size - 1)
    }

    @Test
    fun importSummaryCountsIncomingCollectionsAndOmittedImages() {
        val json = ExportCodec.encode(sampleData(), EXPORT_MILLIS)
        val parsed = (ExportCodec.parse(json) as ExportParseResult.Success).parsed
        assertEquals(
            ImportSummary(
                goals = 2,
                todos = 2,
                messages = 3,
                omittedImages = 1,
                pendingActions = 1,
                plans = 2,
                checkins = 3,
                memoryFacts = 2,
                hasConversationSummary = true,
                hasMentorProfile = true,
            ),
            parsed.summary,
        )
    }

    @Test
    fun parseRejectsMalformedJsonMissingOrWrongFieldsAndNewerSchemaVersion() {
        val empty = ExportCodec.parse("")
        assertEquals(ExportErrorCode.MalformedJson, (empty as ExportParseResult.Failure).error.code)

        val malformed = ExportCodec.parse("{ not json")
        assertEquals(
            ExportErrorCode.MalformedJson,
            (malformed as ExportParseResult.Failure).error.code,
        )

        val notObject = ExportCodec.parse("[]")
        val notObjectError = (notObject as ExportParseResult.Failure).error
        assertEquals(ExportErrorCode.InvalidField, notObjectError.code)
        assertTrue(notObjectError.message.contains("顶层"))

        val validJson = ExportCodec.encode(sampleData(), EXPORT_MILLIS)
        val newerJson = validJson.replaceFirst(
            "\"schemaVersion\":1",
            "\"schemaVersion\":2",
        )
        val newer = ExportCodec.parse(newerJson) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.UnsupportedSchemaVersion, newer.error.code)
        assertTrue(newer.error.message.contains("schemaVersion=2"))
        assertTrue(newer.error.message.contains("更新版本"))

        val withoutGoals = removeField(validJson, "goals")
        val missing = ExportCodec.parse(withoutGoals) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.MissingField, missing.error.code)
        assertTrue(missing.error.message.contains("goals"))

        val wrongStrictness = replaceField(validJson, "\"strictness\":4", "\"strictness\":9")
        val wrong = ExportCodec.parse(wrongStrictness) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.InvalidField, wrong.error.code)
        assertTrue(wrong.error.message.contains("strictness"))
    }

    @Test
    fun parseRejectsDuplicateIdsInvalidReferencesAndInvalidSchedule() {
        val validJson = ExportCodec.encode(sampleData(), EXPORT_MILLIS)

        val duplicateMessageId = validJson.replaceFirst(
            "\"id\":11,\"role\":\"User\",\"kind\":\"Image\"",
            "\"id\":10,\"role\":\"User\",\"kind\":\"Image\"",
        )
        val duplicate = ExportCodec.parse(duplicateMessageId) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.DuplicateId, duplicate.error.code)
        assertTrue(duplicate.error.message.contains("消息"))

        val missingGoalRef = validJson.replaceFirst(
            "\"goalId\":7,",
            "\"goalId\":999,",
        )
        val reference = ExportCodec.parse(missingGoalRef) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.InvalidReference, reference.error.code)
        assertTrue(reference.error.message.contains("999"))

        val invalidSchedule = validJson.replaceFirst(
            "\"checkinsPerDay\":3",
            "\"checkinsPerDay\":0",
        )
        val scheduleError = ExportCodec.parse(invalidSchedule) as ExportParseResult.Failure
        assertEquals(ExportErrorCode.InvalidField, scheduleError.error.code)
        assertTrue(scheduleError.error.message.contains("checkinsPerDay"))
    }

    @Test
    fun importHandlesImageMessageWithoutImageReferenceGracefully() {
        val json = ExportCodec.encode(sampleData(), EXPORT_MILLIS)
        val withoutImageFlag = json
            .replaceFirst(
                "\"kind\":\"Image\",\"content\":\"图片说明\\n$IMAGE_OMITTED_PLACEHOLDER\"",
                "\"kind\":\"Image\",\"content\":\"图片说明\"",
            )
            .replaceFirst("\"imageOmitted\":true", "\"imageOmitted\":false")
        val parsed = (ExportCodec.parse(withoutImageFlag) as ExportParseResult.Success).parsed
        val message = parsed.data.messages[1]
        assertEquals(MessageKind.Image, message.kind)
        assertNull(message.imageId)
        assertTrue(message.content.contains(IMAGE_OMITTED_PLACEHOLDER))
        assertEquals(1, parsed.summary.omittedImages)
    }

    private fun removeField(json: String, key: String): String {
        @Suppress("UNCHECKED_CAST")
        val map = (MiniJson.parse(json) as Map<String, Any?>).toMutableMap()
        map.remove(key)
        return MiniJson.stringify(map)
    }

    private fun replaceField(json: String, old: String, new: String): String {
        assertTrue("Expected fixture fragment: $old", json.contains(old))
        return json.replaceFirst(old, new)
    }

    private fun sampleData(): BackupData {
        val profile = MentorProfile(
            name = "严格教练",
            relationship = "学习教练",
            personality = "直接务实",
            strictness = 4,
            speakingStyle = "短句",
            catchphrases = "先做再说",
            bannedWords = "废物",
            sampleMessages = "今天完成了什么？",
            identityNote = "学习搭档",
            rawPromptOverride = "",
            safetyBoundaries = "不羞辱",
            presetOrigin = MentorPresetOrigin.StrictCoach,
            updatedAt = 111L,
        )
        val goalA = Goal(
            id = 7L,
            title = "概率论期末复习",
            description = "系统复习",
            category = "数学",
            deadline = LocalDate.of(2027, 1, 12),
            priority = GoalPriority.High,
            status = GoalStatus.Active,
            template = GoalTemplateKind.ExamPrep,
            subjects = listOf("概率论", "线性代数"),
            dailyStudyMinutes = 60,
            createdAt = 200L,
            updatedAt = 201L,
        )
        val goalB = Goal(
            id = 8L,
            title = "每日英语阅读",
            description = "",
            category = "语言",
            deadline = LocalDate.of(2027, 2, 1),
            priority = GoalPriority.Low,
            status = GoalStatus.Archived,
            template = null,
            createdAt = 210L,
            updatedAt = 211L,
        )
        val todoA = Todo(
            id = 20L,
            goalId = 7L,
            title = "重做条件概率例题",
            notes = "习题册第三章",
            dueAt = LocalDateTime.of(2026, 12, 20, 14, 30),
            recurrence = RecurrenceRule(RecurrenceType.Custom, 3),
            estimatedMinutes = 30,
            status = TodoStatus.Open,
            completedAt = null,
            createdAt = 300L,
            updatedAt = 301L,
        )
        val todoB = Todo(
            id = 21L,
            goalId = null,
            title = "整理错题",
            notes = "",
            dueAt = null,
            recurrence = RecurrenceRule(RecurrenceType.None, 1),
            estimatedMinutes = 15,
            status = TodoStatus.Completed,
            completedAt = 123_456L,
            createdAt = 310L,
            updatedAt = 311L,
        )
        val action = PendingAction(
            id = 3L,
            toolName = "create_todo",
            argumentsJson = "{\"title\":\"复习\"}",
            title = "创建待办",
            summary = "新增待办「复习」",
            changes = listOf(
                PendingActionChange(label = "待办", before = null, after = "复习"),
                PendingActionChange(label = "截止", before = "无", after = "2026-12-20"),
            ),
            status = PendingActionStatus.Applied,
            errorDetail = null,
            createdAt = 400L,
            resolvedAt = 401L,
            undoSnapshotJson = "{\"undo\":true}",
        )
        val messages = listOf(
            ChatMessage(
                id = 10L,
                role = ChatRole.User,
                content = "今天学了条件概率",
                status = MessageStatus.Sent,
                timestamp = 500L,
                tokenUsage = null,
                kind = MessageKind.Text,
                pendingActionId = null,
                isProactive = false,
                imageId = null,
            ),
            ChatMessage(
                id = 11L,
                role = ChatRole.User,
                content = "图片说明",
                status = MessageStatus.Sent,
                timestamp = 510L,
                tokenUsage = null,
                kind = MessageKind.Image,
                pendingActionId = null,
                isProactive = false,
                imageId = 42L,
            ),
            ChatMessage(
                id = 12L,
                role = ChatRole.Mentor,
                content = "创建待办\n新增待办「复习」",
                status = MessageStatus.Sent,
                timestamp = 520L,
                tokenUsage = TokenUsage(promptTokens = 10, completionTokens = 20, totalTokens = 30),
                kind = MessageKind.ConfirmationCard,
                pendingActionId = 3L,
                isProactive = true,
                imageId = null,
            ),
        )
        val checkin1 = SupervisionCheckin(
            id = 5L,
            windowStart = LocalTime.of(7, 30),
            windowEnd = LocalTime.of(9, 30),
            scheduledTime = LocalTime.of(8, 10),
            intent = CheckinIntent.Plan,
            draft = "早上先复习概率论",
            status = CheckinStatus.Scheduled,
            linkedTodoId = 20L,
            skipReason = null,
            sentMessageId = 12L,
            isFollowUp = false,
            createdAt = 600L,
            updatedAt = 601L,
        )
        val checkin2 = SupervisionCheckin(
            id = 6L,
            windowStart = LocalTime.of(20, 30),
            windowEnd = LocalTime.of(22, 30),
            scheduledTime = null,
            intent = CheckinIntent.Review,
            draft = "晚上回顾错题",
            status = CheckinStatus.Planned,
            linkedTodoId = null,
            skipReason = null,
            sentMessageId = null,
            isFollowUp = false,
            createdAt = 610L,
            updatedAt = 611L,
        )
        val plan1 = SupervisionPlan(
            id = 2L,
            date = LocalDate.of(2026, 12, 20),
            generatedAt = 700L,
            source = PlanSource.Fallback,
            status = PlanStatus.Active,
            checkins = listOf(checkin1, checkin2),
            createdAt = 701L,
            updatedAt = 702L,
        )
        val checkin3 = SupervisionCheckin(
            id = 7L,
            windowStart = LocalTime.of(12, 30),
            windowEnd = LocalTime.of(14, 0),
            scheduledTime = LocalTime.of(13, 15),
            intent = CheckinIntent.Progress,
            draft = "午间检查进度",
            status = CheckinStatus.Sent,
            linkedTodoId = null,
            skipReason = null,
            sentMessageId = 11L,
            isFollowUp = true,
            createdAt = 710L,
            updatedAt = 711L,
        )
        val plan2 = SupervisionPlan(
            id = 3L,
            date = LocalDate.of(2026, 12, 21),
            generatedAt = 720L,
            source = PlanSource.Ai,
            status = PlanStatus.Superseded,
            checkins = listOf(checkin3),
            createdAt = 721L,
            updatedAt = 722L,
        )
        val memoryFacts = listOf(
            MemoryFact(
                id = 1L,
                category = MemoryCategory.ExamDate,
                content = "2027 年 1 月 12 日期末考试",
                sourceMessageId = 10L,
                createdAt = 800L,
                updatedAt = 801L,
            ),
            MemoryFact(
                id = 2L,
                category = MemoryCategory.Weakness,
                content = "条件概率",
                sourceMessageId = null,
                createdAt = 810L,
                updatedAt = 811L,
            ),
        )
        val summary = ConversationSummary(
            content = "学习者正在复习概率论。",
            lastCoveredMessageId = 10L,
            updatedAt = 900L,
        )
        val providerSettings = ProviderSettings(
            preset = ProviderPreset.Qwen,
            baseUrl = "https://example.test/v1",
            model = "qwen-plus",
        )
        val schedule = SupervisionSchedule(
            checkinsPerDay = 3,
            morningWindow = CheckinWindow(LocalTime.of(7, 45), LocalTime.of(9, 15)),
            middayWindow = CheckinWindow(LocalTime.of(12, 45), LocalTime.of(13, 45)),
            eveningWindow = CheckinWindow(LocalTime.of(20, 45), LocalTime.of(22, 15)),
            middayEnabled = true,
            quietHours = QuietHours(LocalTime.of(22, 30), LocalTime.of(7, 15)),
            paused = true,
        )
        return BackupData(
            mentorProfile = profile,
            goals = listOf(goalA, goalB),
            todos = listOf(todoA, todoB),
            messages = messages,
            pendingActions = listOf(action),
            supervisionPlans = listOf(plan1, plan2),
            memoryFacts = memoryFacts,
            conversationSummary = summary,
            providerSettings = providerSettings,
            supervisionSchedule = schedule,
        )
    }

    private companion object {
        const val EXPORT_MILLIS = 1_797_725_400_000L // 2026-12-20T00:10:00Z
    }
}
