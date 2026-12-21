package io.github.surang.mentorloop.ai

import io.github.surang.mentorloop.domain.model.TokenUsage

/**
 * Parsed outcome of one SSE line from an OpenAI-compatible streaming chat completion.
 */
data class SseChunk(
    val contentDelta: String? = null,
    val toolCallDeltas: List<ToolCallDelta> = emptyList(),
    val finishReason: String? = null,
    val usage: TokenUsage? = null,
    val done: Boolean = false,
    val error: Boolean = false,
)

/**
 * Pure parser for SSE lines returned by the Chat Completions streaming API. Non-data lines
 * (empty lines, comments, `event:`/`id:` fields) are ignored; `[DONE]` marks stream end.
 * Both plain content deltas and streamed `tool_calls` deltas (including fragmented function
 * arguments and `finish_reason`) are decoded without leaking raw payloads on malformed input.
 */
object OpenAiSseParser {
    fun parseLine(rawLine: String): SseChunk? {
        val line = rawLine.trimEnd('\r')
        if (line.isBlank() || line.startsWith(":")) return null
        if (!line.startsWith("data:")) return null
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return SseChunk(done = true)

        val root = try {
            MiniJson.parse(payload) as? Map<*, *>
        } catch (error: IllegalArgumentException) {
            null
        } ?: return SseChunk(error = true)

        if (root["error"] != null) return SseChunk(error = true)

        val choices = root["choices"] as? List<*>
        val firstChoice = choices?.firstOrNull { it is Map<*, *> } as? Map<*, *>
        val delta = firstChoice?.get("delta") as? Map<*, *>
        val contentDelta = (delta?.get("content") as? String)?.takeIf { it.isNotEmpty() }
        val toolCallDeltas = parseToolCallDeltas(delta)
        val finishReason = (firstChoice?.get("finish_reason") as? String)
            ?.takeIf { it.isNotBlank() }
        val usage = (root["usage"] as? Map<*, *>)?.toTokenUsage()

        if (
            contentDelta == null &&
            toolCallDeltas.isEmpty() &&
            finishReason == null &&
            usage == null
        ) {
            return null
        }
        return SseChunk(
            contentDelta = contentDelta,
            toolCallDeltas = toolCallDeltas,
            finishReason = finishReason,
            usage = usage,
        )
    }

    private fun parseToolCallDeltas(delta: Map<*, *>?): List<ToolCallDelta> {
        val rawCalls = delta?.get("tool_calls") as? List<*> ?: return emptyList()
        return rawCalls.mapIndexedNotNull { position, rawEntry ->
            val entry = rawEntry as? Map<*, *> ?: return@mapIndexedNotNull null
            val index = entry.intOrNull("index") ?: position
            val id = (entry["id"] as? String)?.takeIf { it.isNotBlank() }
            val type = (entry["type"] as? String)?.takeIf { it.isNotBlank() }
            val function = entry["function"] as? Map<*, *>
            val name = (function?.get("name") as? String)?.takeIf { it.isNotEmpty() }
            val argumentsDelta = when (val rawArguments = function?.get("arguments")) {
                is String -> rawArguments.takeIf { it.isNotEmpty() }
                null -> null
                else -> MiniJson.stringify(rawArguments).takeIf { it.isNotEmpty() }
            }
            if (id == null && type == null && name == null && argumentsDelta == null) {
                null
            } else {
                ToolCallDelta(
                    index = index,
                    id = id,
                    type = type,
                    name = name,
                    argumentsDelta = argumentsDelta,
                )
            }
        }
    }

    private fun Map<*, *>.toTokenUsage(): TokenUsage? {
        val promptTokens = intOrNull("prompt_tokens")
        val completionTokens = intOrNull("completion_tokens")
        val totalTokens = intOrNull("total_tokens")
        if (promptTokens == null && completionTokens == null && totalTokens == null) return null
        return TokenUsage(
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            totalTokens = totalTokens,
        )
    }

    private fun Map<*, *>.intOrNull(key: String): Int? = when (val value = this[key]) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }
}
