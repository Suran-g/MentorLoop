package io.github.surang.mentorloop.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

class OpenAiCompatibleGateway(
    private val config: AiProviderConfig,
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : AiGateway {
    override suspend fun ping(apiKey: String?): Result<Unit> = withContext(Dispatchers.IO) {
        val url = "${config.baseUrl.trimEnd('/')}/models"
        try {
            val request = Request.Builder()
                .url(url)
                .get()
                .apply {
                    if (!apiKey.isNullOrBlank()) {
                        header("Authorization", "Bearer $apiKey")
                    }
                }
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(IOException("Model endpoint returned HTTP ${response.code}"))
                }
            }
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: IllegalArgumentException) {
            Result.failure(error)
        }
    }

    override suspend fun testConnection(
        baseUrl: String,
        model: String,
        apiKey: String?,
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val trimmedBaseUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        val trimmedKey = apiKey?.trim()

        if (trimmedKey.isNullOrEmpty()) {
            return@withContext ConnectionTestResult.Failure(ConnectionErrorCategory.MissingApiKey)
        }
        if (trimmedModel.isEmpty()) {
            return@withContext ConnectionTestResult.Failure(ConnectionErrorCategory.InvalidModelOrRequest)
        }
        val endpoint = "${trimmedBaseUrl.trimEnd('/')}/chat/completions".toHttpUrlOrNull()
            ?: return@withContext ConnectionTestResult.Failure(ConnectionErrorCategory.InvalidBaseUrl)
        if (endpoint.scheme != "http" && endpoint.scheme != "https") {
            return@withContext ConnectionTestResult.Failure(ConnectionErrorCategory.InvalidBaseUrl)
        }

        val requestBody = buildString {
            append("{\"model\":")
            append(MiniJson.quote(trimmedModel))
            append(",\"messages\":[{\"role\":\"user\",\"content\":\"ping\"}],")
            append("\"max_tokens\":1,\"stream\":false}")
        }.toRequestBody(JSON_MEDIA_TYPE)

        val request = try {
            Request.Builder()
                .url(endpoint)
                .post(requestBody)
                .header("Authorization", "Bearer $trimmedKey")
                .header("Accept", "application/json")
                .build()
        } catch (error: IllegalArgumentException) {
            // Invalid header characters are reported as an invalid key without echoing the key.
            return@withContext ConnectionTestResult.Failure(ConnectionErrorCategory.InvalidApiKey)
        }

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    ConnectionTestResult.Success
                } else {
                    ConnectionTestResult.Failure(
                        category = response.code.toConnectionErrorCategory(),
                        httpStatus = response.code,
                    )
                }
            }
        } catch (error: InterruptedIOException) {
            ConnectionTestResult.Failure(ConnectionErrorCategory.Timeout)
        } catch (error: IOException) {
            ConnectionTestResult.Failure(ConnectionErrorCategory.NetworkFailure)
        } catch (error: IllegalArgumentException) {
            ConnectionTestResult.Failure(ConnectionErrorCategory.InvalidBaseUrl)
        }
    }

    override fun streamChat(request: ChatCompletionRequest): Flow<ChatStreamEvent> = flow {
        val trimmedKey = request.apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw ChatStreamException(ConnectionErrorCategory.MissingApiKey)
        }
        val trimmedModel = request.model.trim()
        if (trimmedModel.isEmpty()) {
            throw ChatStreamException(ConnectionErrorCategory.InvalidModelOrRequest)
        }
        val baseUrl = request.baseUrl.trim()
        val endpoint = "${baseUrl.trimEnd('/')}/chat/completions".toHttpUrlOrNull()
            ?: throw ChatStreamException(ConnectionErrorCategory.InvalidBaseUrl)
        if (endpoint.scheme != "http" && endpoint.scheme != "https") {
            throw ChatStreamException(ConnectionErrorCategory.InvalidBaseUrl)
        }

        val isDeepSeek = request.providerPreset == ProviderPreset.DeepSeek ||
            (
                request.providerPreset == null &&
                    (
                        trimmedModel.contains("deepseek", ignoreCase = true) ||
                            baseUrl.contains("deepseek", ignoreCase = true)
                        )
                )
        val supportsStreamOptions = isDeepSeek || request.providerPreset == ProviderPreset.OpenAi
        var includeOptionalParams = isDeepSeek || supportsStreamOptions
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]

        while (true) {
            val requestBody = buildStreamRequestBody(
                request = request,
                model = trimmedModel,
                includeThinking = includeOptionalParams && isDeepSeek,
                includeStreamOptions = includeOptionalParams && supportsStreamOptions,
            ).toRequestBody(JSON_MEDIA_TYPE)

            val httpRequest = try {
                Request.Builder()
                    .url(endpoint)
                    .post(requestBody)
                    .header("Authorization", "Bearer $trimmedKey")
                    .header("Accept", "text/event-stream")
                    .build()
            } catch (error: IllegalArgumentException) {
                throw ChatStreamException(ConnectionErrorCategory.InvalidApiKey)
            }

            val call = httpClient.newCall(httpRequest)
            val cancelHandle = job?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            var retryWithoutOptional = false
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errorSnippet = if (
                            includeOptionalParams && (response.code == 400 || response.code == 422)
                        ) {
                            runCatching { response.peekBody(4096).string() }.getOrDefault("")
                        } else {
                            ""
                        }
                        if (
                            includeOptionalParams &&
                            (response.code == 400 || response.code == 422) &&
                            isUnsupportedOptionalParamError(errorSnippet)
                        ) {
                            retryWithoutOptional = true
                        } else {
                            throw ChatStreamException(
                                category = response.code.toConnectionErrorCategory(),
                                httpStatus = response.code,
                            )
                        }
                    } else {
                        val source = response.body?.source()
                            ?: throw ChatStreamException(ConnectionErrorCategory.ProviderError)
                        var done = false
                        while (!done) {
                            currentCoroutineContext().ensureActive()
                            val line = source.readUtf8Line() ?: break
                            val chunk = OpenAiSseParser.parseLine(line) ?: continue
                            if (chunk.error) {
                                throw ChatStreamException(ConnectionErrorCategory.ProviderError)
                            }
                            if (chunk.done) {
                                done = true
                                break
                            }
                            chunk.contentDelta?.let { text ->
                                emit(ChatStreamEvent.ContentDelta(text))
                            }
                            chunk.toolCallDeltas.forEach { delta ->
                                emit(ChatStreamEvent.ToolCall(delta))
                            }
                            chunk.finishReason?.let { reason ->
                                emit(ChatStreamEvent.StreamFinished(reason))
                            }
                            chunk.usage?.let { usage ->
                                emit(ChatStreamEvent.Usage(usage))
                            }
                        }
                        emit(ChatStreamEvent.Completed)
                        return@flow
                    }
                }
            } catch (error: ChatStreamException) {
                throw error
            } catch (error: InterruptedIOException) {
                currentCoroutineContext().ensureActive()
                throw ChatStreamException(ConnectionErrorCategory.Timeout)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                throw ChatStreamException(ConnectionErrorCategory.NetworkFailure)
            } catch (error: IllegalArgumentException) {
                throw ChatStreamException(ConnectionErrorCategory.InvalidBaseUrl)
            } finally {
                cancelHandle?.dispose()
            }

            if (!retryWithoutOptional) break
            includeOptionalParams = false
        }
    }.flowOn(Dispatchers.IO)

    private fun buildStreamRequestBody(
        request: ChatCompletionRequest,
        model: String,
        includeThinking: Boolean,
        includeStreamOptions: Boolean,
    ): String = buildString {
        append("{\"model\":")
        append(MiniJson.quote(model))
        append(",\"messages\":[")
        request.messages.forEachIndexed { index, message ->
            if (index > 0) append(',')
            append("{\"role\":")
            append(MiniJson.quote(message.role.apiValue))
            append(",\"content\":")
            appendMessageContent(message)
            append("}")
        }
        append("],\"stream\":true")
        if (request.tools.isNotEmpty()) {
            append(",\"tools\":")
            append(
                MiniJson.stringify(
                    request.tools.map { tool ->
                        mapOf(
                            "type" to "function",
                            "function" to mapOf(
                                "name" to tool.name,
                                "description" to tool.description,
                                "parameters" to tool.parameters,
                            ),
                        )
                    },
                ),
            )
        }
        if (includeStreamOptions) {
            append(",\"stream_options\":{\"include_usage\":true}")
        }
        if (includeThinking) {
            append(",\"thinking\":{\"type\":")
            append(MiniJson.quote(if (request.thinkingEnabled) "enabled" else "disabled"))
            append("}")
        }
        append("}")
    }

    private fun StringBuilder.appendMessageContent(message: ChatCompletionMessage) {
        if (message.imageDataUrls.isEmpty()) {
            append(MiniJson.quote(message.content))
            return
        }
        append('[')
        var firstPart = true
        if (message.content.isNotBlank()) {
            append("{\"type\":\"text\",\"text\":")
            append(MiniJson.quote(message.content))
            append('}')
            firstPart = false
        }
        message.imageDataUrls.forEach { dataUrl ->
            if (!firstPart) append(',')
            firstPart = false
            append("{\"type\":\"image_url\",\"image_url\":{\"url\":")
            append(MiniJson.quote(dataUrl))
            append("}}")
        }
        append(']')
    }

    private fun isUnsupportedOptionalParamError(bodySnippet: String): Boolean {
        val lower = bodySnippet.lowercase()
        return listOf(
            "thinking",
            "stream_options",
            "include_usage",
            "unknown field",
            "unrecognized field",
            "extra field",
            "unsupported parameter",
            "unsupported value",
            "not support",
        ).any { lower.contains(it) }
    }

    private fun Int.toConnectionErrorCategory(): ConnectionErrorCategory = when (this) {
        401, 403 -> ConnectionErrorCategory.InvalidApiKey
        400, 404, 422 -> ConnectionErrorCategory.InvalidModelOrRequest
        402 -> ConnectionErrorCategory.InsufficientBalance
        429 -> ConnectionErrorCategory.RateLimited
        in 500..599 -> ConnectionErrorCategory.ProviderError
        else -> ConnectionErrorCategory.ProviderError
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
