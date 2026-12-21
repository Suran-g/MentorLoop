package io.github.surang.mentorloop.ui.goals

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import io.github.surang.mentorloop.ui.today.TodayCopy
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class GoalEditorDraft(
    val title: String,
    val description: String,
    val category: String,
    val deadline: LocalDate,
    val priority: GoalPriority,
    val status: GoalStatus = GoalStatus.Active,
    val template: GoalTemplateKind? = null,
    val subjects: List<String> = emptyList(),
    val dailyStudyMinutes: Int? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalEditorDialog(
    heading: String,
    confirmLabel: String,
    initialDraft: GoalEditorDraft,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (GoalEditorDraft) -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    var title by remember(initialDraft) { mutableStateOf(initialDraft.title) }
    var description by remember(initialDraft) { mutableStateOf(initialDraft.description) }
    var category by remember(initialDraft) { mutableStateOf(initialDraft.category) }
    var deadlineText by remember(initialDraft) { mutableStateOf(initialDraft.deadline.toString()) }
    var priority by remember(initialDraft) { mutableStateOf(initialDraft.priority) }
    var status by remember(initialDraft) { mutableStateOf(initialDraft.status) }
    var subjectsText by remember(initialDraft) {
        mutableStateOf(initialDraft.subjects.joinToString("、"))
    }
    var minutesText by remember(initialDraft) {
        mutableStateOf(initialDraft.dailyStudyMinutes?.toString().orEmpty())
    }
    val parsedDeadline = remember(deadlineText) {
        runCatching { LocalDate.parse(deadlineText.trim()) }.getOrNull()
    }
    val isTemplate = initialDraft.template != null
    val isExam = initialDraft.template == GoalTemplateKind.ExamPrep
    val parsedSubjects = remember(subjectsText) {
        subjectsText.split(Regex("[、,，;；\\n]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    val parsedMinutes = minutesText.trim().toIntOrNull()?.takeIf { it > 0 }
    val subjectsValid = !isExam || parsedSubjects.isNotEmpty()
    val minutesValid = !isTemplate || parsedMinutes != null

    val deadlineHelper = when {
        parsedDeadline != null -> "${GoalCopy.formatDeadline(parsedDeadline)} · " +
            GoalCopy.remainingDaysLabel(parsedDeadline, today)
        deadlineText.isBlank() -> stringResource(R.string.goal_editor_deadline_hint)
        else -> stringResource(R.string.goal_editor_deadline_invalid)
    }
    val canSave = title.isNotBlank() && parsedDeadline != null &&
        subjectsValid && minutesValid

    EditorialDialogSurface(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.goal_editor_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = heading,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.lg))
        EditorialTextField(
            value = title,
            onValueChange = { title = it },
            label = stringResource(R.string.goal_editor_title_label),
            placeholder = stringResource(R.string.goal_editor_title_placeholder),
            testTag = "goal-editor-title",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = description,
            onValueChange = { description = it },
            label = stringResource(R.string.goal_editor_description_label),
            placeholder = stringResource(R.string.goal_editor_description_placeholder),
            singleLine = false,
            testTag = "goal-editor-description",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = category,
            onValueChange = { category = it },
            label = stringResource(R.string.goal_editor_category_label),
            placeholder = stringResource(R.string.goal_editor_category_placeholder),
            testTag = "goal-editor-category",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = deadlineText,
            onValueChange = { deadlineText = it },
            label = stringResource(R.string.goal_editor_deadline_label),
            placeholder = "YYYY-MM-DD",
            helper = deadlineHelper,
            testTag = "goal-editor-deadline",
        )
        if (isExam) {
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = subjectsText,
                onValueChange = { subjectsText = it },
                label = stringResource(R.string.goal_editor_subjects_label),
                placeholder = stringResource(R.string.goal_editor_subjects_placeholder),
                helper = if (parsedSubjects.isEmpty()) {
                    stringResource(R.string.goal_editor_subjects_invalid)
                } else {
                    stringResource(R.string.goal_editor_subjects_helper, parsedSubjects.size)
                },
                testTag = "goal-editor-subjects",
            )
        }
        if (isTemplate) {
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = minutesText,
                onValueChange = { minutesText = it },
                label = stringResource(R.string.goal_editor_minutes_label),
                placeholder = "45",
                helper = if (parsedMinutes == null) {
                    stringResource(R.string.goal_editor_minutes_invalid)
                } else {
                    stringResource(R.string.goal_editor_minutes_helper)
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                testTag = "goal-editor-minutes",
            )
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.goal_editor_priority_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            GoalPriority.entries.forEach { option ->
                EditorialChip(
                    text = GoalCopy.priorityLabel(option),
                    selected = option == priority,
                    onClick = { priority = option },
                    testTag = "goal-editor-priority-${option.name.lowercase()}",
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.goal_editor_status_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            GoalStatus.entries.forEach { option ->
                EditorialChip(
                    text = GoalCopy.statusLabel(option),
                    selected = option == status,
                    onClick = { status = option },
                    testTag = "goal-editor-status-${option.name.lowercase()}",
                )
            }
        }
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = confirmLabel,
            onClick = {
                val deadline = parsedDeadline ?: return@EditorialButton
                onSave(
                    GoalEditorDraft(
                        title = title.trim(),
                        description = description.trim(),
                        category = category.trim().ifBlank { "学习" },
                        deadline = deadline,
                        priority = priority,
                        status = status,
                        template = initialDraft.template,
                        subjects = if (isExam) parsedSubjects else emptyList(),
                        dailyStudyMinutes = if (isTemplate) {
                            parsedMinutes
                        } else {
                            initialDraft.dailyStudyMinutes
                        },
                    ),
                )
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth(),
            testTag = "goal-editor-save",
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

data class TodoEditorDraft(
    val goalId: Long? = null,
    val title: String,
    val notes: String = "",
    val dueAt: LocalDateTime? = null,
    val recurrence: RecurrenceRule = RecurrenceRule(),
    val estimatedMinutes: Int? = null,
)

private val DUE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

fun Todo.toEditorDraft(): TodoEditorDraft = TodoEditorDraft(
    goalId = goalId,
    title = title,
    notes = notes,
    dueAt = dueAt,
    recurrence = recurrence,
    estimatedMinutes = estimatedMinutes,
)

fun newTodoDraft(today: LocalDate, goalId: Long?): TodoEditorDraft = TodoEditorDraft(
    goalId = goalId,
    title = "",
    notes = "",
    dueAt = today.atTime(20, 0),
    recurrence = RecurrenceRule(),
    estimatedMinutes = 20,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoEditorDialog(
    heading: String,
    confirmLabel: String,
    initialDraft: TodoEditorDraft,
    goals: List<Goal>,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (TodoEditorDraft) -> Unit,
    allowGoalChoice: Boolean = false,
    lockedGoalTitle: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    var title by remember(initialDraft) { mutableStateOf(initialDraft.title) }
    var notes by remember(initialDraft) { mutableStateOf(initialDraft.notes) }
    var goalId by remember(initialDraft) { mutableStateOf(initialDraft.goalId) }
    var dueText by remember(initialDraft) {
        mutableStateOf(initialDraft.dueAt?.format(DUE_FORMATTER).orEmpty())
    }
    var recurrenceType by remember(initialDraft) {
        mutableStateOf(initialDraft.recurrence.type)
    }
    var customDaysText by remember(initialDraft) {
        mutableStateOf(initialDraft.recurrence.customIntervalDays.coerceAtLeast(1).toString())
    }
    var minutesText by remember(initialDraft) {
        mutableStateOf(initialDraft.estimatedMinutes?.toString().orEmpty())
    }

    val parsedDue = dueText.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { LocalDateTime.parse(it, DUE_FORMATTER) }.getOrNull()
    }
    val dueValid = dueText.isBlank() || parsedDue != null
    val parsedMinutes = minutesText.trim().takeIf { it.isNotEmpty() }
        ?.toIntOrNull()?.takeIf { it > 0 }
    val minutesValid = minutesText.isBlank() || parsedMinutes != null
    val parsedCustomDays = customDaysText.trim().toIntOrNull()?.takeIf { it > 0 }
    val customDaysValid = recurrenceType != RecurrenceType.Custom || parsedCustomDays != null
    val canSave = title.isNotBlank() && dueValid && minutesValid && customDaysValid

    val dueHelper = when {
        dueText.isBlank() -> stringResource(R.string.todo_editor_due_none)
        parsedDue != null -> {
            val time = TodayCopy.formatTime(parsedDue.toLocalTime())
            "${GoalCopy.formatDeadline(parsedDue.toLocalDate())} $time"
        }
        else -> stringResource(R.string.todo_editor_due_invalid)
    }

    EditorialDialogSurface(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.todo_editor_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = heading,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.lg))
        EditorialTextField(
            value = title,
            onValueChange = { title = it },
            label = stringResource(R.string.todo_add_title_label),
            placeholder = stringResource(R.string.todo_add_title_placeholder),
            testTag = "todo-editor-title",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = notes,
            onValueChange = { notes = it },
            label = stringResource(R.string.todo_editor_notes_label),
            placeholder = stringResource(R.string.todo_editor_notes_placeholder),
            singleLine = false,
            testTag = "todo-editor-notes",
        )
        if (allowGoalChoice) {
            Spacer(Modifier.height(spacing.md))
            Text(
                text = stringResource(R.string.todo_editor_goal_label),
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkMuted,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                EditorialChip(
                    text = stringResource(R.string.todo_editor_goal_none),
                    selected = goalId == null,
                    onClick = { goalId = null },
                    testTag = "todo-editor-goal-none",
                )
                goals.forEach { goal ->
                    EditorialChip(
                        text = goal.title,
                        selected = goalId == goal.id,
                        onClick = { goalId = goal.id },
                        testTag = "todo-editor-goal-${goal.id}",
                    )
                }
            }
        } else if (lockedGoalTitle != null) {
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = stringResource(R.string.todo_editor_goal_locked, lockedGoalTitle),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkMuted,
            )
        }
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = dueText,
            onValueChange = { dueText = it },
            label = stringResource(R.string.todo_editor_due_label),
            placeholder = "2026-12-20 20:00",
            helper = dueHelper,
            testTag = "todo-editor-due",
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.todo_editor_recurrence_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            RecurrenceType.entries.forEach { option ->
                val label = when (option) {
                    RecurrenceType.None -> stringResource(R.string.todo_recurrence_none)
                    RecurrenceType.Daily -> stringResource(R.string.todo_recurrence_daily)
                    RecurrenceType.Weekly -> stringResource(R.string.todo_recurrence_weekly)
                    RecurrenceType.Custom -> stringResource(R.string.todo_recurrence_custom)
                }
                EditorialChip(
                    text = label,
                    selected = recurrenceType == option,
                    onClick = { recurrenceType = option },
                    testTag = "todo-editor-recurrence-${option.name.lowercase()}",
                )
            }
        }
        if (recurrenceType == RecurrenceType.Custom) {
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = customDaysText,
                onValueChange = { customDaysText = it },
                label = stringResource(R.string.todo_editor_custom_days_label),
                placeholder = "3",
                helper = if (parsedCustomDays == null) {
                    stringResource(R.string.todo_editor_custom_days_invalid)
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                testTag = "todo-editor-custom-days",
            )
        }
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = minutesText,
            onValueChange = { minutesText = it },
            label = stringResource(R.string.todo_editor_minutes_label),
            placeholder = "25",
            helper = if (minutesText.isNotBlank() && parsedMinutes == null) {
                stringResource(R.string.todo_editor_minutes_invalid)
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            testTag = "todo-editor-minutes",
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = confirmLabel,
            onClick = {
                if (!canSave) return@EditorialButton
                onSave(
                    TodoEditorDraft(
                        goalId = if (allowGoalChoice || lockedGoalTitle != null) goalId else initialDraft.goalId,
                        title = title.trim(),
                        notes = notes.trim(),
                        dueAt = if (dueText.isBlank()) null else parsedDue,
                        recurrence = RecurrenceRule(
                            type = recurrenceType,
                            customIntervalDays = when (recurrenceType) {
                                RecurrenceType.Custom -> parsedCustomDays ?: 1
                                else -> initialDraft.recurrence.customIntervalDays.coerceAtLeast(1)
                            },
                        ),
                        estimatedMinutes = parsedMinutes,
                    ),
                )
            },
            enabled = canSave,
            modifier = Modifier.fillMaxWidth(),
            testTag = "todo-editor-save",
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
