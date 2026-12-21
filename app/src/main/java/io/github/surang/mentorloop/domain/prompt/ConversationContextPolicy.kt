package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus

/**
 * Shared rules for choosing which persisted messages belong in model context and in a rolling
 * summary, so chat replies, summary generation, and persistence stay consistent.
 */
object ConversationContextPolicy {
    fun isEligible(message: ChatMessage): Boolean {
        if (message.role == ChatRole.System) return false
        if (
            message.status == MessageStatus.Failed ||
            message.status == MessageStatus.Sending ||
            message.status == MessageStatus.Streaming
        ) {
            return false
        }
        return when (message.kind) {
            MessageKind.Text -> message.content.isNotBlank()
            MessageKind.Image -> message.imageId != null || message.content.isNotBlank()
            MessageKind.ConfirmationCard,
            MessageKind.PlanUpdateCard,
            -> true
        }
    }

    fun eligibleMessages(messages: List<ChatMessage>): List<ChatMessage> =
        messages.filter(::isEligible)

    /**
     * Unsummarized messages are eligible messages newer than the summary's last covered id. When
     * no summary exists every eligible message is unsummarized.
     */
    fun unsummarizedMessages(
        messages: List<ChatMessage>,
        summary: ConversationSummary?,
    ): List<ChatMessage> {
        val eligible = eligibleMessages(messages)
        val cutoff = summary?.lastCoveredMessageId ?: return eligible
        return eligible.filter { it.id > cutoff }
    }

    /**
     * Recent conversation window for model context. With a summary, only messages after its last
     * covered id are eligible, so covered history is represented by the protected summary layer.
     * The latest learner turn is always kept (for example when retrying a summarized mentor reply)
     * so a request never loses its current user turn.
     */
    fun recentMessages(
        messages: List<ChatMessage>,
        summary: ConversationSummary?,
    ): List<ChatMessage> {
        val eligible = eligibleMessages(messages)
        val cutoff = summary?.lastCoveredMessageId ?: return eligible
        val lastUserIndex = eligible.indexOfLast { it.role == ChatRole.User }
        val latestTurnIds = if (lastUserIndex >= 0) {
            eligible.subList(lastUserIndex, eligible.size).map { it.id }.toSet()
        } else {
            emptySet()
        }
        return eligible.filter { message ->
            message.id > cutoff || message.id in latestTurnIds
        }
    }
}
