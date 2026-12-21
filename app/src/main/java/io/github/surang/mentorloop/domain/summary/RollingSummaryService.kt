package io.github.surang.mentorloop.domain.summary

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionMessage
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatCompletionRole
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.ConversationSummaryStore
import io.github.surang.mentorloop.data.MessageStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.prompt.ConversationContextPolicy
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Generates and persists the rolling conversation summary without blocking chat replies.
 *
 * Only the unsummarized portion (eligible messages after [ConversationSummary.lastCoveredMessageId])
 * is sent, together with any existing summary, through the configured OpenAI-compatible provider.
 * On success the summary is stored with the newest covered message id. Offline state, missing key,
 * provider errors, timeouts, blank/invalid output, or persistence failures simply return false and
 * leave the existing summary and all messages untouched so a later call can retry.
 */
class RollingSummaryService(
    private val clock: AppClock,
    private val messageStore: MessageStore,
    private val summaryStore: ConversationSummaryStore,
    private val providerSettingsStore: ProviderSettingsStore,
    private val apiKeyStore: ApiKeyStore,
    private val networkMonitor: NetworkMonitor,
    private val aiGateway: AiGateway,
    private val policy: SummaryTriggerPolicy = SummaryTriggerPolicy(),
    private val summaryTimeoutMillis: Long = DEFAULT_SUMMARY_TIMEOUT_MILLIS,
) {
    private val mutex = Mutex()

    suspend fun maybeSummarize(): Boolean = mutex.withLock {
        val messages = messageStore.messages.first()
        val existing = summaryStore.load()
        val unsummarized = ConversationContextPolicy.unsummarizedMessages(messages, existing)
        if (!policy.shouldSummarize(unsummarized)) return@withLock false

        val apiKey = try {
            apiKeyStore.load()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        if (apiKey.isEmpty()) return@withLock false

        val online = try {
            networkMonitor.isOnline.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        if (!online) return@withLock false

        val settings = try {
            providerSettingsStore.settings.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return@withLock false
        }

        val request = buildSummaryRequest(existing, unsummarized, settings, apiKey)
        val raw = try {
            withTimeoutOrNull(summaryTimeoutMillis) {
                val accumulated = StringBuilder()
                aiGateway.streamChat(request).collect { event ->
                    if (event is ChatStreamEvent.ContentDelta) {
                        accumulated.append(event.text)
                    }
                }
                accumulated.toString()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        val summaryText = normalizeSummary(raw) ?: return@withLock false
        val lastCovered = unsummarized.last().id
        return@withLock try {
            summaryStore.save(
                ConversationSummary(
                    content = summaryText,
                    lastCoveredMessageId = lastCovered,
                    updatedAt = clock.now().toEpochMilli(),
                ),
            )
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    private fun buildSummaryRequest(
        existing: ConversationSummary?,
        unsummarized: List<ChatMessage>,
        settings: ProviderSettings,
        apiKey: String,
    ): ChatCompletionRequest {
        val existingText = existing?.content?.trim().orEmpty()
        val transcript = unsummarized.joinToString("\n") { transcriptLine(it) }
        val userContent = buildString {
            if (existingText.isNotEmpty()) {
                appendLine("【已有摘要】")
                appendLine(existingText)
                appendLine()
            }
            appendLine("【尚未总结的对话】")
            append(transcript)
        }.trimEnd()
        return ChatCompletionRequest(
            baseUrl = settings.baseUrl.trim(),
            model = settings.model.trim(),
            apiKey = apiKey,
            messages = listOf(
                ChatCompletionMessage(ChatCompletionRole.System, SUMMARY_SYSTEM_PROMPT),
                ChatCompletionMessage(ChatCompletionRole.User, userContent),
            ),
            providerPreset = settings.preset,
            thinkingEnabled = false,
        )
    }

    private fun transcriptLine(message: ChatMessage): String {
        val roleLabel = when (message.role) {
            ChatRole.User -> "学习者"
            ChatRole.Mentor -> "导师"
            ChatRole.System -> "系统"
        }
        val content = when (message.kind) {
            MessageKind.Image -> {
                val caption = message.content.trim().replace(Regex("\\s+"), " ")
                if (caption.isEmpty()) {
                    "（发送了一张图片，无文字说明）"
                } else {
                    "$caption（含图片）"
                }
            }

            MessageKind.Text,
            MessageKind.ConfirmationCard,
            MessageKind.PlanUpdateCard,
            -> message.content.trim().replace(Regex("\\s+"), " ")
        }
        return "- $roleLabel：$content"
    }

    private fun normalizeSummary(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return trimmed.takeIf { it.isNotEmpty() }
    }

    companion object {
        /** Upper bound for one background summary call; failures simply leave the summary stale. */
        const val DEFAULT_SUMMARY_TIMEOUT_MILLIS: Long = 15_000L

        const val SUMMARY_SYSTEM_PROMPT: String =
            "【对话摘要任务】\n" +
                "你负责为学习者的长期导师对话维护一份滚动摘要，供后续对话继续保持上下文。\n" +
                "请把已有摘要与尚未总结的对话合并为一份简洁、准确的简体中文摘要。\n" +
                "保留学习目标、进度、承诺、薄弱点、偏好、重要事实、未解决的问题，以及工具操作和确认结果。\n" +
                "只依据对话中真实出现的内容，不要编造；不要输出标题、Markdown 代码块或解释。\n" +
                "只输出摘要正文，建议不超过 300 字。"
    }
}
