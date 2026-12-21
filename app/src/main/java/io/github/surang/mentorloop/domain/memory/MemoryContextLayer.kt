package io.github.surang.mentorloop.domain.memory

import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Prompt layer that injects saved structured memory facts. The layer is part of the protected
 * system prompt assembled by [io.github.surang.mentorloop.domain.prompt.MentorContextAssembler],
 * so ContextTrimmer never trims facts away alongside old conversation messages.
 */
class MemoryContextLayer(
    private val facts: List<MemoryFact>,
) : ContextPromptLayer {
    override fun render(now: LocalDateTime, zone: ZoneId): String? {
        if (facts.isEmpty()) return null
        val ordered = facts.sortedWith(
            compareBy<MemoryFact> { it.category.ordinal }
                .thenBy { it.createdAt }
                .thenBy { it.id }
                .thenBy { it.content },
        )
        return buildString {
            appendLine("【长期记忆】")
            appendLine("以下是学习者明确分享并由导师记住的事实，仅作为背景参考，不要编造或夸大：")
            ordered.forEach { fact ->
                appendLine(
                    "- ${MemoryCopy.categoryLabel(fact.category)}：${singleLine(fact.content)}",
                )
            }
        }.trimEnd()
    }

    private fun singleLine(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")
}
