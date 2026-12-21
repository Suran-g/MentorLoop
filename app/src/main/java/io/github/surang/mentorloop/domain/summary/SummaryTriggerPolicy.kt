package io.github.surang.mentorloop.domain.summary

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageStatus

/**
 * Decides when the rolling summary should be refreshed from the unsummarized portion of the chat.
 *
 * A summary is triggered either:
 *  - after a message threshold ([messageThreshold] eligible unsummarized messages, default 12), or
 *  - at a natural break: a completed mentor reply closes the current exchange once at least
 *    [naturalBreakMinMessages] eligible messages (default 8) are unsummarized.
 *
 * Conversations smaller than these thresholds keep all messages inline and make no summary call.
 */
data class SummaryTriggerPolicy(
    val messageThreshold: Int = DEFAULT_MESSAGE_THRESHOLD,
    val naturalBreakMinMessages: Int = DEFAULT_NATURAL_BREAK_MIN_MESSAGES,
) {
    fun shouldSummarize(unsummarized: List<ChatMessage>): Boolean {
        if (unsummarized.isEmpty()) return false
        if (unsummarized.size >= messageThreshold.coerceAtLeast(1)) return true
        if (unsummarized.size < naturalBreakMinMessages.coerceAtLeast(1)) return false
        val last = unsummarized.last()
        return last.role == ChatRole.Mentor &&
            last.status == MessageStatus.Sent &&
            last.content.isNotBlank()
    }

    companion object {
        /** Eligible unsummarized messages that force a rolling summary refresh. */
        const val DEFAULT_MESSAGE_THRESHOLD: Int = 12

        /** Minimum unsummarized messages before a completed mentor reply counts as a natural break. */
        const val DEFAULT_NATURAL_BREAK_MIN_MESSAGES: Int = 8

        val DEFAULT: SummaryTriggerPolicy = SummaryTriggerPolicy()
    }
}
