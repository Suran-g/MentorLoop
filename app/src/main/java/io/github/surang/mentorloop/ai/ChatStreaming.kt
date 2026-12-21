package io.github.surang.mentorloop.ai

import io.github.surang.mentorloop.domain.model.TokenUsage

enum class ChatCompletionRole(val apiValue: String) {
    User("user"),
    Assistant("assistant"),
    System("system"),
}

data class ChatCompletionMessage(
    val role: ChatCompletionRole,
    val content: String,
    /**
     * Base64 data URLs (for example `data:image/jpeg;base64,...`) attached to a user message.
     * Assistant/system messages must stay text-only, as the provider rejects images there.
     */
    val imageDataUrls: List<String> = emptyList(),
) {
    init {
        require(role == ChatCompletionRole.User || imageDataUrls.isEmpty()) {
            "Only user messages may include images"
        }
        require(imageDataUrls.none { it.isBlank() }) {
            "Image data URLs must not be blank"
        }
    }
}

data class ChatToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, Any?>,
)

data class ChatCompletionRequest(
    val baseUrl: String,
    val model: String,
    val apiKey: String,
    val messages: List<ChatCompletionMessage>,
    val providerPreset: ProviderPreset? = null,
    val thinkingEnabled: Boolean = false,
    val tools: List<ChatToolDefinition> = emptyList(),
)

/**
 * One streamed delta for an OpenAI-compatible function/tool call. Providers stream the call id
 * and function name once and then append fragments of the JSON arguments, usually keyed by
 * [index] when several calls are emitted in the same response.
 */
data class ToolCallDelta(
    val index: Int = 0,
    val id: String? = null,
    val type: String? = null,
    val name: String? = null,
    val argumentsDelta: String? = null,
)

sealed interface ChatStreamEvent {
    data class ContentDelta(val text: String) : ChatStreamEvent

    data class ToolCall(val delta: ToolCallDelta) : ChatStreamEvent

    data class StreamFinished(val finishReason: String) : ChatStreamEvent

    data class Usage(val usage: TokenUsage) : ChatStreamEvent

    data object Completed : ChatStreamEvent
}

/**
 * Typed streaming failure. The message intentionally contains only the category and HTTP status
 * so provider error bodies (which may echo the API key) can never leak into UI state or logs.
 */
class ChatStreamException(
    val category: ConnectionErrorCategory,
    val httpStatus: Int? = null,
) : Exception(
    "Chat stream failed: ${category.name}" + (httpStatus?.let { " ($it)" } ?: ""),
)
