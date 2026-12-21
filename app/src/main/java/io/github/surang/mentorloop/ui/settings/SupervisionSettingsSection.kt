package io.github.surang.mentorloop.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.ScheduleValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionScheduleValidator
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SupervisionSettingsContent(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val scope = rememberCoroutineScope()
    val schedule by container.supervisionScheduleStore.schedule.collectAsState(
        initial = SupervisionSchedule(),
    )
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var pauseActionFailed by remember { mutableStateOf(false) }
    val windowsSummary = remember(schedule) {
        schedule.activeWindows().joinToString(" / ") { window ->
            TodayCopy.formatWindow(window.start, window.end)
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        ListRow(
            title = stringResource(R.string.settings_supervision_rhythm),
            subtitle = stringResource(R.string.supervision_summary_count, schedule.checkinsPerDay) +
                " · " + windowsSummary,
            showChevron = false,
        )
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_quiet_hours),
            subtitle = stringResource(
                R.string.supervision_summary_quiet,
                TodayCopy.formatTime(schedule.quietHours.start),
                TodayCopy.formatTime(schedule.quietHours.end),
            ),
            showChevron = false,
        )
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_supervision_status),
            subtitle = stringResource(
                if (schedule.paused) {
                    R.string.settings_supervision_paused
                } else {
                    R.string.settings_supervision_active
                },
            ),
            trailing = stringResource(
                if (schedule.paused) {
                    R.string.settings_supervision_resume
                } else {
                    R.string.settings_supervision_pause
                },
            ),
            showChevron = false,
            onClick = {
                pauseActionFailed = false
                scope.launch {
                    try {
                        container.supervisionEngine.setPaused(!schedule.paused)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        pauseActionFailed = true
                    }
                }
            },
            testTag = MentorLoopTestTags.SETTINGS_SUPERVISION_TOGGLE,
        )
        if (pauseActionFailed) {
            Hairline()
            Text(
                text = stringResource(R.string.supervision_validation_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.sm),
            )
        }
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_supervision_edit),
            subtitle = stringResource(R.string.settings_supervision_edit_subtitle),
            trailing = stringResource(
                if (editorOpen) {
                    R.string.supervision_editor_collapse
                } else {
                    R.string.settings_view_action
                },
            ),
            onClick = { editorOpen = !editorOpen },
            showChevron = false,
            testTag = MentorLoopTestTags.SETTINGS_SUPERVISION_EDIT,
        )
        if (editorOpen) {
            Hairline()
            SupervisionScheduleEditor(
                schedule = schedule,
                onCancel = { editorOpen = false },
                onSave = { candidate ->
                    val errors = SupervisionScheduleValidator.validate(candidate)
                    if (errors.isNotEmpty()) {
                        SaveOutcome.Invalid(errors)
                    } else {
                        val outcome = try {
                            val result = container.supervisionEngine.updateSchedule(candidate)
                            if (result.isEmpty()) {
                                SaveOutcome.Saved
                            } else {
                                SaveOutcome.Invalid(result)
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            SaveOutcome.Failed
                        }
                        outcome
                    }
                },
                onSaved = { editorOpen = false },
            )
        }
    }
}

private sealed interface SaveOutcome {
    data object Saved : SaveOutcome
    data class Invalid(val errors: List<ScheduleValidationError>) : SaveOutcome
    data object Failed : SaveOutcome
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupervisionScheduleEditor(
    schedule: SupervisionSchedule,
    onCancel: () -> Unit,
    onSave: suspend (SupervisionSchedule) -> SaveOutcome,
    onSaved: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val scope = rememberCoroutineScope()
    var count by remember(schedule) { mutableIntStateOf(schedule.checkinsPerDay) }
    var middayEnabled by remember(schedule) { mutableStateOf(schedule.middayEnabled) }
    var morningStart by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.morningWindow.start))
    }
    var morningEnd by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.morningWindow.end))
    }
    var middayStart by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.middayWindow.start))
    }
    var middayEnd by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.middayWindow.end))
    }
    var eveningStart by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.eveningWindow.start))
    }
    var eveningEnd by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.eveningWindow.end))
    }
    var quietStart by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.quietHours.start))
    }
    var quietEnd by remember(schedule) {
        mutableStateOf(TodayCopy.formatTime(schedule.quietHours.end))
    }
    var validationError by remember { mutableStateOf<ScheduleValidationError?>(null) }
    var saveFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.lg),
    ) {
        Text(
            text = stringResource(R.string.supervision_editor_count_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            listOf(1, 2, 3).forEach { option ->
                EditorialChip(
                    text = stringResource(R.string.supervision_summary_count, option),
                    selected = count == option,
                    onClick = {
                        count = option
                        validationError = null
                        saveFailed = false
                    },
                    testTag = MentorLoopTestTags.supervisionCountTag(option),
                )
            }
            EditorialChip(
                text = stringResource(R.string.supervision_editor_midday_enable),
                selected = middayEnabled,
                onClick = {
                    middayEnabled = !middayEnabled
                    validationError = null
                    saveFailed = false
                },
                testTag = MentorLoopTestTags.SETTINGS_SUPERVISION_MIDDAY_TOGGLE,
            )
        }
        Spacer(Modifier.height(spacing.md))
        WindowFields(
            label = stringResource(R.string.supervision_editor_morning_label),
            start = morningStart,
            end = morningEnd,
            startTag = MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_START,
            endTag = MentorLoopTestTags.SETTINGS_SUPERVISION_MORNING_END,
            onStartChange = { morningStart = it; validationError = null; saveFailed = false },
            onEndChange = { morningEnd = it; validationError = null; saveFailed = false },
        )
        Spacer(Modifier.height(spacing.md))
        WindowFields(
            label = stringResource(R.string.supervision_editor_midday_label),
            start = middayStart,
            end = middayEnd,
            startTag = MentorLoopTestTags.SETTINGS_SUPERVISION_MIDDAY_START,
            endTag = MentorLoopTestTags.SETTINGS_SUPERVISION_MIDDAY_END,
            onStartChange = { middayStart = it; validationError = null; saveFailed = false },
            onEndChange = { middayEnd = it; validationError = null; saveFailed = false },
        )
        Spacer(Modifier.height(spacing.md))
        WindowFields(
            label = stringResource(R.string.supervision_editor_evening_label),
            start = eveningStart,
            end = eveningEnd,
            startTag = MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_START,
            endTag = MentorLoopTestTags.SETTINGS_SUPERVISION_EVENING_END,
            onStartChange = { eveningStart = it; validationError = null; saveFailed = false },
            onEndChange = { eveningEnd = it; validationError = null; saveFailed = false },
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.supervision_editor_quiet_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(6.dp))
        StartEndFields(
            start = quietStart,
            end = quietEnd,
            startTag = MentorLoopTestTags.SETTINGS_SUPERVISION_QUIET_START,
            endTag = MentorLoopTestTags.SETTINGS_SUPERVISION_QUIET_END,
            onStartChange = { quietStart = it; validationError = null; saveFailed = false },
            onEndChange = { quietEnd = it; validationError = null; saveFailed = false },
            startPlaceholder = "23:00",
            endPlaceholder = "07:30",
        )
        validationError?.let { error ->
            Spacer(Modifier.height(spacing.md))
            Text(
                text = stringResource(error.messageRes()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_SUPERVISION_ERROR),
            )
        }
        if (saveFailed) {
            Spacer(Modifier.height(spacing.md))
            Text(
                text = stringResource(R.string.supervision_validation_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_SUPERVISION_ERROR),
            )
        }
        Spacer(Modifier.height(spacing.lg))
        EditorialButton(
            text = stringResource(R.string.supervision_editor_save),
            enabled = !saving,
            onClick = {
                val parsedMorningStart = TodayCopy.parseTime(morningStart)
                val parsedMorningEnd = TodayCopy.parseTime(morningEnd)
                val parsedMiddayStart = TodayCopy.parseTime(middayStart)
                val parsedMiddayEnd = TodayCopy.parseTime(middayEnd)
                val parsedEveningStart = TodayCopy.parseTime(eveningStart)
                val parsedEveningEnd = TodayCopy.parseTime(eveningEnd)
                val parsedQuietStart = TodayCopy.parseTime(quietStart)
                val parsedQuietEnd = TodayCopy.parseTime(quietEnd)
                if (
                    parsedMorningStart == null || parsedMorningEnd == null ||
                    parsedMiddayStart == null || parsedMiddayEnd == null ||
                    parsedEveningStart == null || parsedEveningEnd == null ||
                    parsedQuietStart == null || parsedQuietEnd == null
                ) {
                    validationError = ScheduleValidationError.InvalidTimeFormat
                    return@EditorialButton
                }
                val candidate = schedule.copy(
                    checkinsPerDay = count,
                    morningWindow = CheckinWindow(parsedMorningStart, parsedMorningEnd),
                    middayWindow = CheckinWindow(parsedMiddayStart, parsedMiddayEnd),
                    eveningWindow = CheckinWindow(parsedEveningStart, parsedEveningEnd),
                    middayEnabled = middayEnabled,
                    quietHours = QuietHours(parsedQuietStart, parsedQuietEnd),
                )
                saving = true
                saveFailed = false
                scope.launch {
                    try {
                        when (val outcome = onSave(candidate)) {
                            SaveOutcome.Saved -> {
                                validationError = null
                                onSaved()
                            }

                            is SaveOutcome.Invalid -> validationError = outcome.errors.firstOrNull()
                            SaveOutcome.Failed -> saveFailed = true
                        }
                    } finally {
                        saving = false
                    }
                }
            },
            style = EditorialButtonStyle.Primary,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.SETTINGS_SUPERVISION_SAVE,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.supervision_editor_collapse),
            onClick = onCancel,
            style = EditorialButtonStyle.Quiet,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WindowFields(
    label: String,
    start: String,
    end: String,
    startTag: String,
    endTag: String,
    onStartChange: (String) -> Unit,
    onEndChange: (String) -> Unit,
) {
    val colors = MentorTheme.colors
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = colors.inkMuted,
    )
    Spacer(Modifier.height(6.dp))
    StartEndFields(
        start = start,
        end = end,
        startTag = startTag,
        endTag = endTag,
        onStartChange = onStartChange,
        onEndChange = onEndChange,
    )
}

@Composable
private fun StartEndFields(
    start: String,
    end: String,
    startTag: String,
    endTag: String,
    onStartChange: (String) -> Unit,
    onEndChange: (String) -> Unit,
    startPlaceholder: String = "07:30",
    endPlaceholder: String = "09:30",
) {
    val spacing = MentorTheme.spacing
    val largeText = LocalDensity.current.fontScale > 1.3f
    if (largeText) {
        Column(modifier = Modifier.fillMaxWidth()) {
            EditorialTextField(
                value = start,
                onValueChange = onStartChange,
                label = stringResource(R.string.supervision_editor_start_label),
                placeholder = startPlaceholder,
                modifier = Modifier.fillMaxWidth(),
                testTag = startTag,
            )
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = end,
                onValueChange = onEndChange,
                label = stringResource(R.string.supervision_editor_end_label),
                placeholder = endPlaceholder,
                modifier = Modifier.fillMaxWidth(),
                testTag = endTag,
            )
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            EditorialTextField(
                value = start,
                onValueChange = onStartChange,
                label = stringResource(R.string.supervision_editor_start_label),
                placeholder = startPlaceholder,
                modifier = Modifier.weight(1f),
                testTag = startTag,
            )
            EditorialTextField(
                value = end,
                onValueChange = onEndChange,
                label = stringResource(R.string.supervision_editor_end_label),
                placeholder = endPlaceholder,
                modifier = Modifier.weight(1f),
                testTag = endTag,
            )
        }
    }
}

@StringRes
internal fun ScheduleValidationError.messageRes(): Int = when (this) {
    ScheduleValidationError.InvalidTimeFormat -> R.string.supervision_validation_invalid_time
    ScheduleValidationError.InvalidCount -> R.string.supervision_validation_invalid_count
    ScheduleValidationError.InvalidWindow -> R.string.supervision_validation_invalid_window
    ScheduleValidationError.WindowTooShort -> R.string.supervision_validation_too_short
    ScheduleValidationError.OverlappingWindows -> R.string.supervision_validation_overlap
    ScheduleValidationError.QuietHours -> R.string.supervision_validation_quiet_hours
    ScheduleValidationError.OutsideLocalDay -> R.string.supervision_validation_outside_day
}
