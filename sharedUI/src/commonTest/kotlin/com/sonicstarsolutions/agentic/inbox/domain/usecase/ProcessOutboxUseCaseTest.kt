package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import io.ktor.utils.io.errors.IOException
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeOutboxRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProcessOutboxUseCaseTest {

    private fun request() = ComposeEmailRequest(
        fromEmail = "me@example.dev",
        fromName = "Me",
        to = listOf("bob@example.dev"),
        cc = listOf("carol@example.dev"),
        bcc = emptyList(),
        subject = "Subject",
        body = "Body",
        attachments = listOf(ComposeAttachment("a.txt", "text/plain", "hi".encodeToByteArray())),
    )

    private fun message(
        id: String = "m1",
        kind: OutboxKind = OutboxKind.SEND,
        originalEmailId: String? = null,
        idempotencyKey: String = "key-1",
        sourceDraftId: String? = null,
    ) = OutboxMessage(
        id = id,
        mailboxId = "mb1",
        kind = kind,
        originalEmailId = originalEmailId,
        request = request(),
        idempotencyKey = idempotencyKey,
        createdAt = 100L,
        sourceDraftId = sourceDraftId,
    )

    private fun process(
        outbox: FakeOutboxRepository,
        emails: FakeEmailRepository,
        now: () -> Long = { 0L },
    ) = ProcessOutboxUseCase(
        outbox = outbox,
        sendEmail = SendEmailUseCase(emails),
        replyEmail = ReplyEmailUseCase(emails),
        forwardEmail = ForwardEmailUseCase(emails),
        deleteEmail = DeleteEmailUseCase(emails),
        now = now,
    )

    @Test
    fun `processing a queued send calls send with its original idempotency key and removes it`() = runTest {
        val outbox = FakeOutboxRepository(initial = listOf(message(sourceDraftId = "draft-1")))
        val emails = FakeEmailRepository()

        process(outbox, emails).processAll()

        val call = emails.sendCalls.single()
        assertEquals("mb1", call.mailboxId)
        assertEquals("key-1", call.idempotencyKey)
        assertEquals("Subject", call.request.subject)
        assertEquals("a.txt", call.request.attachments.single().filename)
        assertEquals(listOf("m1"), outbox.deleted)
        assertTrue(outbox.getAll().isEmpty())
        assertEquals(listOf(FakeEmailRepository.DeleteCall("mb1", "draft-1")), emails.deleteCalls)
    }

    @Test
    fun `a corrupt queued message is skipped automatically and fails permanently on manual retry`() = runTest {
        val error = "Queued message is corrupt and can't be sent"
        val corrupt = message().copy(
            failedPermanently = true,
            lastError = error,
            payloadError = error,
        )
        val outbox = FakeOutboxRepository(initial = listOf(corrupt))
        val emails = FakeEmailRepository()
        val useCase = process(outbox, emails)

        useCase.processAll()
        val retry = useCase.send(corrupt)

        assertTrue(emails.sendCalls.isEmpty(), "corrupt rows must never hit the network")
        assertTrue(retry.isFailure)
        assertTrue(outbox.failures.any { it.first == "m1" && it.second == error && it.third })
    }

    @Test
    fun `queued replies and forwards hit their original endpoints`() = runTest {
        val outbox = FakeOutboxRepository(
            initial = listOf(
                message(id = "r1", kind = OutboxKind.REPLY, originalEmailId = "orig-1", idempotencyKey = "key-r"),
                message(id = "f1", kind = OutboxKind.FORWARD, originalEmailId = "orig-2", idempotencyKey = "key-f"),
            ),
        )
        val emails = FakeEmailRepository()

        process(outbox, emails).processAll()

        val reply = emails.replyCalls.single()
        assertEquals("orig-1", reply.emailId)
        assertEquals("key-r", reply.idempotencyKey)
        val forward = emails.forwardCalls.single()
        assertEquals("orig-2", forward.emailId)
        assertEquals("key-f", forward.idempotencyKey)
        assertTrue(outbox.getAll().isEmpty())
    }

    @Test
    fun `an offline retry keeps the item queued and reuses the same key until it succeeds`() = runTest {
        val outbox = FakeOutboxRepository(initial = listOf(message(idempotencyKey = "stable-key")))
        val emails = FakeEmailRepository(sendResult = Result.failure(IOException("offline")))

        process(outbox, emails).processAll()

        val queued = outbox.get("m1")!!
        assertEquals("offline", queued.lastError)
        assertFalse(queued.failedPermanently)
        assertEquals(1, emails.sendCalls.size)

        emails.sendResult = Result.success(Unit)
        process(outbox, emails).processAll()

        assertEquals(2, emails.sendCalls.size)
        assertEquals(listOf("stable-key", "stable-key"), emails.sendCalls.map { it.idempotencyKey })
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `a permanent 4xx failure stays visible but is skipped by automatic retries`() = runTest {
        val outbox = FakeOutboxRepository(initial = listOf(message()))
        val emails = FakeEmailRepository(sendResult = Result.failure(ApiException(400, "Bad recipient")))

        process(outbox, emails).processAll()

        val failed = outbox.get("m1")!!
        assertEquals("Bad recipient", failed.lastError)
        assertTrue(failed.failedPermanently)

        process(outbox, emails).processAll()
        assertEquals(1, emails.sendCalls.size, "auto-retry must not hammer a permanent failure")

        // The user can still tap Retry manually after fixing the cause.
        emails.sendResult = Result.success(Unit)
        assertTrue(process(outbox, emails).send(failed).isSuccess)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `concurrent retries are serialized so one row is sent only once`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val outbox = FakeOutboxRepository(initial = listOf(message()))
        val emails = FakeEmailRepository().apply { sendGate = gate }
        val processor = process(outbox, emails)

        val first = launch { processor.processAll() }
        testScheduler.runCurrent()
        assertEquals(1, emails.sendCalls.size)

        val second = launch { processor.processAll() }
        testScheduler.runCurrent()
        assertEquals(1, emails.sendCalls.size, "the second run must wait for the first attempt")

        gate.complete(Unit)
        first.join()
        second.join()

        assertEquals(1, emails.sendCalls.size)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `429 Retry-After blocks auto and manual retries until the deadline passes`() = runTest {
        var now = 1_000L
        val outbox = FakeOutboxRepository(initial = listOf(message(idempotencyKey = "rate-key")))
        val emails = FakeEmailRepository(
            sendResult = Result.failure(ApiException(429, "Try again in 30 seconds", retryAfterSeconds = 30)),
        )
        val processor = process(outbox, emails, now = { now })

        processor.processAll()

        val queued = outbox.get("m1")!!
        assertFalse(queued.failedPermanently)
        assertEquals(31_000L, queued.retryAtEpochMillis)
        assertEquals(1, emails.sendCalls.size)

        now = 30_999L
        processor.processAll()
        assertEquals(1, emails.sendCalls.size, "auto retry must wait for Retry-After")

        val manual = processor.send(queued, nowMillis = 30_999L)
        assertTrue(manual.isFailure)
        assertTrue(manual.exceptionOrNull() is OutboxRetryPendingException)
        assertEquals(1, emails.sendCalls.size, "manual Retry must also wait for Retry-After")

        now = 31_000L
        emails.sendResult = Result.success(Unit)
        processor.processAll()
        assertEquals(2, emails.sendCalls.size)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `an absolute HTTP-date Retry-After deadline is persisted and honored`() = runTest {
        var now = 1_000L
        val outbox = FakeOutboxRepository(initial = listOf(message(idempotencyKey = "date-key")))
        val emails = FakeEmailRepository(
            sendResult = Result.failure(
                ApiException(429, "Try again later", retryAfterAtEpochMillis = 31_000L),
            ),
        )
        val processor = process(outbox, emails, now = { now })

        processor.processAll()
        assertEquals(31_000L, outbox.get("m1")!!.retryAtEpochMillis)

        now = 30_999L
        processor.processAll()
        assertEquals(1, emails.sendCalls.size, "retry before an HTTP-date deadline must wait")

        now = 31_000L
        emails.sendResult = Result.success(Unit)
        processor.processAll()
        assertEquals(2, emails.sendCalls.size)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `failed draft cleanup after a successful send stays queued and retries only cleanup`() = runTest {
        val outbox = FakeOutboxRepository(initial = listOf(message(sourceDraftId = "draft-1")))
        val emails = FakeEmailRepository().apply {
            deleteResult = Result.failure(IllegalStateException("cleanup offline"))
        }
        val processor = process(outbox, emails)

        processor.processAll()

        assertEquals(1, emails.sendCalls.size)
        assertEquals(1, emails.deleteCalls.size)
        val pending = outbox.get("m1")!!
        assertTrue(pending.sendSucceeded)
        assertEquals("cleanup offline", pending.lastError)
        assertEquals(listOf("m1"), outbox.awaitingCleanup)

        emails.deleteResult = Result.success(Unit)
        processor.processAll()

        assertEquals(1, emails.sendCalls.size, "cleanup retry must not send the message again")
        assertEquals(2, emails.deleteCalls.size)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `a 404 draft cleanup is treated as already done`() = runTest {
        val outbox = FakeOutboxRepository(initial = listOf(message(sourceDraftId = "draft-1")))
        val emails = FakeEmailRepository().apply {
            deleteResult = Result.failure(ApiException(404, "Not found"))
        }

        process(outbox, emails).processAll()

        assertEquals(1, emails.sendCalls.size)
        assertEquals(1, emails.deleteCalls.size)
        assertNull(outbox.get("m1"))
    }

    @Test
    fun `connectivity, timeouts, rate limits and 5xx failures are queueable but permanent 4xx are not`() {
        assertTrue(IOException("offline").isQueueableSendFailure())
        assertFalse(IllegalStateException("serialization bug").isQueueableSendFailure())
        assertTrue(ApiException(502, "delivery failed").isQueueableSendFailure())
        assertTrue(ApiException(503, "unavailable").isQueueableSendFailure())
        assertTrue(ApiException(408, "timeout").isQueueableSendFailure())
        assertTrue(ApiException(429, "slow down", retryAfterSeconds = 30).isQueueableSendFailure())
        assertFalse(ApiException(400, "bad recipient").isQueueableSendFailure())
        assertFalse(ApiException(409, "conflict").isQueueableSendFailure())
        assertFalse(ApiException(403, "forbidden").isQueueableSendFailure())
    }
}
