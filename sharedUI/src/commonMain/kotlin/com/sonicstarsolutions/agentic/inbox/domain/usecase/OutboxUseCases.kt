package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.repository.OutboxRepository
import kotlinx.coroutines.flow.Flow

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

/**
 * Retries queued sends with their original Idempotency-Key. Success removes the row (and cleans up
 * an edited server draft); retryable failures stay queued, permanent 4xx failures stay visible for
 * the user but are skipped by automatic retries.
 */
class ProcessOutboxUseCase(
    private val outbox: OutboxRepository,
    private val sendEmail: SendEmailUseCase,
    private val replyEmail: ReplyEmailUseCase,
    private val forwardEmail: ForwardEmailUseCase,
    private val deleteEmail: DeleteEmailUseCase,
) {
    suspend fun send(message: OutboxMessage): Result<Unit> {
        val result = when (message.kind) {
            OutboxKind.SEND ->
                sendEmail(message.mailboxId, message.request, message.idempotencyKey)
            OutboxKind.REPLY ->
                replyEmail(message.mailboxId, message.originalEmailId.orEmpty(), message.request, message.idempotencyKey)
            OutboxKind.FORWARD ->
                forwardEmail(message.mailboxId, message.originalEmailId.orEmpty(), message.request, message.idempotencyKey)
        }
        if (result.isSuccess) {
            outbox.delete(message.id)
            message.sourceDraftId?.let { deleteEmail(message.mailboxId, it) }
        } else {
            val failure = result.exceptionOrNull()
            val permanent = failure != null && !failure.isQueueableSendFailure()
            outbox.markFailure(
                message.id,
                failure?.message ?: failure?.let { it::class.simpleName } ?: "Couldn't send",
                permanent,
            )
        }
        return result
    }

    /** Retries every queued message that is not blocked by a permanent failure. */
    suspend fun processAll() {
        outbox.getAll().filterNot { it.failedPermanently }.forEach { message -> send(message) }
    }

    companion object {
        const val AUTO_RETRY_INTERVAL_MILLIS: Long = 15_000L
    }
}
