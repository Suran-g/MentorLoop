package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.ChatToolDefinition

/**
 * The six mutating goal/todo tools exposed to the mentor. Read context is injected into the
 * prompt; writes are only proposed through these tools and require learner confirmation.
 */
object GoalTodoTools {
    const val CREATE_GOAL = "create_goal"
    const val UPDATE_GOAL = "update_goal"
    const val ARCHIVE_GOAL = "archive_goal"
    const val CREATE_TODO = "create_todo"
    const val UPDATE_TODO = "update_todo"
    const val COMPLETE_TODO = "complete_todo"

    val allNames: List<String> = listOf(
        CREATE_GOAL,
        UPDATE_GOAL,
        ARCHIVE_GOAL,
        CREATE_TODO,
        UPDATE_TODO,
        COMPLETE_TODO,
    )

    fun isKnown(toolName: String): Boolean = toolName in allNames

    fun displayName(toolName: String): String = when (toolName) {
        CREATE_GOAL -> "创建目标"
        UPDATE_GOAL -> "修改目标"
        ARCHIVE_GOAL -> "归档目标"
        CREATE_TODO -> "创建待办"
        UPDATE_TODO -> "修改待办"
        COMPLETE_TODO -> "完成待办"
        else -> "工具操作"
    }

    fun declarations(): List<ChatToolDefinition> = listOf(
        ChatToolDefinition(
            name = CREATE_GOAL,
            description = "提议创建一个新的学习目标。调用后只会生成待确认卡片，学习者确认后才会保存。",
            parameters = objectSchema(
                properties = mapOf(
                    "title" to mapOf(
                        "type" to "string",
                        "description" to "目标名称，非空。",
                    ),
                    "description" to mapOf(
                        "type" to "string",
                        "description" to "目标描述或备注，可选。",
                    ),
                    "category" to mapOf(
                        "type" to "string",
                        "description" to "目标分类，可选，默认“学习”。",
                    ),
                    "deadline" to mapOf(
                        "type" to "string",
                        "description" to "截止日期，格式 YYYY-MM-DD；省略时默认 30 天后。",
                    ),
                    "priority" to mapOf(
                        "type" to "string",
                        "enum" to listOf("low", "medium", "high"),
                        "description" to "优先级，可选，默认 medium。",
                    ),
                ),
                required = listOf("title"),
            ),
        ),
        ChatToolDefinition(
            name = UPDATE_GOAL,
            description = "提议修改已有目标的字段。只提交需要修改的字段，学习者确认后才会保存。",
            parameters = objectSchema(
                properties = mapOf(
                    "goalId" to mapOf(
                        "type" to "integer",
                        "description" to "上下文中真实存在的目标 ID。",
                    ),
                    "title" to mapOf("type" to "string", "description" to "新的目标名称。"),
                    "description" to mapOf("type" to "string", "description" to "新的描述或备注，可传空字符串清空。"),
                    "category" to mapOf("type" to "string", "description" to "新的分类。"),
                    "deadline" to mapOf("type" to "string", "description" to "新的截止日期，格式 YYYY-MM-DD。"),
                    "priority" to mapOf(
                        "type" to "string",
                        "enum" to listOf("low", "medium", "high"),
                        "description" to "新的优先级。",
                    ),
                    "status" to mapOf(
                        "type" to "string",
                        "enum" to listOf("active", "completed", "archived"),
                        "description" to "新的目标状态。",
                    ),
                ),
                required = listOf("goalId"),
            ),
        ),
        ChatToolDefinition(
            name = ARCHIVE_GOAL,
            description = "提议归档一个已有目标。确认后目标移入已归档，关联待办保留。",
            parameters = objectSchema(
                properties = mapOf(
                    "goalId" to mapOf("type" to "integer", "description" to "要归档的目标 ID。"),
                ),
                required = listOf("goalId"),
            ),
        ),
        ChatToolDefinition(
            name = CREATE_TODO,
            description = "提议创建一项待办，可关联到一个进行中的目标。学习者确认后才会保存。",
            parameters = objectSchema(
                properties = mapOf(
                    "goalId" to mapOf("type" to "integer", "description" to "可选，关联的进行中目标 ID。"),
                    "title" to mapOf("type" to "string", "description" to "待办内容，非空。"),
                    "notes" to mapOf("type" to "string", "description" to "备注，可选。"),
                    "dueAt" to mapOf("type" to "string", "description" to "截止时间，格式 YYYY-MM-DD HH:mm，可选。"),
                    "recurrence" to mapOf(
                        "type" to "string",
                        "enum" to listOf("none", "daily", "weekly", "custom"),
                        "description" to "重复规则，可选，默认 none。",
                    ),
                    "customIntervalDays" to mapOf(
                        "type" to "integer",
                        "description" to "recurrence 为 custom 时的间隔天数（1–365）。",
                    ),
                    "estimatedMinutes" to mapOf(
                        "type" to "integer",
                        "description" to "预计时长（分钟，1–1440），可选。",
                    ),
                ),
                required = listOf("title"),
            ),
        ),
        ChatToolDefinition(
            name = UPDATE_TODO,
            description = "提议修改已有待办的字段。只提交需要修改的字段，学习者确认后才会保存。",
            parameters = objectSchema(
                properties = mapOf(
                    "todoId" to mapOf("type" to "integer", "description" to "上下文中真实存在的待办 ID。"),
                    "goalId" to mapOf("type" to "integer", "description" to "新的关联目标 ID；传 null 表示取消关联。"),
                    "title" to mapOf("type" to "string", "description" to "新的待办内容。"),
                    "notes" to mapOf("type" to "string", "description" to "新的备注，可传空字符串清空。"),
                    "dueAt" to mapOf("type" to "string", "description" to "新的截止时间，格式 YYYY-MM-DD HH:mm；传 null 表示清除。"),
                    "recurrence" to mapOf(
                        "type" to "string",
                        "enum" to listOf("none", "daily", "weekly", "custom"),
                        "description" to "新的重复规则。",
                    ),
                    "customIntervalDays" to mapOf(
                        "type" to "integer",
                        "description" to "custom 重复规则的间隔天数（1–365）。",
                    ),
                    "estimatedMinutes" to mapOf(
                        "type" to "integer",
                        "description" to "新的预计时长（分钟，1–1440）；传 null 表示清除。",
                    ),
                ),
                required = listOf("todoId"),
            ),
        ),
        ChatToolDefinition(
            name = COMPLETE_TODO,
            description = "提议将一项待办标记为已完成。重复待办确认后会生成下一次待办。",
            parameters = objectSchema(
                properties = mapOf(
                    "todoId" to mapOf("type" to "integer", "description" to "要完成的待办 ID。"),
                ),
                required = listOf("todoId"),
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
