package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.repository.OutboxRepository
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

class EnqueueOutboxMessageUseCase(
    private val repository: OutboxRepository,
) {
    suspend operator fun invoke(message: OutboxMessage) = repository.enqueue(message)
}

class ObserveOutboxUseCase(
    private val repository: OutboxRepository,
) {
    operator fun invoke(mailboxId: String): Flow<List<OutboxMessage>> = repository.observeForMailbox(mailboxId)
}

class DeleteOutboxMessageUseCase(
    private val repository: OutboxRepository,
) {
    suspend operator fun invoke(id: String) = repository.delete(id)
}

/** Thrown/surfaced when a manual Retry is tapped before a server Retry-After deadline passes. */
class OutboxRetryPendingException(val remainingMillis: Long) :
    Exception("Retry available in ${(remainingMillis + 999) / 1000} seconds")

/**
 * Retries queued sends with their original Idempotency-Key. Success keeps the row until any
 * server-draft cleanup (EDIT_DRAFT) also succeeds; cleanup failures leave a sendSucceeded row for a
 * later cleanup-only retry. Retryable send failures stay queued, permanent 4xx failures stay
 * visible for the user but are skipped by automatic retries, and Retry-After deadlines are honored
 * by both automatic and manual retries.
 */
class ProcessOutboxUseCase(
    private val outbox: OutboxRepository,
    private val sendEmail: SendEmailUseCase,
    private val replyEmail: ReplyEmailUseCase,
    private val forwardEmail: ForwardEmailUseCase,
    private val deleteEmail: DeleteEmailUseCase,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val mutex = Mutex()

    /**
     * Retries one row. The mutex plus the fresh `get` ensure only one attempt per row can be in
     * flight, even when the auto-retry loop, pull-to-refresh and a manual Retry overlap.
     */
    suspend fun send(message: OutboxMessage, nowMillis: Long = now()): Result<Unit> = mutex.withLock {
        val current = outbox.get(message.id) ?: return@withLock Result.success(Unit)
        sendLocked(current, nowMillis)
    }

    private suspend fun sendLocked(message: OutboxMessage, nowMillis: Long): Result<Unit> {
        message.payloadError?.let { error ->
            outbox.markFailure(message.id, error, permanent = true, retryAtEpochMillis = null)
            return Result.failure(IllegalStateException(error))
        }
        val retryAt = message.retryAtEpochMillis
        if (retryAt != null && nowMillis < retryAt) {
            return Result.failure(OutboxRetryPendingException(retryAt - nowMillis))
        }

        if (!message.sendSucceeded) {
            val result = when (message.kind) {
                OutboxKind.SEND -> sendEmail(message.mailboxId, message.request, message.idempotencyKey)
                OutboxKind.REPLY -> replyEmail(message.mailboxId, message.originalEmailId.orEmpty(), message.request, message.idempotencyKey)
                OutboxKind.FORWARD -> forwardEmail(message.mailboxId, message.originalEmailId.orEmpty(), message.request, message.idempotencyKey)
            }
            if (result.isFailure) {
                val failure = result.exceptionOrNull()
                val permanent = failure != null && !failure.isQueueableSendFailure()
                outbox.markFailure(
                    message.id,
                    failure.describeFailure(),
                    permanent,
                    failure.retryDeadline(nowMillis),
                )
                return result
            }
        }

        // The send succeeded (now or earlier); clean up the server draft before dropping the row.
        val sourceDraftId = message.sourceDraftId
        if (sourceDraftId != null) {
            val cleanup = deleteEmail(message.mailboxId, sourceDraftId)
            val cleanupFailure = cleanup.exceptionOrNull()
            if (cleanup.isFailure && cleanupFailure?.isNotFound() != true) {
                outbox.markAwaitingCleanup(
                    message.id,
                    cleanupFailure.describeFailure(),
                    cleanupFailure.retryDeadline(nowMillis),
                )
                return Result.failure(cleanupFailure ?: IllegalStateException("Draft cleanup failed"))
            }
        }
        outbox.delete(message.id)
        return Result.success(Unit)
    }

    /** Retries every due queued message that is not blocked by a permanent failure. */
    suspend fun processAll() {
        mutex.withLock {
            val nowMillis = now()
            outbox.getAll()
                .filterNot { it.failedPermanently }
                .filterNot { message -> message.retryAtEpochMillis?.let { nowMillis < it } == true }
                .forEach { message -> sendLocked(message, nowMillis) }
        }
    }

    companion object {
        const val AUTO_RETRY_INTERVAL_MILLIS: Long = 15_000L
    }
}

private fun Throwable?.describeFailure(): String =
    this?.message?.takeIf { it.isNotBlank() } ?: this?.let { it::class.simpleName } ?: "Couldn't send"

private fun Throwable?.retryDeadline(nowMillis: Long): Long? {
    val api = this as? ApiException ?: return null
    api.retryAfterAtEpochMillis?.let { return it }
    return api.retryAfterSeconds?.takeIf { it > 0 }?.let { seconds -> nowMillis + seconds * 1000L }
}

private fun Throwable.isNotFound(): Boolean = when (this) {
    is ApiException -> status == 404
    is ResponseException -> response.status.value == 404
    else -> false
}
