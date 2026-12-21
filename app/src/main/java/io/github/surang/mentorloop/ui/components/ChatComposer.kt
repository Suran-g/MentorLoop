package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.data.ImageStore
import io.github.surang.mentorloop.domain.model.ImageAttachment
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTheme

@Composable
fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    onStop: () -> Unit = {},
    attachEnabled: Boolean = true,
    onAttachImage: () -> Unit = {},
    pendingImage: ImageAttachment? = null,
    imageStore: ImageStore? = null,
    importingImage: Boolean = false,
    imageErrorText: String? = null,
    onRemoveImage: () -> Unit = {},
    onDismissImageError: () -> Unit = {},
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val canSend = (value.isNotBlank() || pendingImage != null) &&
        !streaming &&
        !importingImage
    val sendAction = {
        if (canSend) onSend()
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.paper)
            .testTag(MentorLoopTestTags.CHAT_COMPOSER),
    ) {
        Hairline()
        if (imageErrorText != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.accentSoft)
                    .padding(horizontal = spacing.lg, vertical = spacing.sm)
                    .testTag(MentorLoopTestTags.CHAT_IMAGE_ERROR),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = imageErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(spacing.sm))
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(MentorShapes.xs)
                        .clickable(role = Role.Button, onClick = onDismissImageError)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.action_got_it),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                    )
                }
            }
        }
        if (pendingImage != null || importingImage) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.lg, vertical = spacing.sm)
                    .testTag(MentorLoopTestTags.CHAT_IMAGE_PREVIEW),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (pendingImage != null) {
                    StoredImage(
                        imageStore = imageStore,
                        attachment = pendingImage,
                        contentDescription = stringResource(R.string.chat_image_preview_desc),
                        modifier = Modifier
                            .size(56.dp)
                            .clip(MentorShapes.sm)
                            .border(1.dp, colors.hairline, MentorShapes.sm),
                        maxDecodeDimension = 512,
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = stringResource(
                            R.string.chat_image_ready,
                            pendingImage.width,
                            pendingImage.height,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                    val removeDescription = stringResource(R.string.chat_image_remove_desc)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(MentorShapes.xs)
                            .clickable(role = Role.Button, onClick = onRemoveImage)
                            .semantics { contentDescription = removeDescription }
                            .testTag(MentorLoopTestTags.CHAT_IMAGE_REMOVE)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.chat_image_remove),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.chat_image_processing),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted,
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.md),
            verticalAlignment = Alignment.Bottom,
        ) {
            val attachDescription = if (attachEnabled) {
                stringResource(R.string.chat_attach_image)
            } else {
                stringResource(R.string.chat_attach_image_unavailable)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MentorShapes.sm)
                    .background(if (attachEnabled) colors.surface else colors.surfaceMuted)
                    .border(1.dp, colors.hairline, MentorShapes.sm)
                    .clickable(
                        enabled = attachEnabled,
                        role = Role.Button,
                        onClick = onAttachImage,
                    )
                    .semantics { contentDescription = attachDescription }
                    .testTag(MentorLoopTestTags.CHAT_ATTACH),
                contentAlignment = Alignment.Center,
            ) {
                ImageGlyph(color = if (attachEnabled) colors.inkMuted else colors.inkFaint)
            }
            Spacer(Modifier.width(spacing.sm))
            ComposerField(
                value = value,
                onValueChange = onValueChange,
                onSend = sendAction,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(spacing.sm))
            if (streaming) {
                val stopDescription = stringResource(R.string.chat_action_stop)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(role = Role.Button, onClick = onStop)
                        .semantics { contentDescription = stopDescription }
                        .testTag(MentorLoopTestTags.CHAT_STOP),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(MentorShapes.xs)
                            .background(colors.onAccent),
                    )
                }
            } else {
                val sendDescription = stringResource(R.string.chat_action_send)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (canSend) colors.accent else colors.surfaceMuted)
                        .clickable(enabled = canSend, role = Role.Button, onClick = onSend)
                        .semantics { contentDescription = sendDescription }
                        .testTag(MentorLoopTestTags.CHAT_SEND),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "↑",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (canSend) colors.onAccent else colors.inkFaint,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerField(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val inputLabel = stringResource(R.string.chat_input_label)
    var focused by remember { mutableStateOf(false) }
    val shape = MentorShapes.md
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .heightIn(min = 48.dp, max = 112.dp)
            .onFocusChanged { focused = it.isFocused }
            .testTag(MentorLoopTestTags.CHAT_INPUT)
            .semantics { contentDescription = inputLabel },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.accent),
        maxLines = 4,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(colors.surface, shape)
                    .border(
                        width = 1.dp,
                        color = if (focused) colors.accent else colors.hairline,
                        shape = shape,
                    )
                    .padding(horizontal = spacing.md, vertical = 11.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_composer_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun ImageGlyph(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.5.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.10f, size.height * 0.18f),
            size = Size(size.width * 0.80f, size.height * 0.64f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawCircle(
            color = color,
            radius = size.width * 0.07f,
            center = Offset(size.width * 0.34f, size.height * 0.40f),
        )
        val mountain = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.72f)
            lineTo(size.width * 0.42f, size.height * 0.48f)
            lineTo(size.width * 0.58f, size.height * 0.64f)
            lineTo(size.width * 0.70f, size.height * 0.54f)
            lineTo(size.width * 0.84f, size.height * 0.72f)
        }
        drawPath(
            path = mountain,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
