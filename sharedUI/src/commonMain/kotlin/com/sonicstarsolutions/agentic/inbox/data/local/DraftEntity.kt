package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Unlike [EmailEntity], this table is not a cache - it's the only copy of the data (see
 * [com.sonicstarsolutions.agentic.inbox.domain.model.Draft]). It must never be dropped by a
 * destructive migration.
 */
@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey val id: String,
    val mailboxId: String,
    val to: String,
    val cc: String,
    val bcc: String,
    val subject: String,
    val body: String,
    val mode: String,
    val originalEmailId: String?,
    val threadId: String?,
    val updatedAt: Long,
    /** JSON array of { filename, mimeType, bytes (base64) }; `[]` when the draft has no files,
     * null only for a row saved before attachments were persisted. */
    val attachmentsJson: String?,
    /** True once the server has accepted this id as a draft. */
    @ColumnInfo(defaultValue = "0") val serverSynced: Boolean,
    /** True while local changes have not reached the server yet. */
    @ColumnInfo(defaultValue = "1") val pendingSync: Boolean,
    /** True when the server id no longer refers to a draft (e.g. it was sent elsewhere). */
    @ColumnInfo(defaultValue = "0") val syncConflict: Boolean,
)
