package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomGoalStore
import io.github.surang.mentorloop.data.RoomMentorProfileStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomTodoStore
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class GoalTodoRoomPersistenceTest {
    @Test
    fun roomGoalAndTodoStoresPersistAcrossRecreationAndCascadeDelete() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-goals-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val goals = RoomGoalStore(database)
            val todos = RoomTodoStore(database)
            assertTrue(goals.goals.first().isEmpty())
            assertTrue(todos.todos.first().isEmpty())

            val goal = goals.create(
                Goal(
                    title = "持久化目标",
                    description = "备注",
                    category = "数学",
                    deadline = LocalDate.of(2027, 1, 10),
                    priority = GoalPriority.High,
                    status = GoalStatus.Active,
                    template = GoalTemplateKind.ExamPrep,
                    subjects = listOf("数学", "物理"),
                    dailyStudyMinutes = 60,
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
            assertTrue(goal.id > 0L)
            val linked = todos.create(
                Todo(
                    goalId = goal.id,
                    title = "每日复习",
                    notes = "教材第三章",
                    dueAt = LocalDateTime.of(2026, 12, 20, 19, 0),
                    recurrence = RecurrenceRule(RecurrenceType.Custom, customIntervalDays = 3),
                    estimatedMinutes = 45,
                    createdAt = 200L,
                    updatedAt = 200L,
                ),
            )
            val standalone = todos.create(
                Todo(
                    title = "独立待办",
                    createdAt = 300L,
                    updatedAt = 300L,
                ),
            )
            assertEquals(listOf(goal), goals.goals.first())
            assertEquals(setOf(linked, standalone), todos.todos.first().toSet())

            val completed = linked.copy(
                status = TodoStatus.Completed,
                completedAt = 400L,
                updatedAt = 400L,
            )
            todos.update(completed)
            val updatedGoal = goal.copy(
                title = "改名目标",
                status = GoalStatus.Archived,
                updatedAt = 500L,
            )
            goals.update(updatedGoal)

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreatedGoals = RoomGoalStore(database)
            val recreatedTodos = RoomTodoStore(database)
            assertEquals(updatedGoal, recreatedGoals.goals.first().single())
            val restoredTodo = recreatedTodos.todos.first().first { it.id == completed.id }
            assertEquals(completed, restoredTodo)
            assertEquals(RecurrenceRule(RecurrenceType.Custom, 3), restoredTodo.recurrence)
            assertEquals(completed, recreatedTodos.todos.first().first { it.id == completed.id })

            // Deleting the goal cascades its linked todo but leaves standalone todos.
            recreatedGoals.delete(goal.id)
            assertTrue(recreatedGoals.goals.first().isEmpty())
            assertEquals(listOf(standalone), recreatedTodos.todos.first())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion2CreatesGoalTodoTablesAndKeepsExistingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-test-${System.nanoTime()}.db"
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        try {
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `mentor_profile` (" +
                    "`id` INTEGER NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`relationship` TEXT NOT NULL, " +
                    "`personality` TEXT NOT NULL, " +
                    "`strictness` INTEGER NOT NULL, " +
                    "`speakingStyle` TEXT NOT NULL, " +
                    "`catchphrases` TEXT NOT NULL, " +
                    "`bannedWords` TEXT NOT NULL, " +
                    "`sampleMessages` TEXT NOT NULL, " +
                    "`identityNote` TEXT NOT NULL, " +
                    "`rawPromptOverride` TEXT NOT NULL, " +
                    "`safetyBoundaries` TEXT NOT NULL, " +
                    "`presetOrigin` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `messages` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`role` TEXT NOT NULL, " +
                    "`content` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`promptTokens` INTEGER, " +
                    "`completionTokens` INTEGER, " +
                    "`totalTokens` INTEGER)",
            )
            legacy.execSQL(
                "INSERT INTO mentor_profile (" +
                    "id, name, relationship, personality, strictness, speakingStyle, " +
                    "catchphrases, bannedWords, sampleMessages, identityNote, " +
                    "rawPromptOverride, safetyBoundaries, presetOrigin, updatedAt" +
                    ") VALUES (1, '旧导师', '学长', '耐心', 3, '直接', '', '', '', '', '', '不羞辱', 'GentleSenior', 123)",
            )
            legacy.execSQL(
                "INSERT INTO messages (role, content, status, timestamp) " +
                    "VALUES ('User', '迁移前消息', 'Sent', 456)",
            )
            legacy.version = 2
        } finally {
            legacy.close()
        }

        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
                MentorLoopDatabase.MIGRATION_2_3,
                MentorLoopDatabase.MIGRATION_3_4,
                MentorLoopDatabase.MIGRATION_4_5,
                MentorLoopDatabase.MIGRATION_5_6,
                MentorLoopDatabase.MIGRATION_6_7,
                MentorLoopDatabase.MIGRATION_7_8,
                MentorLoopDatabase.MIGRATION_8_9,
                MentorLoopDatabase.MIGRATION_9_10,
            )
            .build()
        try {
            val messages = RoomMessageStore(database).messages.first()
            assertEquals(1, messages.size)
            assertEquals("迁移前消息", messages.single().content)
            val profile = RoomMentorProfileStore(database).profile.first()
            assertEquals("旧导师", profile.name)
            assertEquals(123L, profile.updatedAt)

            val goals = RoomGoalStore(database)
            val todos = RoomTodoStore(database)
            val goal = goals.create(
                Goal(
                    title = "迁移后目标",
                    deadline = LocalDate.of(2027, 1, 1),
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
            val todo = todos.create(
                Todo(
                    goalId = goal.id,
                    title = "迁移后待办",
                    recurrence = RecurrenceRule(RecurrenceType.Weekly),
                    createdAt = 2L,
                    updatedAt = 2L,
                ),
            )
            assertEquals("迁移后目标", goals.goals.first().single().title)
            assertEquals("迁移后待办", todos.todos.first().single().title)
            assertEquals(goal.id, todo.goalId)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
