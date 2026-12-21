package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

data class ActionChangeRow(
    val label: String,
    val before: String? = null,
    val after: String,
)

enum class ConfirmationStatus {
    Pending,
    Applied,
    Rejected,
    Failed,
}

@Composable
fun ConfirmationCard(
    title: String,
    summary: String,
    changes: List<ActionChangeRow>,
    status: ConfirmationStatus,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    confirmTestTag: String? = null,
    rejectTestTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Column(
        modifier = tagged
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(1.dp, colors.hairline, MentorShapes.md)
            .padding(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(color = colors.accent, size = 6.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(
                    if (status == ConfirmationStatus.Pending) {
                        R.string.confirmation_card_eyebrow
                    } else {
                        R.string.confirmation_card_result_eyebrow
                    },
                ),
                style = MentorTextStyles.eyebrow,
                color = colors.accent,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    when (status) {
                        ConfirmationStatus.Pending -> R.string.confirmation_status_pending
                        ConfirmationStatus.Applied -> R.string.confirmation_status_applied
                        ConfirmationStatus.Rejected -> R.string.confirmation_status_rejected
                        ConfirmationStatus.Failed -> R.string.confirmation_status_failed
                    },
                ),
                style = MentorTextStyles.eyebrow,
                color = when (status) {
                    ConfirmationStatus.Pending -> colors.inkMuted
                    ConfirmationStatus.Applied -> colors.accent
                    ConfirmationStatus.Rejected,
                    ConfirmationStatus.Failed,
                    -> colors.inkFaint
                },
            )
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        if (summary.isNotBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkMuted,
            )
        }
        if (changes.isNotEmpty()) {
            Spacer(Modifier.height(spacing.md))
            Hairline()
            changes.forEachIndexed { index, change ->
                ChangeRow(change = change)
                if (index < changes.lastIndex) {
                    Hairline()
                }
            }
        }
        Spacer(Modifier.height(spacing.md))
        if (status == ConfirmationStatus.Pending) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                EditorialButton(
                    text = stringResource(R.string.action_reject),
                    onClick = onReject,
                    style = EditorialButtonStyle.Secondary,
                    testTag = rejectTestTag,
                )
                Spacer(Modifier.width(10.dp))
                EditorialButton(
                    text = stringResource(R.string.confirmation_action_accept),
                    onClick = onConfirm,
                    testTag = confirmTestTag,
                )
            }
        } else {
            Text(
                text = stringResource(
                    if (status == ConfirmationStatus.Failed) {
                        R.string.confirmation_failed_footnote
                    } else {
                        R.string.confirmation_recorded_footnote
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkFaint,
            )
        }
    }
}

@Composable
fun PlanUpdateCard(
    title: String,
    summary: String,
    changes: List<ActionChangeRow>,
    modifier: Modifier = Modifier,
    onUndo: (() -> Unit)? = null,
    undone: Boolean = false,
    failed: Boolean = false,
    testTag: String? = null,
    undoTestTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    Column(
        modifier = tagged
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(1.dp, colors.hairline, MentorShapes.md)
            .padding(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(color = colors.accent, size = 6.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(
                    if (failed) {
                        R.string.plan_update_failed_eyebrow
                    } else {
                        R.string.plan_update_eyebrow
                    },
                ),
                style = MentorTextStyles.eyebrow,
                color = colors.accent,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    when {
                        failed -> R.string.plan_update_failed
                        undone -> R.string.plan_update_undone
                        else -> R.string.plan_update_applied
                    },
                ),
                style = MentorTextStyles.eyebrow,
                color = colors.inkFaint,
            )
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        if (summary.isNotBlank()) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkMuted,
            )
        }
        if (changes.isNotEmpty()) {
            Spacer(Modifier.height(spacing.md))
            Hairline()
            changes.forEachIndexed { index, change ->
                ChangeRow(change = change, strikeAfter = undone)
                if (index < changes.lastIndex) {
                    Hairline()
                }
            }
        }
        when {
            failed -> {
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = stringResource(R.string.plan_update_failed_footnote),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkFaint,
                )
            }

            undone -> {
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = stringResource(R.string.plan_update_undone_footnote),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkFaint,
                )
            }

            onUndo != null -> {
                Spacer(Modifier.height(spacing.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    EditorialButton(
                        text = stringResource(R.string.action_undo),
                        onClick = onUndo,
                        style = EditorialButtonStyle.Secondary,
                        testTag = undoTestTag,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(
    change: ActionChangeRow,
    strikeAfter: Boolean = false,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val afterColor = if (strikeAfter) colors.inkFaint else colors.ink
    val afterDecoration = if (strikeAfter) TextDecoration.LineThrough else null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.md),
    ) {
        Text(
            text = change.label,
            style = MentorTextStyles.eyebrow,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(5.dp))
        if (change.before != null) {
            Text(
                text = change.before,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkFaint,
                textDecoration = TextDecoration.LineThrough,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = "→",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.accent,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = change.after,
                    style = MaterialTheme.typography.bodyMedium,
                    color = afterColor,
                    textDecoration = afterDecoration,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Text(
                text = change.after,
                style = MaterialTheme.typography.bodyMedium,
                color = afterColor,
                textDecoration = afterDecoration,
            )
        }
    }
}
