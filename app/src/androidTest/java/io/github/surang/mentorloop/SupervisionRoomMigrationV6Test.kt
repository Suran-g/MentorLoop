package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomPendingActionStore
import io.github.surang.mentorloop.data.RoomSupervisionPlanStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.TokenUsage
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SupervisionRoomMigrationV6Test {
    @Test
    fun roomV6PersistsProactiveMessagesAndCheckinSchedulingFieldsAcrossRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-v6-persistence-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val messageStore = RoomMessageStore(database)
            val proactive = messageStore.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "主动问候",
                    status = MessageStatus.Sent,
                    timestamp = 1234L,
                    tokenUsage = TokenUsage(1, 2, 3),
                    isProactive = true,
                ),
            )
            val user = messageStore.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "普通消息",
                    status = MessageStatus.Sent,
                    timestamp = 1235L,
                ),
            )
            assertTrue(proactive.isProactive)
            assertFalse(user.isProactive)

            val planStore = RoomSupervisionPlanStore(database)
            val saved = planStore.save(
                SupervisionPlan(
                    date = LocalDate.of(2026, 12, 20),
                    generatedAt = 10L,
                    source = PlanSource.Ai,
                    status = PlanStatus.Active,
                    checkins = listOf(
                        SupervisionCheckin(
                            windowStart = LocalTime.of(7, 30),
                            windowEnd = LocalTime.of(9, 30),
                            scheduledTime = LocalTime.of(8, 17),
                            intent = CheckinIntent.Plan,
                            draft = "早间问候",
                            status = CheckinStatus.Sent,
                            linkedTodoId = 5L,
                            sentMessageId = proactive.id,
                            isFollowUp = false,
                            createdAt = 10L,
                            updatedAt = 20L,
                        ),
                        SupervisionCheckin(
                            windowStart = LocalTime.of(10, 0),
                            windowEnd = LocalTime.of(10, 15),
                            scheduledTime = LocalTime.of(10, 0),
                            intent = CheckinIntent.FollowUp,
                            draft = "跟进问候",
                            status = CheckinStatus.Skipped,
                            skipReason = "linked_todo_completed",
                            isFollowUp = true,
                            createdAt = 11L,
                            updatedAt = 21L,
                        ),
                    ),
                    createdAt = 10L,
                    updatedAt = 20L,
                ),
            )
            assertEquals(proactive.id, saved.checkins.first { !it.isFollowUp }.sentMessageId)
            assertEquals(5L, saved.checkins.first { !it.isFollowUp }.linkedTodoId)
            assertEquals("linked_todo_completed", saved.checkins.first { it.isFollowUp }.skipReason)
            assertTrue(saved.checkins.first { it.isFollowUp }.isFollowUp)

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreatedMessages = RoomMessageStore(database).messages.first()
            assertEquals(listOf(proactive, user), recreatedMessages)
            assertTrue(recreatedMessages.first().isProactive)
            assertFalse(recreatedMessages.last().isProactive)
            assertEquals(saved, RoomSupervisionPlanStore(database).loadPlan(LocalDate.of(2026, 12, 20)))
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion5AddsProactiveAndSchedulingColumnsPreservingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v5-${System.nanoTime()}.db"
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
                    "`kind` TEXT NOT NULL DEFAULT 'Text', `pendingActionId` INTEGER)",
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
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`planId`) REFERENCES `supervision_plans`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE)",
            )
            legacy.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_supervision_checkins_planId` " +
                    "ON `supervision_checkins` (`planId`)",
            )
            legacy.execSQL(
                "INSERT INTO messages (role, content, status, timestamp, kind) " +
                    "VALUES ('Mentor', '迁移前消息', 'Sent', 456, 'Text')",
            )
            legacy.execSQL(
                "INSERT INTO pending_actions (toolName, argumentsJson, title, summary, changesJson, status, createdAt) " +
                    "VALUES ('create_goal', '{}', '待确认目标', '摘要', '[]', 'Pending', 300)",
            )
            legacy.execSQL(
                "INSERT INTO supervision_plans (date, generatedAt, source, status, createdAt, updatedAt) " +
                    "VALUES ('2026-12-20', 10, 'Fallback', 'Active', 10, 10)",
            )
            legacy.execSQL(
                "INSERT INTO supervision_checkins (planId, windowStart, windowEnd, scheduledTime, intent, draft, status, createdAt, updatedAt) " +
                    "VALUES (1, '07:30', '09:30', '08:15', 'Plan', '旧计划', 'Scheduled', 10, 10)",
            )
            legacy.version = 5
        } finally {
            legacy.close()
        }

        val database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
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
            assertFalse(messages.single().isProactive)

            val pendingActions = RoomPendingActionStore(database).actions.first()
            assertEquals(1, pendingActions.size)
            assertEquals("待确认目标", pendingActions.single().title)
            assertEquals(PendingActionStatus.Pending, pendingActions.single().status)

            val planStore = RoomSupervisionPlanStore(database)
            val migratedPlan = planStore.loadPlan(LocalDate.of(2026, 12, 20))!!
            val migratedCheckin = migratedPlan.checkins.single()
            assertEquals(LocalTime.of(8, 15), migratedCheckin.scheduledTime)
            assertEquals(CheckinStatus.Scheduled, migratedCheckin.status)
            assertNull(migratedCheckin.linkedTodoId)
            assertNull(migratedCheckin.skipReason)
            assertNull(migratedCheckin.sentMessageId)
            assertFalse(migratedCheckin.isFollowUp)

            val proactive = RoomMessageStore(database).append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "迁移后的主动消息",
                    status = MessageStatus.Sent,
                    timestamp = 999L,
                    isProactive = true,
                ),
            )
            val updatedPlan = planStore.save(
                migratedPlan.copy(
                    checkins = migratedPlan.checkins.map {
                        it.copy(
                            status = CheckinStatus.Sent,
                            linkedTodoId = 7L,
                            sentMessageId = proactive.id,
                            updatedAt = 999L,
                        )
                    },
                ),
            )
            assertEquals(proactive.id, updatedPlan.checkins.single().sentMessageId)
            assertEquals(7L, updatedPlan.checkins.single().linkedTodoId)
            assertTrue(RoomMessageStore(database).messages.first().last().isProactive)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
