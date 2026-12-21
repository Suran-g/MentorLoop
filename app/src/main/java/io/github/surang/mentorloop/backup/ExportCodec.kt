package io.github.surang.mentorloop.backup

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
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
import io.github.surang.mentorloop.domain.supervision.SupervisionScheduleValidator
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlin.math.floor

/**
 * Pure, JVM-testable serializer/parser for the versioned plaintext JSON export document.
 *
 * The document contains mentor profile, goals, todos, messages (with textual placeholders for
 * omitted images), pending actions, supervision plans/check-ins, memory facts, conversation
 * summary, and non-secret settings. The API key and image binaries are never part of this schema.
 */
object ExportCodec {
    fun encode(
        data: BackupData,
        exportedAtMillis: Long,
        appVersion: String = APP_VERSION,
    ): String {
        val document = linkedMapOf(
            "schemaVersion" to CURRENT_EXPORT_SCHEMA_VERSION,
            "exportedAt" to Instant.ofEpochMilli(exportedAtMillis).toString(),
            "appVersion" to appVersion,
            "mentorProfile" to encodeProfile(data.mentorProfile),
            "goals" to data.goals.map(::encodeGoal),
            "todos" to data.todos.map(::encodeTodo),
            "messages" to data.messages.map(::encodeMessage),
            "pendingActions" to data.pendingActions.map(::encodePendingAction),
            "supervisionPlans" to data.supervisionPlans.map(::encodePlan),
            "memoryFacts" to data.memoryFacts.map(::encodeMemoryFact),
            "conversationSummary" to data.conversationSummary?.let(::encodeSummary),
            "settings" to linkedMapOf(
                "provider" to linkedMapOf(
                    "preset" to data.providerSettings.preset.id,
                    "baseUrl" to data.providerSettings.baseUrl,
                    "model" to data.providerSettings.model,
                ),
                "supervision" to encodeSchedule(data.supervisionSchedule),
            ),
        )
        return MiniJson.stringify(document)
    }

    fun parse(raw: String, fileName: String? = null): ExportParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ExportParseResult.Failure(
                ExportValidationError(
                    code = ExportErrorCode.MalformedJson,
                    message = "文件为空，不是有效的 MentorLoop 导出 JSON。",
                ),
            )
        }
        val decoded = try {
            MiniJson.parse(trimmed)
        } catch (_: Exception) {
            return ExportParseResult.Failure(
                ExportValidationError(
                    code = ExportErrorCode.MalformedJson,
                    message = "文件不是有效的 JSON，无法解析。请选择由 MentorLoop 导出的完整备份文件。",
                ),
            )
        }
        val rootMap = decoded as? Map<*, *> ?: return ExportParseResult.Failure(
            ExportValidationError(
                code = ExportErrorCode.InvalidField,
                message = "导出文件的顶层必须是 JSON 对象。",
            ),
        )
        @Suppress("UNCHECKED_CAST")
        val root = JsonObject(rootMap as Map<String, Any?>, "")
        return try {
            ExportParseResult.Success(parseRoot(root, fileName))
        } catch (failure: ValidationFailure) {
            ExportParseResult.Failure(failure.error)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Decoding
    // ---------------------------------------------------------------------------------------

    private fun parseRoot(root: JsonObject, fileName: String?): ParsedExport {
        val schemaVersion = root.int("schemaVersion")
        if (schemaVersion != CURRENT_EXPORT_SCHEMA_VERSION) {
            val message = if (schemaVersion > CURRENT_EXPORT_SCHEMA_VERSION) {
                "文件来自更新版本的 MentorLoop（schemaVersion=$schemaVersion），" +
                    "当前应用仅支持 schemaVersion=$CURRENT_EXPORT_SCHEMA_VERSION，请升级应用后再导入。"
            } else {
                "不支持的导出文件版本：schemaVersion=$schemaVersion" +
                    "（当前支持 schemaVersion=$CURRENT_EXPORT_SCHEMA_VERSION）。"
            }
            fail(ExportErrorCode.UnsupportedSchemaVersion, message, "schemaVersion")
        }
        val exportedAt = root.string("exportedAt")
        try {
            Instant.parse(exportedAt)
        } catch (_: DateTimeParseException) {
            fail(
                ExportErrorCode.InvalidField,
                "字段 exportedAt 不是有效的 ISO-8601 时间。",
                "exportedAt",
            )
        }
        val appVersion = root.nonBlankString("appVersion")

        val profile = parseProfile(root.objectValue("mentorProfile"))

        val goalIds = mutableSetOf<Long>()
        val goals = root.objectArray("goals").map { obj ->
            parseGoal(obj).also { goal ->
                ensureUniqueId(goalIds, goal.id, "${obj.path}.id", "目标")
            }
        }

        val todoIds = mutableSetOf<Long>()
        val todos = root.objectArray("todos").map { obj ->
            parseTodo(obj, goalIds).also { todo ->
                ensureUniqueId(todoIds, todo.id, obj.path, "待办")
            }
        }

        val messageIds = mutableSetOf<Long>()
        val messages = root.objectArray("messages").map { obj ->
            parseMessage(obj).also { message ->
                ensureUniqueId(messageIds, message.id, obj.path, "消息")
            }
        }

        val actionIds = mutableSetOf<Long>()
        val pendingActions = root.objectArray("pendingActions").map { obj ->
            parsePendingAction(obj).also { action ->
                ensureUniqueId(actionIds, action.id, obj.path, "待确认操作")
            }
        }

        val planIds = mutableSetOf<Long>()
        val planDates = mutableSetOf<LocalDate>()
        val checkinIds = mutableSetOf<Long>()
        val plans = root.objectArray("supervisionPlans").map { obj ->
            val plan = parsePlan(obj)
            ensureUniqueId(planIds, plan.id, obj.path, "督导计划")
            if (!planDates.add(plan.date)) {
                fail(
                    ExportErrorCode.InvalidField,
                    "督导计划日期重复：${plan.date}（${obj.path}.date）。",
                    "${obj.path}.date",
                )
            }
            plan.checkins.forEach { checkin ->
                ensureUniqueId(checkinIds, checkin.id, "${obj.path}.checkins", "问候")
            }
            plan
        }

        val memoryIds = mutableSetOf<Long>()
        val memoryKeys = mutableSetOf<Pair<MemoryCategory, String>>()
        val memoryFacts = root.objectArray("memoryFacts").map { obj ->
            val fact = parseMemoryFact(obj)
            ensureUniqueId(memoryIds, fact.id, obj.path, "记忆")
            val normalized = MemoryFactRules.normalizeContent(fact.content)
                ?: fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${obj.path}.content 不能为空或超过长度限制。",
                    "${obj.path}.content",
                )
            val key = fact.category to MemoryFactRules.contentKey(normalized)
            if (!memoryKeys.add(key)) {
                fail(
                    ExportErrorCode.InvalidField,
                    "记忆内容重复：${obj.path}.content（同一类别下已有相同内容）。",
                    "${obj.path}.content",
                )
            }
            fact
        }

        val summary = root.nullableObject("conversationSummary")?.let(::parseSummary)

        val settingsObject = root.objectValue("settings")
        val providerSettings = parseProviderSettings(settingsObject.objectValue("provider"))
        val schedule = parseSchedule(settingsObject.objectValue("supervision"))

        val data = BackupData(
            mentorProfile = profile,
            goals = goals,
            todos = todos,
            messages = messages,
            pendingActions = pendingActions,
            supervisionPlans = plans,
            memoryFacts = memoryFacts,
            conversationSummary = summary,
            providerSettings = providerSettings,
            supervisionSchedule = schedule,
        )
        return ParsedExport(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            appVersion = appVersion,
            fileName = fileName,
            data = data,
            summary = data.summary(),
        )
    }

    private fun parseProfile(obj: JsonObject): MentorProfile {
        val strictness = obj.int("strictness", min = 1, max = 5)
        val originRaw = obj.string("presetOrigin")
        val origin = MentorPresetOrigin.entries.firstOrNull { it.id == originRaw }
            ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${obj.path}.presetOrigin 的值无效：$originRaw。",
                "${obj.path}.presetOrigin",
            )
        return MentorProfile(
            name = obj.string("name"),
            relationship = obj.string("relationship"),
            personality = obj.string("personality"),
            strictness = strictness,
            speakingStyle = obj.string("speakingStyle"),
            catchphrases = obj.string("catchphrases"),
            bannedWords = obj.string("bannedWords"),
            sampleMessages = obj.string("sampleMessages"),
            identityNote = obj.string("identityNote"),
            rawPromptOverride = obj.string("rawPromptOverride"),
            safetyBoundaries = obj.string("safetyBoundaries"),
            presetOrigin = origin,
            updatedAt = obj.long("updatedAt"),
        )
    }

    private fun parseGoal(obj: JsonObject): Goal {
        val id = obj.long("id", min = 1)
        val title = obj.nonBlankString("title")
        val deadline = parseDate(obj.string("deadline"), obj.path, "deadline")
        val priority = enumByName<GoalPriority>(obj.string("priority"), obj.path, "priority")
        val status = enumByName<GoalStatus>(obj.string("status"), obj.path, "status")
        val templateRaw = obj.nullableString("template")
        val template = templateRaw?.let { raw ->
            GoalTemplateKind.entries.firstOrNull { it.name == raw }
                ?: fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${obj.path}.template 的值无效：$raw。",
                    "${obj.path}.template",
                )
        }
        return Goal(
            id = id,
            title = title,
            description = obj.string("description"),
            category = obj.string("category"),
            deadline = deadline,
            priority = priority,
            status = status,
            template = template,
            subjects = obj.stringList("subjects"),
            dailyStudyMinutes = obj.nullableInt("dailyStudyMinutes", min = 1),
            createdAt = obj.long("createdAt"),
            updatedAt = obj.long("updatedAt"),
        )
    }

    private fun parseTodo(obj: JsonObject, goalIds: Set<Long>): Todo {
        val id = obj.long("id", min = 1)
        val goalId = obj.nullableLong("goalId", min = 1)
        if (goalId != null && goalId !in goalIds) {
            fail(
                ExportErrorCode.InvalidReference,
                "待办引用了不存在的目标 id：$goalId（${obj.path}.goalId）。",
                "${obj.path}.goalId",
            )
        }
        val recurrenceObj = obj.objectValue("recurrence")
        val recurrenceType = enumByName<RecurrenceType>(
            recurrenceObj.string("type"),
            recurrenceObj.path,
            "type",
        )
        val customIntervalDays = recurrenceObj.int("customIntervalDays", min = 1)
        return Todo(
            id = id,
            goalId = goalId,
            title = obj.nonBlankString("title"),
            notes = obj.string("notes"),
            dueAt = parseNullableDateTime(obj.nullableString("dueAt"), obj.path, "dueAt"),
            recurrence = RecurrenceRule(
                type = recurrenceType,
                customIntervalDays = customIntervalDays,
            ),
            estimatedMinutes = obj.nullableInt("estimatedMinutes", min = 1),
            status = enumByName<TodoStatus>(obj.string("status"), obj.path, "status"),
            completedAt = obj.nullableLong("completedAt", min = 0),
            createdAt = obj.long("createdAt"),
            updatedAt = obj.long("updatedAt"),
        )
    }

    private fun parseMessage(obj: JsonObject): ChatMessage {
        val kind = enumByName<MessageKind>(obj.string("kind"), obj.path, "kind")
        val rawContent = obj.string("content")
        val imageOmitted = obj.boolean("imageOmitted")
        val content = if (imageOmitted || kind == MessageKind.Image) {
            ensureImageOmittedPlaceholder(rawContent)
        } else {
            rawContent
        }
        val tokenUsage = obj.nullableObject("tokenUsage")?.let { usage ->
            TokenUsage(
                promptTokens = usage.nullableInt("promptTokens", min = 0),
                completionTokens = usage.nullableInt("completionTokens", min = 0),
                totalTokens = usage.nullableInt("totalTokens", min = 0),
            )
        }
        return ChatMessage(
            id = obj.long("id", min = 1),
            role = enumByName<ChatRole>(obj.string("role"), obj.path, "role"),
            content = content,
            status = enumByName<MessageStatus>(obj.string("status"), obj.path, "status"),
            timestamp = obj.long("timestamp"),
            tokenUsage = tokenUsage,
            kind = kind,
            pendingActionId = obj.nullableLong("pendingActionId", min = 1),
            isProactive = obj.boolean("isProactive"),
            // Image binaries and local image ids are intentionally never imported.
            imageId = null,
        )
    }

    private fun parsePendingAction(obj: JsonObject): PendingAction {
        val changes = obj.objectArray("changes").map { change ->
            PendingActionChange(
                label = change.nonBlankString("label"),
                before = change.nullableString("before"),
                after = change.string("after"),
            )
        }
        return PendingAction(
            id = obj.long("id", min = 1),
            toolName = obj.nonBlankString("toolName"),
            argumentsJson = obj.string("argumentsJson"),
            title = obj.string("title"),
            summary = obj.string("summary"),
            changes = changes,
            status = enumByName<PendingActionStatus>(obj.string("status"), obj.path, "status"),
            errorDetail = obj.nullableString("errorDetail"),
            createdAt = obj.long("createdAt"),
            resolvedAt = obj.nullableLong("resolvedAt", min = 0),
            undoSnapshotJson = obj.nullableString("undoSnapshotJson"),
        )
    }

    private fun parsePlan(obj: JsonObject): SupervisionPlan {
        val date = parseDate(obj.string("date"), obj.path, "date")
        val checkins = obj.objectArray("checkins").map(::parseCheckin)
        return SupervisionPlan(
            id = obj.long("id", min = 1),
            date = date,
            generatedAt = obj.long("generatedAt"),
            source = enumByName<PlanSource>(obj.string("source"), obj.path, "source"),
            status = enumByName<PlanStatus>(obj.string("status"), obj.path, "status"),
            checkins = checkins,
            createdAt = obj.long("createdAt"),
            updatedAt = obj.long("updatedAt"),
        )
    }

    private fun parseCheckin(obj: JsonObject): SupervisionCheckin = SupervisionCheckin(
        id = obj.long("id", min = 1),
        windowStart = parseTime(obj.string("windowStart"), obj.path, "windowStart"),
        windowEnd = parseTime(obj.string("windowEnd"), obj.path, "windowEnd"),
        scheduledTime = obj.nullableString("scheduledTime")?.let { raw ->
            parseTime(raw, obj.path, "scheduledTime")
        },
        intent = enumByName<CheckinIntent>(obj.string("intent"), obj.path, "intent"),
        draft = obj.string("draft"),
        status = enumByName<CheckinStatus>(obj.string("status"), obj.path, "status"),
        linkedTodoId = obj.nullableLong("linkedTodoId", min = 1),
        skipReason = obj.nullableString("skipReason"),
        sentMessageId = obj.nullableLong("sentMessageId", min = 1),
        isFollowUp = obj.boolean("isFollowUp"),
        createdAt = obj.long("createdAt"),
        updatedAt = obj.long("updatedAt"),
    )

    private fun parseMemoryFact(obj: JsonObject): MemoryFact {
        val categoryRaw = obj.string("category")
        val category = MemoryCategory.fromWire(categoryRaw)
            ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${obj.path}.category 的值无效：$categoryRaw。",
                "${obj.path}.category",
            )
        return MemoryFact(
            id = obj.long("id", min = 1),
            category = category,
            content = obj.nonBlankString("content"),
            sourceMessageId = obj.nullableLong("sourceMessageId", min = 1),
            createdAt = obj.long("createdAt"),
            updatedAt = obj.long("updatedAt"),
        )
    }

    private fun parseSummary(obj: JsonObject): ConversationSummary = ConversationSummary(
        content = obj.string("content"),
        lastCoveredMessageId = obj.long("lastCoveredMessageId", min = 0),
        updatedAt = obj.long("updatedAt"),
    )

    private fun parseProviderSettings(obj: JsonObject): ProviderSettings {
        val presetRaw = obj.string("preset")
        val preset = ProviderPreset.entries.firstOrNull { it.id == presetRaw }
            ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${obj.path}.preset 的值无效：$presetRaw。",
                "${obj.path}.preset",
            )
        return ProviderSettings(
            preset = preset,
            baseUrl = obj.string("baseUrl"),
            model = obj.string("model"),
        )
    }

    private fun parseSchedule(obj: JsonObject): SupervisionSchedule {
        val schedule = SupervisionSchedule(
            checkinsPerDay = obj.int(
                "checkinsPerDay",
                min = SupervisionSchedule.MIN_CHECKINS_PER_DAY,
                max = SupervisionSchedule.MAX_CHECKINS_PER_DAY,
            ),
            morningWindow = parseWindow(obj.objectValue("morningWindow")),
            middayWindow = parseWindow(obj.objectValue("middayWindow")),
            eveningWindow = parseWindow(obj.objectValue("eveningWindow")),
            middayEnabled = obj.boolean("middayEnabled"),
            quietHours = parseQuietHours(obj.objectValue("quietHours")),
            paused = obj.boolean("paused"),
        )
        val errors = SupervisionScheduleValidator.validate(schedule)
        if (errors.isNotEmpty()) {
            fail(
                ExportErrorCode.InvalidField,
                "字段 ${obj.path} 的督导节奏配置无效：${errors.joinToString(", ") { it.name }}。",
                obj.path,
            )
        }
        return schedule
    }

    private fun parseWindow(obj: JsonObject): CheckinWindow = CheckinWindow(
        start = parseTime(obj.string("start"), obj.path, "start"),
        end = parseTime(obj.string("end"), obj.path, "end"),
    )

    private fun parseQuietHours(obj: JsonObject): QuietHours = QuietHours(
        start = parseTime(obj.string("start"), obj.path, "start"),
        end = parseTime(obj.string("end"), obj.path, "end"),
    )

    private fun parseDate(raw: String, path: String, field: String): LocalDate =
        try {
            LocalDate.parse(raw)
        } catch (_: DateTimeParseException) {
            fail(
                ExportErrorCode.InvalidField,
                "字段 $path.$field 不是有效的日期（YYYY-MM-DD）：$raw。",
                "$path.$field",
            )
        }

    private fun parseNullableDateTime(raw: String?, path: String, field: String): LocalDateTime? =
        raw?.let {
            try {
                LocalDateTime.parse(it)
            } catch (_: DateTimeParseException) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 $path.$field 不是有效的日期时间（YYYY-MM-DDTHH:mm）：$it。",
                    "$path.$field",
                )
            }
        }

    private fun parseTime(raw: String, path: String, field: String): LocalTime =
        try {
            LocalTime.parse(raw)
        } catch (_: DateTimeParseException) {
            fail(
                ExportErrorCode.InvalidField,
                "字段 $path.$field 不是有效的时间（HH:mm）：$raw。",
                "$path.$field",
            )
        }

    private inline fun <reified T : Enum<T>> enumByName(
        raw: String,
        path: String,
        field: String,
    ): T {
        val value = enumValues<T>().firstOrNull { it.name == raw }
            ?: fail(
                ExportErrorCode.InvalidField,
                "字段 $path.$field 的值无效：$raw。",
                "$path.$field",
            )
        return value
    }

    private fun ensureUniqueId(seen: MutableSet<Long>, id: Long, path: String, label: String) {
        if (!seen.add(id)) {
            fail(
                ExportErrorCode.DuplicateId,
                "${label} id 重复：$id（$path）。",
                path,
            )
        }
    }

    // ---------------------------------------------------------------------------------------
    // Encoding helpers
    // ---------------------------------------------------------------------------------------

    private fun encodeProfile(profile: MentorProfile): Map<String, Any?> = linkedMapOf(
        "name" to profile.name,
        "relationship" to profile.relationship,
        "personality" to profile.personality,
        "strictness" to profile.strictness,
        "speakingStyle" to profile.speakingStyle,
        "catchphrases" to profile.catchphrases,
        "bannedWords" to profile.bannedWords,
        "sampleMessages" to profile.sampleMessages,
        "identityNote" to profile.identityNote,
        "rawPromptOverride" to profile.rawPromptOverride,
        "safetyBoundaries" to profile.safetyBoundaries,
        "presetOrigin" to profile.presetOrigin.id,
        "updatedAt" to profile.updatedAt,
    )

    private fun encodeGoal(goal: Goal): Map<String, Any?> = linkedMapOf(
        "id" to goal.id,
        "title" to goal.title,
        "description" to goal.description,
        "category" to goal.category,
        "deadline" to goal.deadline.toString(),
        "priority" to goal.priority.name,
        "status" to goal.status.name,
        "template" to goal.template?.name,
        "subjects" to goal.subjects,
        "dailyStudyMinutes" to goal.dailyStudyMinutes,
        "createdAt" to goal.createdAt,
        "updatedAt" to goal.updatedAt,
    )

    private fun encodeTodo(todo: Todo): Map<String, Any?> = linkedMapOf(
        "id" to todo.id,
        "goalId" to todo.goalId,
        "title" to todo.title,
        "notes" to todo.notes,
        "dueAt" to todo.dueAt?.toString(),
        "recurrence" to linkedMapOf(
            "type" to todo.recurrence.type.name,
            "customIntervalDays" to todo.recurrence.customIntervalDays.coerceAtLeast(1),
        ),
        "estimatedMinutes" to todo.estimatedMinutes,
        "status" to todo.status.name,
        "completedAt" to todo.completedAt,
        "createdAt" to todo.createdAt,
        "updatedAt" to todo.updatedAt,
    )

    private fun encodeMessage(message: ChatMessage): Map<String, Any?> {
        val omitted = message.hasOmittedImageMarker()
        val content = if (omitted) {
            ensureImageOmittedPlaceholder(message.content)
        } else {
            message.content
        }
        return linkedMapOf(
            "id" to message.id,
            "role" to message.role.name,
            "kind" to message.kind.name,
            "content" to content,
            "status" to message.status.name,
            "timestamp" to message.timestamp,
            "isProactive" to message.isProactive,
            "pendingActionId" to message.pendingActionId,
            "tokenUsage" to message.tokenUsage?.let { usage ->
                linkedMapOf(
                    "promptTokens" to usage.promptTokens,
                    "completionTokens" to usage.completionTokens,
                    "totalTokens" to usage.totalTokens,
                )
            },
            "imageOmitted" to omitted,
        )
    }

    private fun encodePendingAction(action: PendingAction): Map<String, Any?> = linkedMapOf(
        "id" to action.id,
        "toolName" to action.toolName,
        "argumentsJson" to action.argumentsJson,
        "title" to action.title,
        "summary" to action.summary,
        "changes" to action.changes.map { change ->
            linkedMapOf(
                "label" to change.label,
                "before" to change.before,
                "after" to change.after,
            )
        },
        "status" to action.status.name,
        "errorDetail" to action.errorDetail,
        "createdAt" to action.createdAt,
        "resolvedAt" to action.resolvedAt,
        "undoSnapshotJson" to action.undoSnapshotJson,
    )

    private fun encodePlan(plan: SupervisionPlan): Map<String, Any?> = linkedMapOf(
        "id" to plan.id,
        "date" to plan.date.toString(),
        "generatedAt" to plan.generatedAt,
        "source" to plan.source.name,
        "status" to plan.status.name,
        "checkins" to plan.checkins.map(::encodeCheckin),
        "createdAt" to plan.createdAt,
        "updatedAt" to plan.updatedAt,
    )

    private fun encodeCheckin(checkin: SupervisionCheckin): Map<String, Any?> = linkedMapOf(
        "id" to checkin.id,
        "windowStart" to checkin.windowStart.toString(),
        "windowEnd" to checkin.windowEnd.toString(),
        "scheduledTime" to checkin.scheduledTime?.toString(),
        "intent" to checkin.intent.name,
        "draft" to checkin.draft,
        "status" to checkin.status.name,
        "linkedTodoId" to checkin.linkedTodoId,
        "skipReason" to checkin.skipReason,
        "sentMessageId" to checkin.sentMessageId,
        "isFollowUp" to checkin.isFollowUp,
        "createdAt" to checkin.createdAt,
        "updatedAt" to checkin.updatedAt,
    )

    private fun encodeMemoryFact(fact: MemoryFact): Map<String, Any?> = linkedMapOf(
        "id" to fact.id,
        "category" to fact.category.wireName,
        "content" to fact.content,
        "sourceMessageId" to fact.sourceMessageId,
        "createdAt" to fact.createdAt,
        "updatedAt" to fact.updatedAt,
    )

    private fun encodeSummary(summary: ConversationSummary): Map<String, Any?> = linkedMapOf(
        "content" to summary.content,
        "lastCoveredMessageId" to summary.lastCoveredMessageId,
        "updatedAt" to summary.updatedAt,
    )

    private fun encodeSchedule(schedule: SupervisionSchedule): Map<String, Any?> = linkedMapOf(
        "checkinsPerDay" to schedule.checkinsPerDay,
        "morningWindow" to encodeWindow(schedule.morningWindow),
        "middayWindow" to encodeWindow(schedule.middayWindow),
        "eveningWindow" to encodeWindow(schedule.eveningWindow),
        "middayEnabled" to schedule.middayEnabled,
        "quietHours" to linkedMapOf(
            "start" to schedule.quietHours.start.toString(),
            "end" to schedule.quietHours.end.toString(),
        ),
        "paused" to schedule.paused,
    )

    private fun encodeWindow(window: CheckinWindow): Map<String, Any?> = linkedMapOf(
        "start" to window.start.toString(),
        "end" to window.end.toString(),
    )

    // ---------------------------------------------------------------------------------------
    // JSON reader helpers
    // ---------------------------------------------------------------------------------------

    private class ValidationFailure(val error: ExportValidationError) : RuntimeException(error.message)

    private fun fail(code: ExportErrorCode, message: String, path: String? = null): Nothing =
        throw ValidationFailure(ExportValidationError(code, message, path))

    private class JsonObject(
        private val values: Map<String, Any?>,
        val path: String,
    ) {
        private fun fieldPath(key: String): String = if (path.isEmpty()) key else "$path.$key"

        private fun requiredRaw(key: String): Any? {
            if (!values.containsKey(key)) {
                fail(
                    ExportErrorCode.MissingField,
                    "缺少必需字段：${fieldPath(key)}。",
                    fieldPath(key),
                )
            }
            return values[key]
        }

        fun string(key: String): String {
            val value = requiredRaw(key)
            return value as? String ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${fieldPath(key)} 应为字符串。",
                fieldPath(key),
            )
        }

        fun nonBlankString(key: String): String {
            val value = string(key)
            if (value.isBlank()) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 不能为空。",
                    fieldPath(key),
                )
            }
            return value
        }

        fun nullableString(key: String): String? {
            val value = requiredRaw(key)
            return when (value) {
                null -> null
                is String -> value
                else -> fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 应为字符串或 null。",
                    fieldPath(key),
                )
            }
        }

        fun boolean(key: String): Boolean {
            val value = requiredRaw(key)
            return value as? Boolean ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${fieldPath(key)} 应为布尔值。",
                fieldPath(key),
            )
        }

        fun int(key: String, min: Int? = null, max: Int? = null): Int {
            val value = requiredRaw(key)
            val number = value as? Number ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${fieldPath(key)} 应为整数。",
                fieldPath(key),
            )
            val exact = number.exactLong(fieldPath(key))
            if (exact < Int.MIN_VALUE || exact > Int.MAX_VALUE) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 超出整数范围。",
                    fieldPath(key),
                )
            }
            val result = exact.toInt()
            if ((min != null && result < min) || (max != null && result > max)) {
                val range = when {
                    min != null && max != null -> "$min–$max"
                    min != null -> "≥ $min"
                    else -> "≤ $max"
                }
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 的值 $result 超出范围（$range）。",
                    fieldPath(key),
                )
            }
            return result
        }

        fun nullableInt(key: String, min: Int? = null, max: Int? = null): Int? {
            val value = requiredRaw(key)
            if (value == null) return null
            if (value !is Number) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 应为整数或 null。",
                    fieldPath(key),
                )
            }
            val exact = value.exactLong(fieldPath(key))
            if (exact < Int.MIN_VALUE || exact > Int.MAX_VALUE) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 超出整数范围。",
                    fieldPath(key),
                )
            }
            val result = exact.toInt()
            if ((min != null && result < min) || (max != null && result > max)) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 的值 $result 超出范围。",
                    fieldPath(key),
                )
            }
            return result
        }

        fun long(key: String, min: Long? = null): Long {
            val value = requiredRaw(key)
            val number = value as? Number ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${fieldPath(key)} 应为整数。",
                fieldPath(key),
            )
            val result = number.exactLong(fieldPath(key))
            if (min != null && result < min) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 的值 $result 超出范围（≥ $min）。",
                    fieldPath(key),
                )
            }
            return result
        }

        fun nullableLong(key: String, min: Long? = null): Long? {
            val value = requiredRaw(key)
            if (value == null) return null
            if (value !is Number) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 应为整数或 null。",
                    fieldPath(key),
                )
            }
            val result = value.exactLong(fieldPath(key))
            if (min != null && result < min) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)} 的值 $result 超出范围（≥ $min）。",
                    fieldPath(key),
                )
            }
            return result
        }

        fun array(key: String): List<Any?> {
            val value = requiredRaw(key)
            return value as? List<*> ?: fail(
                ExportErrorCode.InvalidField,
                "字段 ${fieldPath(key)} 应为数组。",
                fieldPath(key),
            )
        }

        fun stringList(key: String): List<String> =
            array(key).mapIndexed { index, item ->
                item as? String ?: fail(
                    ExportErrorCode.InvalidField,
                    "字段 ${fieldPath(key)}[$index] 应为字符串。",
                    "${fieldPath(key)}[$index]",
                )
            }

        fun objectValue(key: String): JsonObject {
            val value = requiredRaw(key)
            return asObject(value, fieldPath(key))
        }

        fun nullableObject(key: String): JsonObject? {
            val value = requiredRaw(key)
            if (value == null) return null
            return asObject(value, fieldPath(key))
        }

        fun objectArray(key: String): List<JsonObject> =
            array(key).mapIndexed { index, item ->
                asObject(item, "${fieldPath(key)}[$index]")
            }

        private fun asObject(value: Any?, objectPath: String): JsonObject {
            val map = value as? Map<*, *> ?: fail(
                ExportErrorCode.InvalidField,
                "字段 $objectPath 应为对象。",
                objectPath,
            )
            @Suppress("UNCHECKED_CAST")
            return JsonObject(map as Map<String, Any?>, objectPath)
        }

        private fun Number.exactLong(path: String): Long {
            if (this is Long) return this
            if (this is Int) return toLong()
            if (this is Short) return toLong()
            if (this is Byte) return toLong()
            val asDouble = toDouble()
            if (!asDouble.isFinite() || asDouble != floor(asDouble)) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 $path 应为整数。",
                    path,
                )
            }
            if (asDouble < Long.MIN_VALUE.toDouble() || asDouble > Long.MAX_VALUE.toDouble()) {
                fail(
                    ExportErrorCode.InvalidField,
                    "字段 $path 超出整数范围。",
                    path,
                )
            }
            return asDouble.toLong()
        }
    }
}
