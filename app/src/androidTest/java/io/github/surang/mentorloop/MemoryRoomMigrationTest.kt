package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.InMemoryMessageStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomConversationSummaryStore
import io.github.surang.mentorloop.data.RoomMemoryFactStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFactInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemoryRoomMigrationTest {
    @Test
    fun roomMemoryStoreUpsertsUpdatesDeletesClearsAndPersistsAcrossRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-memory-store-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val store = RoomMemoryFactStore(database)
            assertTrue(store.facts.first().isEmpty())

            val first = store.upsert(
                input = MemoryFactInput(MemoryCategory.ExamDate, " 2027 年 1 月 12 日期末考试 "),
                sourceMessageId = 10L,
                nowMillis = 1_000L,
            )
            assertTrue(first.created)
            assertEquals("2027 年 1 月 12 日期末考试", first.fact.content)
            assertEquals(10L, first.fact.sourceMessageId)
            assertEquals(1_000L, first.fact.createdAt)
            assertEquals(1_000L, first.fact.updatedAt)
            assertTrue(first.fact.id > 0L)

            val duplicate = store.upsert(
                input = MemoryFactInput(MemoryCategory.ExamDate, "2027  年 1 月 12 日期末考试"),
                sourceMessageId = 20L,
                nowMillis = 2_000L,
            )
            assertTrue(!duplicate.created)
            assertEquals(first.fact.id, duplicate.fact.id)
            assertEquals(1, store.facts.first().size)
            assertEquals(1_000L, duplicate.fact.createdAt)
            assertEquals(2_000L, duplicate.fact.updatedAt)
            assertEquals(20L, duplicate.fact.sourceMessageId)
            assertEquals("2027 年 1 月 12 日期末考试", duplicate.previousContent)

            val second = store.upsert(
                input = MemoryFactInput(MemoryCategory.Weakness, "条件概率"),
                sourceMessageId = null,
                nowMillis = 3_000L,
            )
            assertTrue(second.created)
            assertEquals(2, store.facts.first().size)

            val edited = first.fact.copy(
                category = MemoryCategory.Subject,
                content = "线性代数",
                updatedAt = 4_000L,
            )
            store.update(edited)
            assertEquals(edited, store.findByKey(MemoryCategory.Subject, "线性代数"))
            assertNull(store.findByKey(MemoryCategory.ExamDate, "2027 年 1 月 12 日期末考试"))

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreated = RoomMemoryFactStore(database)
            assertEquals(2, recreated.loadAll().size)
            assertEquals(edited, recreated.findByKey(MemoryCategory.Subject, "线性代数"))
            assertEquals(second.fact, recreated.findByKey(MemoryCategory.Weakness, "条件概率"))

            recreated.delete(second.fact.id)
            assertEquals(listOf(edited), recreated.facts.first())
            recreated.clear()
            assertTrue(recreated.facts.first().isEmpty())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion9CreatesMemoryTablePreservingConversationAndSummary() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v9-${System.nanoTime()}.db"
        createLegacyVersion9Database(context, databaseName)

        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(MentorLoopDatabase.MIGRATION_9_10)
            .build()
        try {
            val messages = RoomMessageStore(database).messages.first()
            assertEquals(1, messages.size)
            assertEquals("迁移前消息", messages.single().content)
            assertEquals(456L, messages.single().timestamp)
            assertEquals(
                "迁移前摘要",
                RoomConversationSummaryStore(database).load()?.content,
            )

            val memoryStore = RoomMemoryFactStore(database)
            assertTrue(memoryStore.facts.first().isEmpty())
            val saved = memoryStore.upsert(
                input = MemoryFactInput(MemoryCategory.Preference, "晚上更适合做整块练习"),
                sourceMessageId = messages.single().id,
                nowMillis = 999L,
            )
            assertTrue(saved.created)
            assertEquals(
                listOf(saved.fact),
                memoryStore.facts.first(),
            )
            val duplicate = memoryStore.upsert(
                input = MemoryFactInput(MemoryCategory.Preference, " 晚上更适合做整块练习 "),
                sourceMessageId = null,
                nowMillis = 1_000L,
            )
            assertEquals(saved.fact.id, duplicate.fact.id)
            assertEquals(1, memoryStore.loadAll().size)
            assertEquals(999L, duplicate.fact.createdAt)
            assertEquals(1_000L, duplicate.fact.updatedAt)
            assertEquals(messages.single().id, duplicate.fact.sourceMessageId)

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val persisted = RoomMemoryFactStore(database)
            assertEquals(duplicate.fact, persisted.loadAll().single())
            assertEquals(
                listOf("迁移前消息"),
                RoomMessageStore(database).messages.first().map { it.content },
            )
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    private fun createLegacyVersion9Database(context: Context, databaseName: String) {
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
                    "`isProactive` INTEGER NOT NULL DEFAULT 0, `imageId` INTEGER)",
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
                    "`createdAt` INTEGER NOT NULL, `resolvedAt` INTEGER, `undoSnapshotJson` TEXT)",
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
                "CREATE TABLE IF NOT EXISTS `image_attachments` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fileName` TEXT NOT NULL, " +
                    "`mimeType` TEXT NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, " +
                    "`sizeBytes` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
            )
            legacy.execSQL(
                "CREATE TABLE IF NOT EXISTS `conversation_summary` (" +
                    "`id` INTEGER NOT NULL, `content` TEXT NOT NULL, " +
                    "`lastCoveredMessageId` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
            legacy.execSQL(
                "INSERT INTO messages (role, content, status, timestamp, kind) " +
                    "VALUES ('User', '迁移前消息', 'Sent', 456, 'Text')",
            )
            legacy.execSQL(
                "INSERT INTO conversation_summary (id, content, lastCoveredMessageId, updatedAt) " +
                    "VALUES (1, '迁移前摘要', 1, 500)",
            )
            legacy.version = 9
        } finally {
            legacy.close()
        }
    }
}
