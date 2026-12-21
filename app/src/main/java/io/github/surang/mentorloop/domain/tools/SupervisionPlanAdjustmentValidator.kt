package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.supervision.CheckinValidationInput
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanValidator
import java.time.LocalTime
import java.time.format.DateTimeFormatter

sealed interface PlanAdjustmentValidationResult {
    data class Valid(
        val updatedPlan: SupervisionPlan,
        val changes: List<PendingActionChange>,
        val summary: String,
    ) : PlanAdjustmentValidationResult

    data class Invalid(val message: String) : PlanAdjustmentValidationResult
}

/**
 * Pure argument and rule validation for `update_supervision_plan`. All changes are applied to a
 * copy of the plan and validated together against the learner's active windows, daily count,
 * quiet hours, minimum window duration, overlap rules, non-blank drafts, valid intents, and
 * existing linked todos. Anything invalid or unchanged is rejected without producing a plan.
 */
object SupervisionPlanAdjustmentValidator {
    private const val MAX_DRAFT_LENGTH = 2000
    private const val MAX_CHANGES = 8
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun validate(
        rawArgumentsJson: String,
        plan: SupervisionPlan,
        schedule: SupervisionSchedule,
        todos: List<Todo>,
        nowMillis: Long,
    ): PlanAdjustmentValidationResult = try {
        val arguments = parseArguments(rawArgumentsJson)
        validateParsed(arguments, plan, schedule, todos, nowMillis)
    } catch (error: AdjustmentValidationException) {
        PlanAdjustmentValidationResult.Invalid(error.message ?: "参数无效")
    }

    fun validate(
        arguments: Map<String, Any?>,
        plan: SupervisionPlan,
        schedule: SupervisionSchedule,
        todos: List<Todo>,
        nowMillis: Long,
    ): PlanAdjustmentValidationResult = try {
        validateParsed(arguments, plan, schedule, todos, nowMillis)
    } catch (error: AdjustmentValidationException) {
        PlanAdjustmentValidationResult.Invalid(error.message ?: "参数无效")
    }

    private fun parseArguments(raw: String): Map<String, Any?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw AdjustmentValidationException("缺少工具参数")
        val parsed = try {
            MiniJson.parse(trimmed)
        } catch (_: Exception) {
            throw AdjustmentValidationException("参数不是有效的 JSON")
        }
        val map = parsed as? Map<*, *> ?: throw AdjustmentValidationException("参数必须是 JSON 对象")
        if (map.keys.any { it !is String }) {
            throw AdjustmentValidationException("参数必须是 JSON 对象")
        }
        @Suppress("UNCHECKED_CAST")
        return map as Map<String, Any?>
    }

    private fun validateParsed(
        args: Map<String, Any?>,
        plan: SupervisionPlan,
        schedule: SupervisionSchedule,
        todos: List<Todo>,
        nowMillis: Long,
    ): PlanAdjustmentValidationResult {
        checkAllowed(args, setOf("changes"))
        if (plan.status != PlanStatus.Active) {
            throw AdjustmentValidationException("今日督导计划未处于进行中状态，无法调整。")
        }
        val rawChanges = args["changes"]
            ?: throw AdjustmentValidationException("缺少必填字段：changes")
        val items = rawChanges as? List<*>
            ?: throw AdjustmentValidationException("字段 changes 必须是数组")
        if (items.isEmpty()) {
            throw AdjustmentValidationException("至少提供一项要调整的问候")
        }
        if (items.size > MAX_CHANGES) {
            throw AdjustmentValidationException("一次最多调整 $MAX_CHANGES 次问候")
        }
        val requests = items.mapIndexed { index, item ->
            parseChange(item, index)
        }
        val duplicated = requests.groupBy { it.checkinId }.filterValues { it.size > 1 }.keys
        if (duplicated.isNotEmpty()) {
            throw AdjustmentValidationException("同一个问候不能在一次调整中重复出现")
        }

        val originalById = plan.checkins.associateBy { it.id }
        requests.forEach { request ->
            if (request.checkinId !in originalById) {
                throw AdjustmentValidationException("找不到 ID 为 ${request.checkinId} 的今日问候")
            }
            request.linkedTodoId?.let { todoId ->
                if (todos.none { it.id == todoId }) {
                    throw AdjustmentValidationException("找不到 ID 为 $todoId 的待办")
                }
            }
        }

        val requestsById = requests.associateBy { it.checkinId }
        val updatedCheckins = plan.checkins.map { original ->
            val request = requestsById[original.id] ?: return@map original
            if (original.isFollowUp) {
                throw AdjustmentValidationException("跟进问候由系统生成，无法调整。")
            }
            if (
                original.status != CheckinStatus.Planned &&
                original.status != CheckinStatus.Scheduled &&
                original.status != CheckinStatus.Delayed
            ) {
                throw AdjustmentValidationException(
                    "这次问候${checkinStatusLabel(original.status)}，无法调整。",
                )
            }
            val newStart = request.windowStart ?: original.windowStart
            val newEnd = request.windowEnd ?: original.windowEnd
            val windowChanged = newStart != original.windowStart || newEnd != original.windowEnd
            val updated = original.copy(
                windowStart = newStart,
                windowEnd = newEnd,
                scheduledTime = if (windowChanged) null else original.scheduledTime,
                intent = request.intent ?: original.intent,
                draft = request.draft ?: original.draft,
                linkedTodoId = if (request.linkedTodoSpecified) {
                    request.linkedTodoId
                } else {
                    original.linkedTodoId
                },
            ).copy(updatedAt = original.updatedAt)
            if (updated == original) original else updated.copy(updatedAt = nowMillis)
        }

        val errors = SupervisionPlanValidator.validate(
            checkins = updatedCheckins.map { checkin ->
                CheckinValidationInput(
                    windowStart = checkin.windowStart,
                    windowEnd = checkin.windowEnd,
                    scheduledTime = checkin.scheduledTime,
                    intent = checkin.intent,
                    draft = checkin.draft,
                    linkedTodoId = checkin.linkedTodoId,
                )
            },
            schedule = schedule,
            allowedWindows = schedule.activeWindows(),
        )
        if (errors.isNotEmpty()) {
            throw AdjustmentValidationException(describe(errors.first(), schedule))
        }

        val sorted = updatedCheckins.sortedWith(
            compareBy<SupervisionCheckin> { it.windowStart }
                .thenBy { it.windowEnd }
                .thenBy { it.id },
        )
        if (sorted == plan.checkins) {
            throw AdjustmentValidationException("没有实际变化")
        }

        val updatedById = sorted.associateBy { it.id }
        val todosById = todos.associateBy { it.id }
        val changes = buildList {
            plan.checkins.forEach { original ->
                val updated = updatedById[original.id] ?: return@forEach
                val prefix = "问候 #${original.id}"
                if (
                    updated.windowStart != original.windowStart ||
                    updated.windowEnd != original.windowEnd
                ) {
                    add(
                        PendingActionChange(
                            label = "$prefix · 时间窗口",
                            before = formatWindow(original.windowStart, original.windowEnd),
                            after = formatWindow(updated.windowStart, updated.windowEnd),
                        ),
                    )
                }
                if (updated.intent != original.intent) {
                    add(
                        PendingActionChange(
                            label = "$prefix · 意图",
                            before = intentLabel(original.intent),
                            after = intentLabel(updated.intent),
                        ),
                    )
                }
                if (updated.draft != original.draft) {
                    add(
                        PendingActionChange(
                            label = "$prefix · 草稿",
                            before = original.draft,
                            after = updated.draft,
                        ),
                    )
                }
                if (updated.linkedTodoId != original.linkedTodoId) {
                    add(
                        PendingActionChange(
                            label = "$prefix · 关联待办",
                            before = original.linkedTodoId
                                ?.let { id -> todosById[id]?.title ?: "#$id" }
                                ?: "未关联",
                            after = updated.linkedTodoId
                                ?.let { id -> todosById[id]?.title ?: "#$id" }
                                ?: "未关联",
                        ),
                    )
                }
            }
        }
        if (changes.isEmpty()) {
            throw AdjustmentValidationException("没有实际变化")
        }
        val updatedPlan = plan.copy(
            checkins = sorted,
            updatedAt = nowMillis,
        )
        return PlanAdjustmentValidationResult.Valid(
            updatedPlan = updatedPlan,
            changes = changes,
            summary = "已自动应用以下调整并重新排程今日问候；如需还原，可在卡片中撤销。",
        )
    }

    private data class ChangeRequest(
        val checkinId: Long,
        val windowStart: LocalTime? = null,
        val windowEnd: LocalTime? = null,
        val intent: CheckinIntent? = null,
        val draft: String? = null,
        val linkedTodoSpecified: Boolean = false,
        val linkedTodoId: Long? = null,
    )

    private fun parseChange(raw: Any?, index: Int): ChangeRequest {
        val label = "changes[$index]"
        val map = raw as? Map<*, *> ?: throw AdjustmentValidationException("$label 必须是对象")
        if (map.keys.any { it !is String }) {
            throw AdjustmentValidationException("$label 必须是对象")
        }
        @Suppress("UNCHECKED_CAST")
        val args = map as Map<String, Any?>
        checkAllowed(
            args,
            setOf("checkinId", "windowStart", "windowEnd", "intent", "draft", "linkedTodoId"),
            prefix = "$label.",
        )
        val checkinId = requiredLong(args, "checkinId", label)
        val hasWindowStart = args.containsKey("windowStart")
        val hasWindowEnd = args.containsKey("windowEnd")
        val hasIntent = args.containsKey("intent")
        val hasDraft = args.containsKey("draft")
        val hasLinkedTodo = args.containsKey("linkedTodoId")
        if (!hasWindowStart && !hasWindowEnd && !hasIntent && !hasDraft && !hasLinkedTodo) {
            throw AdjustmentValidationException("$label 至少提供一个要修改的字段")
        }
        val windowStart = if (hasWindowStart) {
            parseTime(args["windowStart"], "windowStart", label)
        } else {
            null
        }
        val windowEnd = if (hasWindowEnd) {
            parseTime(args["windowEnd"], "windowEnd", label)
        } else {
            null
        }
        val intent = if (hasIntent) {
            parseIntent(args["intent"], label)
        } else {
            null
        }
        val draft = if (hasDraft) {
            val rawDraft = args["draft"] as? String
                ?: throw AdjustmentValidationException("$label.draft 必须是字符串")
            val trimmed = rawDraft.trim()
            if (trimmed.isEmpty()) throw AdjustmentValidationException("草稿内容不能为空。")
            if (trimmed.length > MAX_DRAFT_LENGTH) {
                throw AdjustmentValidationException("$label.draft 过长")
            }
            trimmed
        } else {
            null
        }
        val linkedTodoId = if (hasLinkedTodo) {
            if (args["linkedTodoId"] == null) {
                null
            } else {
                parseLong(args["linkedTodoId"], "linkedTodoId", label)
            }
        } else {
            null
        }
        return ChangeRequest(
            checkinId = checkinId,
            windowStart = windowStart,
            windowEnd = windowEnd,
            intent = intent,
            draft = draft,
            linkedTodoSpecified = hasLinkedTodo,
            linkedTodoId = linkedTodoId,
        )
    }

    private fun checkAllowed(
        args: Map<String, Any?>,
        allowed: Set<String>,
        prefix: String = "",
    ) {
        val unknown = args.keys.filterNot { it in allowed }
        if (unknown.isNotEmpty()) {
            throw AdjustmentValidationException("不支持的字段：${unknown.joinToString("、") { prefix + it }}")
        }
    }

    private fun requiredLong(args: Map<String, Any?>, key: String, label: String): Long {
        if (!args.containsKey(key) || args[key] == null) {
            throw AdjustmentValidationException("缺少必填字段：$key")
        }
        return parseLong(args[key], key, label)
    }

    private fun parseLong(value: Any?, key: String, label: String): Long {
        val number = when (value) {
            is Number -> {
                val double = value.toDouble()
                if (double.isNaN() || double.isInfinite() || double != Math.floor(double)) {
                    throw AdjustmentValidationException("$label.$key 必须是正整数")
                }
                value.toLong()
            }

            is String -> value.trim().toLongOrNull()
                ?: throw AdjustmentValidationException("$label.$key 必须是正整数")

            else -> throw AdjustmentValidationException("$label.$key 必须是正整数")
        }
        if (number < 1L) throw AdjustmentValidationException("$label.$key 必须是正整数")
        return number
    }

    private fun parseTime(value: Any?, key: String, label: String): LocalTime {
        val raw = value as? String
            ?: throw AdjustmentValidationException("$label.$key 时间格式应为 HH:mm")
        val match = TIME_REGEX.matchEntire(raw.trim())
            ?: throw AdjustmentValidationException("$label.$key 时间格式应为 HH:mm")
        val hour = match.groupValues[1].toIntOrNull()
        val minute = match.groupValues[2].toIntOrNull()
        return runCatching { LocalTime.of(hour!!, minute!!) }.getOrNull()
            ?: throw AdjustmentValidationException("$label.$key 时间格式应为 HH:mm")
    }

    private fun parseIntent(value: Any?, label: String): CheckinIntent {
        val raw = value as? String
            ?: throw AdjustmentValidationException("$label.intent 必须是字符串")
        return when (raw.trim().lowercase()) {
            "plan", "计划" -> CheckinIntent.Plan
            "progress", "进度" -> CheckinIntent.Progress
            "review", "回顾" -> CheckinIntent.Review
            "follow-up", "followup", "follow_up", "跟进" -> CheckinIntent.FollowUp
            else -> throw AdjustmentValidationException(
                "$label.intent 必须是 plan、progress、review 或 follow-up",
            )
        }
    }

    private fun describe(error: PlanValidationError, schedule: SupervisionSchedule): String =
        when (error) {
            PlanValidationError.InvalidTimeFormat -> "时间格式无效，请使用 HH:mm（例如 07:30）。"
            PlanValidationError.InvalidCount -> {
                val max = schedule.checkinsPerDay.coerceIn(
                    SupervisionSchedule.MIN_CHECKINS_PER_DAY,
                    SupervisionSchedule.MAX_CHECKINS_PER_DAY,
                )
                "每日问候次数需为 1–3 次，且不能超过当前设置的 $max 次。"
            }

            PlanValidationError.InvalidWindow -> "结束时间必须晚于开始时间，且窗口需在同一天内。"
            PlanValidationError.WindowTooShort -> "时间窗口至少需要 10 分钟。"
            PlanValidationError.OverlappingWindows -> "时间窗口不能与其他问候重叠。"
            PlanValidationError.QuietHours -> {
                "时间窗口或计划时间不能落在安静时段（" +
                    "${formatWindow(schedule.quietHours.start, schedule.quietHours.end)}）内。"
            }

            PlanValidationError.OutsideAllowedWindow -> {
                val windows = schedule.activeWindows().joinToString("、") {
                    formatWindow(it.start, it.end)
                }
                "时间窗口需完全位于配置的允许时段内（$windows）。"
            }

            PlanValidationError.ScheduledTimeOutsideWindow -> "计划时间需位于时间窗口内。"
            PlanValidationError.BlankDraft -> "草稿内容不能为空。"
            PlanValidationError.CheckinNotFound -> "找不到这次问候。"
        }

    private fun intentLabel(intent: CheckinIntent): String = when (intent) {
        CheckinIntent.Plan -> "计划"
        CheckinIntent.Progress -> "进度"
        CheckinIntent.Review -> "回顾"
        CheckinIntent.FollowUp -> "跟进"
    }

    private fun checkinStatusLabel(status: CheckinStatus): String = when (status) {
        CheckinStatus.Planned -> "待进行"
        CheckinStatus.Scheduled -> "已排程"
        CheckinStatus.Sent -> "已发送"
        CheckinStatus.Skipped -> "已跳过"
        CheckinStatus.Delayed -> "延后"
        CheckinStatus.Cancelled -> "已取消"
    }

    private fun formatWindow(start: LocalTime, end: LocalTime): String =
        "${start.format(TIME_FORMATTER)}–${end.format(TIME_FORMATTER)}"

    private val TIME_REGEX = Regex("""^([01]?\d|2[0-3]):([0-5]\d)$""")
}

private class AdjustmentValidationException(message: String) : Exception(message)
