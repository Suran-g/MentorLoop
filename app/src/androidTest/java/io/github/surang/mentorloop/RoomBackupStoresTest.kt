package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomConversationSummaryStore
import io.github.surang.mentorloop.data.RoomGoalStore
import io.github.surang.mentorloop.data.RoomImageStore
import io.github.surang.mentorloop.data.RoomMemoryFactStore
import io.github.surang.mentorloop.data.RoomMentorProfileStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomPendingActionStore
import io.github.surang.mentorloop.data.RoomSupervisionPlanStore
import io.github.surang.mentorloop.data.RoomTodoStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MentorProfile
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.ProcessedImage
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class RoomBackupStoresTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private var database: MentorLoopDatabase? = null
    private var databaseName: String? = null
    private var imagesDir: File? = null

    @After
    fun tearDown() {
        runCatching { database?.close() }
        databaseName?.let { runCatching { context.deleteDatabase(it) } }
        imagesDir?.let { runCatching { it.deleteRecursively() } }
    }

    @Test
    fun roomStoresReplaceAllPreservingIdsFkAndClearAllTables() = runBlocking {
        val name = "mentorloop-backup-test-${System.nanoTime()}.db"
        databaseName = name
        val db = Room.databaseBuilder(context, MentorLoopDatabase::class.java, name).build()
        database = db
        val dir = File(context.cacheDir, "backup-images-${System.nanoTime()}").apply { mkdirs() }
        imagesDir = dir
        val imageStore = RoomImageStore(db, dir)
        val profileStore = RoomMentorProfileStore(db)
        val goalStore = RoomGoalStore(db)
        val todoStore = RoomTodoStore(db)
        val messageStore = RoomMessageStore(db, imageStore)
        val actionStore = RoomPendingActionStore(db)
        val planStore = RoomSupervisionPlanStore(db)
        val memoryStore = RoomMemoryFactStore(db)
        val summaryStore = RoomConversationSummaryStore(db)

        val attachment = imageStore.storeProcessed(
            ProcessedImage(byteArrayOf(1, 2, 3), "image/jpeg", 10, 10),
            createdAt = 10L,
        )
        assertTrue(imageStore.exists(attachment.fileName))

        // Seed old data then replace with preserved explicit ids, including a goal-todo FK.
        goalStore.create(Goal(id = 1L, title = "旧目标", deadline = LocalDate.of(2027, 1, 1)))
        todoStore.create(Todo(id = 2L, goalId = 1L, title = "旧待办"))
        messageStore.append(
            ChatMessage(
                id = 3L,
                role = ChatRole.User,
                content = "旧消息",
                status = MessageStatus.Sent,
                timestamp = 1L,
                kind = MessageKind.Image,
                imageId = attachment.id,
            ),
        )
        actionStore.create(
            PendingAction(
                id = 4L,
                toolName = "create_todo",
                argumentsJson = "{}",
                title = "旧操作",
                summary = "旧摘要",
                createdAt = 1L,
            ),
        )
        memoryStore.insert(
            MemoryFact(
                id = 6L,
                category = MemoryCategory.Other,
                content = "旧记忆",
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )

        val newProfile = MentorProfile(
            name = "新导师",
            strictness = 5,
            presetOrigin = MentorPresetOrigin.GentleSenior,
            updatedAt = 700L,
        )
        val goal = Goal(
            id = 100L,
            title = "导入目标",
            deadline = LocalDate.of(2027, 3, 1),
            createdAt = 10L,
            updatedAt = 11L,
        )
        val todo = Todo(
            id = 200L,
            goalId = 100L,
            title = "导入待办",
            dueAt = LocalDateTime.of(2026, 12, 20, 18, 0),
            status = TodoStatus.Open,
            createdAt = 12L,
            updatedAt = 13L,
        )
        val message = ChatMessage(
            id = 300L,
            role = ChatRole.Mentor,
            content = "导入消息",
            status = MessageStatus.Sent,
            timestamp = 999L,
        )
        val action = PendingAction(
            id = 400L,
            toolName = "create_goal",
            argumentsJson = "{}",
            title = "导入操作",
            summary = "摘要",
            changes = listOf(PendingActionChange(label = "标题", after = "导入目标")),
            status = PendingActionStatus.Applied,
            createdAt = 14L,
            resolvedAt = 15L,
        )
        val plan = SupervisionPlan(
            id = 600L,
            date = LocalDate.of(2026, 12, 20),
            generatedAt = 16L,
            source = PlanSource.Fallback,
            status = PlanStatus.Active,
            checkins = listOf(
                SupervisionCheckin(
                    id = 601L,
                    windowStart = LocalTime.of(7, 30),
                    windowEnd = LocalTime.of(9, 30),
                    scheduledTime = LocalTime.of(8, 15),
                    intent = CheckinIntent.Plan,
                    draft = "导入草稿",
                    status = CheckinStatus.Scheduled,
                    createdAt = 17L,
                    updatedAt = 18L,
                ),
            ),
            createdAt = 16L,
            updatedAt = 18L,
        )
        val fact = MemoryFact(
            id = 500L,
            category = MemoryCategory.Subject,
            content = "导入记忆",
            createdAt = 19L,
            updatedAt = 20L,
        )
        val summary = ConversationSummary("导入摘要", 300L, 21L)

        messageStore.replaceAll(listOf(message))
        actionStore.replaceAll(listOf(action))
        memoryStore.replaceAll(listOf(fact))
        planStore.replaceAll(listOf(plan))
        summaryStore.clear()
        summaryStore.save(summary)
        todoStore.replaceAll(emptyList())
        goalStore.replaceAll(listOf(goal))
        todoStore.replaceAll(listOf(todo))
        profileStore.save(newProfile)

        assertEquals(listOf(goal), goalStore.loadAll())
        assertEquals(listOf(todo), todoStore.loadAll())
        assertEquals(listOf(message), messageStore.messages.first())
        assertEquals(listOf(action), actionStore.loadAll())
        assertEquals(listOf(plan), planStore.plans.first())
        assertEquals(listOf(fact), memoryStore.loadAll())
        assertEquals(summary, summaryStore.load())
        assertEquals(newProfile, profileStore.profile.first())

        // Clear every Room table and all image files, including orphan files.
        File(dir, "orphan.jpg").writeBytes(byteArrayOf(9))
        messageStore.clear()
        actionStore.clear()
        memoryStore.clear()
        planStore.clear()
        summaryStore.clear()
        todoStore.clear()
        goalStore.clear()
        profileStore.clear()
        imageStore.clearAll()

        assertTrue(goalStore.loadAll().isEmpty())
        assertTrue(todoStore.loadAll().isEmpty())
        assertTrue(messageStore.messages.first().isEmpty())
        assertTrue(actionStore.loadAll().isEmpty())
        assertTrue(planStore.plans.first().isEmpty())
        assertTrue(memoryStore.loadAll().isEmpty())
        assertNull(summaryStore.load())
        assertEquals(MentorPresets.strictCoach(), profileStore.profile.first())
        assertFalse(imageStore.exists(attachment.fileName))
        assertTrue(imageStore.attachments.first().isEmpty())
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }
}
