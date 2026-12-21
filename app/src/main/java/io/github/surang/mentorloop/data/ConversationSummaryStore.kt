package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.ConversationSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for the single active rolling conversation summary. Production uses Room;
 * tests use the in-memory implementation, optionally shared across container recreation.
 */
interface ConversationSummaryStore {
    val summary: Flow<ConversationSummary?>

    suspend fun load(): ConversationSummary?

    suspend fun save(summary: ConversationSummary)

    suspend fun clear()
}

class InMemoryConversationSummaryStore(
    initial: ConversationSummary? = null,
) : ConversationSummaryStore {
    private val state = MutableStateFlow(initial)


    override val summary: Flow<ConversationSummary?> = state

    override suspend fun load(): ConversationSummary? = state.value

    override suspend fun save(summary: ConversationSummary) {
        state.value = summary
    }

    override suspend fun clear() {
        state.value = null
    }
}
