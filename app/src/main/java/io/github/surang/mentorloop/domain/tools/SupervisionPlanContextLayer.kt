package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Gives the mentor today's plan check-in IDs, windows, intents, drafts, and scheduling rules so
 * it can call `update_supervision_plan` with real IDs while local validation remains the guard.
 */
class SupervisionPlanContextLayer(
    private val plan: SupervisionPlan?,
    private val schedule: SupervisionSchedule,
) : ContextPromptLayer {
    override fun render(now: LocalDateTime, zone: ZoneId): String = buildString {
        val windows = schedule.activeWindows()
        val maxCount = schedule.checkinsPerDay.coerceIn(
            SupervisionSchedule.MIN_CHECKINS_PER_DAY,
            SupervisionSchedule.MAX_CHECKINS_PER_DAY,
        )
        appendLine("【今日督导计划】")
        appendLine("日期：${plan?.date ?: now.toLocalDate()}")
        appendLine(
            "允许时段：${windows.joinToString("、") { formatWindow(it.start, it.end) }}；" +
                "每日问候次数：$maxCount；安静时段：" +
                formatWindow(schedule.quietHours.start, schedule.quietHours.end),
        )
        if (plan == null) {
            appendLine("今日尚无督导计划，暂时无法调整问候。")
            return@buildString
        }
        appendLine("计划状态：${planStatusLabel(plan.status)}；问候数量：${plan.checkins.size}")
        if (plan.checkins.isEmpty()) {
            appendLine("当前没有可调整的问候。")
        } else {
            appendLine("当前问候（调整时通过 update_supervision_plan 引用真实 checkinId）：")
            plan.checkins.forEach { checkin ->
                val scheduled = checkin.scheduledTime?.let { formatTime(it) } ?: "未排程"
                val linked = checkin.linkedTodoId?.let { "；关联待办：#$it" }.orEmpty()
                val followUp = if (checkin.isFollowUp) "；跟进问候" else ""
                appendLine(
                    "- 问候 #${checkin.id}：${formatWindow(checkin.windowStart, checkin.windowEnd)}；" +
                        "意图：${intentLabel(checkin.intent)}；状态：${checkinStatusLabel(checkin.status)}；" +
                        "排程：$scheduled$linked$followUp",
                )
                appendLine("  草稿：${checkin.draft}")
            }
        }
        appendLine(
            "调整规则：新的时间窗口必须完全位于允许时段内、至少 10 分钟、互不重叠且避开安静时段；" +
                "只有待进行、已排程或延后的问候可以调整；有效调整会自动应用并可在对话中撤销，" +
                "超出范围的调整会被拒绝且不修改计划。",
        )
    }.trimEnd()

    private fun formatWindow(start: LocalTime, end: LocalTime): String =
        "${start.format(TIME_FORMATTER)}–${end.format(TIME_FORMATTER)}"

    private fun formatTime(time: LocalTime): String = time.format(TIME_FORMATTER)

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

    private fun planStatusLabel(status: PlanStatus): String = when (status) {
        PlanStatus.Active -> "进行中"
        PlanStatus.Superseded -> "已替换"
        PlanStatus.Cancelled -> "已取消"
    }

    private companion object {
        val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
