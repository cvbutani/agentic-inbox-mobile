package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Unlike [EmailEntity], this table is not a cache — it's the only copy of the data (see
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
    val serverSynced: Boolean,
    /** True while local changes have not reached the server yet. */
    val pendingSync: Boolean,
)
