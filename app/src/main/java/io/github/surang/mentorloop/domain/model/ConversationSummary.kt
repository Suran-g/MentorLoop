package io.github.surang.mentorloop.domain.model

/**
 * The single active rolling summary of the mentor conversation.
 *
 * [lastCoveredMessageId] is the newest persisted chat message covered by [content]. Messages with
 * larger ids are still unsummarized and remain eligible for the recent-message window; messages
 * covered by the summary are represented through [content] once they fall out of that window.
 */
data class ConversationSummary(
    val content: String,
    val lastCoveredMessageId: Long,
    val updatedAt: Long,
)
