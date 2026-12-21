package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.data.RoomSupervisionPlanStore
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SupervisionPlanRoomPersistenceTest {
    @Test
    fun roomPlanStorePersistsCheckinsAcrossRecreationAndReplacesSameDate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-plan-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName).build()
        try {
            val store = RoomSupervisionPlanStore(database)
            assertTrue(store.plans.first().isEmpty())

            val draftPlan = SupervisionPlan(
                date = LocalDate.of(2026, 12, 20),
                generatedAt = 1000L,
                source = PlanSource.Ai,
                status = PlanStatus.Active,
                checkins = listOf(
                    SupervisionCheckin(
                        windowStart = LocalTime.of(7, 30),
                        windowEnd = LocalTime.of(9, 30),
                        scheduledTime = null,
                        intent = CheckinIntent.Plan,
                        draft = "早上先复习",
                        status = CheckinStatus.Planned,
                        createdAt = 1000L,
                        updatedAt = 1000L,
                    ),
                    SupervisionCheckin(
                        windowStart = LocalTime.of(20, 30),
                        windowEnd = LocalTime.of(22, 30),
                        scheduledTime = LocalTime.of(21, 6),
                        intent = CheckinIntent.Review,
                        draft = "晚上回顾",
                        status = CheckinStatus.Planned,
                        createdAt = 1001L,
                        updatedAt = 1002L,
                    ),
                ),
                createdAt = 1000L,
                updatedAt = 1000L,
            )
            val saved = store.save(draftPlan)
            assertTrue(saved.id > 0L)
            assertTrue(saved.checkins.all { it.id > 0L })
            assertNull(saved.checkins.first().scheduledTime)
            assertEquals(LocalTime.of(21, 6), saved.checkins[1].scheduledTime)
            assertEquals(saved, store.loadPlan(draftPlan.date))
            assertEquals(listOf(saved), store.plans.first())
            assertEquals(saved, store.observePlan(draftPlan.date).first())

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName).build()
            val recreated = RoomSupervisionPlanStore(database)
            assertEquals(saved, recreated.loadPlan(draftPlan.date))

            // Editing preserves the plan and check-in identities while updating fields.
            val edited = saved.copy(
                checkins = saved.checkins.mapIndexed { index, checkin ->
                    if (index == 0) {
                        checkin.copy(
                            windowStart = LocalTime.of(8, 0),
                            windowEnd = LocalTime.of(9, 0),
                            intent = CheckinIntent.Progress,
                            updatedAt = 2000L,
                        )
                    } else {
                        checkin
                    }
                },
                updatedAt = 2000L,
            )
            val savedEdit = recreated.save(edited)
            assertEquals(saved.id, savedEdit.id)
            assertEquals(saved.checkins[0].id, savedEdit.checkins[0].id)
            assertEquals(LocalTime.of(8, 0), savedEdit.checkins[0].windowStart)
            assertEquals(CheckinIntent.Progress, savedEdit.checkins[0].intent)
            assertEquals(savedEdit, recreated.loadPlan(draftPlan.date))

            // Regenerating replaces the existing plan for the same local date.
            val regenerated = draftPlan.copy(
                generatedAt = 3000L,
                source = PlanSource.Fallback,
                checkins = listOf(
                    SupervisionCheckin(
                        windowStart = LocalTime.of(7, 45),
                        windowEnd = LocalTime.of(8, 45),
                        scheduledTime = null,
                        intent = CheckinIntent.Plan,
                        draft = "重新生成的计划",
                        status = CheckinStatus.Planned,
                        createdAt = 3000L,
                        updatedAt = 3000L,
                    ),
                ),
                createdAt = 3000L,
                updatedAt = 3000L,
            )
            val savedRegeneration = recreated.save(regenerated)
            assertEquals(saved.id, savedRegeneration.id)
            assertTrue(savedRegeneration.checkins.single().id > 0L)
            val allPlans = recreated.plans.first()
            assertEquals(1, allPlans.size)
            assertEquals(savedRegeneration, allPlans.single())
            assertEquals(PlanSource.Fallback, allPlans.single().source)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion4AddsSupervisionTablesAndPreservesExistingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v4-plan-${System.nanoTime()}.db"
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
                "INSERT INTO messages (role, content, status, timestamp, kind) " +
                    "VALUES ('User', '迁移前消息', 'Sent', 456, 'Text')",
            )
            legacy.version = 4
        } finally {
            legacy.close()
        }

        val database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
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

            val planStore = RoomSupervisionPlanStore(database)
            assertTrue(planStore.plans.first().isEmpty())
            val saved = planStore.save(
                SupervisionPlan(
                    date = LocalDate.of(2026, 12, 21),
                    generatedAt = 10L,
                    source = PlanSource.Fallback,
                    status = PlanStatus.Active,
                    checkins = listOf(
                        SupervisionCheckin(
                            windowStart = LocalTime.of(7, 30),
                            windowEnd = LocalTime.of(9, 30),
                            intent = CheckinIntent.Plan,
                            draft = "迁移后的计划",
                            createdAt = 10L,
                            updatedAt = 10L,
                        ),
                    ),
                    createdAt = 10L,
                    updatedAt = 10L,
                ),
            )
            assertEquals(saved, planStore.loadPlan(LocalDate.of(2026, 12, 21)))
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
