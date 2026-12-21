package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.app.ImmediateAppTransactionRunner
import io.github.surang.mentorloop.data.InMemoryGoalStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.data.InMemoryTodoStore
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.tools.GoalTodoToolService
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import io.github.surang.mentorloop.domain.tools.PendingActionResult
import io.github.surang.mentorloop.platform.AppClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class GoalTodoToolServiceTest {
    private val nowInstant = Instant.parse("2026-12-20T00:10:00Z")
    private val nowMillis = nowInstant.toEpochMilli()
    private val fixedClock = object : AppClock {
        override val zone: ZoneId = ZoneId.of("Asia/Shanghai")
        override fun now(): Instant = nowInstant
    }

    private class Fixture(
        goals: List<Goal> = emptyList(),
        todos: List<Todo> = emptyList(),
    ) {
        val goalStore = InMemoryGoalStore(goals)
        val todoStore = InMemoryTodoStore(todos)
        val actionStore = InMemoryPendingActionStore()
    }

    private fun service(fixture: Fixture): GoalTodoToolService = GoalTodoToolService(
        goalStore = fixture.goalStore,
        todoStore = fixture.todoStore,
        pendingActionStore = fixture.actionStore,
        clock = fixedClock,
        transactionRunner = ImmediateAppTransactionRunner,
    )

    private val seededGoal = Goal(
        id = 1,
        title = "线性代数",
        description = "旧描述",
        category = "数学",
        deadline = LocalDate.of(2027, 1, 10),
        priority = GoalPriority.Medium,
        status = GoalStatus.Active,
        createdAt = 100L,
        updatedAt = 100L,
    )

    @Test
    fun validProposalDoesNotWriteUntilAcceptedAndDoubleAcceptIsNoOp() = runBlocking {
        val fixture = Fixture()
        val toolService = service(fixture)

        val action = toolService.propose(
            GoalTodoTools.CREATE_GOAL,
            """{"title":"期末复习","description":"每天两小时","category":"数学","deadline":"2027-01-10","priority":"high"}""",
        )

        assertEquals(PendingActionStatus.Pending, action.status)
        assertEquals(1, fixture.actionStore.loadAll().size)
        assertTrue(fixture.goalStore.loadAll().isEmpty())
        assertTrue(fixture.todoStore.loadAll().isEmpty())

        val applied = toolService.accept(action.id)
        assertTrue(applied is PendingActionResult.Applied)
        val goal = fixture.goalStore.loadAll().single()
        assertEquals("期末复习", goal.title)
        assertEquals("每天两小时", goal.description)
        assertEquals("数学", goal.category)
        assertEquals(LocalDate.of(2027, 1, 10), goal.deadline)
        assertEquals(GoalPriority.High, goal.priority)
        assertEquals(GoalStatus.Active, goal.status)
        assertEquals(nowMillis, goal.createdAt)
        assertEquals(nowMillis, goal.updatedAt)
        val stored = fixture.actionStore.load(action.id)!!
        assertEquals(PendingActionStatus.Applied, stored.status)
        assertEquals(nowMillis, stored.resolvedAt)

        val secondAccept = toolService.accept(action.id)
        assertTrue(secondAccept is PendingActionResult.AlreadyResolved)
        assertEquals(1, fixture.goalStore.loadAll().size)

        val rejectAfterApply = toolService.reject(action.id)
        assertTrue(rejectAfterApply is PendingActionResult.AlreadyResolved)
        assertEquals(PendingActionStatus.Applied, fixture.actionStore.load(action.id)!!.status)
    }

    @Test
    fun rejectLeavesDataUnchangedAndCannotLaterBeAccepted() = runBlocking {
        val fixture = Fixture(goals = listOf(seededGoal))
        val toolService = service(fixture)
        val action = toolService.propose(
            GoalTodoTools.UPDATE_GOAL,
            """{"goalId":1,"title":"线性代数冲刺","priority":"high"}""",
        )
        assertEquals(PendingActionStatus.Pending, action.status)
        assertEquals(seededGoal, fixture.goalStore.loadAll().single())

        val rejected = toolService.reject(action.id)
        assertTrue(rejected is PendingActionResult.Rejected)
        assertEquals(PendingActionStatus.Rejected, fixture.actionStore.load(action.id)!!.status)
        assertEquals(seededGoal, fixture.goalStore.loadAll().single())

        val laterAccept = toolService.accept(action.id)
        assertTrue(laterAccept is PendingActionResult.AlreadyResolved)
        assertEquals(seededGoal, fixture.goalStore.loadAll().single())
    }

    @Test
    fun updateAndArchiveGoalApplyThroughStoresAfterAcceptance() = runBlocking {
        val linkedTodo = Todo(
            id = 10,
            goalId = 1,
            title = "复习第一章",
            status = TodoStatus.Open,
        )
        val fixture = Fixture(goals = listOf(seededGoal), todos = listOf(linkedTodo))
        val toolService = service(fixture)

        val update = toolService.propose(
            GoalTodoTools.UPDATE_GOAL,
            """{"goalId":1,"title":"线性代数冲刺","description":""}""",
        )
        assertTrue(toolService.accept(update.id) is PendingActionResult.Applied)
        val updated = fixture.goalStore.loadAll().single()
        assertEquals("线性代数冲刺", updated.title)
        assertEquals("", updated.description)
        assertEquals(nowMillis, updated.updatedAt)

        val archive = toolService.propose(GoalTodoTools.ARCHIVE_GOAL, """{"goalId":1}""")
        assertEquals(GoalStatus.Active, fixture.goalStore.loadAll().single().status)
        assertTrue(toolService.accept(archive.id) is PendingActionResult.Applied)
        assertEquals(GoalStatus.Archived, fixture.goalStore.loadAll().single().status)
        assertEquals(listOf(linkedTodo), fixture.todoStore.loadAll())
    }

    @Test
    fun createAndUpdateTodoApplyFieldsIncludingClearingAndRecurrence() = runBlocking {
        val fixture = Fixture(goals = listOf(seededGoal))
        val toolService = service(fixture)

        val create = toolService.propose(
            GoalTodoTools.CREATE_TODO,
            """{"goalId":1,"title":"整理错题","notes":"第三章","dueAt":"2026-12-22 20:30","recurrence":"weekly","estimatedMinutes":40}""",
        )
        assertTrue(fixture.todoStore.loadAll().isEmpty())
        assertTrue(toolService.accept(create.id) is PendingActionResult.Applied)
        val created = fixture.todoStore.loadAll().single()
        assertEquals(1L, created.goalId)
        assertEquals("整理错题", created.title)
        assertEquals("第三章", created.notes)
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 30), created.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Weekly), created.recurrence)
        assertEquals(40, created.estimatedMinutes)
        assertEquals(nowMillis, created.createdAt)

        val update = toolService.propose(
            GoalTodoTools.UPDATE_TODO,
            """{"todoId":${created.id},"title":"整理错题本","goalId":null,"dueAt":null,"recurrence":"custom","customIntervalDays":3,"estimatedMinutes":null}""",
        )
        assertTrue(toolService.accept(update.id) is PendingActionResult.Applied)
        val updated = fixture.todoStore.loadAll().single()
        assertEquals("整理错题本", updated.title)
        assertNull(updated.goalId)
        assertNull(updated.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Custom, 3), updated.recurrence)
        assertNull(updated.estimatedMinutes)
        assertEquals(nowMillis, updated.updatedAt)
    }

    @Test
    fun completeTodoMarksCompletedAndCreatesNextRecurringOccurrence() = runBlocking {
        val recurring = Todo(
            id = 7,
            goalId = 1,
            title = "背单词",
            dueAt = LocalDateTime.of(2026, 12, 20, 20, 0),
            recurrence = RecurrenceRule(RecurrenceType.Daily),
            status = TodoStatus.Open,
            createdAt = 50L,
            updatedAt = 50L,
        )
        val fixture = Fixture(goals = listOf(seededGoal), todos = listOf(recurring))
        val toolService = service(fixture)

        val action = toolService.propose(GoalTodoTools.COMPLETE_TODO, """{"todoId":7}""")
        assertEquals(TodoStatus.Open, fixture.todoStore.loadAll().single().status)
        assertTrue(toolService.accept(action.id) is PendingActionResult.Applied)

        val todos = fixture.todoStore.loadAll()
        assertEquals(2, todos.size)
        val completed = todos.first { it.id == 7L }
        assertEquals(TodoStatus.Completed, completed.status)
        assertEquals(nowMillis, completed.completedAt)
        assertEquals(nowMillis, completed.updatedAt)
        val next = todos.first { it.id != 7L }
        assertEquals(TodoStatus.Open, next.status)
        assertEquals(LocalDateTime.of(2026, 12, 21, 20, 0), next.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Daily), next.recurrence)
        assertEquals(1L, next.goalId)
        assertNull(next.completedAt)

        val secondAccept = toolService.accept(action.id)
        assertTrue(secondAccept is PendingActionResult.AlreadyResolved)
        assertEquals(2, fixture.todoStore.loadAll().size)
    }

    @Test
    fun invalidArgumentsNonexistentIdsAndUnknownToolsPersistFailedActionsWithoutWrites() = runBlocking {
        val fixture = Fixture(goals = listOf(seededGoal))
        val toolService = service(fixture)

        val invalidGoal = toolService.propose(GoalTodoTools.CREATE_GOAL, """{"title":""}""")
        val missingGoal = toolService.propose(GoalTodoTools.UPDATE_GOAL, """{"goalId":999,"title":"x"}""")
        val missingTodo = toolService.propose(GoalTodoTools.COMPLETE_TODO, """{"todoId":999}""")
        val malformed = toolService.propose(GoalTodoTools.CREATE_TODO, "{not json")
        val unknown = toolService.propose("save_memory", """{"facts":[]}""")

        val actions = fixture.actionStore.loadAll()
        assertEquals(5, actions.size)
        assertTrue(actions.all { it.status == PendingActionStatus.Failed })
        assertTrue(actions.all { !it.errorDetail.isNullOrBlank() })
        assertTrue(malformed.errorDetail!!.contains("JSON"))
        assertTrue(unknown.errorDetail!!.contains("未知的工具"))
        assertEquals(listOf(seededGoal), fixture.goalStore.loadAll())
        assertTrue(fixture.todoStore.loadAll().isEmpty())

        val acceptFailed = toolService.accept(invalidGoal.id)
        assertTrue(acceptFailed is PendingActionResult.AlreadyResolved)
        val rejectFailed = toolService.reject(missingGoal.id)
        assertTrue(rejectFailed is PendingActionResult.AlreadyResolved)
        assertEquals(listOf(seededGoal), fixture.goalStore.loadAll())
        assertTrue(fixture.todoStore.loadAll().isEmpty())
    }

    @Test
    fun acceptRevalidatesCurrentStateAndFailsWithoutPartialWrites() = runBlocking {
        val fixture = Fixture(goals = listOf(seededGoal))
        val toolService = service(fixture)
        val action = toolService.propose(GoalTodoTools.UPDATE_GOAL, """{"goalId":1,"title":"新目标名"}""")

        fixture.goalStore.delete(seededGoal.id)
        val result = toolService.accept(action.id)

        assertTrue(result is PendingActionResult.Failed)
        val stored = fixture.actionStore.load(action.id)!!
        assertEquals(PendingActionStatus.Failed, stored.status)
        assertTrue(stored.errorDetail!!.contains("找不到 ID 为 1 的目标"))
        assertEquals(nowMillis, stored.resolvedAt)
        assertTrue(fixture.goalStore.loadAll().isEmpty())
        assertFalse(stored.errorDetail.isNullOrBlank())
    }
}
