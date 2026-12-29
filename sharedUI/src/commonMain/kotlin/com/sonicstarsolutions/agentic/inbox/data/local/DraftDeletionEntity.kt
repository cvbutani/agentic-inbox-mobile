package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Tombstone for a server draft delete that failed (offline / server error) and must be retried. */
@Entity(tableName = "draft_deletions")
data class DraftDeletionEntity(
    @PrimaryKey val draftId: String,
    val mailboxId: String,
)
