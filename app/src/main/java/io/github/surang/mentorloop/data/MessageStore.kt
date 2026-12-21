package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for the single mentor conversation. Production uses Room; tests supply an
 * in-memory fake through the container seam so persistence across recreation can be simulated.
 */
interface MessageStore {
    val messages: Flow<List<ChatMessage>>

    suspend fun append(message: ChatMessage): ChatMessage

    suspend fun update(message: ChatMessage)

    suspend fun delete(id: Long)

    /** Replaces every message with [messages], preserving explicit ids for backup restore. */
    suspend fun replaceAll(messages: List<ChatMessage>)

    suspend fun clear()
}

class InMemoryMessageStore(
    initial: List<ChatMessage> = emptyList(),
    private val imageStore: ImageStore = InMemoryImageStore(),
) : MessageStore {
    private val state = MutableStateFlow(initial)
    private var nextId: Long = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override val messages: Flow<List<ChatMessage>> = state

    override suspend fun append(message: ChatMessage): ChatMessage {
        val assigned = if (message.id == 0L) {
            val id = nextId
            nextId += 1L
            message.copy(id = id)
        } else {
            if (message.id >= nextId) nextId = message.id + 1L
            message
        }
        state.value = state.value + assigned
        return assigned
    }

    override suspend fun update(message: ChatMessage) {
        state.value = state.value.map { existing ->
            if (existing.id == message.id) message else existing
        }
    }

    override suspend fun delete(id: Long) {
        val target = state.value.firstOrNull { it.id == id } ?: return
        val remaining = state.value.filterNot { it.id == id }
        state.value = remaining
        val imageId = target.imageId ?: return
        if (remaining.none { it.imageId == imageId }) {
            imageStore.deleteAttachment(imageId)
        }
    }

    override suspend fun replaceAll(messages: List<ChatMessage>) {
        state.value = messages
        nextId = (messages.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    override suspend fun clear() {
        state.value = emptyList()
        nextId = 1L
    }
}
