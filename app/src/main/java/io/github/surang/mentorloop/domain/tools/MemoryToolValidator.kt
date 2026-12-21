package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.memory.MemoryContentValidation
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFactInput

sealed interface MemorySaveValidation {
    data class Valid(
        val facts: List<MemoryFactInput>,
        val canonicalArgumentsJson: String,
    ) : MemorySaveValidation

    data class Invalid(val message: String) : MemorySaveValidation
}

/**
 * Pure argument validation for `save_memory`. Every fact must have a valid category and
 * non-blank, bounded content; duplicate facts inside one call are collapsed by normalized key.
 * Any invalid item rejects the whole call so no partial write happens.
 */
object MemoryToolValidator {
    fun validate(rawArgumentsJson: String): MemorySaveValidation = try {
        val args = parseArguments(rawArgumentsJson)
        checkAllowed(args, setOf("facts"))
        val rawFacts = args["facts"] ?: throw MemoryValidationException("缺少必填字段：facts")
        val items = rawFacts as? List<*>
            ?: throw MemoryValidationException("字段 facts 必须是数组")
        if (items.isEmpty()) {
            throw MemoryValidationException("至少提供一条要保存的记忆")
        }
        if (items.size > MemoryFactRules.MAX_FACTS_PER_CALL) {
            throw MemoryValidationException(
                "一次最多保存 ${MemoryFactRules.MAX_FACTS_PER_CALL} 条记忆",
            )
        }
        val deduped = LinkedHashMap<Pair<MemoryCategory, String>, MemoryFactInput>()
        items.forEachIndexed { index, item ->
            val position = index + 1
            val map = item as? Map<*, *>
                ?: throw MemoryValidationException("第 $position 条记忆必须是 JSON 对象")
            if (map.keys.any { it !is String }) {
                throw MemoryValidationException("第 $position 条记忆必须是 JSON 对象")
            }
            @Suppress("UNCHECKED_CAST")
            val factArgs = map as Map<String, Any?>
            val unknown = factArgs.keys.filterNot { it in setOf("category", "content") }
            if (unknown.isNotEmpty()) {
                throw MemoryValidationException(
                    "第 $position 条记忆包含不支持的字段：${unknown.joinToString("、")}",
                )
            }
            val rawCategory = factArgs["category"] as? String
                ?: throw MemoryValidationException("第 $position 条记忆缺少有效的 category")
            val category = MemoryFactRules.categoryParse(rawCategory)
                ?: throw MemoryValidationException(
                    "第 $position 条记忆的 category 无效：$rawCategory" +
                        "（可选 exam_date、subject、weakness、preference、commitment、other）",
                )
            val rawContent = factArgs["content"] as? String
                ?: throw MemoryValidationException("第 $position 条记忆缺少有效的 content")
            val normalized = when (val validation = MemoryFactRules.validateContent(rawContent)) {
                is MemoryContentValidation.Valid -> validation.normalized
                is MemoryContentValidation.Invalid ->
                    throw MemoryValidationException("第 $position 条记忆无效：${validation.message}")
            }
            val key = category to MemoryFactRules.contentKey(normalized)
            deduped[key] = MemoryFactInput(category = category, content = normalized)
        }
        val facts = deduped.values.toList()
        MemorySaveValidation.Valid(
            facts = facts,
            canonicalArgumentsJson = MiniJson.stringify(
                linkedMapOf(
                    "facts" to facts.map { fact ->
                        linkedMapOf(
                            "category" to fact.category.wireName,
                            "content" to fact.content,
                        )
                    },
                ),
            ),
        )
    } catch (error: MemoryValidationException) {
        MemorySaveValidation.Invalid(error.message ?: "参数无效")
    }

    private fun parseArguments(raw: String): Map<String, Any?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) throw MemoryValidationException("缺少工具参数")
        val parsed = try {
            MiniJson.parse(trimmed)
        } catch (_: Exception) {
            throw MemoryValidationException("参数不是有效的 JSON")
        }
        val map = parsed as? Map<*, *>
            ?: throw MemoryValidationException("参数必须是 JSON 对象")
        if (map.keys.any { it !is String }) {
            throw MemoryValidationException("参数必须是 JSON 对象")
        }
        @Suppress("UNCHECKED_CAST")
        return map as Map<String, Any?>
    }

    private fun checkAllowed(args: Map<String, Any?>, allowed: Set<String>) {
        val unknown = args.keys.filterNot { it in allowed }
        if (unknown.isNotEmpty()) {
            throw MemoryValidationException("不支持的字段：${unknown.joinToString("、")}")
        }
    }
}

private class MemoryValidationException(message: String) : Exception(message)
