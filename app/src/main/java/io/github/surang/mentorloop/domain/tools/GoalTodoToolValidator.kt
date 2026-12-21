package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

sealed interface ToolValidationResult {
    data class Valid(
        val command: GoalTodoCommand,
        val argumentsJson: String,
        val title: String,
        val summary: String,
        val changes: List<PendingActionChange>,
    ) : ToolValidationResult

    data class Invalid(val message: String) : ToolValidationResult
}

/**
 * Pure local validation and human-readable proposal builder for the six goal/todo tools.
 * Argument shape and domain rules are checked before anything is persisted; referential checks
 * use the current goals/todos snapshot so nonexistent or inactive records fail cleanly.
 */
object GoalTodoToolValidator {
    private const val MAX_TITLE = 200
    private const val MAX_LONG_TEXT = 2000
    private const val MAX_CATEGORY = 100
    const val DEFAULT_DEADLINE_DAYS = 30L

    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)
    private val DATE_TIME_FORMATTERS: List<DateTimeFormatter> = listOf(
        "uuuu-MM-dd HH:mm",
        "uuuu-MM-dd'T'HH:mm",
        "uuuu-MM-dd HH:mm:ss",
        "uuuu-MM-dd'T'HH:mm:ss",
    ).map { pattern ->
        DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT)
    }

    fun validate(
        toolName: String,
        rawArgumentsJson: String,
        goals: List<Goal>,
        todos: List<Todo>,
        now: LocalDateTime,
    ): ToolValidationResult = try {
        val arguments = parseArguments(rawArgumentsJson)
        validateParsed(toolName, arguments, goals, todos, now)
    } catch (error: ToolValidationException) {
        ToolValidationResult.Invalid(error.message ?: "参数无效")
    }

    fun validate(
        toolName: String,
        arguments: Map<String, Any?>,
        goals: List<Goal>,
        todos: List<Todo>,
        now: LocalDateTime,
    ): ToolValidationResult = try {
        validateParsed(toolName, arguments, goals, todos, now)
    } catch (error: ToolValidationException) {
        ToolValidationResult.Invalid(error.message ?: "参数无效")
    }

    private fun parseArguments(raw: String): Map<String, Any?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw ToolValidationException("缺少工具参数")
        val parsed = try {
            MiniJson.parse(trimmed)
        } catch (error: Exception) {
            throw ToolValidationException("参数不是有效的 JSON")
        }
        val map = parsed as? Map<*, *> ?: throw ToolValidationException("参数必须是 JSON 对象")
        if (map.keys.any { it !is String }) {
            throw ToolValidationException("参数必须是 JSON 对象")
        }
        @Suppress("UNCHECKED_CAST")
        return map as Map<String, Any?>
    }

    private fun validateParsed(
        toolName: String,
        args: Map<String, Any?>,
        goals: List<Goal>,
        todos: List<Todo>,
        now: LocalDateTime,
    ): ToolValidationResult = when (toolName) {
        GoalTodoTools.CREATE_GOAL -> validateCreateGoal(args, now)
        GoalTodoTools.UPDATE_GOAL -> validateUpdateGoal(args, goals)
        GoalTodoTools.ARCHIVE_GOAL -> validateArchiveGoal(args, goals)
        GoalTodoTools.CREATE_TODO -> validateCreateTodo(args, goals)
        GoalTodoTools.UPDATE_TODO -> validateUpdateTodo(args, goals, todos)
        GoalTodoTools.COMPLETE_TODO -> validateCompleteTodo(args, todos, now)
        else -> throw ToolValidationException("未知的工具：$toolName")
    }

    private fun validateCreateGoal(
        args: Map<String, Any?>,
        now: LocalDateTime,
    ): ToolValidationResult.Valid {
        checkAllowed(
            args,
            setOf("title", "description", "category", "deadline", "priority"),
        )
        val title = requiredString(args, "title", allowEmpty = false, maxLength = MAX_TITLE)
        val description = looseOptionalString(args, "description", MAX_LONG_TEXT)
        val category = looseOptionalString(args, "category", MAX_CATEGORY).ifBlank { "学习" }
        val deadline = parsedDateOrNull(args["deadline"], "deadline")
            ?: now.toLocalDate().plusDays(DEFAULT_DEADLINE_DAYS)
        val priority = parsePriorityOrNull(args["priority"], "priority") ?: GoalPriority.Medium
        val command = GoalTodoCommand.CreateGoal(
            title = title,
            description = description,
            category = category,
            deadline = deadline,
            priority = priority,
        )
        val changes = buildList {
            add(PendingActionChange("标题", after = title))
            if (description.isNotEmpty()) add(PendingActionChange("描述", after = description))
            add(PendingActionChange("分类", after = category))
            add(PendingActionChange("截止日期", after = deadline.toString()))
            add(PendingActionChange("优先级", after = priorityLabel(priority)))
        }
        return valid(
            command = command,
            title = "创建目标「$title」",
            summary = "确认后会保存这个新目标；未确认前不会写入。",
            changes = changes,
        )
    }

    private fun validateUpdateGoal(
        args: Map<String, Any?>,
        goals: List<Goal>,
    ): ToolValidationResult.Valid {
        checkAllowed(
            args,
            setOf("goalId", "title", "description", "category", "deadline", "priority", "status"),
        )
        val goalId = requiredLong(args, "goalId", MIN_ID, null)
        val goal = goals.firstOrNull { it.id == goalId }
            ?: throw ToolValidationException("找不到 ID 为 $goalId 的目标")
        if (goal.status == GoalStatus.Archived) {
            throw ToolValidationException("目标「${goal.title}」已归档，无法修改")
        }
        val title = strictOptionalString(args, "title", allowEmpty = false, maxLength = MAX_TITLE)
        val description = strictOptionalString(args, "description", allowEmpty = true, maxLength = MAX_LONG_TEXT)
        val category = strictOptionalString(args, "category", allowEmpty = false, maxLength = MAX_CATEGORY)
        val deadline = if (args.containsKey("deadline")) {
            parsedDateOrNull(args["deadline"] ?: throw fieldTypeError("deadline", "日期"), "deadline")
        } else {
            null
        }
        val priority = if (args.containsKey("priority")) {
            parsePriorityOrNull(args["priority"], "priority")
        } else {
            null
        }
        val status = if (args.containsKey("status")) {
            parseStatusOrNull(args["status"], "status")
        } else {
            null
        }
        val patch = GoalPatch(
            title = title,
            description = description,
            category = category,
            deadline = deadline,
            priority = priority,
            status = status,
        )
        if (patch.isEmpty()) throw ToolValidationException("至少提供一个要修改的字段")
        val changes = buildList {
            patch.title?.let { newTitle ->
                if (newTitle != goal.title) add(PendingActionChange("标题", goal.title, newTitle))
            }
            patch.description?.let { newDescription ->
                if (newDescription != goal.description) {
                    add(
                        PendingActionChange(
                            "描述",
                            displayText(goal.description),
                            displayText(newDescription),
                        ),
                    )
                }
            }
            patch.category?.let { newCategory ->
                if (newCategory != goal.category) {
                    add(PendingActionChange("分类", displayText(goal.category), newCategory))
                }
            }
            patch.deadline?.let { newDeadline ->
                if (newDeadline != goal.deadline) {
                    add(PendingActionChange("截止日期", goal.deadline.toString(), newDeadline.toString()))
                }
            }
            patch.priority?.let { newPriority ->
                if (newPriority != goal.priority) {
                    add(PendingActionChange("优先级", priorityLabel(goal.priority), priorityLabel(newPriority)))
                }
            }
            patch.status?.let { newStatus ->
                if (newStatus != goal.status) {
                    add(PendingActionChange("状态", statusLabel(goal.status), statusLabel(newStatus)))
                }
            }
        }
        if (changes.isEmpty()) throw ToolValidationException("没有实际变化")
        val command = GoalTodoCommand.UpdateGoal(goalId = goalId, patch = patch)
        return valid(
            command = command,
            title = "修改目标「${goal.title}」",
            summary = "确认后会把以下修改保存到目标；未确认前不会写入。",
            changes = changes,
        )
    }

    private fun validateArchiveGoal(
        args: Map<String, Any?>,
        goals: List<Goal>,
    ): ToolValidationResult.Valid {
        checkAllowed(args, setOf("goalId"))
        val goalId = requiredLong(args, "goalId", MIN_ID, null)
        val goal = goals.firstOrNull { it.id == goalId }
            ?: throw ToolValidationException("找不到 ID 为 $goalId 的目标")
        if (goal.status == GoalStatus.Archived) {
            throw ToolValidationException("目标「${goal.title}」已经归档")
        }
        val command = GoalTodoCommand.ArchiveGoal(goalId = goalId)
        return valid(
            command = command,
            title = "归档目标「${goal.title}」",
            summary = "确认后目标会移入「已归档」，关联待办仍会保留，可随时恢复。",
            changes = listOf(
                PendingActionChange("状态", statusLabel(goal.status), statusLabel(GoalStatus.Archived)),
            ),
        )
    }

    private fun validateCreateTodo(
        args: Map<String, Any?>,
        goals: List<Goal>,
    ): ToolValidationResult.Valid {
        checkAllowed(
            args,
            setOf(
                "goalId",
                "title",
                "notes",
                "dueAt",
                "recurrence",
                "customIntervalDays",
                "estimatedMinutes",
            ),
        )
        val goalId = looseOptionalLong(args, "goalId", MIN_ID, null)
        val linkedGoal = goalId?.let { id ->
            val goal = goals.firstOrNull { it.id == id }
                ?: throw ToolValidationException("找不到 ID 为 $id 的目标")
            if (goal.status != GoalStatus.Active) {
                throw ToolValidationException("目标「${goal.title}」不是进行中状态，无法关联待办")
            }
            goal
        }
        val title = requiredString(args, "title", allowEmpty = false, maxLength = MAX_TITLE)
        val notes = looseOptionalString(args, "notes", MAX_LONG_TEXT)
        val dueAt = parsedDateTimeOrNull(args["dueAt"], "dueAt")
        val recurrence = parseCreateRecurrence(args)
        val estimatedMinutes = looseOptionalLong(args, "estimatedMinutes", 1, MAX_ESTIMATED_MINUTES)
            ?.toInt()
        val command = GoalTodoCommand.CreateTodo(
            goalId = goalId,
            title = title,
            notes = notes,
            dueAt = dueAt,
            recurrence = recurrence,
            estimatedMinutes = estimatedMinutes,
        )
        val changes = buildList {
            add(PendingActionChange("标题", after = title))
            add(PendingActionChange("关联目标", after = linkedGoal?.title ?: "独立待办"))
            if (notes.isNotEmpty()) add(PendingActionChange("备注", after = notes))
            dueAt?.let { add(PendingActionChange("截止时间", after = formatDateTime(it))) }
            if (recurrence.type != RecurrenceType.None) {
                add(PendingActionChange("重复规则", after = recurrenceLabel(recurrence)))
            }
            estimatedMinutes?.let { add(PendingActionChange("预计时长", after = "$it 分钟")) }
        }
        return valid(
            command = command,
            title = "创建待办「$title」",
            summary = "确认后会添加一项新待办；未确认前不会写入。",
            changes = changes,
        )
    }

    private fun validateUpdateTodo(
        args: Map<String, Any?>,
        goals: List<Goal>,
        todos: List<Todo>,
    ): ToolValidationResult.Valid {
        checkAllowed(
            args,
            setOf(
                "todoId",
                "goalId",
                "title",
                "notes",
                "dueAt",
                "recurrence",
                "customIntervalDays",
                "estimatedMinutes",
            ),
        )
        val todoId = requiredLong(args, "todoId", MIN_ID, null)
        val todo = todos.firstOrNull { it.id == todoId }
            ?: throw ToolValidationException("找不到 ID 为 $todoId 的待办")
        val patchKeys = setOf(
            "goalId",
            "title",
            "notes",
            "dueAt",
            "recurrence",
            "customIntervalDays",
            "estimatedMinutes",
        )
        if (args.keys.none { it in patchKeys }) {
            throw ToolValidationException("至少提供一个要修改的字段")
        }

        var goalIdSpecified = false
        var newGoalId: Long? = null
        var newGoalTitle: String? = null
        if (args.containsKey("goalId")) {
            goalIdSpecified = true
            newGoalId = if (args["goalId"] == null) {
                null
            } else {
                val id = requiredLong(args, "goalId", MIN_ID, null)
                val linkedGoal = goals.firstOrNull { it.id == id }
                    ?: throw ToolValidationException("找不到 ID 为 $id 的目标")
                if (linkedGoal.status != GoalStatus.Active) {
                    throw ToolValidationException("目标「${linkedGoal.title}」不是进行中状态，无法关联待办")
                }
                newGoalTitle = linkedGoal.title
                id
            }
        }
        val newTitle = strictOptionalString(args, "title", allowEmpty = false, maxLength = MAX_TITLE)
        val newNotes = strictOptionalString(args, "notes", allowEmpty = true, maxLength = MAX_LONG_TEXT)

        var dueAtSpecified = false
        var newDueAt: LocalDateTime? = null
        if (args.containsKey("dueAt")) {
            dueAtSpecified = true
            newDueAt = if (args["dueAt"] == null) {
                null
            } else {
                parsedDateTimeOrNull(args["dueAt"], "dueAt")
            }
        }

        var recurrenceSpecified = false
        var newRecurrence: RecurrenceRule? = null
        val hasRecurrence = args.containsKey("recurrence")
        val hasInterval = args.containsKey("customIntervalDays")
        if (hasRecurrence) {
            recurrenceSpecified = true
            val type = parseRecurrenceTypeOrNull(args["recurrence"], "recurrence")
                ?: throw fieldTypeError("recurrence", "重复规则")
            val interval = if (hasInterval && args["customIntervalDays"] != null) {
                requiredLong(args, "customIntervalDays", 1, MAX_CUSTOM_INTERVAL_DAYS).toInt()
            } else {
                null
            }
            newRecurrence = if (type == RecurrenceType.Custom) {
                val days = interval
                    ?: if (todo.recurrence.type == RecurrenceType.Custom) {
                        todo.recurrence.customIntervalDays.coerceAtLeast(1)
                    } else {
                        throw ToolValidationException("使用 custom 重复规则时需要提供 customIntervalDays")
                    }
                RecurrenceRule(RecurrenceType.Custom, days)
            } else {
                if (interval != null) {
                    throw ToolValidationException("只有 custom 重复规则可以设置 customIntervalDays")
                }
                RecurrenceRule(type, 1)
            }
        } else if (hasInterval) {
            val rawInterval = args["customIntervalDays"]
                ?: throw fieldTypeError("customIntervalDays", "整数")
            val days = requiredLong(mapOf("customIntervalDays" to rawInterval), "customIntervalDays", 1, MAX_CUSTOM_INTERVAL_DAYS)
                .toInt()
            if (todo.recurrence.type != RecurrenceType.Custom) {
                throw ToolValidationException("只有 custom 重复规则可以设置 customIntervalDays")
            }
            recurrenceSpecified = true
            newRecurrence = RecurrenceRule(RecurrenceType.Custom, days)
        }

        var estimatedSpecified = false
        var newEstimatedMinutes: Int? = null
        if (args.containsKey("estimatedMinutes")) {
            estimatedSpecified = true
            newEstimatedMinutes = if (args["estimatedMinutes"] == null) {
                null
            } else {
                requiredLong(args, "estimatedMinutes", 1, MAX_ESTIMATED_MINUTES).toInt()
            }
        }

        val patch = TodoPatch(
            goalIdSpecified = goalIdSpecified,
            goalId = if (goalIdSpecified) newGoalId else null,
            title = newTitle,
            notes = newNotes,
            dueAtSpecified = dueAtSpecified,
            dueAt = if (dueAtSpecified) newDueAt else null,
            recurrenceSpecified = recurrenceSpecified,
            recurrence = newRecurrence,
            estimatedMinutesSpecified = estimatedSpecified,
            estimatedMinutes = if (estimatedSpecified) newEstimatedMinutes else null,
        )
        if (patch.isEmpty()) throw ToolValidationException("至少提供一个要修改的字段")

        val goalTitles = goals.associate { it.id to it.title }
        val changes = buildList {
            if (goalIdSpecified && newGoalId != todo.goalId) {
                val before = todo.goalId?.let { goalTitles[it] } ?: "独立待办"
                val after = newGoalId?.let { newGoalTitle ?: goalTitles[it] } ?: "独立待办"
                add(PendingActionChange("关联目标", before, after))
            }
            if (newTitle != null && newTitle != todo.title) {
                add(PendingActionChange("标题", todo.title, newTitle))
            }
            if (newNotes != null && newNotes != todo.notes) {
                add(PendingActionChange("备注", displayText(todo.notes), displayText(newNotes)))
            }
            if (dueAtSpecified && newDueAt != todo.dueAt) {
                val before = todo.dueAt?.let { formatDateTime(it) } ?: "不设截止时间"
                val after = newDueAt?.let { formatDateTime(it) } ?: "不设截止时间"
                add(PendingActionChange("截止时间", before, after))
            }
            if (recurrenceSpecified && newRecurrence != null && newRecurrence != todo.recurrence) {
                add(
                    PendingActionChange(
                        "重复规则",
                        recurrenceLabel(todo.recurrence),
                        recurrenceLabel(newRecurrence),
                    ),
                )
            }
            if (estimatedSpecified && newEstimatedMinutes != todo.estimatedMinutes) {
                val before = todo.estimatedMinutes?.let { "$it 分钟" } ?: "未设置"
                val after = newEstimatedMinutes?.let { "$it 分钟" } ?: "未设置"
                add(PendingActionChange("预计时长", before, after))
            }
        }
        if (changes.isEmpty()) throw ToolValidationException("没有实际变化")
        val command = GoalTodoCommand.UpdateTodo(todoId = todoId, patch = patch)
        return valid(
            command = command,
            title = "修改待办「${todo.title}」",
            summary = "确认后会把以下修改保存到待办；未确认前不会写入。",
            changes = changes,
        )
    }

    private fun validateCompleteTodo(
        args: Map<String, Any?>,
        todos: List<Todo>,
        now: LocalDateTime,
    ): ToolValidationResult.Valid {
        checkAllowed(args, setOf("todoId"))
        val todoId = requiredLong(args, "todoId", MIN_ID, null)
        val todo = todos.firstOrNull { it.id == todoId }
            ?: throw ToolValidationException("找不到 ID 为 $todoId 的待办")
        if (todo.isCompleted) {
            throw ToolValidationException("待办「${todo.title}」已经完成")
        }
        val nextDueAt = todo.recurrence.nextDueAt(todo, now)
        val changes = buildList {
            add(PendingActionChange("状态", "未完成", "已完成"))
            if (nextDueAt != null) {
                add(PendingActionChange("下一次待办", after = "自动生成于 ${formatDateTime(nextDueAt)}"))
            }
        }
        val summary = if (nextDueAt != null) {
            "确认后会标记为已完成，并按重复规则生成下一次待办（${formatDateTime(nextDueAt)}）。"
        } else {
            "确认后会标记为已完成；未确认前不会写入。"
        }
        val command = GoalTodoCommand.CompleteTodo(todoId = todoId)
        return valid(
            command = command,
            title = "完成待办「${todo.title}」",
            summary = summary,
            changes = changes,
        )
    }

    private fun parseCreateRecurrence(args: Map<String, Any?>): RecurrenceRule {
        val type = if (!args.containsKey("recurrence") || args["recurrence"] == null) {
            RecurrenceType.None
        } else {
            parseRecurrenceTypeOrNull(args["recurrence"], "recurrence")
                ?: throw fieldTypeError("recurrence", "重复规则")
        }
        val interval = if (args.containsKey("customIntervalDays") && args["customIntervalDays"] != null) {
            requiredLong(args, "customIntervalDays", 1, MAX_CUSTOM_INTERVAL_DAYS).toInt()
        } else {
            null
        }
        return if (type == RecurrenceType.Custom) {
            RecurrenceRule(
                RecurrenceType.Custom,
                interval ?: throw ToolValidationException("使用 custom 重复规则时需要提供 customIntervalDays"),
            )
        } else {
            if (interval != null) {
                throw ToolValidationException("只有 custom 重复规则可以设置 customIntervalDays")
            }
            RecurrenceRule(type, 1)
        }
    }

    private fun valid(
        command: GoalTodoCommand,
        title: String,
        summary: String,
        changes: List<PendingActionChange>,
    ): ToolValidationResult.Valid = ToolValidationResult.Valid(
        command = command,
        argumentsJson = MiniJson.stringify(command.toArgumentMap()),
        title = title,
        summary = summary,
        changes = changes,
    )

    private fun checkAllowed(args: Map<String, Any?>, allowed: Set<String>) {
        val unknown = args.keys.filterNot { it in allowed }
        if (unknown.isNotEmpty()) {
            throw ToolValidationException("不支持的字段：${unknown.joinToString("、")}")
        }
    }

    private fun requiredString(
        args: Map<String, Any?>,
        key: String,
        allowEmpty: Boolean,
        maxLength: Int,
    ): String {
        if (!args.containsKey(key) || args[key] == null) {
            throw ToolValidationException("缺少必填字段：$key")
        }
        return stringValue(args[key], key, allowEmpty, maxLength)
    }

    private fun strictOptionalString(
        args: Map<String, Any?>,
        key: String,
        allowEmpty: Boolean,
        maxLength: Int,
    ): String? {
        if (!args.containsKey(key)) return null
        return stringValue(args[key], key, allowEmpty, maxLength)
    }

    private fun looseOptionalString(
        args: Map<String, Any?>,
        key: String,
        maxLength: Int,
    ): String {
        if (!args.containsKey(key) || args[key] == null) return ""
        return stringValue(args[key], key, allowEmpty = true, maxLength)
    }

    private fun stringValue(
        value: Any?,
        key: String,
        allowEmpty: Boolean,
        maxLength: Int,
    ): String {
        if (value !is String) throw fieldTypeError(key, "字符串")
        val trimmed = value.trim()
        if (!allowEmpty && trimmed.isEmpty()) throw ToolValidationException("字段 $key 不能为空")
        if (trimmed.length > maxLength) throw ToolValidationException("字段 $key 过长")
        return trimmed
    }

    private fun requiredLong(
        args: Map<String, Any?>,
        key: String,
        min: Long,
        max: Long?,
    ): Long {
        if (!args.containsKey(key) || args[key] == null) {
            throw ToolValidationException("缺少必填字段：$key")
        }
        return longValue(args[key], key, min, max)
    }

    private fun looseOptionalLong(
        args: Map<String, Any?>,
        key: String,
        min: Long,
        max: Long?,
    ): Long? {
        if (!args.containsKey(key) || args[key] == null) return null
        return longValue(args[key], key, min, max)
    }

    private fun longValue(
        value: Any?,
        key: String,
        min: Long,
        max: Long?,
    ): Long {
        val number = when (value) {
            is Number -> {
                val double = value.toDouble()
                if (double.isNaN() || double.isInfinite() || double != Math.floor(double)) {
                    throw fieldTypeError(key, "整数")
                }
                value.toLong()
            }
            is String -> value.trim().toLongOrNull() ?: throw fieldTypeError(key, "整数")
            else -> throw fieldTypeError(key, "整数")
        }
        if (number < min || (max != null && number > max)) {
            throw ToolValidationException("字段 $key 超出允许范围")
        }
        return number
    }

    private fun parsedDateOrNull(value: Any?, key: String): LocalDate? {
        if (value == null) return null
        if (value !is String) throw fieldTypeError(key, "日期")
        return try {
            LocalDate.parse(value.trim(), DATE_FORMATTER)
        } catch (error: DateTimeParseException) {
            throw ToolValidationException("字段 $key 日期格式应为 YYYY-MM-DD")
        }
    }

    private fun parsedDateTimeOrNull(value: Any?, key: String): LocalDateTime? {
        if (value == null) return null
        if (value !is String) throw fieldTypeError(key, "时间")
        val trimmed = value.trim()
        for (formatter in DATE_TIME_FORMATTERS) {
            try {
                return LocalDateTime.parse(trimmed, formatter)
            } catch (_: DateTimeParseException) {
                // Try the next accepted layout.
            }
        }
        throw ToolValidationException("字段 $key 时间格式应为 YYYY-MM-DD HH:mm")
    }

    private fun parsePriorityOrNull(value: Any?, key: String): GoalPriority? {
        if (value == null) return null
        if (value !is String) throw fieldTypeError(key, "优先级")
        return when (value.trim().lowercase()) {
            "high", "高" -> GoalPriority.High
            "medium", "中" -> GoalPriority.Medium
            "low", "低" -> GoalPriority.Low
            else -> throw ToolValidationException("字段 $key 必须是 low、medium 或 high")
        }
    }

    private fun parseStatusOrNull(value: Any?, key: String): GoalStatus? {
        if (value == null) return null
        if (value !is String) throw fieldTypeError(key, "状态")
        return when (value.trim().lowercase()) {
            "active", "进行中" -> GoalStatus.Active
            "completed", "已完成" -> GoalStatus.Completed
            "archived", "已归档" -> GoalStatus.Archived
            else -> throw ToolValidationException("字段 $key 必须是 active、completed 或 archived")
        }
    }

    private fun parseRecurrenceTypeOrNull(value: Any?, key: String): RecurrenceType? {
        if (value == null) return null
        if (value !is String) throw fieldTypeError(key, "重复规则")
        return when (value.trim().lowercase()) {
            "none", "不重复" -> RecurrenceType.None
            "daily", "每天", "每日" -> RecurrenceType.Daily
            "weekly", "每周" -> RecurrenceType.Weekly
            "custom", "自定义" -> RecurrenceType.Custom
            else -> throw ToolValidationException("字段 $key 必须是 none、daily、weekly 或 custom")
        }
    }

    private fun fieldTypeError(key: String, expected: String): ToolValidationException =
        ToolValidationException("字段 $key 必须是$expected")

    private fun displayText(raw: String): String = raw.trim().ifEmpty { "（空）" }

    private fun priorityLabel(priority: GoalPriority): String = when (priority) {
        GoalPriority.High -> "高"
        GoalPriority.Medium -> "中"
        GoalPriority.Low -> "低"
    }

    private fun statusLabel(status: GoalStatus): String = when (status) {
        GoalStatus.Active -> "进行中"
        GoalStatus.Completed -> "已完成"
        GoalStatus.Archived -> "已归档"
    }

    private fun recurrenceLabel(rule: RecurrenceRule): String = when (rule.type) {
        RecurrenceType.None -> "不重复"
        RecurrenceType.Daily -> "每天"
        RecurrenceType.Weekly -> "每周"
        RecurrenceType.Custom -> "每 ${rule.customIntervalDays.coerceAtLeast(1)} 天"
    }

    private fun formatDateTime(value: LocalDateTime): String = value.format(OUTPUT_DATE_TIME)

    private const val MIN_ID = 1L
    private const val MAX_CUSTOM_INTERVAL_DAYS = 365L
    private const val MAX_ESTIMATED_MINUTES = 1440L
}

private class ToolValidationException(message: String) : Exception(message)
