package io.github.surang.mentorloop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.testing.TestAppContainer
import io.github.surang.mentorloop.ui.MentorLoopRoot
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class GoalTodoSeamTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var container: TestAppContainer? = null

    @After
    fun tearDown() {
        runCatching { container?.shutdown() }
    }

    private fun newContainer(
        goalStore: GoalStore? = null,
        todoStore: TodoStore? = null,
    ): TestAppContainer = TestAppContainer(
        goalStore = goalStore,
        todoStore = todoStore,
    ).also { container = it }

    private fun waitForTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                true
            }.getOrDefault(false)
        }
    }

    private fun waitForNoTag(tag: String, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onNodeWithTag(tag).fetchSemanticsNode()
                false
            }.getOrDefault(true)
        }
    }

    private fun waitForText(text: String, substring: Boolean = false, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = substring)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }.getOrDefault(false)
        }
    }

    private fun waitForState(
        testContainer: TestAppContainer,
        timeoutMillis: Long = 10_000,
        predicate: suspend (TestAppContainer) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis) {
            runCatching {
                runBlocking { predicate(testContainer) }
            }.getOrDefault(false)
        }
    }

    private fun scrollClick(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun replaceField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
    }

    private fun editableText(tag: String): String =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    private fun openGoals() {
        composeRule.onNodeWithTag(MentorLoopTestTags.NAV_GOALS).performClick()
        waitForTag(MentorLoopTestTags.GOALS_SCREEN)
    }

    private fun createBlankGoalViaUi(
        testContainer: TestAppContainer,
        title: String,
        category: String = "数学",
        deadline: String = "2026-12-30",
    ): Goal {
        scrollClick(MentorLoopTestTags.GOAL_CREATE)
        waitForTag("goal-editor-title")
        replaceField("goal-editor-title", title)
        replaceField("goal-editor-category", category)
        replaceField("goal-editor-deadline", deadline)
        scrollClick("goal-editor-save")
        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForText(title)
        return runBlocking {
            testContainer.goalStore.goals.first().first { it.title == title }
        }
    }

    @Test
    fun blankGoalCrudArchiveRestoreAndDeleteWithConfirmationPersist() {
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val testContainer = newContainer(sharedGoals, sharedTodos)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        openGoals()
        composeRule.onNodeWithTag(MentorLoopTestTags.GOALS_EMPTY)
            .performScrollTo()
            .assertIsDisplayed()

        scrollClick(MentorLoopTestTags.GOAL_CREATE)
        waitForTag("goal-editor-title")
        replaceField("goal-editor-title", "线性代数复习")
        replaceField("goal-editor-description", "期末冲刺")
        replaceField("goal-editor-category", "数学")
        replaceField("goal-editor-deadline", "2026-12-30")
        composeRule.onNodeWithTag("goal-editor-priority-high").performClick()
        composeRule.onNodeWithTag("goal-editor-status-active").assertIsSelected()
        scrollClick("goal-editor-save")

        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForText("线性代数复习")
        val created = runBlocking { sharedGoals.goals.first() }.single()
        assertEquals("线性代数复习", created.title)
        assertEquals("期末冲刺", created.description)
        assertEquals("数学", created.category)
        assertEquals(LocalDate.of(2026, 12, 30), created.deadline)
        assertEquals(GoalPriority.High, created.priority)
        assertEquals(GoalStatus.Active, created.status)
        assertEquals(Instant.parse("2026-12-20T00:10:00Z").toEpochMilli(), created.createdAt)
        assertEquals(created.createdAt, created.updatedAt)

        // Edit fields and status.
        scrollClick(MentorLoopTestTags.GOAL_EDIT)
        waitForTag("goal-editor-title")
        assertEquals("线性代数复习", editableText("goal-editor-title"))
        replaceField("goal-editor-title", "线性代数冲刺")
        replaceField("goal-editor-description", "考前两轮")
        composeRule.onNodeWithTag("goal-editor-priority-low").performClick()
        composeRule.onNodeWithTag("goal-editor-status-completed").performClick()
        scrollClick("goal-editor-save")
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().singleOrNull()?.let {
                it.title == "线性代数冲刺" && it.status == GoalStatus.Completed &&
                    it.priority == GoalPriority.Low && it.description == "考前两轮"
            } == true
        }
        waitForText("线性代数冲刺")
        val edited = runBlocking { sharedGoals.goals.first() }.single()
        assertEquals(created.id, edited.id)
        assertEquals(created.createdAt, edited.createdAt)
        assertTrue(edited.updatedAt >= created.updatedAt)

        // Archive needs confirmation; cancel keeps status, confirm archives and leaves the active list.
        scrollClick(MentorLoopTestTags.GOAL_ARCHIVE)
        waitForText("归档「线性代数冲刺」？")
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertEquals(GoalStatus.Completed, runBlocking { sharedGoals.goals.first() }.single().status)
        scrollClick(MentorLoopTestTags.GOAL_ARCHIVE)
        waitForTag(MentorLoopTestTags.GOAL_ARCHIVE_CONFIRM)
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_ARCHIVE_CONFIRM).performClick()
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().singleOrNull()?.status == GoalStatus.Archived
        }
        waitForNoTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForText("已归档")

        // Open archived goal, restore it, add a linked todo, then delete goal with confirmation.
        composeRule.onNodeWithTag("goal-row-${created.id}")
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        scrollClick(MentorLoopTestTags.GOAL_ARCHIVE)
        waitForText("恢复「线性代数冲刺」？")
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_ARCHIVE_CONFIRM).performClick()
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().singleOrNull()?.status == GoalStatus.Active
        }

        scrollClick(MentorLoopTestTags.GOAL_ADD_TODO)
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "做习题")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(testContainer) { c -> c.todoStore.todos.first().size == 1 }
        val linkedTodo = runBlocking { sharedTodos.todos.first() }.single()
        assertEquals(created.id, linkedTodo.goalId)

        scrollClick(MentorLoopTestTags.GOAL_DELETE)
        waitForText("删除「线性代数冲刺」？")
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertEquals(1, runBlocking { sharedGoals.goals.first() }.size)
        scrollClick(MentorLoopTestTags.GOAL_DELETE)
        waitForTag(MentorLoopTestTags.GOAL_DELETE_CONFIRM)
        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_DELETE_CONFIRM).performClick()
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().isEmpty() && c.todoStore.todos.first().isEmpty()
        }
        waitForNoTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForTag(MentorLoopTestTags.GOALS_EMPTY)
    }

    @Test
    fun todoCrudCustomRecurrenceGeneratesNextOccurrenceAndDeletionWorks() {
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val testContainer = newContainer(sharedGoals, sharedTodos)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        openGoals()
        val goal = createBlankGoalViaUi(testContainer, "概率论复习")

        scrollClick(MentorLoopTestTags.GOAL_ADD_TODO)
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "复习条件概率")
        replaceField("todo-editor-notes", "教材第三章")
        replaceField("todo-editor-due", "2026-12-20 09:00")
        composeRule.onNodeWithTag("todo-editor-recurrence-custom").performScrollTo().performClick()
        replaceField("todo-editor-custom-days", "3")
        replaceField("todo-editor-minutes", "40")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(testContainer) { c -> c.todoStore.todos.first().size == 1 }
        waitForText("0 / 1")

        val todo = runBlocking { sharedTodos.todos.first() }.single()
        assertEquals(goal.id, todo.goalId)
        assertEquals("复习条件概率", todo.title)
        assertEquals("教材第三章", todo.notes)
        assertEquals(LocalDateTime.of(2026, 12, 20, 9, 0), todo.dueAt)
        assertEquals(RecurrenceType.Custom, todo.recurrence.type)
        assertEquals(3, todo.recurrence.customIntervalDays)
        assertEquals(40, todo.estimatedMinutes)
        assertEquals(TodoStatus.Open, todo.status)
        assertNull(todo.completedAt)
        assertEquals(Instant.parse("2026-12-20T00:10:00Z").toEpochMilli(), todo.createdAt)

        // Edit title, notes, and minutes while keeping recurrence.
        scrollClick("todo-edit-${todo.id}")
        waitForTag("todo-editor-title")
        assertEquals("复习条件概率", editableText("todo-editor-title"))
        replaceField("todo-editor-title", "复习贝叶斯")
        replaceField("todo-editor-notes", "错题本")
        replaceField("todo-editor-minutes", "50")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(testContainer) { c ->
            c.todoStore.todos.first().singleOrNull()?.let {
                it.title == "复习贝叶斯" && it.notes == "错题本" &&
                    it.estimatedMinutes == 50 && it.id == todo.id
            } == true
        }
        val edited = runBlocking { sharedTodos.todos.first() }.single()
        assertEquals(todo.createdAt, edited.createdAt)
        assertEquals(todo.recurrence, edited.recurrence)
        assertTrue(edited.updatedAt >= todo.updatedAt)

        // Completing the recurring todo keeps the completed occurrence and generates +3 days.
        scrollClick("goal-todo-${todo.id}")
        waitForState(testContainer) { c ->
            val list = c.todoStore.todos.first()
            list.size == 2 && list.first { it.id == todo.id }.isCompleted
        }
        val afterCompletion = runBlocking { sharedTodos.todos.first() }.sortedBy { it.id }
        val completed = afterCompletion.first { it.id == todo.id }
        val next = afterCompletion.first { it.id != todo.id }
        assertEquals(TodoStatus.Completed, completed.status)
        assertEquals(Instant.parse("2026-12-20T00:10:00Z").toEpochMilli(), completed.completedAt)
        assertEquals("复习贝叶斯", next.title)
        assertEquals("错题本", next.notes)
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 0), next.dueAt)
        assertEquals(RecurrenceType.Custom, next.recurrence.type)
        assertEquals(3, next.recurrence.customIntervalDays)
        assertEquals(50, next.estimatedMinutes)
        assertEquals(TodoStatus.Open, next.status)
        assertNull(next.completedAt)
        assertEquals(goal.id, next.goalId)
        assertTrue(next.id > todo.id)
        waitForText("1 / 2")

        // Delete next occurrence with confirmation cancel/confirm.
        scrollClick("todo-delete-${next.id}")
        waitForText("删除待办「复习贝叶斯」？")
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertEquals(2, runBlocking { sharedTodos.todos.first() }.size)
        scrollClick("todo-delete-${next.id}")
        waitForTag(MentorLoopTestTags.TODO_DELETE_CONFIRM)
        composeRule.onNodeWithTag(MentorLoopTestTags.TODO_DELETE_CONFIRM).performClick()
        waitForState(testContainer) { c ->
            c.todoStore.todos.first().singleOrNull()?.id == todo.id
        }
        waitForText("1 / 1")
        assertTrue(runBlocking { sharedTodos.todos.first() }.single().isCompleted)
    }

    @Test
    fun examPrepTemplateCreatesEditableGoalFieldsTodosAndWeeklyMockTest() {
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val testContainer = newContainer(sharedGoals, sharedTodos)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        openGoals()
        scrollClick(MentorLoopTestTags.GOAL_TEMPLATE_EXAM)
        waitForTag("goal-editor-title")
        assertEquals("新的考试备考目标", editableText("goal-editor-title"))
        replaceField("goal-editor-title", "物理期末备考")
        replaceField("goal-editor-deadline", "2027-01-15")
        replaceField("goal-editor-subjects", "数学、物理")
        replaceField("goal-editor-minutes", "60")
        scrollClick("goal-editor-save")

        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().size == 1 && c.todoStore.todos.first().size == 3
        }
        val goal = runBlocking { sharedGoals.goals.first() }.single()
        val todos = runBlocking { sharedTodos.todos.first() }
        assertEquals(GoalTemplateKind.ExamPrep, goal.template)
        assertEquals("物理期末备考", goal.title)
        assertEquals(LocalDate.of(2027, 1, 15), goal.deadline)
        assertEquals(listOf("数学", "物理"), goal.subjects)
        assertEquals(60, goal.dailyStudyMinutes)
        assertEquals(GoalStatus.Active, goal.status)

        val dailyTodos = todos.filter { it.recurrence.type == RecurrenceType.Daily }
        assertEquals(2, dailyTodos.size)
        assertTrue(dailyTodos.any { it.title.contains("数学") })
        assertTrue(dailyTodos.any { it.title.contains("物理") })
        assertEquals(60, dailyTodos.sumOf { it.estimatedMinutes ?: 0 })
        assertTrue(dailyTodos.all { it.goalId == goal.id })
        assertTrue(dailyTodos.all { it.dueAt?.toLocalDate() == LocalDate.of(2026, 12, 20) })
        val mockTest = todos.single { it.recurrence.type == RecurrenceType.Weekly }
        assertEquals("每周模拟测试", mockTest.title)
        assertEquals(LocalDate.of(2026, 12, 26), mockTest.dueAt?.toLocalDate())
        assertTrue(mockTest.estimatedMinutes!! >= 60)

        waitForText("物理期末备考")
        composeRule.onNodeWithText("数学、物理").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("60 分钟 / 天").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("复习 数学").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("每周模拟测试").performScrollTo().assertIsDisplayed()

        // Template records are ordinary editable goals and todos.
        scrollClick(MentorLoopTestTags.GOAL_EDIT)
        waitForTag("goal-editor-title")
        replaceField("goal-editor-title", "物理冲刺")
        scrollClick("goal-editor-save")
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().singleOrNull()?.title == "物理冲刺"
        }
        val editedGoal = runBlocking { sharedGoals.goals.first() }.single()
        assertEquals(GoalTemplateKind.ExamPrep, editedGoal.template)
        assertEquals(listOf("数学", "物理"), editedGoal.subjects)
        assertEquals(60, editedGoal.dailyStudyMinutes)

        scrollClick("todo-edit-${mockTest.id}")
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "每周物理模考")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(testContainer) { c ->
            c.todoStore.todos.first().firstOrNull { it.id == mockTest.id }?.title == "每周物理模考"
        }
        val editedTodo = runBlocking { sharedTodos.todos.first() }
            .first { it.id == mockTest.id }
        assertEquals(RecurrenceType.Weekly, editedTodo.recurrence.type)
        assertEquals(GoalPriority.High, editedGoal.priority)
    }

    @Test
    fun dailySelfStudyTemplateCreatesDailyTodoAndStreakAdvancesAcrossDays() {
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val testContainer = newContainer(sharedGoals, sharedTodos)
        composeRule.setContent {
            MentorLoopRoot(container = testContainer)
        }

        openGoals()
        scrollClick(MentorLoopTestTags.GOAL_TEMPLATE_DAILY)
        waitForTag("goal-editor-title")
        replaceField("goal-editor-title", "每日英语自学")
        replaceField("goal-editor-minutes", "25")
        scrollClick("goal-editor-save")

        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForState(testContainer) { c ->
            c.goalStore.goals.first().size == 1 && c.todoStore.todos.first().size == 1
        }
        val goal = runBlocking { sharedGoals.goals.first() }.single()
        val dailyTodo = runBlocking { sharedTodos.todos.first() }.single()
        assertEquals(GoalTemplateKind.DailySelfStudy, goal.template)
        assertEquals(25, goal.dailyStudyMinutes)
        assertEquals(RecurrenceType.Daily, dailyTodo.recurrence.type)
        assertEquals(25, dailyTodo.estimatedMinutes)
        assertEquals(LocalDateTime.of(2026, 12, 20, 20, 0), dailyTodo.dueAt)
        waitForText("连续 0 天 · 每日自学")

        scrollClick("goal-todo-${dailyTodo.id}")
        waitForState(testContainer) { c ->
            val list = c.todoStore.todos.first()
            list.size == 2 && list.first { it.id == dailyTodo.id }.isCompleted
        }
        val nextAfterDayOne = runBlocking { sharedTodos.todos.first() }
            .first { it.id != dailyTodo.id }
        assertEquals(LocalDateTime.of(2026, 12, 21, 20, 0), nextAfterDayOne.dueAt)
        assertEquals(RecurrenceType.Daily, nextAfterDayOne.recurrence.type)
        assertFalse(nextAfterDayOne.isCompleted)
        waitForText("连续 1 天 · 每日自学")

        // Advance the injected clock to the next day and complete the generated occurrence.
        testContainer.clock.advanceBy(Duration.ofDays(1))
        scrollClick("goal-todo-${nextAfterDayOne.id}")
        waitForState(testContainer) { c ->
            val list = c.todoStore.todos.first()
            list.size == 3 && list.first { it.id == nextAfterDayOne.id }.isCompleted
        }
        val afterDayTwo = runBlocking { sharedTodos.todos.first() }
        val nextAfterDayTwo = afterDayTwo.first { !it.isCompleted }
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 0), nextAfterDayTwo.dueAt)
        waitForText("连续 2 天 · 每日自学")

        composeRule.onNodeWithTag(MentorLoopTestTags.GOAL_DETAIL_BACK)
            .performScrollTo()
            .performClick()
        waitForNoTag(MentorLoopTestTags.GOAL_DETAIL)
        composeRule.onNodeWithText("每日英语自学").performScrollTo().assertExists()
        waitForText("连续 2 天 · 每日自学")
    }

    @Test
    fun todayFiltersDueAndOverdueTodosCompletionRateAndStandaloneTodoSurvivesRestart() {
        val zone = ZoneId.of("Asia/Shanghai")
        val today = LocalDate.of(2026, 12, 20)
        val nowMillis = Instant.parse("2026-12-20T00:10:00Z").toEpochMilli()
        val sharedGoals = InMemoryGoalStore(
            initial = listOf(
                Goal(
                    id = 1,
                    title = "数学复习",
                    category = "数学",
                    deadline = LocalDate.of(2026, 12, 31),
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                ),
            ),
        )
        val sharedTodos = InMemoryTodoStore(
            initial = listOf(
                Todo(
                    id = 1,
                    goalId = 1,
                    title = "逾期错题",
                    dueAt = today.minusDays(1).atTime(22, 0),
                    status = TodoStatus.Open,
                    estimatedMinutes = 20,
                ),
                Todo(
                    id = 2,
                    goalId = 1,
                    title = "今日练习",
                    dueAt = today.atTime(9, 0),
                    status = TodoStatus.Open,
                    estimatedMinutes = 30,
                ),
                Todo(
                    id = 3,
                    title = "今日已完成",
                    dueAt = today.atTime(7, 30),
                    status = TodoStatus.Completed,
                    completedAt = LocalDateTime.of(2026, 12, 20, 7, 30).atZone(zone).toInstant().toEpochMilli(),
                    estimatedMinutes = 15,
                ),
                Todo(
                    id = 4,
                    goalId = 1,
                    title = "明天任务",
                    dueAt = today.plusDays(1).atTime(9, 0),
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 5,
                    title = "无期限任务",
                    status = TodoStatus.Open,
                ),
                Todo(
                    id = 6,
                    goalId = 1,
                    title = "昨天已完成",
                    dueAt = today.minusDays(1).atTime(10, 0),
                    status = TodoStatus.Completed,
                    completedAt = today.minusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
                ),
            ),
        )
        val first = newContainer(sharedGoals, sharedTodos)
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }

        waitForTag(MentorLoopTestTags.TODAY_SCREEN)
        waitForText("逾期错题")
        composeRule.onNodeWithText("逾期错题").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("今日练习").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("今日已完成").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("明天任务").assertDoesNotExist()
        composeRule.onNodeWithText("无期限任务").assertDoesNotExist()
        composeRule.onNodeWithText("昨天已完成").assertDoesNotExist()
        waitForText("1 / 3")
        composeRule.onNodeWithText("已逾期").performScrollTo().assertIsDisplayed()

        // Toggle today's open todo and overdue todo complete.
        scrollClick(MentorLoopTestTags.todayTodoTag(2))
        waitForState(first) { c ->
            c.todoStore.todos.first().first { it.id == 2L }.let {
                it.isCompleted && it.completedAt == nowMillis
            }
        }
        waitForText("2 / 3")

        scrollClick(MentorLoopTestTags.todayTodoTag(1))
        waitForState(first) { c ->
            c.todoStore.todos.first().first { it.id == 1L }.let {
                it.isCompleted && it.completedAt == nowMillis
            }
        }
        waitForText("3 / 3")

        // Add a standalone todo from Today (optional goal link = none).
        scrollClick(MentorLoopTestTags.TODAY_ADD_TODO)
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "独立阅读")
        replaceField("todo-editor-minutes", "25")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(first) { c -> c.todoStore.todos.first().size == 7 }
        val added = runBlocking { sharedTodos.todos.first() }.last()
        assertNull(added.goalId)
        assertEquals("独立阅读", added.title)
        assertEquals(LocalDateTime.of(2026, 12, 20, 20, 0), added.dueAt)
        assertEquals(25, added.estimatedMinutes)
        assertEquals(RecurrenceType.None, added.recurrence.type)
        waitForText("独立阅读")
        waitForText("3 / 4")

        // Edit standalone todo and switch recurrence to daily.
        scrollClick(MentorLoopTestTags.todayTodoEditTag(added.id))
        waitForTag("todo-editor-title")
        assertEquals("独立阅读", editableText("todo-editor-title"))
        replaceField("todo-editor-title", "独立精读")
        composeRule.onNodeWithTag("todo-editor-recurrence-daily").performScrollTo().performClick()
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(first) { c ->
            c.todoStore.todos.first().firstOrNull { it.id == added.id }?.let {
                it.title == "独立精读" && it.recurrence.type == RecurrenceType.Daily
            } == true
        }
        waitForText("独立精读")

        // Delete standalone todo with cancel and confirm.
        scrollClick(MentorLoopTestTags.todayTodoDeleteTag(added.id))
        waitForText("删除待办「独立精读」？")
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertEquals(7, runBlocking { sharedTodos.todos.first() }.size)
        scrollClick(MentorLoopTestTags.todayTodoDeleteTag(added.id))
        waitForTag(MentorLoopTestTags.TODO_DELETE_CONFIRM)
        composeRule.onNodeWithTag(MentorLoopTestTags.TODO_DELETE_CONFIRM).performClick()
        waitForState(first) { c -> c.todoStore.todos.first().size == 6 }
        waitForText("3 / 3")
        composeRule.onNodeWithText("独立精读").assertDoesNotExist()

        // Create another todo, then simulate an app restart with shared persistent stores.
        scrollClick(MentorLoopTestTags.TODAY_ADD_TODO)
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "重启后待办")
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(first) { c -> c.todoStore.todos.first().size == 7 }
        waitForText("重启后待办")
        waitForText("3 / 4")

        val second = TestAppContainer(goalStore = sharedGoals, todoStore = sharedTodos)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        waitForTag(MentorLoopTestTags.TODAY_SCREEN)
        waitForText("重启后待办")
        waitForText("3 / 4")
        composeRule.onNodeWithText("重启后待办").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("逾期错题").performScrollTo().assertIsDisplayed()
        assertNotNull(runBlocking { sharedTodos.todos.first().firstOrNull { it.title == "重启后待办" } })
        assertEquals(7, runBlocking { sharedTodos.todos.first() }.size)
    }

    @Test
    fun editedGoalAndRecurringTodoProgressPersistAcrossContainerRecreation() {
        val sharedGoals = InMemoryGoalStore()
        val sharedTodos = InMemoryTodoStore()
        val first = newContainer(sharedGoals, sharedTodos)
        var active by mutableStateOf(first)
        var generation by mutableStateOf(0)
        composeRule.setContent {
            key(generation) {
                MentorLoopRoot(container = active)
            }
        }

        openGoals()
        val goal = createBlankGoalViaUi(first, "持久化目标")

        scrollClick(MentorLoopTestTags.GOAL_EDIT)
        waitForTag("goal-editor-title")
        replaceField("goal-editor-title", "持久化目标·改")
        scrollClick("goal-editor-save")
        waitForState(first) { c ->
            c.goalStore.goals.first().singleOrNull()?.title == "持久化目标·改"
        }

        scrollClick(MentorLoopTestTags.GOAL_ADD_TODO)
        waitForTag("todo-editor-title")
        replaceField("todo-editor-title", "持久化每日任务")
        composeRule.onNodeWithTag("todo-editor-recurrence-daily").performScrollTo().performClick()
        scrollClick(MentorLoopTestTags.TODO_EDITOR_SAVE)
        waitForState(first) { c -> c.todoStore.todos.first().size == 1 }
        val originalTodo = runBlocking { sharedTodos.todos.first() }.single()
        scrollClick("goal-todo-${originalTodo.id}")
        waitForState(first) { c ->
            val list = c.todoStore.todos.first()
            list.size == 2 && list.first { it.id == originalTodo.id }.isCompleted
        }
        waitForText("1 / 2")

        val second = TestAppContainer(goalStore = sharedGoals, todoStore = sharedTodos)
        composeRule.runOnUiThread {
            active = second
            generation += 1
        }
        container = second
        composeRule.waitForIdle()
        runCatching { first.shutdown() }

        openGoals()
        waitForText("持久化目标·改")
        composeRule.onNodeWithTag("goal-row-${goal.id}")
            .performScrollTo()
            .performClick()
        waitForTag(MentorLoopTestTags.GOAL_DETAIL)
        waitForText("1 / 2")
        val persistedTodos = runBlocking { sharedTodos.todos.first() }
        assertEquals(2, persistedTodos.size)
        assertTrue(persistedTodos.any { it.id == originalTodo.id && it.isCompleted })
        assertTrue(
            persistedTodos.any {
                it.id != originalTodo.id && !it.isCompleted &&
                    it.recurrence.type == RecurrenceType.Daily
            },
        )
        assertEquals(
            2,
            composeRule.onAllNodesWithText("持久化每日任务").fetchSemanticsNodes().size,
        )
    }
}
