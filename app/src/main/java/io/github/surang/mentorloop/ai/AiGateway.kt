package io.github.surang.mentorloop.ai

import kotlinx.coroutines.flow.Flow

data class AiProviderConfig(
    val baseUrl: String,
    val model: String,
)

sealed interface ConnectionTestResult {
    data object Success : ConnectionTestResult

    data class Failure(
        val category: ConnectionErrorCategory,
        val httpStatus: Int? = null,
    ) : ConnectionTestResult
}

enum class ConnectionErrorCategory {
    InvalidApiKey,
    InvalidModelOrRequest,
    RateLimited,
    InsufficientBalance,
    ProviderError,
    NetworkFailure,
    Timeout,
    InvalidBaseUrl,
    MissingApiKey,
    Offline,
}

/**
 * Provider boundary. [ping] is the minimal reachability probe used by the seam contract tests.
 * [testConnection] performs a minimal OpenAI-compatible chat request and maps failures to
 * actionable categories without ever including the API key in the result. [streamChat] streams
 * assistant content deltas over SSE and supports cancellation through coroutine cancellation.
 */
interface AiGateway {
    suspend fun ping(apiKey: String? = null): Result<Unit>

    suspend fun testConnection(
        baseUrl: String,
        model: String,
        apiKey: String?,
    ): ConnectionTestResult

    fun streamChat(request: ChatCompletionRequest): Flow<ChatStreamEvent>
}
