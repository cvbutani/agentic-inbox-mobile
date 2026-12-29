package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [
        MailboxEntity::class,
        FolderEntity::class,
        EmailEntity::class,
        DraftEntity::class,
        DraftDeletionEntity::class,
        OutboxEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mailboxDao(): MailboxDao
    abstract fun folderDao(): FolderDao
    abstract fun emailDao(): EmailDao
    abstract fun draftDao(): DraftDao
    abstract fun draftDeletionDao(): DraftDeletionDao
    abstract fun outboxDao(): OutboxDao
}

/**
 * Adds the `drafts` table.
 *
 * Written out rather than left to a destructive fallback: every other table here is a cache that
 * can be refetched, but drafts only exist on the device - dropping them would throw away
 * something the user wrote.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `drafts` (" +
                "`id` TEXT NOT NULL, " +
                "`mailboxId` TEXT NOT NULL, " +
                "`to` TEXT NOT NULL, " +
                "`cc` TEXT NOT NULL, " +
                "`bcc` TEXT NOT NULL, " +
                "`subject` TEXT NOT NULL, " +
                "`body` TEXT NOT NULL, " +
                "`mode` TEXT NOT NULL, " +
                "`originalEmailId` TEXT, " +
                "`threadId` TEXT, " +
                "`updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
    }
}

/** Adds the `fromName` column to `mailboxes` - a cache column, so a plain nullable `ADD COLUMN`
 * is enough; there's no data to backfill, it just refills on the next fetch. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `mailboxes` ADD COLUMN `fromName` TEXT")
    }
}

/** Adds the `labelsJson` column to `emails` so list rows keep their label chips offline. A cache
 * column like `fromName`: nullable, refilled on the next fetch. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `emails` ADD COLUMN `labelsJson` TEXT")
    }
}

/** Adds `threadCount` to `emails` so a conversation row keeps its size offline. A cache column:
 * existing rows read as single messages until the next fetch refills them. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `emails` ADD COLUMN `threadCount` INTEGER NOT NULL DEFAULT 1")
    }
}

/** Adds `attachmentsJson` to `drafts` so local drafts keep their attached files across composer
 * sessions. Draft rows are the only copy of the user's work, so this is a real migration rather
 * than a destructive fallback. Existing drafts read as having no files. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `drafts` ADD COLUMN `attachmentsJson` TEXT")
    }
}

/** Adds the Outbox table: queued sends are user data, so this is a real migration. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `outbox` (" +
                "`id` TEXT NOT NULL, " +
                "`mailboxId` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`originalEmailId` TEXT, " +
                "`fromEmail` TEXT NOT NULL, " +
                "`fromName` TEXT NOT NULL, " +
                "`toJson` TEXT NOT NULL, " +
                "`ccJson` TEXT NOT NULL, " +
                "`bccJson` TEXT NOT NULL, " +
                "`subject` TEXT NOT NULL, " +
                "`body` TEXT NOT NULL, " +
                "`attachmentsJson` TEXT NOT NULL, " +
                "`idempotencyKey` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, " +
                "`sourceDraftId` TEXT, " +
                "`lastError` TEXT, " +
                "`failedPermanently` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
    }
}

/** Adds send-completed cleanup state and Retry-After deadlines to queued sends. */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `outbox` ADD COLUMN `sendSucceeded` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE `outbox` ADD COLUMN `retryAtEpochMillis` INTEGER")
    }
}

/**
 * Adds draft server-sync state and persistent tombstones for server draft deletes that still
 * need retrying. Existing local drafts were never sent to the server, so they start as
 * not-yet-synced (serverSynced = 0) with a pending push (pendingSync = 1); in-flight work must
 * never be dropped by a destructive migration.
 */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE `drafts` ADD COLUMN `serverSynced` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL("ALTER TABLE `drafts` ADD COLUMN `pendingSync` INTEGER NOT NULL DEFAULT 1")
        connection.execSQL("ALTER TABLE `drafts` ADD COLUMN `syncConflict` INTEGER NOT NULL DEFAULT 0")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `draft_deletions` (" +
                "`draftId` TEXT NOT NULL, " +
                "`mailboxId` TEXT NOT NULL, " +
                "PRIMARY KEY(`draftId`))",
        )
        // Multiple pre-sync composer sessions could leave rows pointing at the same server draft
        // id. Keep the newest edit for each before re-keying so UPDATE OR REPLACE cannot drop
        // drafts in arbitrary order.
        connection.execSQL(
            "DELETE FROM `drafts` WHERE `mode` = 'EDIT_DRAFT' AND `originalEmailId` IS NOT NULL AND " +
                "`originalEmailId` != `id` AND EXISTS (" +
                "SELECT 1 FROM `drafts` d2 WHERE d2.`originalEmailId` = `drafts`.`originalEmailId` " +
                "AND d2.`mode` = 'EDIT_DRAFT' AND d2.`originalEmailId` IS NOT NULL AND " +
                "d2.`originalEmailId` != d2.`id` AND (" +
                "d2.`updatedAt` > `drafts`.`updatedAt` OR " +
                "(d2.`updatedAt` = `drafts`.`updatedAt` AND d2.`id` > `drafts`.`id`)))",
        )
        // Pre-sync EDIT_DRAFT rows stored the edited server draft's id in originalEmailId while
        // their local id was a freshly minted UUID. Re-key them to the server draft id so the
        // queued push updates that draft instead of creating a duplicate, and drop the bogus
        // reply-target value (it was the draft itself, not the message being replied to).
        connection.execSQL(
            "UPDATE OR REPLACE `drafts` " +
                "SET `id` = `originalEmailId`, `originalEmailId` = NULL, " +
                "`serverSynced` = 1, `pendingSync` = 1, `syncConflict` = 0 " +
                "WHERE `mode` = 'EDIT_DRAFT' AND `originalEmailId` IS NOT NULL AND `originalEmailId` != `id`",
        )
    }
}

/** Room's KSP processor generates the `actual` implementation of this per target (Android/iOS) -
 * required boilerplate for Room's Kotlin Multiplatform constructor pattern. */
@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
