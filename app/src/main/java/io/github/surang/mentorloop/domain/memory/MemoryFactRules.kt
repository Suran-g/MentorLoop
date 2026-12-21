package io.github.surang.mentorloop.domain.memory

import io.github.surang.mentorloop.domain.model.MemoryCategory
import java.util.Locale

sealed interface MemoryContentValidation {
    data class Valid(val normalized: String) : MemoryContentValidation

    data class Invalid(val message: String) : MemoryContentValidation
}

/**
 * Pure normalization and validation rules shared by the memory tool, store, and settings UI.
 *
 * Content is trimmed and all runs of whitespace (including newlines) are collapsed to a single
 * space so accidental formatting differences do not create duplicate facts. The upsert key is
 * the category plus [contentKey] (case-insensitive normalized content): saving the same fact
 * again updates the existing row instead of inserting another one.
 */
object MemoryFactRules {
    const val MAX_CONTENT_LENGTH = 500
    const val MAX_FACTS_PER_CALL = 20

    private val WHITESPACE = Regex("\\s+")

    fun validateContent(raw: String): MemoryContentValidation {
        if (raw.isBlank()) {
            return MemoryContentValidation.Invalid("记忆内容不能为空。")
        }
        val normalized = raw.trim().replace(WHITESPACE, " ")
        if (normalized.length > MAX_CONTENT_LENGTH) {
            return MemoryContentValidation.Invalid(
                "记忆内容过长（最多 $MAX_CONTENT_LENGTH 个字）。",
            )
        }
        return MemoryContentValidation.Valid(normalized)
    }

    fun normalizeContent(raw: String): String? =
        (validateContent(raw) as? MemoryContentValidation.Valid)?.normalized

    fun contentKey(normalizedContent: String): String =
        normalizedContent.lowercase(Locale.ROOT)

    fun categoryParse(raw: String): MemoryCategory? = MemoryCategory.fromWire(raw)
}

/** Chinese labels used in prompts, tool outcomes, and persisted action descriptions. */
object MemoryCopy {
    fun categoryLabel(category: MemoryCategory): String = when (category) {
        MemoryCategory.ExamDate -> "考试日期"
        MemoryCategory.Subject -> "科目"
        MemoryCategory.Weakness -> "薄弱点"
        MemoryCategory.Preference -> "学习偏好"
        MemoryCategory.Commitment -> "承诺"
        MemoryCategory.Other -> "其他"
    }
}
