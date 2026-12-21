package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

enum class BubbleAuthor {
    Mentor,
    User,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    author: BubbleAuthor,
    text: String,
    timestamp: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    failed: Boolean = false,
    cancelled: Boolean = false,
    tokenUsage: TokenUsage? = null,
    messageId: Long? = null,
    canRetry: Boolean = false,
    copied: Boolean = false,
    proactive: Boolean = false,
    highlighted: Boolean = false,
    image: ImageAttachment? = null,
    imageStore: ImageStore? = null,
    imageTestTag: String? = null,
    onImageClick: () -> Unit = {},
    onCopy: () -> Unit = {},
    onDelete: () -> Unit = {},
    onRetry: () -> Unit = {},
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val isUser = author == BubbleAuthor.User
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    val highlightModifier = if (highlighted) {
        Modifier
            .clip(MentorShapes.sm)
            .background(colors.accentSoft.copy(alpha = 0.45f), MentorShapes.sm)
            .padding(vertical = 4.dp, horizontal = 2.dp)
    } else {
        Modifier
    }
    Row(
        modifier = tagged.then(highlightModifier).fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                MentorMark(size = 17.dp)
            }
            Spacer(Modifier.width(spacing.sm))
        }
        Column(
            modifier = Modifier.widthIn(max = 310.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isUser) {
                    Text(
                        text = timestamp,
                        style = MentorTextStyles.window,
                        color = colors.inkFaint,
                    )
                    Text(
                        text = "你",
                        style = MentorTextStyles.eyebrow,
                        color = colors.inkFaint,
                    )
                } else {
                    Text(
                        text = "导师",
                        style = MentorTextStyles.eyebrow,
                        color = colors.accent,
                    )
                    Text(
                        text = timestamp,
                        style = MentorTextStyles.window,
                        color = colors.inkFaint,
                    )
                    if (proactive) {
                        Text(
                            text = stringResource(R.string.chat_proactive_label),
                            style = MentorTextStyles.window,
                            color = colors.accent,
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            val bubbleShape = RoundedCornerShape(
                topStart = if (isUser) 12.dp else 3.dp,
                topEnd = if (isUser) 3.dp else 12.dp,
                bottomStart = 12.dp,
                bottomEnd = 12.dp,
            )
            val bubbleBackground = if (isUser) colors.accentSoft else colors.surface
            val bubbleBorder = if (isUser) colors.accent.copy(alpha = 0.18f) else colors.hairline
            Column(
                modifier = Modifier
                    .clip(bubbleShape)
                    .background(bubbleBackground, bubbleShape)
                    .border(1.dp, bubbleBorder, bubbleShape)
                    .padding(horizontal = spacing.md, vertical = spacing.md),
            ) {
                if (image != null) {
                    val (displayWidth, displayHeight) = imageDisplaySize(image)
                    val imageDescription = stringResource(R.string.chat_image_thumbnail_desc)
                    val imageModifier = Modifier
                        .size(displayWidth, displayHeight)
                        .clip(MentorShapes.sm)
                        .border(1.dp, colors.hairline, MentorShapes.sm)
                        .clickable(role = Role.Button, onClick = onImageClick)
                        .semantics { contentDescription = imageDescription }
                        .then(
                            if (imageTestTag != null) Modifier.testTag(imageTestTag) else Modifier,
                        )
                    StoredImage(
                        imageStore = imageStore,
                        attachment = image,
                        contentDescription = null,
                        modifier = imageModifier,
                        maxDecodeDimension = 800,
                    )
                    if (text.isNotBlank()) {
                        Spacer(Modifier.height(spacing.sm))
                    }
                }
                if (text.isNotBlank()) {
                    MarkdownContent(
                        text = text,
                        textColor = colors.ink,
                    )
                }
                if (streaming) {
                    if (text.isNotBlank()) {
                        Spacer(Modifier.height(spacing.sm))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.chat_streaming_label),
                            style = MentorTextStyles.eyebrow,
                            color = colors.accent,
                        )
                        Spacer(Modifier.width(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Dot(color = colors.accent, size = 4.dp)
                            Spacer(Modifier.width(4.dp))
                            Dot(color = colors.accent.copy(alpha = 0.5f), size = 4.dp)
                            Spacer(Modifier.width(4.dp))
                            Dot(color = colors.hairline, size = 4.dp)
                        }
                    }
                }
                if (cancelled) {
                    if (text.isNotBlank()) {
                        Spacer(Modifier.height(spacing.sm))
                    }
                    Text(
                        text = stringResource(R.string.chat_stopped_label),
                        style = MentorTextStyles.eyebrow,
                        color = colors.inkMuted,
                    )
                }
                if (failed) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(R.string.chat_failed_label),
                        style = MentorTextStyles.eyebrow,
                        color = colors.accent,
                    )
                }
                if (!isUser && !streaming) {
                    val total = tokenUsage?.displayTotal
                    if (total != null) {
                        Spacer(Modifier.height(spacing.sm))
                        Text(
                            text = stringResource(R.string.chat_token_usage, total),
                            style = MentorTextStyles.window,
                            color = colors.inkFaint,
                            modifier = if (messageId != null) {
                                Modifier.testTag("chat-usage-$messageId")
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
            if (messageId != null) {
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MessageAction(
                        text = if (copied) {
                            stringResource(R.string.chat_action_copied)
                        } else {
                            stringResource(R.string.chat_action_copy)
                        },
                        contentDescription = stringResource(R.string.chat_action_copy),
                        testTag = "chat-copy-$messageId",
                        onClick = onCopy,
                    )
                    if (canRetry) {
                        Spacer(Modifier.width(spacing.xs))
                        MessageAction(
                            text = stringResource(R.string.chat_action_retry),
                            contentDescription = stringResource(R.string.chat_action_retry),
                            testTag = "chat-retry-$messageId",
                            onClick = onRetry,
                        )
                    }
                    Spacer(Modifier.width(spacing.xs))
                    MessageAction(
                        text = stringResource(R.string.chat_action_delete),
                        contentDescription = stringResource(R.string.chat_action_delete),
                        testTag = "chat-delete-$messageId",
                        onClick = onDelete,
                    )
                }
            }
        }
        if (isUser) {
            Spacer(Modifier.width(spacing.sm))
        }
    }
}

private fun imageDisplaySize(image: ImageAttachment): Pair<Dp, Dp> {
    val aspect = if (image.height > 0 && image.width > 0) {
        image.width.toFloat() / image.height.toFloat()
    } else {
        1f
    }
    val maxSide = 228f
    val minSide = 96f
    return if (aspect >= 1f) {
        maxSide.dp to (maxSide / aspect).coerceIn(minSide, maxSide).dp
    } else {
        (maxSide * aspect).coerceIn(minSide, maxSide).dp to maxSide.dp
    }
}

@Composable
private fun MessageAction(
    text: String,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = MentorTheme.colors
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(MentorShapes.xs)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MentorTextStyles.window,
            color = colors.inkMuted,
        )
    }
}

@Composable
fun MentorTypingBubble(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            MentorMark(size = 17.dp)
        }
        Spacer(Modifier.width(spacing.sm))
        val bubbleShape = RoundedCornerShape(
            topStart = 3.dp,
            topEnd = 12.dp,
            bottomStart = 12.dp,
            bottomEnd = 12.dp,
        )
        Row(
            modifier = Modifier
                .clip(bubbleShape)
                .background(colors.surface, bubbleShape)
                .border(1.dp, colors.hairline, bubbleShape)
                .padding(horizontal = spacing.md, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color = colors.accent, size = 5.dp)
                Spacer(Modifier.width(5.dp))
                Dot(color = colors.accent.copy(alpha = 0.55f), size = 5.dp)
                Spacer(Modifier.width(5.dp))
                Dot(color = colors.hairline, size = 5.dp)
            }
            Spacer(Modifier.width(spacing.sm))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkMuted,
            )
        }
    }
}
