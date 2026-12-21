package io.github.surang.mentorloop.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.TodaySnapshot
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoItem
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialConfirmDialog
import io.github.surang.mentorloop.ui.components.EditorialProgressBar
import io.github.surang.mentorloop.ui.components.EmptyState
import io.github.surang.mentorloop.ui.components.ErrorState
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.LoadingState
import io.github.surang.mentorloop.ui.components.Masthead
import io.github.surang.mentorloop.ui.components.Reveal
import io.github.surang.mentorloop.ui.components.SectionHeader
import io.github.surang.mentorloop.ui.components.SupervisionPlanCard
import io.github.surang.mentorloop.ui.components.TodoActions
import io.github.surang.mentorloop.ui.components.TodoRow
import io.github.surang.mentorloop.ui.goals.TodoEditorDialog
import io.github.surang.mentorloop.ui.goals.TodoEditorDraft
import io.github.surang.mentorloop.ui.goals.newTodoDraft
import io.github.surang.mentorloop.ui.goals.toEditorDraft
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
fun TodayScreen(
    snapshot: TodaySnapshot,
    now: LocalDateTime,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
    goals: List<Goal> = emptyList(),
    allTodos: List<Todo> = emptyList(),
    onToggleTodo: (Long) -> Unit = {},
    onCreateTodo: (TodoEditorDraft) -> Unit = {},
    onUpdateTodo: (Long, TodoEditorDraft) -> Unit = { _, _ -> },
    onDeleteTodo: (Long) -> Unit = {},
    planLoading: Boolean = false,
    planError: Boolean = false,
    planActionError: Boolean = false,
    actionError: Boolean = false,
    onDismissActionError: () -> Unit = {},
    onGeneratePlan: () -> Unit = {},
    onRegeneratePlan: () -> Unit = {},
    onSaveCheckinEdit: (Long, LocalTime, LocalTime, CheckinIntent) -> List<PlanValidationError> =
        { _, _, _, _ -> emptyList() },
    supervisionPaused: Boolean = false,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val today = now.toLocalDate()
    val plan = snapshot.plan
    val sortedTodos = snapshot.todos.sortedWith(
        compareBy<TodoItem> { it.isCompleted }.thenBy { it.dueAt ?: LocalDateTime.MAX },
    )
    val overdueTodos = sortedTodos.filter { it.isOverdue(now) }
    val openTodayTodos = sortedTodos.filter { !it.isCompleted && !it.isOverdue(now) }
    val completedTodos = sortedTodos.filter { it.isCompleted }

    var addingTodo by remember { mutableStateOf(false) }
    var editingTodoId by remember { mutableStateOf<Long?>(null) }
    var deletingTodoId by remember { mutableStateOf<Long?>(null) }
    var editingCheckin by remember { mutableStateOf<SupervisionCheckin?>(null) }

    val editorGoals = goals.filter { it.status != GoalStatus.Archived }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(MentorLoopTestTags.TODAY_SCREEN)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal),
    ) {
        Spacer(Modifier.height(spacing.md))
        Reveal(delayMillis = 0) {
            Masthead(folio = "No. 01")
        }

        Spacer(Modifier.height(spacing.xxxl))
        Reveal(delayMillis = 60) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = today.dayOfMonth.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        color = colors.ink,
                    )
                    Spacer(Modifier.width(spacing.md))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = spacing.sm),
                    ) {
                        Text(
                            text = TodayCopy.chineseMonthYear(today),
                            style = MentorTextStyles.eyebrow,
                            color = colors.inkMuted,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = TodayCopy.chineseWeekday(today),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = "${TodayCopy.greeting(now.hour)}。",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = stringResource(
                        R.string.today_greeting_summary,
                        plan?.checkins?.size ?: 0,
                        snapshot.openCount,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkMuted,
                )
            }
        }

        Spacer(Modifier.height(spacing.xxxl))
        Reveal(delayMillis = 140) {
            Column {
                SectionHeader(
                    title = stringResource(R.string.today_section_plan),
                    latin = stringResource(R.string.today_section_plan_latin),
                )
                if (supervisionPaused) {
                    Spacer(Modifier.height(spacing.md))
                    Text(
                        text = stringResource(R.string.today_supervision_paused),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.accent,
                        modifier = Modifier
                            .testTag(MentorLoopTestTags.TODAY_PAUSED_NOTE)
                            .clip(MentorShapes.sm)
                            .background(colors.accentSoft, MentorShapes.sm)
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                    )
                }
                Spacer(Modifier.height(spacing.lg))
                when {
                    plan != null && plan.checkins.isNotEmpty() -> {
                        SupervisionPlanCard(
                            plan = plan,
                            editEnabled = !planLoading,
                            onEditCheckin = { _, checkin -> editingCheckin = checkin },
                            modifier = Modifier.testTag(MentorLoopTestTags.TODAY_PLAN_CARD),
                        )
                        if (plan.source == PlanSource.Fallback) {
                            Spacer(Modifier.height(spacing.sm))
                            Text(
                                text = stringResource(R.string.today_plan_fallback_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkMuted,
                                modifier = Modifier.testTag(MentorLoopTestTags.TODAY_PLAN_FALLBACK_NOTE),
                            )
                        }
                        if (planError || planActionError) {
                            Spacer(Modifier.height(spacing.sm))
                            Text(
                                text = stringResource(
                                    if (planActionError) {
                                        R.string.today_plan_action_error
                                    } else {
                                        R.string.today_plan_error_body
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.accent,
                                modifier = Modifier.testTag(MentorLoopTestTags.TODAY_PLAN_ACTION_ERROR),
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        EditorialButton(
                            text = stringResource(
                                if (planLoading) {
                                    R.string.today_plan_regenerating
                                } else {
                                    R.string.today_plan_regenerate
                                },
                            ),
                            onClick = onRegeneratePlan,
                            style = EditorialButtonStyle.Secondary,
                            enabled = !planLoading,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = MentorLoopTestTags.TODAY_PLAN_REGENERATE,
                        )
                    }

                    planLoading -> LoadingState(
                        label = stringResource(R.string.today_plan_loading),
                        testTag = MentorLoopTestTags.TODAY_PLAN_LOADING,
                    )

                    planError -> ErrorState(
                        title = stringResource(R.string.today_plan_error_title),
                        body = stringResource(R.string.today_plan_error_body),
                        actionLabel = stringResource(R.string.today_plan_error_retry),
                        onAction = onGeneratePlan,
                        actionTestTag = MentorLoopTestTags.TODAY_PLAN_GENERATE,
                        testTag = MentorLoopTestTags.TODAY_PLAN_ERROR,
                    )

                    else -> EmptyState(
                        title = stringResource(R.string.today_plan_empty_title),
                        body = stringResource(R.string.today_plan_empty_body),
                        actionLabel = stringResource(R.string.today_plan_generate),
                        onAction = onGeneratePlan,
                        actionTestTag = MentorLoopTestTags.TODAY_PLAN_GENERATE,
                        testTag = MentorLoopTestTags.TODAY_PLAN_EMPTY,
                    )
                }
                Spacer(Modifier.height(spacing.xs))
                OpenChatLink(onClick = onOpenChat)
            }
        }

        Spacer(Modifier.height(spacing.sectionGap))
        Reveal(delayMillis = 220) {
            Column(
                modifier = Modifier.testTag(MentorLoopTestTags.TODAY_TODO_LIST),
            ) {
                SectionHeader(
                    title = stringResource(R.string.today_section_todos),
                    latin = stringResource(R.string.today_section_todos_latin),
                    trailing = stringResource(
                        R.string.today_progress_ratio,
                        snapshot.completedCount,
                        snapshot.totalCount,
                    ),
                )
                Spacer(Modifier.height(spacing.md))
                EditorialProgressBar(
                    progress = if (snapshot.totalCount == 0) {
                        0f
                    } else {
                        snapshot.completedCount.toFloat() / snapshot.totalCount
                    },
                )
                Spacer(Modifier.height(spacing.lg))

                if (overdueTodos.isNotEmpty()) {
                    TodoGroup(
                        label = stringResource(R.string.today_overdue),
                        todos = overdueTodos,
                        now = now,
                        labelColor = colors.accent,
                        onToggle = onToggleTodo,
                        onEdit = { editingTodoId = it },
                        onDelete = { deletingTodoId = it },
                    )
                    if (openTodayTodos.isNotEmpty() || completedTodos.isNotEmpty()) {
                        Spacer(Modifier.height(spacing.lg))
                    }
                }
                if (openTodayTodos.isNotEmpty()) {
                    TodoGroup(
                        label = stringResource(R.string.today_due_today),
                        todos = openTodayTodos,
                        now = now,
                        labelColor = colors.inkMuted,
                        onToggle = onToggleTodo,
                        onEdit = { editingTodoId = it },
                        onDelete = { deletingTodoId = it },
                    )
                    if (completedTodos.isNotEmpty()) {
                        Spacer(Modifier.height(spacing.lg))
                    }
                }
                if (completedTodos.isNotEmpty()) {
                    TodoGroup(
                        label = stringResource(R.string.today_completed),
                        todos = completedTodos,
                        now = now,
                        labelColor = colors.inkFaint,
                        onToggle = onToggleTodo,
                        onEdit = { editingTodoId = it },
                        onDelete = { deletingTodoId = it },
                    )
                }
                if (snapshot.todos.isEmpty()) {
                    Spacer(Modifier.height(spacing.sm))
                    EmptyState(
                        title = stringResource(R.string.today_todos_empty),
                        body = stringResource(R.string.today_todos_empty_body),
                        testTag = MentorLoopTestTags.TODAY_TODOS_EMPTY,
                    )
                }
                if (actionError) {
                    Spacer(Modifier.height(spacing.sm))
                    ErrorState(
                        title = stringResource(R.string.goals_operation_error_title),
                        body = stringResource(R.string.goals_operation_error_body),
                        actionLabel = stringResource(R.string.action_got_it),
                        onAction = onDismissActionError,
                        testTag = MentorLoopTestTags.TODAY_TODO_ERROR,
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                EditorialButton(
                    text = stringResource(R.string.today_add_todo),
                    onClick = { addingTodo = true },
                    style = EditorialButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = MentorLoopTestTags.TODAY_ADD_TODO,
                )
            }
        }

        Spacer(Modifier.height(spacing.xxxl))
        Hairline()
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.today_footer),
            style = MentorTextStyles.eyebrow,
            color = colors.inkFaint,
            modifier = Modifier.padding(bottom = spacing.xxxl),
        )
    }

    if (addingTodo) {
        key("today-add-todo") {
            TodoEditorDialog(
                heading = stringResource(R.string.todo_editor_heading_add),
                confirmLabel = stringResource(R.string.todo_add_confirm),
                initialDraft = newTodoDraft(today, null),
                goals = editorGoals,
                today = today,
                allowGoalChoice = true,
                onDismiss = { addingTodo = false },
                onSave = { draft ->
                    onCreateTodo(draft)
                    addingTodo = false
                },
            )
        }
    }

    val editingTodo = allTodos.firstOrNull { it.id == editingTodoId }
    if (editingTodo != null) {
        key("today-edit-todo-${editingTodo.id}") {
            TodoEditorDialog(
                heading = stringResource(R.string.todo_editor_heading_edit),
                confirmLabel = stringResource(R.string.todo_editor_confirm_save),
                initialDraft = editingTodo.toEditorDraft(),
                goals = editorGoals,
                today = today,
                allowGoalChoice = true,
                onDismiss = { editingTodoId = null },
                onSave = { draft ->
                    onUpdateTodo(editingTodo.id, draft)
                    editingTodoId = null
                },
            )
        }
    }

    deletingTodoId?.let { id ->
        val todo = allTodos.firstOrNull { it.id == id } ?: snapshot.todos.firstOrNull { it.id == id }
        if (todo != null) {
            val title = when (todo) {
                is Todo -> todo.title
                is TodoItem -> todo.title
                else -> ""
            }
            EditorialConfirmDialog(
                title = stringResource(R.string.todo_delete_title, title),
                body = stringResource(R.string.todo_delete_body),
                confirmLabel = stringResource(R.string.todo_delete_confirm),
                confirmTestTag = MentorLoopTestTags.TODO_DELETE_CONFIRM,
                onConfirm = {
                    onDeleteTodo(id)
                    deletingTodoId = null
                },
                onDismiss = { deletingTodoId = null },
                destructive = true,
            )
        }
    }

    editingCheckin?.let { checkin ->
        CheckinEditorDialog(
            checkin = checkin,
            onDismiss = { editingCheckin = null },
            onSave = { start, end, intent ->
                onSaveCheckinEdit(checkin.id, start, end, intent)
            },
        )
    }
}

@Composable
private fun OpenChatLink(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MentorShapes.sm)
            .testTag(MentorLoopTestTags.TODAY_OPEN_CHAT)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.today_open_chat),
            style = MaterialTheme.typography.labelLarge,
            color = colors.ink,
        )
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = "→",
            style = MaterialTheme.typography.titleMedium,
            color = colors.accent,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
private fun TodoGroup(
    label: String,
    todos: List<TodoItem>,
    now: LocalDateTime,
    labelColor: Color,
    onToggle: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MentorTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MentorTextStyles.eyebrow,
            color = labelColor,
        )
        Spacer(Modifier.height(spacing.xs))
        todos.forEachIndexed { index, todo ->
            val isOverdue = todo.isOverdue(now)
            TodayTodoRow(
                todo = todo,
                now = now,
                isOverdue = isOverdue,
                onToggle = { onToggle(todo.id) },
            )
            TodoActions(
                onEdit = { onEdit(todo.id) },
                onDelete = { onDelete(todo.id) },
                editTestTag = MentorLoopTestTags.todayTodoEditTag(todo.id),
                deleteTestTag = MentorLoopTestTags.todayTodoDeleteTag(todo.id),
            )
            if (index < todos.lastIndex) {
                Hairline()
            }
        }
    }
}

@Composable
private fun TodayTodoRow(
    todo: TodoItem,
    now: LocalDateTime,
    isOverdue: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val goalLabel = todo.goalTitle ?: stringResource(R.string.today_standalone_todo)
    val minutesLabel = todo.estimatedMinutes?.let {
        stringResource(R.string.today_estimated_minutes, it)
    }
    val meta = listOfNotNull(goalLabel, minutesLabel).joinToString(" · ")
    val dayLabel = when {
        todo.isCompleted -> stringResource(R.string.today_completed)
        isOverdue && todo.dueAt != null -> TodayCopy.dueDayLabel(todo.dueAt, now)
        else -> null
    }
    TodoRow(
        title = todo.title,
        meta = meta,
        completed = todo.isCompleted,
        overdue = isOverdue,
        timeText = todo.dueAt?.let { TodayCopy.formatTime(it.toLocalTime()) },
        dayLabel = dayLabel,
        onClick = onToggle,
        modifier = modifier,
        testTag = MentorLoopTestTags.todayTodoTag(todo.id),
    )
}

private fun TodoItem.isOverdue(now: LocalDateTime): Boolean =
    !isCompleted && dueAt != null && dueAt.isBefore(now)
