package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Injects recent pending/applied/rejected/failed tool outcomes into the prompt so the mentor
 * knows what the learner already confirmed, declined, or what failed validation.
 */
class ToolOutcomeContextLayer(
    private val actions: List<PendingAction>,
) : ContextPromptLayer {
    override fun render(now: LocalDateTime, zone: ZoneId): String? {
        if (actions.isEmpty()) return null
        val recent = actions
            .sortedWith(compareBy<PendingAction> { it.createdAt }.thenBy { it.id })
            .takeLast(MAX_INCLUDED_ACTIONS)
        return buildString {
            appendLine("【最近工具操作】")
            recent.forEach { action ->
                val statusLabel = when (action.status) {
                    PendingActionStatus.Pending -> "待确认"
                    PendingActionStatus.Applied -> "已应用"
                    PendingActionStatus.Rejected -> "已拒绝"
                    PendingActionStatus.Failed -> "失败"
                    PendingActionStatus.Undone -> "已撤销"
                }
                append("- [").append(statusLabel).append("] ").append(action.title)
                val changes = action.changes.joinToString("；") { change ->
                    if (change.before != null) {
                        "${change.label}：${change.before}→${change.after}"
                    } else {
                        "${change.label}：${change.after}"
                    }
                }
                if (changes.isNotEmpty()) {
                    append("（").append(changes).append("）")
                }
                val detail = if (action.status == PendingActionStatus.Failed) {
                    action.errorDetail ?: action.summary
                } else {
                    action.summary
                }
                if (detail.isNotBlank()) {
                    append("：").append(detail)
                }
                appendLine()
            }
        }.trimEnd()
    }

    private companion object {
        const val MAX_INCLUDED_ACTIONS = 20
    }
}
