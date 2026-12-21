package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomPendingActionStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingActionRoomPersistenceTest {
    @Test
    fun roomPendingActionStorePersistsPendingAndResolvedActionsWithCardMessages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-pending-actions-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val actionStore = RoomPendingActionStore(database)
            val messageStore = RoomMessageStore(database)
            assertTrue(actionStore.actions.first().isEmpty())

            val pending = actionStore.create(
                PendingAction(
                    toolName = GoalTodoTools.CREATE_GOAL,
                    argumentsJson = """{"title":"期末复习"}""",
                    title = "创建目标「期末复习」",
                    summary = "确认后会保存这个新目标。",
                    changes = listOf(
                        PendingActionChange("标题", after = "期末复习"),
                        PendingActionChange("状态", "进行中", "已完成"),
                    ),
                    status = PendingActionStatus.Pending,
                    createdAt = 100L,
                ),
            )
            assertTrue(pending.id > 0L)
            val card = messageStore.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = pending.title,
                    status = MessageStatus.Sent,
                    timestamp = 100L,
                    kind = MessageKind.ConfirmationCard,
                    pendingActionId = pending.id,
                ),
            )
            assertEquals(listOf(pending), actionStore.actions.first())
            assertEquals(pending, actionStore.load(pending.id))

            val applied = pending.copy(
                status = PendingActionStatus.Applied,
                resolvedAt = 200L,
            )
            actionStore.update(applied)

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreatedActions = RoomPendingActionStore(database)
            val recreatedMessages = RoomMessageStore(database)

            assertEquals(listOf(applied), recreatedActions.actions.first())
            assertEquals(applied, recreatedActions.load(applied.id))
            assertEquals(listOf(card), recreatedMessages.messages.first())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion3AddsPendingActionsAndMessageColumns() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v3-test-${System.nanoTime()}.db"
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
                "CREATE TABLE IF NOT EXISTS `goals` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`description` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`deadline` TEXT NOT NULL, " +
                    "`priority` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`template` TEXT, " +
                    "`subjects` TEXT NOT NULL, " +
                    "`dailyStudyMinutes` INTEGER, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `todos` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`goalId` INTEGER, " +
                    "`title` TEXT NOT NULL, " +
                    "`notes` TEXT NOT NULL, " +
                    "`dueAt` TEXT, " +
                    "`recurrenceType` TEXT NOT NULL, " +
                    "`customIntervalDays` INTEGER NOT NULL, " +
                    "`estimatedMinutes` INTEGER, " +
                    "`status` TEXT NOT NULL, " +
                    "`completedAt` INTEGER, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            legacy.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_todos_goalId` ON `todos` (`goalId`)",
            )
            legacy.execSQL(
                "INSERT INTO messages (role, content, status, timestamp) " +
                    "VALUES ('User', '迁移前消息', 'Sent', 456)",
            )
            legacy.version = 3
        } finally {
            legacy.close()
        }

        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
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
            assertEquals(MessageKind.Text, messages.single().kind)
            assertNull(messages.single().pendingActionId)

            val actionStore = RoomPendingActionStore(database)
            assertTrue(actionStore.actions.first().isEmpty())
            val created = actionStore.create(
                PendingAction(
                    toolName = GoalTodoTools.CREATE_TODO,
                    argumentsJson = """{"title":"迁移后待办"}""",
                    title = "创建待办「迁移后待办」",
                    summary = "确认后会添加一项新待办。",
                    changes = listOf(PendingActionChange("标题", after = "迁移后待办")),
                    status = PendingActionStatus.Pending,
                    createdAt = 789L,
                ),
            )
            assertEquals(created, actionStore.actions.first().single())

            val card = RoomMessageStore(database).append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = created.title,
                    timestamp = 790L,
                    kind = MessageKind.ConfirmationCard,
                    pendingActionId = created.id,
                ),
            )
            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            assertEquals(created, RoomPendingActionStore(database).load(created.id))
            val restoredMessages = RoomMessageStore(database).messages.first()
            assertEquals(2, restoredMessages.size)
            assertEquals(card, restoredMessages.last())
            assertEquals(MessageKind.ConfirmationCard, restoredMessages.last().kind)
            assertEquals(created.id, restoredMessages.last().pendingActionId)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun roomPendingActionStorePersistsPlanAdjustmentUndoSnapshotAndUndoneStatus() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-plan-undo-persistence-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val actionStore = RoomPendingActionStore(database)
            val applied = actionStore.create(
                PendingAction(
                    toolName = "update_supervision_plan",
                    argumentsJson = """{"changes":[]}""",
                    title = "调整今日督导计划",
                    summary = "已自动应用",
                    changes = listOf(PendingActionChange("问候 #1 · 意图", "计划", "进度")),
                    status = PendingActionStatus.Applied,
                    createdAt = 100L,
                    resolvedAt = 100L,
                    undoSnapshotJson = """{"date":"2026-12-20","checkins":[]}""",
                ),
            )
            assertEquals(applied, actionStore.load(applied.id))

            val undone = applied.copy(status = PendingActionStatus.Undone, resolvedAt = 200L)
            actionStore.update(undone)
            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val restored = RoomPendingActionStore(database).load(applied.id)
            assertEquals(undone, restored)
            assertEquals(PendingActionStatus.Undone, restored!!.status)
            assertEquals(applied.undoSnapshotJson, restored.undoSnapshotJson)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion6AddsUndoSnapshotColumnPreservingPendingActions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v6-${System.nanoTime()}.db"
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        try {
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `mentor_profile` (" +
                    "`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `relationship` TEXT NOT NULL, " +
                    "`personality` TEXT NOT NULL, `strictness` INTEGER NOT NULL, " +
                    "`speakingStyle` TEXT NOT NULL, `catchphrases` TEXT NOT NULL, " +
                    "`bannedWords` TEXT NOT NULL, `sampleMessages` TEXT NOT NULL, " +
                    "`identityNote` TEXT NOT NULL, `rawPromptOverride` TEXT NOT NULL, " +
                    "`safetyBoundaries` TEXT NOT NULL, `presetOrigin` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `messages` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `role` TEXT NOT NULL, " +
                    "`content` TEXT NOT NULL, `status` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, " +
                    "`promptTokens` INTEGER, `completionTokens` INTEGER, `totalTokens` INTEGER, " +
                    "`kind` TEXT NOT NULL DEFAULT 'Text', `pendingActionId` INTEGER, " +
                    "`isProactive` INTEGER NOT NULL DEFAULT 0)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `goals` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
                    "`description` TEXT NOT NULL, `category` TEXT NOT NULL, `deadline` TEXT NOT NULL, " +
                    "`priority` TEXT NOT NULL, `status` TEXT NOT NULL, `template` TEXT, " +
                    "`subjects` TEXT NOT NULL, `dailyStudyMinutes` INTEGER, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `todos` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goalId` INTEGER, " +
                    "`title` TEXT NOT NULL, `notes` TEXT NOT NULL, `dueAt` TEXT, " +
                    "`recurrenceType` TEXT NOT NULL, `customIntervalDays` INTEGER NOT NULL, " +
                    "`estimatedMinutes` INTEGER, `status` TEXT NOT NULL, `completedAt` INTEGER, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_todos_goalId` ON `todos` (`goalId`)")
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `pending_actions` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `toolName` TEXT NOT NULL, " +
                    "`argumentsJson` TEXT NOT NULL, `title` TEXT NOT NULL, `summary` TEXT NOT NULL, " +
                    "`changesJson` TEXT NOT NULL, `status` TEXT NOT NULL, `errorDetail` TEXT, " +
                    "`createdAt` INTEGER NOT NULL, `resolvedAt` INTEGER)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `supervision_plans` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                    "`generatedAt` INTEGER NOT NULL, `source` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
            )
            legacy.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_supervision_plans_date` " +
                    "ON `supervision_plans` (`date`)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `supervision_checkins` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` INTEGER NOT NULL, " +
                    "`windowStart` TEXT NOT NULL, `windowEnd` TEXT NOT NULL, `scheduledTime` TEXT, " +
                    "`intent` TEXT NOT NULL, `draft` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                    "`linkedTodoId` INTEGER, `skipReason` TEXT, `sentMessageId` INTEGER, " +
                    "`isFollowUp` INTEGER NOT NULL DEFAULT 0, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`planId`) REFERENCES `supervision_plans`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            legacy.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_supervision_checkins_planId` " +
                    "ON `supervision_checkins` (`planId`)",
            )
            legacy.execSQL(
                "INSERT INTO pending_actions (toolName, argumentsJson, title, summary, changesJson, status, createdAt) " +
                    "VALUES ('update_supervision_plan', '{}', '旧计划调整', '摘要', '[]', 'Applied', 300)",
            )
            legacy.version = 6
        } finally {
            legacy.close()
        }

        val database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
                MentorLoopDatabase.MIGRATION_6_7,
                MentorLoopDatabase.MIGRATION_7_8,
                MentorLoopDatabase.MIGRATION_8_9,
                MentorLoopDatabase.MIGRATION_9_10,
            )
            .build()
        try {
            val actionStore = RoomPendingActionStore(database)
            val migrated = actionStore.loadAll().single()
            assertEquals("旧计划调整", migrated.title)
            assertEquals(PendingActionStatus.Applied, migrated.status)
            assertNull(migrated.undoSnapshotJson)

            val updated = migrated.copy(
                status = PendingActionStatus.Undone,
                undoSnapshotJson = """{"date":"2026-12-20","checkins":[]}""",
                resolvedAt = 400L,
            )
            actionStore.update(updated)
            assertEquals(updated, RoomPendingActionStore(database).load(updated.id))
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
