package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.ChatToolDefinition

/**
 * The auto-applied structured memory tool. Valid calls upsert facts immediately (no
 * confirmation card) and record an Applied action for future tool-outcome context; invalid calls
 * record a Failed action and never change data.
 */
object MemoryTools {
    const val SAVE_MEMORY = "save_memory"

    val allNames: List<String> = listOf(SAVE_MEMORY)

    fun isKnown(toolName: String): Boolean = toolName in allNames

    fun displayName(toolName: String): String = when (toolName) {
        SAVE_MEMORY -> "保存记忆"
        else -> "记忆操作"
    }

    fun declarations(): List<ChatToolDefinition> = listOf(
        ChatToolDefinition(
            name = SAVE_MEMORY,
            description = "保存值得长期记住的结构化事实（考试日期、科目、薄弱项、学习偏好、承诺或其他）。" +
                "有效调用会自动保存；相同类别与（忽略大小写和多余空白的）相同内容会更新已有记忆，" +
                "不会产生重复条目；可在设置的记忆页编辑或删除。无效调用会失败且不修改任何数据。",
            parameters = objectSchema(
                properties = mapOf(
                    "facts" to mapOf(
                        "type" to "array",
                        "description" to "要保存或更新的结构化事实列表，至少 1 条，最多 20 条。",
                        "minItems" to 1,
                        "maxItems" to 20,
                        "items" to mapOf(
                            "type" to "object",
                            "properties" to mapOf(
                                "category" to mapOf(
                                    "type" to "string",
                                    "enum" to listOf(
                                        "exam_date",
                                        "subject",
                                        "weakness",
                                        "preference",
                                        "commitment",
                                        "other",
                                    ),
                                    "description" to "事实类别：exam_date 考试日期、subject 科目、" +
                                        "weakness 薄弱点、preference 偏好、commitment 承诺、other 其他。",
                                ),
                                "content" to mapOf(
                                    "type" to "string",
                                    "description" to "事实内容，非空，最多 500 字；不要包含推测或一次性琐事。",
                                ),
                            ),
                            "required" to listOf("category", "content"),
                            "additionalProperties" to false,
                        ),
                    ),
                ),
                required = listOf("facts"),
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
