package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.ai.ChatCompletionRole

/**
 * One rendered history message ready to be placed in the context window. [imageDataUrl] is only
 * present when the message's image was selected inside the recent image budget.
 */
data class ContextHistoryMessage(
    val messageId: Long,
    val role: ChatCompletionRole,
    val content: String,
    val imageDataUrl: String? = null,
    val pinned: Boolean = false,
) {
    val hasImagePayload: Boolean
        get() = imageDataUrl != null
}

data class TrimmedContext(
    val systemPrompt: String,
    val history: List<ContextHistoryMessage>,
    val estimatedTokens: Int,
)

/**
 * Token-aware conversation trimming. The system prompt (including persona, goals/todos, summary,
 * future memory layers, and tool/plan outcomes) is protected and never shortened here. History is
 * trimmed oldest-first until it fits [ContextBudget.maxTotalTokens]. The latest learner turn and
 * any pinned message are retained even if that means the request stays slightly over budget.
 */
object ContextTrimmer {
    fun trim(
        systemPrompt: String,
        history: List<ContextHistoryMessage>,
        budget: ContextBudget = ContextBudget(),
    ): TrimmedContext {
        val remaining = history.toMutableList()
        var estimated = estimateTokens(systemPrompt, remaining, budget)
        while (estimated > budget.maxTotalTokens) {
            val lastUserIndex = remaining.indexOfLast { it.role == ChatCompletionRole.User }
            val latestTurnStart = when {
                lastUserIndex >= 0 -> lastUserIndex
                remaining.isNotEmpty() -> remaining.lastIndex
                else -> -1
            }
            val removableIndex = remaining.indices.firstOrNull { index ->
                val item = remaining[index]
                !item.pinned && (latestTurnStart < 0 || index < latestTurnStart)
            } ?: break
            val removed = remaining.removeAt(removableIndex)
            estimated -= removed.tokenCost(budget)
        }
        return TrimmedContext(
            systemPrompt = systemPrompt,
            history = remaining,
            estimatedTokens = estimateTokens(systemPrompt, remaining, budget),
        )
    }

    fun estimateTokens(
        systemPrompt: String,
        history: List<ContextHistoryMessage>,
        budget: ContextBudget = ContextBudget(),
    ): Int {
        val systemCost = TokenEstimator.estimateMessage(
            content = systemPrompt,
            hasImagePayload = false,
            imageTokenCost = budget.imageTokenCost,
            messageOverheadTokens = budget.messageOverheadTokens,
        )
        return systemCost + history.sumOf { it.tokenCost(budget) }
    }

    private fun ContextHistoryMessage.tokenCost(budget: ContextBudget): Int =
        TokenEstimator.estimateMessage(
            content = content,
            hasImagePayload = hasImagePayload,
            imageTokenCost = budget.imageTokenCost,
            messageOverheadTokens = budget.messageOverheadTokens,
        )
}
