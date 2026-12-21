package io.github.surang.mentorloop.ui.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.components.labelRes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckinEditorDialog(
    checkin: SupervisionCheckin,
    onDismiss: () -> Unit,
    onSave: (windowStart: LocalTime, windowEnd: LocalTime, intent: CheckinIntent) -> List<PlanValidationError>,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    var startText by remember(checkin.id) {
        mutableStateOf(TodayCopy.formatTime(checkin.windowStart))
    }
    var endText by remember(checkin.id) {
        mutableStateOf(TodayCopy.formatTime(checkin.windowEnd))
    }
    var intent by remember(checkin.id) { mutableStateOf(checkin.intent) }
    var error by remember(checkin.id) { mutableStateOf<PlanValidationError?>(null) }

    EditorialDialogSurface(onDismiss = onDismiss, modifier = Modifier.testTag(MentorLoopTestTags.PLAN_EDIT_DIALOG)) {
        Text(
            text = stringResource(R.string.plan_editor_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.plan_editor_heading),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = checkin.draft,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.lg))
        EditorialTextField(
            value = startText,
            onValueChange = {
                startText = it
                error = null
            },
            label = stringResource(R.string.plan_editor_start_label),
            placeholder = stringResource(R.string.plan_editor_start_placeholder),
            testTag = MentorLoopTestTags.PLAN_EDIT_START,
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = endText,
            onValueChange = {
                endText = it
                error = null
            },
            label = stringResource(R.string.plan_editor_end_label),
            placeholder = stringResource(R.string.plan_editor_end_placeholder),
            testTag = MentorLoopTestTags.PLAN_EDIT_END,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.plan_editor_intent_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            CheckinIntent.entries.forEach { option ->
                EditorialChip(
                    text = stringResource(option.labelRes()),
                    selected = option == intent,
                    onClick = {
                        intent = option
                        error = null
                    },
                    testTag = MentorLoopTestTags.planEditIntentTag(option),
                )
            }
        }
        error?.let { current ->
            Spacer(Modifier.height(spacing.md))
            Text(
                text = stringResource(current.messageRes()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.testTag(MentorLoopTestTags.PLAN_EDIT_ERROR),
            )
        }
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = stringResource(R.string.plan_editor_save),
            onClick = {
                val start = TodayCopy.parseTime(startText)
                val end = TodayCopy.parseTime(endText)
                if (start == null || end == null) {
                    error = PlanValidationError.InvalidTimeFormat
                    return@EditorialButton
                }
                val errors = onSave(start, end, intent)
                if (errors.isEmpty()) {
                    onDismiss()
                } else {
                    error = errors.first()
                }
            },
            style = EditorialButtonStyle.Primary,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.PLAN_EDIT_SAVE,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
            style = EditorialButtonStyle.Quiet,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@StringRes
internal fun PlanValidationError.messageRes(): Int = when (this) {
    PlanValidationError.InvalidTimeFormat -> R.string.plan_validation_invalid_time
    PlanValidationError.InvalidCount -> R.string.plan_validation_invalid_count
    PlanValidationError.InvalidWindow -> R.string.plan_validation_invalid_window
    PlanValidationError.WindowTooShort -> R.string.plan_validation_too_short
    PlanValidationError.OverlappingWindows -> R.string.plan_validation_overlap
    PlanValidationError.QuietHours -> R.string.plan_validation_quiet_hours
    PlanValidationError.OutsideAllowedWindow -> R.string.plan_validation_outside_allowed
    PlanValidationError.ScheduledTimeOutsideWindow -> R.string.plan_validation_scheduled_outside
    PlanValidationError.BlankDraft -> R.string.plan_validation_blank_draft
    PlanValidationError.CheckinNotFound -> R.string.plan_validation_not_found
}
