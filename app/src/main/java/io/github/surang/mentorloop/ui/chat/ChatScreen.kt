package io.github.surang.mentorloop.ui.chat

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ai.ConnectionErrorCategory
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.domain.image.ImageInputError
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.ActionChangeRow
import io.github.surang.mentorloop.ui.components.BubbleAuthor
import io.github.surang.mentorloop.ui.components.ChatComposer
import io.github.surang.mentorloop.ui.components.ConfirmationCard
import io.github.surang.mentorloop.ui.components.ConfirmationStatus
import io.github.surang.mentorloop.ui.components.Dot
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialConfirmDialog
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.EmptyState
import io.github.surang.mentorloop.ui.components.ErrorState
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.LoadingState
import io.github.surang.mentorloop.ui.components.Masthead
import io.github.surang.mentorloop.ui.components.MentorTypingBubble
import io.github.surang.mentorloop.ui.components.MessageBubble
import io.github.surang.mentorloop.ui.components.PlanUpdateCard
import io.github.surang.mentorloop.ui.components.Reveal
import io.github.surang.mentorloop.ui.components.StoredImage
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayCopy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ChatScreen(
    container: AppContainer,
    modifier: Modifier = Modifier,
    targetMessageId: Long? = null,
    onTargetMessageShown: () -> Unit = {},
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val controller = rememberChatController(container)
    val clipboardManager = LocalClipboardManager.current
    val zone = container.clock.zone
    val now = container.clock.localDateTime()
    val today = now.toLocalDate()
    var composerText by rememberSaveable { mutableStateOf("") }
    var copiedMessageId by remember { mutableStateOf<Long?>(null) }
    var pendingDelete by remember { mutableStateOf<ChatMessage?>(null) }
    var highlightedMessageId by remember { mutableStateOf<Long?>(null) }
    var pendingScrollMessageId by remember { mutableStateOf<Long?>(null) }
    var showImageSourceDialog by remember { mutableStateOf(false) }
    var fullscreenImage by remember { mutableStateOf<FullscreenImage?>(null) }

    LaunchedEffect(targetMessageId) {
        val target = targetMessageId ?: return@LaunchedEffect
        highlightedMessageId = target
        pendingScrollMessageId = target
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag(MentorLoopTestTags.CHAT_SCREEN),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal),
        ) {
            Spacer(Modifier.height(spacing.md))
            Reveal(delayMillis = 0) {
                Masthead(folio = "No. 02")
            }
            Spacer(Modifier.height(spacing.xxxl))
            Reveal(delayMillis = 60) {
                Column {
                    Text(
                        text = stringResource(R.string.chat_latin),
                        style = MentorTextStyles.eyebrow,
                        color = colors.accent,
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = stringResource(R.string.chat_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.chat_header_tag),
                            style = MentorTextStyles.eyebrow,
                            color = colors.inkFaint,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = stringResource(R.string.chat_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkMuted,
                    )
                }
            }
            Spacer(Modifier.height(spacing.md))
        }
        Hairline()
        if (!controller.isOnline) {
            OfflineBanner()
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                !controller.historyLoaded -> LoadingState(
                    label = stringResource(R.string.chat_loading_body),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xl)
                        .testTag(MentorLoopTestTags.CHAT_LOADING_STATE),
                )

                controller.messages.isEmpty() &&
                    !controller.isStreaming &&
                    controller.errorNotice == null -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = spacing.screenHorizontal),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = stringResource(R.string.chat_empty_title),
                        body = stringResource(R.string.chat_empty_body),
                        testTag = MentorLoopTestTags.CHAT_EMPTY_STATE,
                    )
                }

                else -> ConversationList(
                    messages = controller.messages,
                    pendingActions = controller.pendingActions.associateBy { it.id },
                    attachments = controller.attachments,
                    imageStore = container.imageStore,
                    isStreaming = controller.isStreaming,
                    streamingText = controller.streamingText,
                    streamingStartedAt = controller.streamingStartedAt,
                    errorNotice = controller.errorNotice,
                    today = today,
                    zone = zone,
                    copiedMessageId = copiedMessageId,
                    highlightedMessageId = highlightedMessageId,
                    scrollTargetMessageId = pendingScrollMessageId,
                    historyLoaded = controller.historyLoaded,
                    onScrollTargetShown = {
                        if (pendingScrollMessageId != null) {
                            pendingScrollMessageId = null
                            onTargetMessageShown()
                        }
                    },
                    onCopy = { message ->
                        clipboardManager.setText(AnnotatedString(message.content))
                        copiedMessageId = message.id
                    },
                    onDelete = { message -> pendingDelete = message },
                    onRetryMessage = { message -> controller.retryMessage(message) },
                    onRetryFailed = { controller.retryFailed() },
                    onAcceptAction = { actionId -> controller.acceptPendingAction(actionId) },
                    onRejectAction = { actionId -> controller.rejectPendingAction(actionId) },
                    onUndoPlanAdjustment = { actionId -> controller.undoPlanAdjustment(actionId) },
                    onOpenImage = { message, attachment ->
                        fullscreenImage = FullscreenImage(attachment, message.content)
                    },
                )
            }
        }

        ChatComposer(
            value = composerText,
            onValueChange = { composerText = it },
            onSend = {
                val trimmed = composerText.trim()
                if (
                    (trimmed.isNotEmpty() || controller.pendingImage != null) &&
                    !controller.isStreaming &&
                    !controller.isImportingImage
                ) {
                    controller.sendMessage(trimmed)
                    composerText = ""
                }
            },
            streaming = controller.isStreaming,
            onStop = { controller.cancelStreaming() },
            attachEnabled = !controller.isStreaming && !controller.isImportingImage,
            onAttachImage = { showImageSourceDialog = true },
            pendingImage = controller.pendingImage,
            imageStore = container.imageStore,
            importingImage = controller.isImportingImage,
            imageErrorText = controller.imageError?.let { stringResource(it.messageRes()) },
            onRemoveImage = { controller.removePendingImage() },
            onDismissImageError = { controller.dismissImageError() },
        )
    }

    if (showImageSourceDialog) {
        ImageSourceDialog(
            onDismiss = { showImageSourceDialog = false },
            onGallery = {
                showImageSourceDialog = false
                container.imagePicker.pickFromGallery()
            },
            onCamera = {
                showImageSourceDialog = false
                container.imagePicker.captureWithCamera()
            },
        )
    }

    fullscreenImage?.let { target ->
        FullscreenImageViewer(
            target = target,
            imageStore = container.imageStore,
            onDismiss = { fullscreenImage = null },
        )
    }

    pendingDelete?.let { target ->
        EditorialConfirmDialog(
            title = stringResource(R.string.chat_delete_title),
            body = stringResource(R.string.chat_delete_body),
            confirmLabel = stringResource(R.string.chat_delete_confirm),
            onConfirm = {
                controller.deleteMessage(target.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
            destructive = true,
            confirmTestTag = MentorLoopTestTags.CHAT_DELETE_DIALOG_CONFIRM,
        )
    }
}

private data class FullscreenImage(
    val attachment: ImageAttachment,
    val caption: String,
)

@Composable
private fun ImageSourceDialog(
    onDismiss: () -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    EditorialDialogSurface(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.chat_image_pick_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.chat_image_pick_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.chat_image_pick_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = stringResource(R.string.chat_image_pick_gallery),
            onClick = onGallery,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.CHAT_IMAGE_PICK_GALLERY,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.chat_image_pick_camera),
            onClick = onCamera,
            modifier = Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Secondary,
            testTag = MentorLoopTestTags.CHAT_IMAGE_PICK_CAMERA,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Quiet,
        )
    }
}

@Composable
private fun FullscreenImageViewer(
    target: FullscreenImage,
    imageStore: ImageStore,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF20B0A09))
                .testTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN),
        ) {
            StoredImage(
                imageStore = imageStore,
                attachment = target.attachment,
                contentDescription = target.caption.ifBlank {
                    stringResource(R.string.chat_image_thumbnail_desc)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 72.dp, bottom = 96.dp, start = 12.dp, end = 12.dp),
                maxDecodeDimension = 2048,
                contentScale = ContentScale.Fit,
            )
            val closeDescription = stringResource(R.string.chat_image_fullscreen_close)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xB31F1B16))
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = closeDescription }
                    .testTag(MentorLoopTestTags.CHAT_IMAGE_FULLSCREEN_CLOSE),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "×",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color(0xFFFCF9F2),
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
            if (target.caption.isNotBlank()) {
                Text(
                    text = target.caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFFCF9F2),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 28.dp)
                        .clip(MentorShapes.sm)
                        .background(Color(0xB31F1B16))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OfflineBanner(modifier: Modifier = Modifier) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.accentSoft)
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm)
            .testTag(MentorLoopTestTags.CHAT_OFFLINE_BANNER),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(color = colors.accent, size = 5.dp)
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = stringResource(R.string.chat_offline_banner),
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink,
        )
    }
}

private sealed interface ChatListEntry {
    val key: String

    data class DateDivider(
        val label: String,
        override val key: String,
    ) : ChatListEntry

    data class MessageEntry(
        val message: ChatMessage,
        val canRetry: Boolean,
    ) : ChatListEntry {
        override val key: String = "message-${message.id}"
    }

    data object Streaming : ChatListEntry {
        override val key: String = "streaming"
    }

    data class Error(val notice: ChatErrorNotice) : ChatListEntry {
        override val key: String = "error"
    }

    data object Footnote : ChatListEntry {
        override val key: String = "footnote"
    }
}

@Composable
private fun ConversationList(
    messages: List<ChatMessage>,
    pendingActions: Map<Long, PendingAction>,
    attachments: Map<Long, ImageAttachment>,
    imageStore: ImageStore,
    isStreaming: Boolean,
    streamingText: String,
    streamingStartedAt: Long?,
    errorNotice: ChatErrorNotice?,
    today: LocalDate,
    zone: ZoneId,
    copiedMessageId: Long?,
    highlightedMessageId: Long?,
    scrollTargetMessageId: Long?,
    historyLoaded: Boolean,
    onScrollTargetShown: () -> Unit,
    onCopy: (ChatMessage) -> Unit,
    onDelete: (ChatMessage) -> Unit,
    onRetryMessage: (ChatMessage) -> Unit,
    onRetryFailed: () -> Unit,
    onAcceptAction: (Long) -> Unit,
    onRejectAction: (Long) -> Unit,
    onUndoPlanAdjustment: (Long) -> Unit,
    onOpenImage: (ChatMessage, ImageAttachment) -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val entries = remember(messages, isStreaming, errorNotice, today, zone) {
        buildList {
            var lastDate: LocalDate? = null
            messages.forEachIndexed { index, message ->
                val date = Instant.ofEpochMilli(message.timestamp).atZone(zone).toLocalDate()
                if (date != lastDate) {
                    add(
                        ChatListEntry.DateDivider(
                            label = "${date.monthValue}月${date.dayOfMonth}日 · ${TodayCopy.chineseWeekday(date)}",
                            key = "date-$date",
                        ),
                    )
                    lastDate = date
                }
                val isLast = index == messages.lastIndex
                val canRetry = when {
                    isStreaming -> false
                    message.kind != MessageKind.Text && message.kind != MessageKind.Image -> false
                    message.isProactive -> false
                    message.role == ChatRole.Mentor -> isLast
                    message.role == ChatRole.User -> isLast && errorNotice == null
                    else -> false
                }
                add(ChatListEntry.MessageEntry(message, canRetry))
            }
            if (isStreaming) add(ChatListEntry.Streaming)
            if (errorNotice != null) add(ChatListEntry.Error(errorNotice))
            if (messages.isNotEmpty() || isStreaming || errorNotice != null) {
                add(ChatListEntry.Footnote)
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, scrollTargetMessageId, historyLoaded) {
        val target = scrollTargetMessageId ?: return@LaunchedEffect
        val targetIndex = entries.indexOfFirst { entry ->
            entry is ChatListEntry.MessageEntry && entry.message.id == target
        }
        if (targetIndex >= 0) {
            runCatching { listState.scrollToItem(targetIndex) }
            onScrollTargetShown()
        } else if (historyLoaded) {
            onScrollTargetShown()
        }
    }
    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty() && scrollTargetMessageId == null) {
            runCatching { listState.scrollToItem(entries.lastIndex) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag(MentorLoopTestTags.CHAT_LIST),
        contentPadding = PaddingValues(
            horizontal = spacing.screenHorizontal,
            vertical = spacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        entries.forEach { entry ->
            item(key = entry.key) {
                when (entry) {
                    is ChatListEntry.DateDivider -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Hairline(modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(spacing.md))
                            Text(
                                text = entry.label,
                                style = MentorTextStyles.eyebrow,
                                color = colors.inkFaint,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(spacing.md))
                            Hairline(modifier = Modifier.weight(1f))
                        }
                    }

                    is ChatListEntry.MessageEntry -> {
                        val message = entry.message
                        when (message.kind) {
                            MessageKind.ConfirmationCard -> {
                                val action = message.pendingActionId?.let { pendingActions[it] }
                                if (action != null) {
                                    ConfirmationCard(
                                        title = action.title,
                                        summary = if (action.status == PendingActionStatus.Failed) {
                                            action.errorDetail ?: action.summary
                                        } else {
                                            action.summary
                                        },
                                        changes = action.changes.map { change ->
                                            ActionChangeRow(
                                                label = change.label,
                                                before = change.before,
                                                after = change.after,
                                            )
                                        },
                                        status = action.status.toConfirmationStatus(),
                                        onConfirm = { onAcceptAction(action.id) },
                                        onReject = { onRejectAction(action.id) },
                                        testTag = MentorLoopTestTags.chatConfirmCardTag(action.id),
                                        confirmTestTag = MentorLoopTestTags.chatConfirmAcceptTag(action.id),
                                        rejectTestTag = MentorLoopTestTags.chatConfirmRejectTag(action.id),
                                    )
                                } else {
                                    val contentLines = message.content.lines()
                                    ConfirmationCard(
                                        title = contentLines.firstOrNull().orEmpty()
                                            .ifBlank { stringResource(R.string.confirmation_card_eyebrow) },
                                        summary = contentLines.drop(1).joinToString("\n")
                                            .ifBlank { stringResource(R.string.confirmation_card_loading) },
                                        changes = emptyList(),
                                        status = ConfirmationStatus.Pending,
                                        onConfirm = {},
                                        onReject = {},
                                        testTag = MentorLoopTestTags.chatConfirmCardTag(
                                            message.pendingActionId ?: message.id,
                                        ),
                                    )
                                }
                            }

                            MessageKind.PlanUpdateCard -> {
                                val action = message.pendingActionId?.let { pendingActions[it] }
                                if (action != null) {
                                    PlanUpdateCard(
                                        title = action.title,
                                        summary = if (action.status == PendingActionStatus.Failed) {
                                            action.errorDetail ?: action.summary
                                        } else {
                                            action.summary
                                        },
                                        changes = action.changes.map { change ->
                                            ActionChangeRow(
                                                label = change.label,
                                                before = change.before,
                                                after = change.after,
                                            )
                                        },
                                        onUndo = if (action.status == PendingActionStatus.Applied) {
                                            { onUndoPlanAdjustment(action.id) }
                                        } else {
                                            null
                                        },
                                        undone = action.status == PendingActionStatus.Undone,
                                        failed = action.status == PendingActionStatus.Failed ||
                                            action.status == PendingActionStatus.Rejected,
                                        testTag = MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD,
                                        undoTestTag = MentorLoopTestTags.CHAT_PLAN_UPDATE_UNDO,
                                    )
                                } else {
                                    val contentLines = message.content.lines()
                                    PlanUpdateCard(
                                        title = contentLines.firstOrNull().orEmpty()
                                            .ifBlank { stringResource(R.string.plan_update_eyebrow) },
                                        summary = contentLines.drop(1).joinToString("\n"),
                                        changes = emptyList(),
                                        testTag = MentorLoopTestTags.CHAT_PLAN_UPDATE_CARD,
                                    )
                                }
                            }

                            MessageKind.Text, MessageKind.Image -> {
                                val isHighlighted = highlightedMessageId == message.id
                                val image = message.imageId?.let { attachments[it] }
                                val bubble = @Composable {
                                    MessageBubble(
                                        author = if (message.role == ChatRole.Mentor) {
                                            BubbleAuthor.Mentor
                                        } else {
                                            BubbleAuthor.User
                                        },
                                        text = message.content,
                                        timestamp = formatTimestamp(message.timestamp, zone, today),
                                        streaming = false,
                                        failed = message.status == MessageStatus.Failed,
                                        cancelled = message.status == MessageStatus.Cancelled,
                                        tokenUsage = message.tokenUsage,
                                        messageId = message.id,
                                        canRetry = entry.canRetry,
                                        copied = copiedMessageId == message.id,
                                        proactive = message.isProactive,
                                        highlighted = isHighlighted,
                                        image = image,
                                        imageStore = imageStore,
                                        imageTestTag = MentorLoopTestTags.chatImageTag(message.id),
                                        onImageClick = {
                                            if (image != null) onOpenImage(message, image)
                                        },
                                        onCopy = { onCopy(message) },
                                        onDelete = { onDelete(message) },
                                        onRetry = { onRetryMessage(message) },
                                        testTag = MentorLoopTestTags.chatMessageTag(message.id),
                                    )
                                }
                                if (isHighlighted) {
                                    Box(
                                        modifier = Modifier.testTag(
                                            MentorLoopTestTags.chatMessageHighlightTag(message.id),
                                        ),
                                    ) {
                                        bubble()
                                    }
                                } else {
                                    bubble()
                                }
                            }
                        }
                    }

                    ChatListEntry.Streaming -> {
                        if (streamingText.isBlank()) {
                            MentorTypingBubble(
                                label = stringResource(R.string.chat_typing_label),
                                modifier = Modifier.testTag(MentorLoopTestTags.CHAT_STREAMING_BUBBLE),
                            )
                        } else {
                            MessageBubble(
                                author = BubbleAuthor.Mentor,
                                text = streamingText,
                                timestamp = formatTimestamp(
                                    streamingStartedAt ?: System.currentTimeMillis(),
                                    zone,
                                    today,
                                ),
                                streaming = true,
                                testTag = MentorLoopTestTags.CHAT_STREAMING_BUBBLE,
                            )
                        }
                    }

                    is ChatListEntry.Error -> ErrorState(
                        title = stringResource(R.string.chat_error_title),
                        body = stringResource(entry.notice.category.chatMessageRes()),
                        actionLabel = stringResource(R.string.chat_action_retry),
                        onAction = onRetryFailed,
                        actionTestTag = MentorLoopTestTags.CHAT_ERROR_RETRY,
                        testTag = MentorLoopTestTags.CHAT_INLINE_ERROR,
                    )

                    ChatListEntry.Footnote -> Text(
                        text = stringResource(R.string.chat_footnote),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkFaint,
                    )
                }
            }
        }
    }
}

private fun PendingActionStatus.toConfirmationStatus(): ConfirmationStatus = when (this) {
    PendingActionStatus.Pending -> ConfirmationStatus.Pending
    PendingActionStatus.Applied -> ConfirmationStatus.Applied
    PendingActionStatus.Rejected -> ConfirmationStatus.Rejected
    PendingActionStatus.Failed -> ConfirmationStatus.Failed
    PendingActionStatus.Undone -> ConfirmationStatus.Rejected
}

private fun formatTimestamp(epochMillis: Long, zone: ZoneId, today: LocalDate): String {
    val dateTime = Instant.ofEpochMilli(epochMillis).atZone(zone)
    val time = TodayCopy.formatTime(dateTime.toLocalTime())
    return if (dateTime.toLocalDate() == today) {
        time
    } else {
        "${dateTime.monthValue}月${dateTime.dayOfMonth}日 $time"
    }
}

@StringRes
private fun ConnectionErrorCategory.chatMessageRes(): Int = when (this) {
    ConnectionErrorCategory.InvalidApiKey -> R.string.chat_error_invalid_key
    ConnectionErrorCategory.InvalidModelOrRequest -> R.string.chat_error_invalid_model
    ConnectionErrorCategory.RateLimited -> R.string.chat_error_rate_limited
    ConnectionErrorCategory.InsufficientBalance -> R.string.chat_error_insufficient_balance
    ConnectionErrorCategory.ProviderError -> R.string.chat_error_provider
    ConnectionErrorCategory.NetworkFailure -> R.string.chat_error_network
    ConnectionErrorCategory.Timeout -> R.string.chat_error_timeout
    ConnectionErrorCategory.InvalidBaseUrl -> R.string.chat_error_invalid_url
    ConnectionErrorCategory.MissingApiKey -> R.string.chat_error_missing_key
    ConnectionErrorCategory.Offline -> R.string.chat_error_offline
}

@StringRes
private fun ImageInputError.messageRes(): Int = when (this) {
    ImageInputError.UnsupportedFormat -> R.string.chat_image_error_unsupported
    ImageInputError.TooLargeFile -> R.string.chat_image_error_too_large
    ImageInputError.DimensionsTooLarge -> R.string.chat_image_error_dimensions
    ImageInputError.Unreadable -> R.string.chat_image_error_unreadable
    ImageInputError.StorageFailed -> R.string.chat_image_error_storage
    ImageInputError.PickFailed -> R.string.chat_image_error_pick
}
