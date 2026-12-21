package io.github.surang.mentorloop.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.surang.mentorloop.ai.ChatCompletionMessage
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatCompletionRole
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ChatStreamException
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.image.ImageInputError
import io.github.surang.mentorloop.domain.image.ImageValidation
import io.github.surang.mentorloop.domain.memory.MemoryContextLayer
import io.github.surang.mentorloop.domain.memory.MemoryToolService
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.domain.prompt.ContextBudget
import io.github.surang.mentorloop.domain.prompt.ContextHistoryMessage
import io.github.surang.mentorloop.domain.prompt.ContextTrimmer
import io.github.surang.mentorloop.domain.prompt.ConversationContextPolicy
import io.github.surang.mentorloop.domain.prompt.ImageContextPolicy
import io.github.surang.mentorloop.domain.prompt.MentorContextAssembler
import io.github.surang.mentorloop.domain.summary.RollingSummaryService
import io.github.surang.mentorloop.domain.summary.SummaryTriggerPolicy
import io.github.surang.mentorloop.domain.supervision.PlanAdjustmentOutcome
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanAdjustmentService
import io.github.surang.mentorloop.domain.tools.GoalTodoToolService
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import io.github.surang.mentorloop.domain.tools.MemoryTools
import io.github.surang.mentorloop.domain.tools.SupervisionPlanContextLayer
import io.github.surang.mentorloop.domain.tools.SupervisionPlanTools
import io.github.surang.mentorloop.domain.tools.ToolOutcomeContextLayer
import io.github.surang.mentorloop.platform.ImageImportResult
import io.github.surang.mentorloop.platform.ImagePickResult
import io.github.surang.mentorloop.platform.ImageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Drives the single mentor conversation: persists messages, assembles the persona +
 * goals/todos + recent history request context, streams assistant replies, and handles
 * cancel/retry/delete.
 */
@Stable
class ChatController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val contextBudget: ContextBudget = ContextBudget(),
    private val summaryPolicy: SummaryTriggerPolicy = SummaryTriggerPolicy(),
) {
    var messages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    var pendingActions by mutableStateOf<List<PendingAction>>(emptyList())
        private set
    var historyLoaded by mutableStateOf(false)
        private set
    var isStreaming by mutableStateOf(false)
        private set
    var streamingText by mutableStateOf("")
        private set
    var streamingStartedAt by mutableStateOf<Long?>(null)
        private set
    var errorNotice by mutableStateOf<ChatErrorNotice?>(null)
        private set
    var isOnline by mutableStateOf(true)
        private set
    var pendingImage by mutableStateOf<ImageAttachment?>(null)
        private set
    var isImportingImage by mutableStateOf(false)
        private set
    var imageError by mutableStateOf<ImageInputError?>(null)
        private set
    var attachments by mutableStateOf<Map<Long, ImageAttachment>>(emptyMap())
        private set

    private var streamingJob: Job? = null
    private var summaryJob: Job? = null
    private val summaryService = RollingSummaryService(
        clock = container.clock,
        messageStore = container.messageStore,
        summaryStore = container.conversationSummaryStore,
        providerSettingsStore = container.providerSettingsStore,
        apiKeyStore = container.apiKeyStore,
        networkMonitor = container.networkMonitor,
        aiGateway = container.aiGateway,
        policy = summaryPolicy,
    )
    private val toolService = GoalTodoToolService(
        goalStore = container.goalStore,
        todoStore = container.todoStore,
        pendingActionStore = container.pendingActionStore,
        clock = container.clock,
        transactionRunner = container.transactionRunner,
    )
    private val planAdjustmentService = SupervisionPlanAdjustmentService(
        clock = container.clock,
        planStore = container.supervisionPlanStore,
        scheduleStore = container.supervisionScheduleStore,
        todoStore = container.todoStore,
        pendingActionStore = container.pendingActionStore,
        transactionRunner = container.transactionRunner,
        supervisionEngine = container.supervisionEngine,
    )
    private val memoryToolService = MemoryToolService(
        memoryFactStore = container.memoryFactStore,
        pendingActionStore = container.pendingActionStore,
        clock = container.clock,
        transactionRunner = container.transactionRunner,
    )

    fun onMessages(loaded: List<ChatMessage>) {
        messages = loaded
        historyLoaded = true
    }

    fun onPendingActions(loaded: List<PendingAction>) {
        pendingActions = loaded
    }

    fun onAttachments(loaded: List<ImageAttachment>) {
        attachments = loaded.associateBy { it.id }
    }

    fun onImagePickResult(result: ImagePickResult) {
        when (result) {
            is ImagePickResult.Success -> attachImage(result.source)
            ImagePickResult.Cancelled -> Unit
            is ImagePickResult.Failure -> {
                if (!isImportingImage) imageError = result.error
            }
        }
    }

    fun attachImage(source: ImageSource) {
        if (isStreaming || isImportingImage) return
        imageError = null
        isImportingImage = true
        scope.launch {
            val result = try {
                container.imageImporter.import(source)
            } catch (error: CancellationException) {
                isImportingImage = false
                throw error
            } catch (_: Exception) {
                ImageImportResult.Rejected(ImageInputError.Unreadable)
            }
            isImportingImage = false
            when (result) {
                is ImageImportResult.Success -> {
                    val previous = pendingImage
                    pendingImage = result.attachment
                    if (previous != null && previous.id != result.attachment.id) {
                        runCatching { container.imageStore.deleteAttachment(previous.id) }
                    }
                }
                is ImageImportResult.Rejected -> {
                    imageError = result.error
                }
            }
        }
    }

    fun removePendingImage() {
        val image = pendingImage ?: return
        pendingImage = null
        imageError = null
        scope.launch {
            runCatching { container.imageStore.deleteAttachment(image.id) }
        }
    }

    fun dismissImageError() {
        imageError = null
    }

    fun acceptPendingAction(actionId: Long) {
        scope.launch {
            try {
                toolService.accept(actionId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The action stays pending/applied according to the transactional result;
                // never crash the conversation on a local storage failure.
            }
        }
    }

    fun rejectPendingAction(actionId: Long) {
        scope.launch {
            try {
                toolService.reject(actionId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Leave the card pending if the local write could not be completed.
            }
        }
    }

    fun undoPlanAdjustment(actionId: Long) {
        scope.launch {
            try {
                planAdjustmentService.undo(actionId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // The persisted action status keeps the card consistent if a local write fails.
            }
        }
    }

    fun onOnlineChanged(online: Boolean) {
        isOnline = online
    }

    fun sendMessage(rawText: String) {
        if (isStreaming || isImportingImage) return
        val text = rawText.trim()
        val image = pendingImage
        if (text.isEmpty() && image == null) return
        val kind = if (image != null) MessageKind.Image else MessageKind.Text
        startStreaming {
            withContext(NonCancellable) {
                container.messageStore.append(
                    ChatMessage(
                        role = ChatRole.User,
                        content = text,
                        status = MessageStatus.Sent,
                        timestamp = container.clock.now().toEpochMilli(),
                        kind = kind,
                        imageId = image?.id,
                    ),
                )
            }
            if (image != null && pendingImage?.id == image.id) {
                pendingImage = null
            }
            streamCompletion()
        }
    }

    fun retryMessage(message: ChatMessage) {
        if (isStreaming) return
        startStreaming {
            if (message.role == ChatRole.Mentor && message.kind == MessageKind.Text) {
                withContext(NonCancellable) {
                    container.messageStore.delete(message.id)
                }
            }
            streamCompletion()
        }
    }

    fun retryFailed() {
        if (isStreaming) return
        startStreaming {
            streamCompletion()
        }
    }

    fun cancelStreaming() {
        streamingJob?.cancel()
    }

    fun deleteMessage(id: Long) {
        errorNotice = null
        scope.launch {
            try {
                container.messageStore.delete(id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorNotice = ChatErrorNotice(ConnectionErrorCategory.ProviderError)
            }
        }
    }

    private fun startStreaming(block: suspend () -> Unit) {
        if (streamingJob?.isActive == true) return
        errorNotice = null
        streamingText = ""
        streamingStartedAt = container.clock.now().toEpochMilli()
        isStreaming = true
        container.learnerActivity.recordChatActivity()
        container.learnerActivity.setChatStreaming(true)
        streamingJob = scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorNotice = ChatErrorNotice(ConnectionErrorCategory.ProviderError)
            } finally {
                isStreaming = false
                streamingText = ""
                streamingStartedAt = null
                streamingJob = null
                container.learnerActivity.setChatStreaming(false)
                container.learnerActivity.recordChatActivity()
            }
        }
    }

    private suspend fun streamCompletion() {
        val profile = container.mentorProfileStore.profile.first()
        val settings = container.providerSettingsStore.settings.first()
        val apiKey = try {
            container.apiKeyStore.load()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            errorNotice = ChatErrorNotice(ConnectionErrorCategory.MissingApiKey)
            return
        }
        val online = container.networkMonitor.isOnline.first()
        if (!online) {
            errorNotice = ChatErrorNotice(ConnectionErrorCategory.Offline)
            return
        }

        val allMessages = container.messageStore.messages.first()
        val summary = container.conversationSummaryStore.load()
        val history = ConversationContextPolicy.recentMessages(allMessages, summary)
        val recentImageIds = ImageContextPolicy.recentImageIds(
            history = history,
            maxImages = contextBudget.maxRecentImages,
            maxImageTokens = contextBudget.maxRecentImageTokens,
            imageTokenCost = contextBudget.imageTokenCost,
        )

        val goals = container.goalStore.goals.first()
        val todos = container.todoStore.todos.first()
        val memoryFacts = container.memoryFactStore.facts.first()
        val pendingActions = container.pendingActionStore.actions.first()
        val actionsById = pendingActions.associateBy { it.id }
        val pendingActionIds = pendingActions
            .filter { it.status == PendingActionStatus.Pending }
            .map { it.id }
            .toSet()
        val todayPlan = container.supervisionPlanStore.loadPlan(container.clock.localDate())
        val schedule = container.supervisionScheduleStore.schedule.first()
        val systemPrompt = MentorContextAssembler.assembleSystemPrompt(
            profile = profile,
            now = container.clock.localDateTime(),
            zone = container.clock.zone,
            goals = goals,
            todos = todos,
            conversationSummary = summary,
            extraLayers = listOf(
                MemoryContextLayer(memoryFacts),
                ToolOutcomeContextLayer(pendingActions),
                SupervisionPlanContextLayer(todayPlan, schedule),
            ),
        )
        val historyEntries = history.mapNotNull { message ->
            val action = message.pendingActionId?.let(actionsById::get)
            when (message.kind) {
                MessageKind.ConfirmationCard -> ContextHistoryMessage(
                    messageId = message.id,
                    role = ChatCompletionRole.Assistant,
                    content = confirmationCardContext(action, message),
                    pinned = message.pendingActionId != null &&
                        message.pendingActionId in pendingActionIds,
                )

                MessageKind.PlanUpdateCard -> ContextHistoryMessage(
                    messageId = message.id,
                    role = ChatCompletionRole.Assistant,
                    content = planUpdateCardContext(action, message),
                    pinned = message.pendingActionId != null &&
                        message.pendingActionId in pendingActionIds,
                )

                MessageKind.Text, MessageKind.Image -> {
                    val imageId = if (message.role == ChatRole.User) message.imageId else null
                    if (imageId != null) {
                        val dataUrl = if (imageId in recentImageIds) {
                            val attachment = container.imageStore.getAttachment(imageId)
                            val bytes = attachment?.let {
                                container.imageStore.readBytes(it.fileName)
                            }
                            if (attachment != null && bytes != null) {
                                ImageValidation.buildDataUrl(attachment.mimeType, bytes)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        ContextHistoryMessage(
                            messageId = message.id,
                            role = ChatCompletionRole.User,
                            content = if (dataUrl != null) {
                                message.content
                            } else {
                                ImageContextPolicy.omittedImageText(message.content)
                            },
                            imageDataUrl = dataUrl,
                        )
                    } else {
                        ContextHistoryMessage(
                            messageId = message.id,
                            role = message.role.toCompletionRole(),
                            content = message.content,
                        )
                    }
                }
            }
        }
        val trimmedContext = ContextTrimmer.trim(systemPrompt, historyEntries, contextBudget)
        val apiMessages = buildList {
            add(ChatCompletionMessage(ChatCompletionRole.System, trimmedContext.systemPrompt))
            trimmedContext.history.forEach { entry ->
                add(
                    ChatCompletionMessage(
                        role = entry.role,
                        content = entry.content,
                        imageDataUrls = listOfNotNull(entry.imageDataUrl),
                    ),
                )
            }
        }
        val request = ChatCompletionRequest(
            baseUrl = settings.baseUrl,
            model = settings.model,
            apiKey = apiKey,
            messages = apiMessages,
            providerPreset = settings.preset,
            thinkingEnabled = false,
            tools = GoalTodoTools.declarations() +
                SupervisionPlanTools.declarations() +
                MemoryTools.declarations(),
        )

        val accumulated = StringBuilder()
        var usage: TokenUsage? = null
        val toolCalls = sortedMapOf<Int, AccumulatedToolCall>()
        try {
            container.aiGateway.streamChat(request).collect { event ->
                when (event) {
                    is ChatStreamEvent.ContentDelta -> {
                        accumulated.append(event.text)
                        streamingText = accumulated.toString()
                    }

                    is ChatStreamEvent.ToolCall -> {
                        val delta = event.delta
                        val call = toolCalls.getOrPut(delta.index) { AccumulatedToolCall() }
                        delta.id?.let { call.id = it }
                        delta.name?.let { call.appendName(it) }
                        delta.argumentsDelta?.let { call.arguments.append(it) }
                    }

                    is ChatStreamEvent.StreamFinished -> Unit

                    is ChatStreamEvent.Usage -> {
                        usage = event.usage
                    }

                    ChatStreamEvent.Completed -> Unit
                }
            }
        } catch (error: ChatStreamException) {
            var category = error.category
            if (category == ConnectionErrorCategory.NetworkFailure) {
                val stillOnline = try {
                    container.networkMonitor.isOnline.first()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (other: Exception) {
                    true
                }
                if (!stillOnline) category = ConnectionErrorCategory.Offline
            }
            errorNotice = ChatErrorNotice(category, error.httpStatus)
            return
        } catch (error: CancellationException) {
            val partial = accumulated.toString()
            if (partial.isNotBlank()) {
                withContext(NonCancellable) {
                    container.messageStore.append(
                        ChatMessage(
                            role = ChatRole.Mentor,
                            content = partial,
                            status = MessageStatus.Cancelled,
                            timestamp = container.clock.now().toEpochMilli(),
                        ),
                    )
                }
            }
            throw error
        }

        val finalContent = accumulated.toString()
        if (finalContent.isBlank() && toolCalls.isEmpty()) {
            errorNotice = ChatErrorNotice(ConnectionErrorCategory.ProviderError)
            return
        }
        withContext(NonCancellable) {
            if (finalContent.isNotBlank()) {
                container.messageStore.append(
                    ChatMessage(
                        role = ChatRole.Mentor,
                        content = finalContent,
                        status = MessageStatus.Sent,
                        timestamp = container.clock.now().toEpochMilli(),
                        tokenUsage = usage,
                    ),
                )
            }
            val sourceMessageId = allMessages.lastOrNull { it.role == ChatRole.User }?.id
            toolCalls.values.forEach { call ->
                val toolName = call.name.trim()
                when (toolName) {
                    SupervisionPlanTools.UPDATE_SUPERVISION_PLAN -> {
                        val action = when (
                            val outcome = planAdjustmentService.adjust(call.arguments.toString())
                        ) {
                            is PlanAdjustmentOutcome.Applied -> outcome.action
                            is PlanAdjustmentOutcome.Rejected -> outcome.action
                        }
                        container.messageStore.append(
                            ChatMessage(
                                role = ChatRole.Mentor,
                                content = planUpdateCardContent(action),
                                status = MessageStatus.Sent,
                                timestamp = container.clock.now().toEpochMilli(),
                                kind = MessageKind.PlanUpdateCard,
                                pendingActionId = action.id,
                            ),
                        )
                    }

                    MemoryTools.SAVE_MEMORY -> {
                        // Valid memory saves auto-apply with a recorded Applied action and no
                        // confirmation card; invalid calls record only a Failed action.
                        memoryToolService.save(
                            rawArgumentsJson = call.arguments.toString(),
                            sourceMessageId = sourceMessageId,
                        )
                    }

                    else -> {
                        val action = toolService.propose(
                            toolName = toolName,
                            rawArgumentsJson = call.arguments.toString(),
                        )
                        container.messageStore.append(
                            ChatMessage(
                                role = ChatRole.Mentor,
                                content = confirmationCardContent(action),
                                status = MessageStatus.Sent,
                                timestamp = container.clock.now().toEpochMilli(),
                                kind = MessageKind.ConfirmationCard,
                                pendingActionId = action.id,
                            ),
                        )
                    }
                }
            }
        }
        scheduleRollingSummaryIfNeeded()
    }

    /**
     * Rolling summary generation runs in a detached best-effort job so a slow, failing, or
     * offline provider call never delays or blocks the just-finished chat reply.
     */
    private fun scheduleRollingSummaryIfNeeded() {
        if (summaryJob?.isActive == true) return
        summaryJob = scope.launch {
            try {
                summaryService.maybeSummarize()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Summary failures are retried after a later completed reply; chat is unaffected.
            }
        }
    }

    private fun confirmationCardContext(
        action: PendingAction?,
        message: ChatMessage,
    ): String {
        if (action == null) {
            return "【工具操作记录】\n${message.content.ifBlank { "确认卡片" }}"
        }
        val status = when (action.status) {
            PendingActionStatus.Pending -> "待学习者确认（尚未写入）"
            PendingActionStatus.Applied -> "已应用（学习者已确认并写入）"
            PendingActionStatus.Rejected -> "已拒绝（学习者明确拒绝，未修改任何数据）"
            PendingActionStatus.Failed -> "失败（未修改任何数据）"
            PendingActionStatus.Undone -> "已撤销（已恢复调整前状态）"
        }
        val changes = action.changes.joinToString("；") { change ->
            if (change.before != null) {
                "${change.label}：${change.before}→${change.after}"
            } else {
                "${change.label}：${change.after}"
            }
        }
        val detail = if (action.status == PendingActionStatus.Failed) {
            action.errorDetail ?: action.summary
        } else {
            action.summary
        }
        return buildString {
            appendLine("【工具操作记录】")
            appendLine("${action.title}：$status")
            if (changes.isNotEmpty()) appendLine("变更：$changes")
            if (detail.isNotBlank()) appendLine("说明：$detail")
        }.trimEnd()
    }

    private fun planUpdateCardContext(
        action: PendingAction?,
        message: ChatMessage,
    ): String {
        if (action == null) {
            return "【督导计划调整记录】\n${message.content.ifBlank { "计划更新卡片" }}"
        }
        val status = when (action.status) {
            PendingActionStatus.Pending -> "待确认（尚未应用）"
            PendingActionStatus.Applied -> "已应用（自动应用，学习者可撤销）"
            PendingActionStatus.Rejected -> "已拒绝（未修改计划）"
            PendingActionStatus.Failed -> "失败（未修改计划或排程）"
            PendingActionStatus.Undone -> "已撤销（已恢复调整前的计划与排程）"
        }
        val changes = action.changes.joinToString("；") { change ->
            if (change.before != null) {
                "${change.label}：${change.before}→${change.after}"
            } else {
                "${change.label}：${change.after}"
            }
        }
        val detail = if (action.status == PendingActionStatus.Failed) {
            action.errorDetail ?: action.summary
        } else {
            action.summary
        }
        return buildString {
            appendLine("【督导计划调整记录】")
            appendLine("${action.title}：$status")
            if (changes.isNotEmpty()) appendLine("变更：$changes")
            if (detail.isNotBlank()) appendLine("说明：$detail")
        }.trimEnd()
    }

    private fun confirmationCardContent(action: PendingAction): String =
        buildString {
            append(action.title)
            val detail = if (action.status == PendingActionStatus.Failed) {
                action.errorDetail ?: action.summary
            } else {
                action.summary
            }
            if (detail.isNotBlank()) {
                append("\n")
                append(detail)
            }
        }

    private fun planUpdateCardContent(action: PendingAction): String =
        buildString {
            append(action.title)
            val detail = if (action.status == PendingActionStatus.Failed) {
                action.errorDetail ?: action.summary
            } else {
                action.summary
            }
            if (detail.isNotBlank()) {
                append("\n")
                append(detail)
            }
        }

    private class AccumulatedToolCall {
        var id: String? = null
        private val nameBuilder = StringBuilder()
        val arguments = StringBuilder()

        val name: String
            get() = nameBuilder.toString()

        fun appendName(fragment: String) {
            if (fragment.isEmpty()) return
            val current = nameBuilder.toString()
            when {
                current.isEmpty() -> nameBuilder.append(fragment)
                fragment == current -> Unit
                fragment.startsWith(current) -> {
                    nameBuilder.setLength(0)
                    nameBuilder.append(fragment)
                }
                !current.endsWith(fragment) -> nameBuilder.append(fragment)
            }
        }
    }

    private fun ChatRole.toCompletionRole(): ChatCompletionRole = when (this) {
        ChatRole.User -> ChatCompletionRole.User
        ChatRole.Mentor -> ChatCompletionRole.Assistant
        ChatRole.System -> ChatCompletionRole.System
    }

    companion object {
        const val MAX_CONTEXT_MESSAGES = 20
    }
}

@Composable
fun rememberChatController(container: AppContainer): ChatController {
    val scope = rememberCoroutineScope()
    val controller = remember(container) { ChatController(container, scope) }
    LaunchedEffect(container) {
        container.messageStore.messages.collect { loaded ->
            controller.onMessages(loaded)
        }
    }
    LaunchedEffect(container) {
        container.pendingActionStore.actions.collect { loaded ->
            controller.onPendingActions(loaded)
        }
    }
    LaunchedEffect(container) {
        container.networkMonitor.isOnline.collect { online ->
            controller.onOnlineChanged(online)
        }
    }
    LaunchedEffect(container) {
        container.imageStore.attachments.collect { loaded ->
            controller.onAttachments(loaded)
        }
    }
    LaunchedEffect(container) {
        container.imagePicker.results.collect { result ->
            controller.onImagePickResult(result)
        }
    }
    return controller
}
