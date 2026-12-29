package com.sonicstarsolutions.agentic.inbox.domain.model

/** Which send endpoint an outbox message must be retried through. */
enum class OutboxKind { SEND, REPLY, FORWARD }

/**
 * A message waiting on this device to be sent: the original request, its stable
 * Idempotency-Key, and which endpoint to use. Retries reuse the same key so a request that
 * actually reached the server before timing out cannot deliver twice.
 */
data class OutboxMessage(
    val id: String,
    val mailboxId: String,
    val kind: OutboxKind,
    val originalEmailId: String?,
    val request: ComposeEmailRequest,
    val idempotencyKey: String,
    val createdAt: Long,
    /** The server draft row to remove after this message goes out (EDIT_DRAFT). */
    val sourceDraftId: String? = null,
    val lastError: String? = null,
    /** A permanent 4xx failure - kept for the user to retry/delete, skipped by auto-retry. */
    val failedPermanently: Boolean = false,
    /** The send reached the server; only [sourceDraftId] cleanup remains. */
    val sendSucceeded: Boolean = false,
    /** Retry-After deadline (epoch millis); no attempt is made before this time. */
    val retryAtEpochMillis: Long? = null,
    /**
     * Set when the stored row can't be decoded intact (bad JSON or attachment bytes). Such a
     * message is never sent and is surfaced as a permanent failure so the user can delete it.
     */
    val payloadError: String? = null,
)
