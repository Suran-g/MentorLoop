package io.github.surang.mentorloop.ui.goals

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.goalProgress
import io.github.surang.mentorloop.domain.model.goalStreakDays
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialCard
import io.github.surang.mentorloop.ui.components.EditorialConfirmDialog
import io.github.surang.mentorloop.ui.components.EditorialProgressBar
import io.github.surang.mentorloop.ui.components.EditorialTag
import io.github.surang.mentorloop.ui.components.EmptyState
import io.github.surang.mentorloop.ui.components.ErrorState
import io.github.surang.mentorloop.ui.components.GoalRow
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.components.Masthead
import io.github.surang.mentorloop.ui.components.Reveal
import io.github.surang.mentorloop.ui.components.SectionHeader
import io.github.surang.mentorloop.ui.components.TemplateCard
import io.github.surang.mentorloop.ui.components.TodoActions
import io.github.surang.mentorloop.ui.components.TodoRow
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private sealed interface GoalEditorTarget {
    data object Create : GoalEditorTarget
    data class Edit(val goalId: Long) : GoalEditorTarget
    data class Template(val kind: GoalTemplateKind) : GoalEditorTarget
}

private data class GoalEditorSession(
    val target: GoalEditorTarget,
    val heading: String,
    val confirmLabel: String,
    val draft: GoalEditorDraft,
)

private data class TodoEditorSession(
    val existingId: Long?,
    val draft: TodoEditorDraft,
    val lockedGoalTitle: String?,
)

@Composable
fun GoalsScreen(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val controller = remember(container, scope) { GoalTodoController(container, scope) }
    val goals by container.goalStore.goals.collectAsState(initial = emptyList())
    val todos by container.todoStore.todos.collectAsState(initial = emptyList())
    val templates = remember { GoalTemplateCatalog.templates() }
    val today = container.clock.localDate()
    val now = container.clock.localDateTime()
    val zone = container.clock.zone

    var selectedGoalId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorSession by remember { mutableStateOf<GoalEditorSession?>(null) }
    var todoSession by remember { mutableStateOf<TodoEditorSession?>(null) }
    var deleteGoalId by remember { mutableStateOf<Long?>(null) }
    var archiveGoalId by remember { mutableStateOf<Long?>(null) }
    var deleteTodoId by remember { mutableStateOf<Long?>(null) }

    val createHeading = stringResource(R.string.goal_editor_heading_create)
    val editHeading = stringResource(R.string.goal_editor_heading_edit)
    val templateHeading = stringResource(R.string.goal_editor_heading_template)
    val createConfirm = stringResource(R.string.goal_editor_confirm_create)
    val editConfirm = stringResource(R.string.goal_editor_confirm_save)

    val selectedGoal = goals.firstOrNull { it.id == selectedGoalId }
    val operationError = controller.operationError
    BackHandler(enabled = selectedGoal != null) {
        selectedGoalId = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(MentorLoopTestTags.GOALS_SCREEN),
    ) {
        if (selectedGoal != null) {
            val linkedTodos = todos.filter { it.goalId == selectedGoal.id }
            GoalDetail(
                goal = selectedGoal,
                todos = linkedTodos,
                today = today,
                now = now,
                zone = zone,
                onBack = { selectedGoalId = null },
                onEdit = {
                    editorSession = GoalEditorSession(
                        target = GoalEditorTarget.Edit(selectedGoal.id),
                        heading = editHeading,
                        confirmLabel = editConfirm,
                        draft = GoalEditorDraft(
                            title = selectedGoal.title,
                            description = selectedGoal.description,
                            category = selectedGoal.category,
                            deadline = selectedGoal.deadline,
                            priority = selectedGoal.priority,
                            status = selectedGoal.status,
                            template = selectedGoal.template,
                            subjects = selectedGoal.subjects,
                            dailyStudyMinutes = selectedGoal.dailyStudyMinutes,
                        ),
                    )
                },
                onArchive = { archiveGoalId = selectedGoal.id },
                onDelete = { deleteGoalId = selectedGoal.id },
                onToggleTodo = { todoId -> controller.toggleTodo(todoId) },
                onAddTodo = {
                    todoSession = TodoEditorSession(
                        existingId = null,
                        draft = newTodoDraft(today, selectedGoal.id),
                        lockedGoalTitle = selectedGoal.title,
                    )
                },
                onEditTodo = { todo ->
                    todoSession = TodoEditorSession(
                        existingId = todo.id,
                        draft = todo.toEditorDraft(),
                        lockedGoalTitle = selectedGoal.title,
                    )
                },
                onDeleteTodo = { todoId -> deleteTodoId = todoId },
                operationError = operationError,
                onDismissError = controller::clearOperationError,
            )
        } else {
            GoalList(
                goals = goals,
                todos = todos,
                templates = templates,
                today = today,
                zone = zone,
                onOpenGoal = { selectedGoalId = it },
                operationError = operationError,
                onDismissError = controller::clearOperationError,
                onCreateBlank = {
                    editorSession = GoalEditorSession(
                        target = GoalEditorTarget.Create,
                        heading = createHeading,
                        confirmLabel = createConfirm,
                        draft = GoalEditorDraft(
                            title = "",
                            description = "",
                            category = "",
                            deadline = today.plusDays(14),
                            priority = io.github.surang.mentorloop.domain.model.GoalPriority.Medium,
                            status = GoalStatus.Active,
                        ),
                    )
                },
                onUseTemplate = { template ->
                    editorSession = GoalEditorSession(
                        target = GoalEditorTarget.Template(template.kind),
                        heading = templateHeading,
                        confirmLabel = createConfirm,
                        draft = GoalEditorDraft(
                            title = template.defaultGoalTitle,
                            description = template.defaultDescription,
                            category = template.defaultCategory,
                            deadline = today.plusDays(template.defaultDeadlineDays),
                            priority = template.defaultPriority,
                            status = GoalStatus.Active,
                            template = template.kind,
                            subjects = template.defaultSubjects,
                            dailyStudyMinutes = template.defaultStudyMinutes,
                        ),
                    )
                },
            )
        }
    }

    editorSession?.let { session ->
        key(session) {
            GoalEditorDialog(
                heading = session.heading,
                confirmLabel = session.confirmLabel,
                initialDraft = session.draft,
                today = today,
                onDismiss = { editorSession = null },
                onSave = { draft ->
                    when (session.target) {
                        GoalEditorTarget.Create,
                        is GoalEditorTarget.Template,
                        -> controller.createGoal(draft) { created ->
                            selectedGoalId = created.id
                        }

                        is GoalEditorTarget.Edit -> controller.updateGoal(session.target.goalId, draft)
                    }
                    editorSession = null
                },
            )
        }
    }

    todoSession?.let { session ->
        key(session) {
            TodoEditorDialog(
                heading = if (session.existingId == null) {
                    stringResource(R.string.todo_editor_heading_add)
                } else {
                    stringResource(R.string.todo_editor_heading_edit)
                },
                confirmLabel = if (session.existingId == null) {
                    stringResource(R.string.todo_add_confirm)
                } else {
                    stringResource(R.string.todo_editor_confirm_save)
                },
                initialDraft = session.draft,
                goals = goals,
                today = today,
                lockedGoalTitle = session.lockedGoalTitle,
                onDismiss = { todoSession = null },
                onSave = { draft ->
                    val existingId = session.existingId
                    if (existingId == null) {
                        controller.createTodo(draft)
                    } else {
                        controller.updateTodo(existingId, draft)
                    }
                    todoSession = null
                },
            )
        }
    }

    deleteGoalId?.let { id ->
        val goal = goals.firstOrNull { it.id == id }
        if (goal != null) {
            EditorialConfirmDialog(
                title = stringResource(R.string.goal_delete_title, goal.title),
                body = stringResource(R.string.goal_delete_body),
                confirmLabel = stringResource(R.string.goal_delete_confirm),
                confirmTestTag = MentorLoopTestTags.GOAL_DELETE_CONFIRM,
                onConfirm = {
                    controller.deleteGoal(id)
                    if (selectedGoalId == id) {
                        selectedGoalId = null
                    }
                    deleteGoalId = null
                },
                onDismiss = { deleteGoalId = null },
                destructive = true,
            )
        }
    }

    archiveGoalId?.let { id ->
        val goal = goals.firstOrNull { it.id == id }
        if (goal != null) {
            val restoring = goal.status == GoalStatus.Archived
            EditorialConfirmDialog(
                title = if (restoring) {
                    stringResource(R.string.goal_restore_title, goal.title)
                } else {
                    stringResource(R.string.goal_archive_title, goal.title)
                },
                body = if (restoring) {
                    stringResource(R.string.goal_restore_body)
                } else {
                    stringResource(R.string.goal_archive_body)
                },
                confirmLabel = if (restoring) {
                    stringResource(R.string.goal_restore_confirm)
                } else {
                    stringResource(R.string.goal_archive_confirm)
                },
                confirmTestTag = MentorLoopTestTags.GOAL_ARCHIVE_CONFIRM,
                onConfirm = {
                    controller.setGoalStatus(
                        id,
                        if (restoring) GoalStatus.Active else GoalStatus.Archived,
                    )
                    if (!restoring && selectedGoalId == id) {
                        selectedGoalId = null
                    }
                    archiveGoalId = null
                },
                onDismiss = { archiveGoalId = null },
            )
        }
    }

    deleteTodoId?.let { id ->
        val todo = todos.firstOrNull { it.id == id }
        if (todo != null) {
            EditorialConfirmDialog(
                title = stringResource(R.string.todo_delete_title, todo.title),
                body = stringResource(R.string.todo_delete_body),
                confirmLabel = stringResource(R.string.todo_delete_confirm),
                confirmTestTag = MentorLoopTestTags.TODO_DELETE_CONFIRM,
                onConfirm = {
                    controller.deleteTodo(id)
                    deleteTodoId = null
                },
                onDismiss = { deleteTodoId = null },
                destructive = true,
            )
        }
    }
}

@Composable
private fun GoalList(
    goals: List<Goal>,
    todos: List<Todo>,
    templates: List<GoalTemplateInfo>,
    today: LocalDate,
    zone: ZoneId,
    onOpenGoal: (Long) -> Unit,
    operationError: Boolean,
    onDismissError: () -> Unit,
    onCreateBlank: () -> Unit,
    onUseTemplate: (GoalTemplateInfo) -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val visibleGoals = goals.filter { it.status != GoalStatus.Archived }
    val archivedGoals = goals.filter { it.status == GoalStatus.Archived }
    val average = GoalCopy.averageCompletionPercent(
        visibleGoals.map { goalProgress(todos, it.id) },
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal),
    ) {
        Spacer(Modifier.height(spacing.md))
        Reveal(delayMillis = 0) {
            Masthead(folio = "No. 03")
        }
        Spacer(Modifier.height(spacing.xxxl))
        Reveal(delayMillis = 60) {
            Column {
                Text(
                    text = stringResource(R.string.goals_latin),
                    style = MentorTextStyles.eyebrow,
                    color = colors.accent,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = stringResource(R.string.goals_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                Spacer(Modifier.height(spacing.sm))
                Text(
                    text = stringResource(R.string.goals_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkMuted,
                )
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = stringResource(
                        R.string.goals_summary,
                        visibleGoals.size,
                        average,
                    ),
                    style = MentorTextStyles.window,
                    color = colors.inkFaint,
                )
            }
        }
        Spacer(Modifier.height(spacing.xxxl))
        if (operationError) {
            ErrorState(
                title = stringResource(R.string.goals_operation_error_title),
                body = stringResource(R.string.goals_operation_error_body),
                actionLabel = stringResource(R.string.action_got_it),
                onAction = onDismissError,
                testTag = MentorLoopTestTags.GOALS_ERROR,
            )
            Spacer(Modifier.height(spacing.xxl))
        }
        SectionHeader(
            title = stringResource(R.string.goals_templates_title),
            latin = stringResource(R.string.goals_templates_latin),
        )
        Spacer(Modifier.height(spacing.lg))
        templates.forEach { template ->
            TemplateCard(
                index = template.index,
                title = template.title,
                description = template.description,
                meta = template.meta,
                actionLabel = template.actionLabel,
                onClick = { onUseTemplate(template) },
                testTag = when (template.kind) {
                    GoalTemplateKind.ExamPrep -> MentorLoopTestTags.GOAL_TEMPLATE_EXAM
                    GoalTemplateKind.DailySelfStudy -> MentorLoopTestTags.GOAL_TEMPLATE_DAILY
                },
            )
            Spacer(Modifier.height(spacing.md))
        }

        Spacer(Modifier.height(spacing.sectionGap - spacing.md))
        SectionHeader(
            title = stringResource(R.string.goals_mine_title),
            latin = stringResource(R.string.goals_mine_latin),
            trailing = stringResource(R.string.goals_count, visibleGoals.size),
        )
        Spacer(Modifier.height(spacing.md))
        if (visibleGoals.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.goals_empty_title),
                body = stringResource(R.string.goals_empty_body),
                actionLabel = stringResource(R.string.goals_empty_action),
                onAction = onCreateBlank,
                testTag = MentorLoopTestTags.GOALS_EMPTY,
            )
        } else {
            visibleGoals.forEachIndexed { index, goal ->
                GoalListRow(
                    goal = goal,
                    todos = todos,
                    today = today,
                    zone = zone,
                    onOpenGoal = onOpenGoal,
                )
                if (index < visibleGoals.lastIndex) {
                    Spacer(Modifier.height(spacing.md))
                }
            }
        }

        if (archivedGoals.isNotEmpty()) {
            Spacer(Modifier.height(spacing.sectionGap))
            SectionHeader(
                title = stringResource(R.string.goals_archived_title),
                latin = stringResource(R.string.goals_archived_latin),
                trailing = stringResource(R.string.goals_count, archivedGoals.size),
            )
            Spacer(Modifier.height(spacing.md))
            archivedGoals.forEachIndexed { index, goal ->
                GoalListRow(
                    goal = goal,
                    todos = todos,
                    today = today,
                    zone = zone,
                    onOpenGoal = onOpenGoal,
                )
                if (index < archivedGoals.lastIndex) {
                    Spacer(Modifier.height(spacing.md))
                }
            }
        }

        Spacer(Modifier.height(spacing.lg))
        EditorialButton(
            text = stringResource(R.string.goals_create_blank),
            onClick = onCreateBlank,
            style = EditorialButtonStyle.Secondary,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.GOAL_CREATE,
        )
        Spacer(Modifier.height(spacing.xxxl))
        Hairline()
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.goals_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.xxxl))
    }
}

@Composable
private fun GoalListRow(
    goal: Goal,
    todos: List<Todo>,
    today: LocalDate,
    zone: ZoneId,
    onOpenGoal: (Long) -> Unit,
) {
    val progress = goalProgress(todos, goal.id)
    val streakLabel = if (goal.template == GoalTemplateKind.DailySelfStudy) {
        stringResource(
            R.string.goals_streak_label,
            goalStreakDays(todos, goal.id, today, zone),
        )
    } else {
        null
    }
    val statusSuffix = when (goal.status) {
        GoalStatus.Active -> ""
        GoalStatus.Completed -> " · ${GoalCopy.statusLabel(goal.status)}"
        GoalStatus.Archived -> " · ${GoalCopy.statusLabel(goal.status)}"
    }
    val category = goal.category.ifBlank { "学习" }
    GoalRow(
        title = goal.title,
        meta = "$category · ${GoalCopy.formatDeadline(goal.deadline)} · " +
            GoalCopy.remainingDaysLabel(goal.deadline, today) + statusSuffix,
        completedCount = progress.completedCount,
        totalCount = progress.totalCount,
        templateLabel = GoalCopy.templateLabel(goal.template),
        streakLabel = streakLabel,
        onClick = { onOpenGoal(goal.id) },
        testTag = "goal-row-${goal.id}",
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDetail(
    goal: Goal,
    todos: List<Todo>,
    today: LocalDate,
    now: LocalDateTime,
    zone: ZoneId,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onToggleTodo: (Long) -> Unit,
    onAddTodo: () -> Unit,
    onEditTodo: (Todo) -> Unit,
    onDeleteTodo: (Long) -> Unit,
    operationError: Boolean,
    onDismissError: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val progress = goalProgress(todos, goal.id)
    val openTodoCount = todos.count { !it.isCompleted }
    val streakDays = if (goal.template == GoalTemplateKind.DailySelfStudy) {
        goalStreakDays(todos, goal.id, today, zone)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal)
            .testTag(MentorLoopTestTags.GOAL_DETAIL),
    ) {
        Spacer(Modifier.height(spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MentorShapes.sm)
                    .clickable(role = Role.Button, onClick = onBack)
                    .padding(vertical = 6.dp, horizontal = 8.dp)
                    .testTag(MentorLoopTestTags.GOAL_DETAIL_BACK),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "←",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.accent,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.goals_back_to_list),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkMuted,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "No. 03",
                style = MentorTextStyles.folio,
                color = colors.inkFaint,
            )
        }
        Spacer(Modifier.height(spacing.xl))
        Reveal(delayMillis = 0) {
            Column {
                Text(
                    text = goal.category.ifBlank { "学习" },
                    style = MentorTextStyles.eyebrow,
                    color = colors.accent,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                if (goal.description.isNotBlank()) {
                    Spacer(Modifier.height(spacing.sm))
                    Text(
                        text = goal.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkMuted,
                    )
                }
                Spacer(Modifier.height(spacing.md))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    val templateLabel = GoalCopy.templateLabel(goal.template)
                    if (templateLabel != null) {
                        EditorialTag(text = templateLabel)
                    }
                    EditorialTag(
                        text = GoalCopy.statusLabel(goal.status),
                        color = if (goal.status == GoalStatus.Active) {
                            colors.accent
                        } else {
                            colors.inkMuted
                        },
                        background = if (goal.status == GoalStatus.Active) {
                            colors.accentSoft
                        } else {
                            colors.surfaceMuted
                        },
                    )
                    EditorialTag(
                        text = GoalCopy.priorityLabel(goal.priority),
                        color = colors.inkMuted,
                        background = colors.surfaceMuted,
                    )
                }
            }
        }
        if (operationError) {
            Spacer(Modifier.height(spacing.md))
            ErrorState(
                title = stringResource(R.string.goals_operation_error_title),
                body = stringResource(R.string.goals_operation_error_body),
                actionLabel = stringResource(R.string.action_got_it),
                onAction = onDismissError,
                testTag = MentorLoopTestTags.GOALS_ERROR,
            )
        }
        Spacer(Modifier.height(spacing.xxl))
        SectionHeader(
            title = stringResource(R.string.goal_detail_info_title),
            latin = stringResource(R.string.goal_detail_info_latin),
        )
        Spacer(Modifier.height(spacing.md))
        EditorialCard(contentPadding = 0.dp) {
            ListRow(
                title = stringResource(R.string.goal_detail_deadline_label),
                subtitle = GoalCopy.formatDeadline(goal.deadline),
                trailing = GoalCopy.remainingDaysLabel(goal.deadline, today),
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.goal_detail_priority_label),
                subtitle = GoalCopy.priorityLabel(goal.priority),
                trailing = GoalCopy.statusLabel(goal.status),
            )
            Hairline()
            ListRow(
                title = stringResource(R.string.goal_detail_category_label),
                subtitle = goal.category.ifBlank { "学习" },
                trailing = if (goal.template != null) {
                    stringResource(R.string.goals_template_badge_generic)
                } else {
                    stringResource(R.string.goal_detail_custom_source)
                },
            )
            if (goal.subjects.isNotEmpty()) {
                Hairline()
                ListRow(
                    title = stringResource(R.string.goal_detail_subjects_label),
                    subtitle = goal.subjects.joinToString("、"),
                    trailing = stringResource(
                        R.string.goal_detail_subjects_count,
                        goal.subjects.size,
                    ),
                )
            }
            if (goal.dailyStudyMinutes != null) {
                Hairline()
                ListRow(
                    title = stringResource(R.string.goal_detail_daily_minutes_label),
                    subtitle = stringResource(
                        R.string.goal_detail_daily_minutes_value,
                        goal.dailyStudyMinutes,
                    ),
                )
            }
        }

        Spacer(Modifier.height(spacing.sectionGap))
        SectionHeader(
            title = stringResource(R.string.goal_detail_progress_title),
            latin = stringResource(R.string.goal_detail_progress_latin),
            trailing = "${progress.completedCount} / ${progress.totalCount}",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialCard {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = progress.completedCount.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.ink,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.goal_detail_completed_of, progress.totalCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = GoalCopy.percentLabel(progress.completionRate),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.accent,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Spacer(Modifier.height(spacing.md))
            EditorialProgressBar(
                progress = progress.completionRate,
                height = 3.dp,
            )
            if (streakDays != null) {
                Spacer(Modifier.height(spacing.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    io.github.surang.mentorloop.ui.components.Dot(
                        color = colors.accent,
                        size = 5.dp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.goals_streak_label, streakDays),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkMuted,
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = stringResource(R.string.goal_detail_simple_rate_note),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkFaint,
            )
        }

        Spacer(Modifier.height(spacing.sectionGap))
        SectionHeader(
            title = stringResource(R.string.goal_detail_todos_title),
            latin = stringResource(R.string.goal_detail_todos_latin),
            trailing = stringResource(R.string.goal_detail_open_todos, openTodoCount),
        )
        Spacer(Modifier.height(spacing.xs))
        if (todos.isEmpty()) {
            Spacer(Modifier.height(spacing.md))
            Text(
                text = stringResource(R.string.goal_detail_todos_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkMuted,
            )
        } else {
            todos.forEachIndexed { index, todo ->
                TodoRow(
                    title = todo.title,
                    meta = TodoCopy.summary(todo),
                    completed = todo.isCompleted,
                    overdue = todo.isOverdue(now),
                    timeText = TodoCopy.timeText(todo),
                    dayLabel = TodoCopy.dayLabel(todo, today),
                    onClick = { onToggleTodo(todo.id) },
                    testTag = "goal-todo-${todo.id}",
                )
                TodoActions(
                    onEdit = { onEditTodo(todo) },
                    onDelete = { onDeleteTodo(todo.id) },
                    editTestTag = "todo-edit-${todo.id}",
                    deleteTestTag = "todo-delete-${todo.id}",
                )
                if (index < todos.lastIndex) {
                    Hairline()
                }
            }
        }
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.goal_detail_add_todo),
            onClick = onAddTodo,
            style = EditorialButtonStyle.Secondary,
            testTag = MentorLoopTestTags.GOAL_ADD_TODO,
        )

        Spacer(Modifier.height(spacing.sectionGap))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            EditorialButton(
                text = stringResource(R.string.goal_detail_edit),
                onClick = onEdit,
                style = EditorialButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
                testTag = MentorLoopTestTags.GOAL_EDIT,
            )
            EditorialButton(
                text = if (goal.status == GoalStatus.Archived) {
                    stringResource(R.string.goal_detail_restore)
                } else {
                    stringResource(R.string.goal_detail_archive)
                },
                onClick = onArchive,
                style = EditorialButtonStyle.Secondary,
                modifier = Modifier.weight(1f),
                testTag = MentorLoopTestTags.GOAL_ARCHIVE,
            )
        }
        Spacer(Modifier.height(spacing.md))
        EditorialButton(
            text = stringResource(R.string.goal_detail_delete),
            onClick = onDelete,
            style = EditorialButtonStyle.Danger,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.GOAL_DELETE,
        )
        Spacer(Modifier.height(spacing.xl))
        Text(
            text = stringResource(R.string.goal_detail_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        Spacer(Modifier.height(spacing.xxxl))
    }
}
