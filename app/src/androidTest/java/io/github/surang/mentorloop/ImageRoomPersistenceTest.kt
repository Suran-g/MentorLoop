package io.github.surang.mentorloop

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomImageStore
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.ProcessedImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImageRoomPersistenceTest {
    @Test
    fun roomImageStorePersistsAttachmentsAndCascadesDeletionWhenUnreferenced() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-images-test-${System.nanoTime()}.db"
        val imagesDir = File(context.cacheDir, "mentorloop-images-${System.nanoTime()}")
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .build()
        try {
            val imageStore = RoomImageStore(database, imagesDir)
            var messageStore = RoomMessageStore(database, imageStore)
            val processed = ProcessedImage(
                bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3),
                mimeType = "image/jpeg",
                width = 1300,
                height = 900,
            )
            val attachment = imageStore.storeProcessed(processed, createdAt = 555L)
            assertTrue(attachment.id > 0L)
            assertTrue(imageStore.exists(attachment.fileName))
            assertArrayEquals(processed.bytes, imageStore.readBytes(attachment.fileName))
            assertEquals(listOf(attachment), imageStore.attachments.first())

            val first = messageStore.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "图片一",
                    timestamp = 10L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            )
            val second = messageStore.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "图片二",
                    timestamp = 20L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            )

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
                .build()
            val recreatedImageStore = RoomImageStore(database, imagesDir)
            messageStore = RoomMessageStore(database, recreatedImageStore)
            assertEquals(listOf(first, second), messageStore.messages.first())
            assertEquals(listOf(attachment), recreatedImageStore.attachments.first())
            assertEquals(attachment, recreatedImageStore.getAttachment(attachment.id))
            assertArrayEquals(processed.bytes, recreatedImageStore.readBytes(attachment.fileName))

            messageStore.delete(first.id)
            assertTrue(recreatedImageStore.exists(attachment.fileName))
            assertEquals(listOf(second), messageStore.messages.first())

            messageStore.delete(second.id)
            assertFalse(recreatedImageStore.exists(attachment.fileName))
            assertNull(recreatedImageStore.getAttachment(attachment.id))
            assertTrue(recreatedImageStore.attachments.first().isEmpty())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
            imagesDir.deleteRecursively()
        }
    }

    @Test
    fun migrationFromVersion7AddsImageTableAndMessageImageIdColumnPreservingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-migration-v7-${System.nanoTime()}.db"
        createLegacyVersion7Database(context, databaseName)
        val imagesDir = File(context.cacheDir, "mentorloop-migration-v7-images-${System.nanoTime()}")
        val database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName)
            .addMigrations(
                MentorLoopDatabase.MIGRATION_7_8,
                MentorLoopDatabase.MIGRATION_8_9,
                MentorLoopDatabase.MIGRATION_9_10,
            )
            .build()
        try {
            val imageStore = RoomImageStore(database, imagesDir)
            val messageStore = RoomMessageStore(database, imageStore)
            val migrated = messageStore.messages.first()
            assertEquals(1, migrated.size)
            assertEquals("迁移前消息", migrated.single().content)
            assertEquals(MessageKind.Text, migrated.single().kind)
            assertNull(migrated.single().imageId)
            assertTrue(imageStore.attachments.first().isEmpty())

            val attachment = imageStore.storeProcessed(
                ProcessedImage(
                    bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9),
                    mimeType = "image/jpeg",
                    width = 100,
                    height = 80,
                ),
                createdAt = 777L,
            )
            val imageMessage = messageStore.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "迁移后的图片",
                    timestamp = 888L,
                    kind = MessageKind.Image,
                    imageId = attachment.id,
                ),
            )
            assertEquals(imageMessage, messageStore.messages.first().last())
            assertEquals(attachment, imageStore.getAttachment(attachment.id))
            assertTrue(imageStore.exists(attachment.fileName))
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
            imagesDir.deleteRecursively()
        }
    }

    private fun createLegacyVersion7Database(context: Context, databaseName: String) {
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
                "INSERT INTO messages (role, content, status, timestamp, kind) " +
                    "VALUES ('Mentor', '迁移前消息', 'Sent', 456, 'Text')",
            )
            legacy.version = 7
        } finally {
            legacy.close()
        }
    }
}
