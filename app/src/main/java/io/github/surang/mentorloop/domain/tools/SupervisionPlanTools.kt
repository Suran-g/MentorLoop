package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.ChatToolDefinition

/**
 * The auto-applied supervision plan adjustment tool. Unlike the goal/todo tools, valid calls
 * apply automatically within the learner's configured bounds and appear as a plan-update card
 * with an undo action; invalid calls are rejected with an explanation.
 */
object SupervisionPlanTools {
    const val UPDATE_SUPERVISION_PLAN = "update_supervision_plan"

    fun isKnown(toolName: String): Boolean = toolName == UPDATE_SUPERVISION_PLAN

    fun displayName(toolName: String): String = when (toolName) {
        UPDATE_SUPERVISION_PLAN -> "调整督导计划"
        else -> "督导计划操作"
    }

    fun declarations(): List<ChatToolDefinition> = listOf(
        ChatToolDefinition(
            name = UPDATE_SUPERVISION_PLAN,
            description = "调整今日督导计划中已有问候的时间窗口、意图、草稿或关联待办。" +
                "只提交需要修改的问候与字段；新的窗口必须完全位于配置的允许时段内、至少 10 分钟、" +
                "互不重叠、避开安静时段，且问候数量不超过每日配置次数。" +
                "有效调整会自动应用并重新排程，在对话中显示可撤销的计划更新卡片；" +
                "超出范围或无效的调整会被拒绝并说明原因，不修改任何计划或排程。",
            parameters = objectSchema(
                properties = mapOf(
                    "changes" to mapOf(
                        "type" to "array",
                        "description" to "要调整的问候列表。每项必须引用【今日督导计划】上下文中真实存在的 checkinId，并至少提供一个要修改的字段。",
                        "items" to mapOf(
                            "type" to "object",
                            "properties" to mapOf(
                                "checkinId" to mapOf(
                                    "type" to "integer",
                                    "description" to "今日计划中真实存在的问候 ID。",
                                ),
                                "windowStart" to mapOf(
                                    "type" to "string",
                                    "description" to "新的时间窗口开始时间，格式 HH:mm。",
                                ),
                                "windowEnd" to mapOf(
                                    "type" to "string",
                                    "description" to "新的时间窗口结束时间，格式 HH:mm。",
                                ),
                                "intent" to mapOf(
                                    "type" to "string",
                                    "enum" to listOf("plan", "progress", "review", "follow-up"),
                                    "description" to "新的问候意图。",
                                ),
                                "draft" to mapOf(
                                    "type" to "string",
                                    "description" to "新的问候草稿，不能为空。",
                                ),
                                "linkedTodoId" to mapOf(
                                    "type" to "integer",
                                    "description" to "关联的待办 ID；传 null 表示取消关联。",
                                ),
                            ),
                            "required" to listOf("checkinId"),
                            "additionalProperties" to false,
                        ),
                    ),
                ),
                required = listOf("changes"),
            ),
        ),
    )

    private fun objectSchema(
        properties: Map<String, Any?>,
        required: List<String>,
    ): Map<String, Any?> = linkedMapOf(
        "type" to "object",
        "properties" to properties,
        "required" to required,
        "additionalProperties" to false,
    )
}
