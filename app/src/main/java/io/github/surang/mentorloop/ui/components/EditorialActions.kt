package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

enum class EditorialButtonStyle {
    Primary,
    Secondary,
    Quiet,
    Danger,
}

@Composable
fun EditorialButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: EditorialButtonStyle = EditorialButtonStyle.Primary,
    enabled: Boolean = true,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val shape = MentorShapes.sm
    val backgroundColor: Color
    val contentColor: Color
    val borderColor: Color
    when (style) {
        EditorialButtonStyle.Primary -> {
            backgroundColor = if (enabled) colors.accent else colors.accent.copy(alpha = 0.35f)
            contentColor = colors.onAccent
            borderColor = Color.Transparent
        }

        EditorialButtonStyle.Secondary -> {
            backgroundColor = colors.surface
            contentColor = if (enabled) colors.ink else colors.inkFaint
            borderColor = colors.hairline
        }

        EditorialButtonStyle.Quiet -> {
            backgroundColor = Color.Transparent
            contentColor = if (enabled) colors.inkMuted else colors.inkFaint
            borderColor = Color.Transparent
        }

        EditorialButtonStyle.Danger -> {
            backgroundColor = if (enabled) colors.accentSoft else colors.surfaceMuted
            contentColor = if (enabled) colors.accent else colors.inkFaint
            borderColor = if (enabled) colors.accent.copy(alpha = 0.45f) else colors.hairline
        }
    }
    val taggedModifier = if (testTag != null) modifier.testTag(testTag) else modifier
    Row(
        modifier = taggedModifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(backgroundColor, shape)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun EditorialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    helper: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        focused -> colors.accent
        else -> colors.hairline
    }
    val shape = MentorShapes.sm
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(6.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .semantics { contentDescription = label }
                .onFocusChanged { focused = it.isFocused },
            enabled = enabled,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = if (enabled) colors.ink else colors.inkFaint,
            ),
            cursorBrush = SolidColor(colors.accent),
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.surface, shape)
                        .border(1.dp, borderColor, shape)
                        .padding(horizontal = spacing.md, vertical = 12.dp),
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkFaint,
                            maxLines = if (singleLine) 1 else 3,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (helper != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = helper,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkFaint,
            )
        }
    }
}

@Composable
fun EditorialProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    filledColor: Color = MentorTheme.colors.ink,
) {
    val colors = MentorTheme.colors
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(MentorShapes.pill)
            .background(colors.hairline)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(height)
                .background(filledColor),
        )
    }
}

@Composable
fun EditorialChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val shape = MentorShapes.pill
    val background = if (selected) colors.ink else colors.surface
    val content = if (selected) colors.paper else colors.inkMuted
    val border = if (selected) colors.ink else colors.hairline
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Row(
        modifier = tagged
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(background, shape)
            .border(1.dp, border, shape)
            .then(
                if (onClick != null) {
                    Modifier.selectable(
                        selected = selected,
                        onClick = onClick,
                        role = Role.RadioButton,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = spacing.md, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EditorialTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MentorTheme.colors.accent,
    background: Color = MentorTheme.colors.accentSoft,
) {
    val spacing = MentorTheme.spacing
    Column(
        modifier = modifier
            .clip(MentorShapes.sm)
            .background(background)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MentorTextStyles.eyebrow,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
fun EditorialCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = MentorSpacing.lg,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MentorTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(1.dp, colors.hairline, MentorShapes.md)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun Dot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}
