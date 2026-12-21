package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MentorProfileEntity::class,
        MessageEntity::class,
        GoalEntity::class,
        TodoEntity::class,
        PendingActionEntity::class,
        SupervisionPlanEntity::class,
        SupervisionCheckinEntity::class,
        ImageAttachmentEntity::class,
        ConversationSummaryEntity::class,
        MemoryFactEntity::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class MentorLoopDatabase : RoomDatabase() {
    abstract fun mentorProfileDao(): MentorProfileDao

    abstract fun messageDao(): MessageDao

    abstract fun imageAttachmentDao(): ImageAttachmentDao

    abstract fun goalDao(): GoalDao

    abstract fun todoDao(): TodoDao

    abstract fun pendingActionDao(): PendingActionDao

    abstract fun supervisionPlanDao(): SupervisionPlanDao

    abstract fun conversationSummaryDao(): ConversationSummaryDao

    abstract fun memoryFactDao(): MemoryFactDao

    companion object {
        @Volatile
        private var instance: MentorLoopDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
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
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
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
                db.execSQL(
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
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_todos_goalId` ON `todos` (`goalId`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending_actions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`toolName` TEXT NOT NULL, " +
                        "`argumentsJson` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`summary` TEXT NOT NULL, " +
                        "`changesJson` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`errorDetail` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`resolvedAt` INTEGER)",
                )
                db.execSQL(
                    "ALTER TABLE `messages` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'Text'",
                )
                db.execSQL(
                    "ALTER TABLE `messages` ADD COLUMN `pendingActionId` INTEGER",
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `supervision_plans` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`generatedAt` INTEGER NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_supervision_plans_date` " +
                        "ON `supervision_plans` (`date`)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `supervision_checkins` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`planId` INTEGER NOT NULL, " +
                        "`windowStart` TEXT NOT NULL, " +
                        "`windowEnd` TEXT NOT NULL, " +
                        "`scheduledTime` TEXT, " +
                        "`intent` TEXT NOT NULL, " +
                        "`draft` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`planId`) REFERENCES `supervision_plans`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_supervision_checkins_planId` " +
                        "ON `supervision_checkins` (`planId`)",
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `messages` ADD COLUMN `isProactive` INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE `supervision_checkins` ADD COLUMN `linkedTodoId` INTEGER",
                )
                db.execSQL(
                    "ALTER TABLE `supervision_checkins` ADD COLUMN `skipReason` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `supervision_checkins` ADD COLUMN `sentMessageId` INTEGER",
                )
                db.execSQL(
                    "ALTER TABLE `supervision_checkins` ADD COLUMN `isFollowUp` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `pending_actions` ADD COLUMN `undoSnapshotJson` TEXT",
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `image_attachments` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, " +
                        "`mimeType` TEXT NOT NULL, " +
                        "`width` INTEGER NOT NULL, " +
                        "`height` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "ALTER TABLE `messages` ADD COLUMN `imageId` INTEGER",
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `conversation_summary` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`lastCoveredMessageId` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `memory_facts` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`category` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`contentKey` TEXT NOT NULL, " +
                        "`sourceMessageId` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_memory_facts_category_contentKey` " +
                        "ON `memory_facts` (`category`, `contentKey`)",
                )
            }
        }

        fun get(context: Context): MentorLoopDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MentorLoopDatabase::class.java,
                    "mentorloop.db",
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                    )
                    .build()
                    .also { instance = it }
            }
    }
}
