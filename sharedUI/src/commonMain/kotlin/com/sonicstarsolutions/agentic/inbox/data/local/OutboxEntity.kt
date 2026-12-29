package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A queued send, including its attachment bytes and stable Idempotency-Key, kept until sent. */
@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val id: String,
    val mailboxId: String,
    val kind: String,
    val originalEmailId: String?,
    val fromEmail: String,
    val fromName: String,
    /** JSON arrays of addresses. */
    val toJson: String,
    val ccJson: String,
    val bccJson: String,
    val subject: String,
    val body: String,
    /** JSON array of { filename, mimeType, bytes (base64) }. */
    val attachmentsJson: String,
    val idempotencyKey: String,
    val createdAt: Long,
    val sourceDraftId: String?,
    val lastError: String?,
    val failedPermanently: Boolean,
    val sendSucceeded: Boolean,
    val retryAtEpochMillis: Long?,
)
