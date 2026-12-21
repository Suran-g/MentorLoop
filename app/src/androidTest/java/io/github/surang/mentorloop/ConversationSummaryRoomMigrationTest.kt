package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomConversationSummaryStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.domain.model.ConversationSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationSummaryRoomMigrationTest {
    @Test
    fun roomConversationSummaryStorePersistsAcrossDatabaseRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-summary-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val store = RoomConversationSummaryStore(database)
            assertNull(store.summary.first())

            val first = ConversationSummary(
                content = "第一版滚动摘要",
                lastCoveredMessageId = 12L,
                updatedAt = 1_700_000_000_000L,
            )
            store.save(first)
            assertEquals(first, store.load())
            assertEquals(first, store.summary.first())

            val second = ConversationSummary(
                content = "更新后的滚动摘要",
                lastCoveredMessageId = 24L,
                updatedAt = 1_700_000_100_000L,
            )
            store.save(second)
            assertEquals(second, store.summary.first())

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreated = RoomConversationSummaryStore(database)
            assertEquals(second, recreated.load())
            assertEquals(second, recreated.summary.first())

            recreated.clear()
            assertNull(recreated.load())
            assertNull(recreated.summary.first())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFromVersion8CreatesSummaryTablePreservingConversationData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v8-${System.nanoTime()}.db"
        createLegacyVersion8Database(context, databaseName)

        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
                MentorLoopDatabase.MIGRATION_8_9,
                MentorLoopDatabase.MIGRATION_9_10,
            )
            .build()
        try {
            val messageStore = RoomMessageStore(database)
            val migrated = messageStore.messages.first()
            assertEquals(1, migrated.size)
            assertEquals("迁移前消息", migrated.single().content)

            val summaryStore = RoomConversationSummaryStore(database)
            assertNull(summaryStore.load())
            val summary = ConversationSummary(
                content = "迁移后的滚动摘要",
                lastCoveredMessageId = migrated.single().id,
                updatedAt = 555L,
            )
            summaryStore.save(summary)
            assertEquals(summary, summaryStore.summary.first())

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            assertEquals(summary, RoomConversationSummaryStore(database).load())
            assertEquals(
                listOf("迁移前消息"),
                RoomMessageStore(database).messages.first().map { it.content },
            )
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }

    private fun createLegacyVersion8Database(context: Context, databaseName: String) {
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
                "INSERT INTO messages (role, content, status, timestamp, kind) " +
                    "VALUES ('User', '迁移前消息', 'Sent', 456, 'Text')",
            )
            legacy.version = 8
        } finally {
            legacy.close()
        }
    }
}
