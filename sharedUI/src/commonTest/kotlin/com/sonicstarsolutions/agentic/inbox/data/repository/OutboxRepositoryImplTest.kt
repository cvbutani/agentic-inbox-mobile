package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.testutil.FakeOutboxDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OutboxRepositoryImplTest {

    private fun message(id: String = "m1") = OutboxMessage(
        id = id,
        mailboxId = "mb1",
        kind = OutboxKind.REPLY,
        originalEmailId = "orig-1",
        request = ComposeEmailRequest(
            fromEmail = "me@example.dev",
            fromName = "Me",
            to = listOf("bob@example.dev", "carol@example.dev"),
            cc = listOf("dave@example.dev"),
            bcc = listOf("eve@example.dev"),
            subject = "Re: Hello",
            body = "Body",
            attachments = listOf(ComposeAttachment("a.txt", "text/plain", "hello".encodeToByteArray())),
        ),
        idempotencyKey = "key-$id",
        createdAt = 100L,
        sourceDraftId = "draft-1",
        lastError = "offline",
    )

    @Test
    fun `enqueue round trips the whole request, attachments and idempotency key`() = runTest {
        val repository = OutboxRepositoryImpl(FakeOutboxDao())

        repository.enqueue(message())

        val stored = assertNotNull(repository.get("m1"))
        assertEquals(OutboxKind.REPLY, stored.kind)
        assertEquals("orig-1", stored.originalEmailId)
        assertEquals("key-m1", stored.idempotencyKey)
        assertEquals("draft-1", stored.sourceDraftId)
        assertEquals("offline", stored.lastError)
        assertEquals(listOf("bob@example.dev", "carol@example.dev"), stored.request.to)
        assertEquals(listOf("dave@example.dev"), stored.request.cc)
        assertEquals(listOf("eve@example.dev"), stored.request.bcc)
        val attachment = stored.request.attachments.single()
        assertEquals("a.txt", attachment.filename)
        assertEquals("text/plain", attachment.mimeType)
        assertTrue(attachment.bytes.contentEquals("hello".encodeToByteArray()))
    }

    @Test
    fun `observation is per mailbox and delete removes the row`() = runTest {
        val repository = OutboxRepositoryImpl(FakeOutboxDao())
        repository.enqueue(message("m1"))
        repository.enqueue(message("m2").copy(mailboxId = "mb2"))

        assertEquals(listOf("m1"), repository.observeForMailbox("mb1").first().map { it.id })
        assertEquals(listOf("m2"), repository.observeForMailbox("mb2").first().map { it.id })

        repository.delete("m1")
        assertTrue(repository.observeForMailbox("mb1").first().isEmpty())
        assertEquals(listOf("m2"), repository.getAll().map { it.id })
    }

    @Test
    fun `corrupt attachment payload surfaces a permanent failure instead of dropping files`() = runTest {
        val dao = FakeOutboxDao()
        val repository = OutboxRepositoryImpl(dao)
        repository.enqueue(message())
        dao.replaceRaw(dao.getById("m1")!!.copy(attachmentsJson = "[{\"filename\":\"a.txt\""))

        val stored = assertNotNull(repository.get("m1"))

        assertTrue(stored.failedPermanently)
        assertEquals(stored.payloadError, stored.lastError)
        assertTrue(stored.payloadError!!.contains("corrupt", ignoreCase = true))
    }

    @Test
    fun `corrupt recipient JSON surfaces a permanent failure instead of sending to nobody`() = runTest {
        val dao = FakeOutboxDao()
        val repository = OutboxRepositoryImpl(dao)
        repository.enqueue(message())
        dao.replaceRaw(dao.getById("m1")!!.copy(toJson = "{not-json"))

        val stored = assertNotNull(repository.get("m1"))

        assertTrue(stored.failedPermanently)
        assertTrue(stored.payloadError!!.contains("corrupt", ignoreCase = true))
    }

    @Test
    fun `markFailure records a permanent 4xx error`() = runTest {
        val repository = OutboxRepositoryImpl(FakeOutboxDao())
        repository.enqueue(message())

        repository.markFailure("m1", "Bad recipient", permanent = true, retryAtEpochMillis = null)

        val stored = repository.get("m1")!!
        assertEquals("Bad recipient", stored.lastError)
        assertTrue(stored.failedPermanently)
    }

    @Test
    fun `a retryable failure stays pending`() = runTest {
        val repository = OutboxRepositoryImpl(FakeOutboxDao())
        repository.enqueue(message().copy(lastError = null))

        repository.markFailure("m1", "offline", permanent = false, retryAtEpochMillis = 31_000L)

        val stored = repository.get("m1")!!
        assertFalse(stored.failedPermanently)
        assertEquals(31_000L, stored.retryAtEpochMillis)
    }

    @Test
    fun `send success persists awaiting-cleanup state and retry deadline`() = runTest {
        val repository = OutboxRepositoryImpl(FakeOutboxDao())
        repository.enqueue(message().copy(lastError = null))

        repository.markAwaitingCleanup("m1", "cleanup offline", retryAtEpochMillis = 42_000L)

        val stored = repository.get("m1")!!
        assertTrue(stored.sendSucceeded)
        assertEquals("cleanup offline", stored.lastError)
        assertEquals(42_000L, stored.retryAtEpochMillis)
    }
}
