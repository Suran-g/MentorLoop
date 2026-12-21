package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlin.math.roundToInt

@Composable
fun CheckboxMark(
    completed: Boolean,
    overdue: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    Canvas(modifier = modifier.size(20.dp)) {
        val stroke = Stroke(
            width = 1.4.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - stroke.width / 2f
        if (completed) {
            drawCircle(color = colors.ink, radius = radius, center = center)
            val check = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.44f, size.height * 0.68f)
                lineTo(size.width * 0.74f, size.height * 0.34f)
            }
            drawPath(path = check, color = colors.paper, style = stroke)
        } else {
            drawCircle(
                color = if (overdue) colors.accent else colors.hairline,
                radius = radius,
                center = center,
                style = stroke,
            )
        }
    }
}

@Composable
fun TodoRow(
    title: String,
    meta: String,
    completed: Boolean,
    overdue: Boolean,
    modifier: Modifier = Modifier,
    timeText: String? = null,
    dayLabel: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val timeColor = when {
        completed -> colors.inkFaint
        overdue -> colors.accent
        else -> colors.ink
    }
    val dayColor = when {
        completed -> colors.inkFaint
        overdue -> colors.accent
        else -> colors.inkFaint
    }
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    val interactive = if (onClick != null) {
        Modifier.toggleable(
            value = completed,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
    } else {
        Modifier
    }
    Row(
        modifier = tagged
            .fillMaxWidth()
            .then(interactive)
            .padding(vertical = spacing.md),
    ) {
        CheckboxMark(
            completed = completed,
            overdue = overdue,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (completed) colors.inkFaint else colors.ink,
                textDecoration = if (completed) TextDecoration.LineThrough else null,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkMuted,
            )
        }
        if (timeText != null || dayLabel != null) {
            Spacer(Modifier.width(spacing.sm))
            Column(horizontalAlignment = Alignment.End) {
                if (timeText != null) {
                    Text(
                        text = timeText,
                        style = MentorTextStyles.time,
                        color = timeColor,
                    )
                }
                if (dayLabel != null) {
                    if (timeText != null) {
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = dayLabel,
                        style = MentorTextStyles.eyebrow,
                        color = dayColor,
                    )
                }
            }
        }
    }
}

@Composable
fun GoalRow(
    title: String,
    meta: String,
    completedCount: Int,
    totalCount: Int,
    modifier: Modifier = Modifier,
    templateLabel: String? = null,
    streakLabel: String? = null,
    onClick: (() -> Unit)? = null,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val progress = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount
    val percent = (progress * 100).roundToInt()
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    val interactive = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(
        modifier = tagged
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(1.dp, colors.hairline, MentorShapes.md)
            .then(interactive)
            .padding(spacing.lg),
    ) {
        if (templateLabel != null) {
            EditorialTag(text = templateLabel)
            Spacer(Modifier.height(spacing.sm))
        }
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkMuted,
                )
            }
            if (onClick != null) {
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = "→",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.accent,
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$completedCount / $totalCount 完成",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkMuted,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$percent%",
                style = MentorTextStyles.folio,
                color = colors.ink,
            )
        }
        Spacer(Modifier.height(7.dp))
        EditorialProgressBar(progress = progress)
        if (streakLabel != null) {
            Spacer(Modifier.height(spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(color = colors.accent, size = 5.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = streakLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

@Composable
fun TodoActions(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    editTestTag: String? = null,
    deleteTestTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val editModifier = Modifier
            .heightIn(min = 44.dp)
            .clip(MentorShapes.sm)
            .clickable(role = Role.Button, onClick = onEdit)
            .then(if (editTestTag != null) Modifier.testTag(editTestTag) else Modifier)
            .padding(horizontal = spacing.sm)
        Box(modifier = editModifier, contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.action_edit),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkMuted,
            )
        }
        Spacer(Modifier.width(spacing.xs))
        val deleteModifier = Modifier
            .heightIn(min = 44.dp)
            .clip(MentorShapes.sm)
            .clickable(role = Role.Button, onClick = onDelete)
            .then(if (deleteTestTag != null) Modifier.testTag(deleteTestTag) else Modifier)
            .padding(horizontal = spacing.sm)
        Box(modifier = deleteModifier, contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.action_delete),
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent,
            )
        }
    }
}
