package io.github.surang.mentorloop.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayCopy

@Composable
fun SupervisionPlanCard(
    plan: SupervisionPlan,
    modifier: Modifier = Modifier,
    editEnabled: Boolean = true,
    onEditCheckin: (index: Int, checkin: SupervisionCheckin) -> Unit = { _, _ -> },
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val largeText = LocalDensity.current.fontScale > 1.3f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MentorShapes.md)
            .background(colors.surface)
            .border(MentorSpacing.hairline, colors.hairline, MentorShapes.md)
            .padding(horizontal = spacing.lg, vertical = spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                MentorMark(size = 20.dp)
            }
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.today_mentor_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.today_plan_rhythm, plan.checkins.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkMuted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(plan.source.labelRes()),
                    style = MentorTextStyles.eyebrow,
                    color = colors.inkFaint,
                )
                if (largeText) {
                    Spacer(Modifier.height(6.dp))
                    PlanStatusIndicator(status = plan.status)
                }
            }
            if (!largeText) {
                Spacer(Modifier.width(spacing.sm))
                PlanStatusIndicator(status = plan.status)
            }
        }
        Spacer(Modifier.height(spacing.md))
        Hairline()
        plan.checkins.forEachIndexed { index, checkin ->
            CheckinRow(
                checkin = checkin,
                index = index,
                editEnabled = editEnabled,
                stacked = largeText,
                onEdit = { onEditCheckin(index, checkin) },
            )
            if (index < plan.checkins.lastIndex) {
                Hairline()
            }
        }
    }
}

@Composable
private fun PlanStatusIndicator(
    status: PlanStatus,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (status == PlanStatus.Active) colors.accent else colors.inkFaint),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(status.labelRes()),
            style = MentorTextStyles.eyebrow,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun CheckinRow(
    checkin: SupervisionCheckin,
    index: Int,
    editEnabled: Boolean,
    stacked: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MentorTheme.spacing
    val timeText = checkin.scheduledTime?.let { TodayCopy.formatTime(it) }
        ?: if (
            checkin.status == CheckinStatus.Skipped ||
            checkin.status == CheckinStatus.Cancelled
        ) {
            stringResource(R.string.today_plan_no_scheduled_time)
        } else {
            stringResource(R.string.today_plan_unscheduled)
        }
    val windowText = TodayCopy.formatWindow(checkin.windowStart, checkin.windowEnd)
    if (stacked) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag(MentorLoopTestTags.todayPlanCheckinTag(index))
                .padding(vertical = spacing.lg),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                CheckinTimeText(checkin = checkin, timeText = timeText)
                Spacer(Modifier.width(spacing.md))
                Text(
                    text = windowText,
                    style = MentorTextStyles.window,
                    color = MentorTheme.colors.inkFaint,
                )
            }
            Spacer(Modifier.height(spacing.sm))
            CheckinContent(
                checkin = checkin,
                index = index,
                editEnabled = editEnabled,
                onEdit = onEdit,
            )
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .testTag(MentorLoopTestTags.todayPlanCheckinTag(index))
                .padding(vertical = spacing.lg),
        ) {
            Column(modifier = Modifier.width(84.dp)) {
                CheckinTimeText(checkin = checkin, timeText = timeText)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = windowText,
                    style = MentorTextStyles.window,
                    color = MentorTheme.colors.inkFaint,
                )
            }
            Spacer(Modifier.width(spacing.md))
            CheckinContent(
                checkin = checkin,
                index = index,
                editEnabled = editEnabled,
                onEdit = onEdit,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CheckinTimeText(
    checkin: SupervisionCheckin,
    timeText: String,
) {
    val colors = MentorTheme.colors
    val isPlanned = checkin.status == CheckinStatus.Planned || checkin.status == CheckinStatus.Scheduled
    Text(
        text = timeText,
        style = MentorTextStyles.time,
        color = if (isPlanned) colors.accent else colors.ink,
    )
}

@Composable
private fun CheckinContent(
    checkin: SupervisionCheckin,
    index: Int,
    editEnabled: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val isPlanned = checkin.status == CheckinStatus.Planned || checkin.status == CheckinStatus.Scheduled
    val statusColor = when (checkin.status) {
        CheckinStatus.Planned, CheckinStatus.Scheduled -> colors.accent
        CheckinStatus.Sent -> colors.ink
        CheckinStatus.Skipped, CheckinStatus.Cancelled -> colors.inkFaint
        CheckinStatus.Delayed -> colors.inkMuted
    }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(checkin.intent.labelRes()),
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(checkin.status.labelRes()),
                style = MentorTextStyles.eyebrow,
                color = if (isPlanned) colors.accent else colors.inkFaint,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = checkin.draft,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checkin.status == CheckinStatus.Skipped) colors.inkFaint else colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MentorShapes.sm)
                    .testTag(MentorLoopTestTags.todayPlanEditTag(index))
                    .clickable(enabled = editEnabled, role = Role.Button, onClick = onEdit)
                    .padding(horizontal = spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.today_plan_edit),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (editEnabled) colors.inkMuted else colors.inkFaint,
                )
            }
        }
    }
}

@StringRes
internal fun CheckinIntent.labelRes(): Int = when (this) {
    CheckinIntent.Plan -> R.string.checkin_intent_plan
    CheckinIntent.Progress -> R.string.checkin_intent_progress
    CheckinIntent.Review -> R.string.checkin_intent_review
    CheckinIntent.FollowUp -> R.string.checkin_intent_followup
}

@StringRes
internal fun CheckinStatus.labelRes(): Int = when (this) {
    CheckinStatus.Planned -> R.string.checkin_status_planned
    CheckinStatus.Scheduled -> R.string.checkin_status_scheduled
    CheckinStatus.Sent -> R.string.checkin_status_sent
    CheckinStatus.Skipped -> R.string.checkin_status_skipped
    CheckinStatus.Delayed -> R.string.checkin_status_delayed
    CheckinStatus.Cancelled -> R.string.checkin_status_cancelled
}

@StringRes
internal fun PlanSource.labelRes(): Int = when (this) {
    PlanSource.Ai -> R.string.plan_source_ai
    PlanSource.Fallback -> R.string.plan_source_fallback
}

@StringRes
internal fun PlanStatus.labelRes(): Int = when (this) {
    PlanStatus.Active -> R.string.plan_status_active
    PlanStatus.Superseded -> R.string.plan_status_superseded
    PlanStatus.Cancelled -> R.string.plan_status_cancelled
}
