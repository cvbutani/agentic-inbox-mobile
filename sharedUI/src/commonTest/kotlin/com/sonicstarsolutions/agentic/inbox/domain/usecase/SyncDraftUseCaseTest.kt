package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftSyncRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncDraftUseCaseTest {

    private fun draft(
        id: String = "d1",
        updatedAt: Long = 10L,
        serverSynced: Boolean = false,
        pendingSync: Boolean = true,
        body: String = "Hello",
        mode: String = "NEW",
        originalEmailId: String? = null,
        threadId: String? = null,
        mailboxId: String = "mb1",
    ) = Draft(
        id = id,
        mailboxId = mailboxId,
        to = "bob@example.dev",
        subject = "Subject",
        body = body,
        mode = mode,
        originalEmailId = originalEmailId,
        threadId = threadId,
        updatedAt = updatedAt,
        serverSynced = serverSynced,
        pendingSync = pendingSync,
    )

    @Test
    fun `a new draft is created and marked synced`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        val result = sync(drafts.get("d1")!!)

        assertTrue(result.isSuccess)
        assertEquals(listOf("mb1" to "d1"), remote.createCalls.map { it.first to it.second.id })
        assertTrue(remote.updateCalls.isEmpty())
        val stored = drafts.get("d1")!!
        assertTrue(stored.serverSynced)
        assertFalse(stored.pendingSync)
    }

    @Test
    fun `an offline failure stays pending and a later retry creates it once`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val remote = FakeDraftSyncRepository().apply {
            createResult = { Result.failure(IllegalStateException("offline")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)

        assertTrue(sync(drafts.get("d1")!!).isFailure)
        assertFalse(drafts.get("d1")!!.serverSynced)
        assertTrue(drafts.get("d1")!!.pendingSync)

        remote.createResult = { Result.success(Unit) }
        sync.syncPending("mb1")

        assertEquals(2, remote.createCalls.size)
        assertEquals("d1", remote.createCalls.last().second.id)
        assertTrue(drafts.get("d1")!!.serverSynced)
        assertFalse(drafts.get("d1")!!.pendingSync)
    }

    @Test
    fun `a previously synced draft is updated in place instead of created again`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true, body = "new text")))
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        assertTrue(sync(drafts.get("d1")!!).isSuccess)

        assertTrue(remote.createCalls.isEmpty())
        assertEquals(listOf("d1"), remote.updateCalls.map { it.second.id })
        assertFalse(drafts.get("d1")!!.pendingSync)
    }

    @Test
    fun `a stale sync success does not clear a newer edit's pending flag`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(updatedAt = 10L, body = "old")))
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val sync = SyncDraftUseCase(drafts, remote)

        val inFlight = draft(updatedAt = 10L, body = "old")
        var result: Result<Unit>? = null
        val job = launch { result = sync(inFlight) }
        testScheduler.runCurrent()
        // The user types again while the first request is still in flight.
        drafts.save(draft(updatedAt = 20L, body = "newer"))
        gate.complete(Unit)
        job.join()
        assertTrue(result!!.isSuccess)

        val stored = drafts.get("d1")!!
        assertEquals("newer", stored.body)
        assertTrue(stored.pendingSync, "the newer edit still needs its own push")
    }

    @Test
    fun `pending sync pushes every queued draft for the mailbox`() = runTest {
        val drafts = FakeDraftRepository(
            initial = listOf(
                draft(id = "d1", updatedAt = 1L),
                draft(id = "d2", updatedAt = 2L),
                draft(id = "other", updatedAt = 3L).copy(mailboxId = "mb2"),
            ),
        )
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        sync.syncPending("mb1")

        assertEquals(listOf("d1", "d2"), remote.createCalls.map { it.second.id })
        assertFalse(drafts.get("d1")!!.pendingSync)
        assertFalse(drafts.get("d2")!!.pendingSync)
        assertTrue(drafts.get("other")!!.pendingSync)
    }

    @Test
    fun `syncAllPending pushes pending drafts from every mailbox`() = runTest {
        val drafts = FakeDraftRepository(
            initial = listOf(
                draft(id = "d1", updatedAt = 1L).copy(mailboxId = "mb1"),
                draft(id = "d2", updatedAt = 2L).copy(mailboxId = "mb2"),
                draft(id = "done", updatedAt = 3L).copy(mailboxId = "mb1", pendingSync = false),
            ),
        )
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        sync.syncAllPending()

        assertEquals(setOf("mb1" to "d1", "mb2" to "d2"), remote.createCalls.map { it.first to it.second.id }.toSet())
        assertFalse(drafts.get("d1")!!.pendingSync)
        assertFalse(drafts.get("d2")!!.pendingSync)
    }

    @Test
    fun `local save writes before waiting behind a slow pending sync push`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(id = "old", updatedAt = 1L)))
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val sync = SyncDraftUseCase(drafts, remote)
        val syncJob = launch { sync.syncPending("mb1") }
        testScheduler.runCurrent()
        assertEquals(1, remote.createCalls.size, "precondition: pending sync holds the network lock")

        val fresh = draft(id = "fresh", updatedAt = 2L, body = "fresh")
        var result: Result<Unit>? = null
        val saveJob = launch { result = sync.saveAndSync(fresh) }
        testScheduler.runCurrent()

        assertEquals("fresh", drafts.get("fresh")?.body, "local save must not wait for an unrelated network push")
        assertNull(result, "the network push is still waiting behind the pending sync")

        gate.complete(Unit)
        syncJob.join()
        saveJob.join()

        assertTrue(result!!.isSuccess)
        assertEquals(2, remote.createCalls.size)
    }

    @Test
    fun `saveAndSync drops a stale save whose guard says it was abandoned`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        val result = sync.saveAndSync(draft()) { false }

        assertTrue(result.isSuccess)
        assertTrue(drafts.saved.isEmpty(), "a stale save must not upsert the local row")
        assertTrue(remote.createCalls.isEmpty(), "a stale save must not push to the server")
    }

    @Test
    fun `saveAndSync removes the just-saved row without pushing if the guard turns false during save`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        drafts.saveGate = gate
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)
        var allowed = true

        val job = launch { sync.saveAndSync(draft()) { allowed } }
        testScheduler.runCurrent()
        assertEquals(1, drafts.saveCalls.size)
        allowed = false
        gate.complete(Unit)
        job.join()

        assertNull(drafts.get("d1"))
        assertTrue(remote.createCalls.isEmpty())
        assertTrue(remote.updateCalls.isEmpty())
    }

    @Test
    fun `discarding a synced draft deletes the server row too`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true, pendingSync = false)))
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        DeleteDraftUseCase(drafts, sync)("d1")

        assertEquals(listOf("mb1" to "d1"), remote.deleteCalls)
        assertNull(drafts.get("d1"))
    }

    @Test
    fun `discarding a never-synced draft still issues the server delete`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)

        DeleteDraftUseCase(drafts, sync)("d1")

        assertEquals(listOf("mb1" to "d1"), remote.deleteCalls)
        assertNull(drafts.get("d1"))
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }

    @Test
    fun `a stale queued tombstone does not delete a draft reclaimed by a fresh save`() = runTest {
        val other = draft(id = "other", updatedAt = 2L, pendingSync = true)
        val drafts = FakeDraftRepository(initial = listOf(other))
        drafts.queueDeletion("mb1", "d1")
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val sync = SyncDraftUseCase(drafts, remote)

        val holder = launch { sync(drafts.get("other")!!) }
        testScheduler.runCurrent()
        val pendingSync = launch { sync.syncPending("mb1") }
        testScheduler.runCurrent()

        // A fresh save reclaims d1, clearing its tombstone before waiting for the network lock.
        var result: Result<Unit>? = null
        val saveJob = launch {
            result = sync.saveAndSync(
                draft(id = "d1", updatedAt = 10L, serverSynced = true, pendingSync = true, body = "reclaimed"),
            )
        }
        testScheduler.runCurrent()
        assertFalse(drafts.isDeletionQueued("d1"))

        gate.complete(Unit)
        holder.join()
        pendingSync.join()
        saveJob.join()

        assertTrue(result!!.isSuccess)
        assertTrue(remote.deleteCalls.none { it.second == "d1" }, "stale tombstone must not delete the reclaimed draft")
        assertTrue(remote.updateCalls.isNotEmpty())
        assertTrue(remote.updateCalls.all { it.second.body == "reclaimed" })
        assertEquals("reclaimed", drafts.get("d1")?.body)
        assertFalse(drafts.get("d1")!!.pendingSync)
    }

    @Test
    fun `a 409 on update stops retrying and keeps the draft as a local conflict`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true, pendingSync = true)))
        val remote = FakeDraftSyncRepository().apply {
            updateResult = { Result.failure(ApiException(409, "That id belongs to a message that is not a draft")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)

        val result = sync.saveAndSync(drafts.get("d1")!!)

        assertTrue(result.isFailure)
        val stored = drafts.get("d1")!!
        assertTrue(stored.syncConflict)
        assertFalse(stored.pendingSync)
        sync.syncAllPending()
        assertEquals(1, remote.updateCalls.size, "conflicted draft must not be retried")

        DeleteDraftUseCase(drafts, sync)("d1", "mb1")
        assertNull(drafts.get("d1"))
        assertTrue(remote.deleteCalls.isEmpty(), "must not DELETE the server message now using the id")
    }

    @Test
    fun `a 409 on a legacy create also stops retrying as a local conflict`() = runTest {
        val legacy = draft(
            id = "server-draft",
            updatedAt = 1L,
            serverSynced = false,
            pendingSync = true,
            mode = "EDIT_DRAFT",
            originalEmailId = "server-draft",
        )
        val drafts = FakeDraftRepository(initial = listOf(legacy))
        val remote = FakeDraftSyncRepository().apply {
            createResult = { Result.failure(ApiException(409, "That id belongs to a message that is not a draft")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)

        sync.syncPending("mb1")

        val stored = drafts.get("server-draft")!!
        assertTrue(stored.syncConflict)
        assertFalse(stored.pendingSync)
        sync.syncAllPending()
        assertEquals(1, remote.createCalls.size, "conflicted legacy draft must not be retried")
    }

    @Test
    fun `a fresh save clears an offline discard tombstone instead of being dropped`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true, pendingSync = false)))
        val remote = FakeDraftSyncRepository().apply {
            deleteResult = { _, _ -> Result.failure(IllegalStateException("offline")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)
        val delete = DeleteDraftUseCase(drafts, sync)

        delete("d1", "mb1")
        assertTrue(drafts.isDeletionQueued("d1"), "precondition: offline discard left a tombstone")

        val edited = draft(serverSynced = true, pendingSync = true, body = "retyped after offline discard")
        val result = sync.saveAndSync(edited)

        assertTrue(result.isSuccess)
        assertEquals("retyped after offline discard", drafts.get("d1")?.body)
        assertFalse(drafts.isDeletionQueued("d1"))
        assertEquals("retyped after offline discard", remote.updateCalls.single().second.body)
        assertFalse(drafts.get("d1")!!.pendingSync)
    }

    @Test
    fun `delete uses the draft row's own mailbox over the caller's mailbox`() = runTest {
        val drafts = FakeDraftRepository(
            initial = listOf(draft(mailboxId = "mb2", serverSynced = true, pendingSync = false)),
        )
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)
        val delete = DeleteDraftUseCase(drafts, sync)

        delete("d1", "mb1")

        assertEquals(listOf("mb2" to "d1"), remote.deleteCalls)
        assertNull(drafts.get("d1"))
        assertTrue(drafts.pendingDeletions("mb2").isEmpty())
    }


    @Test
    fun `deleteLocalOnly removes the row without a tombstone or server delete`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true)))
        val remote = FakeDraftSyncRepository()
        val sync = SyncDraftUseCase(drafts, remote)
        val delete = DeleteDraftUseCase(drafts, sync)

        delete.deleteLocalOnly("d1")

        assertNull(drafts.get("d1"))
        assertTrue(remote.deleteCalls.isEmpty())
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }

    @Test
    fun `delete waits for an in-flight create and then removes the server draft`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val sync = SyncDraftUseCase(drafts, remote)
        val delete = DeleteDraftUseCase(drafts, sync)

        val pushJob = launch { sync(draft()) }
        testScheduler.runCurrent()
        assertEquals(1, remote.createCalls.size)

        val deleteJob = launch { delete("d1") }
        testScheduler.runCurrent()
        assertTrue(remote.deleteCalls.isEmpty(), "delete must wait for the push holding the mutex")

        gate.complete(Unit)
        pushJob.join()
        deleteJob.join()

        assertEquals(1, remote.createCalls.size, "the deleted draft must not be recreated")
        assertEquals(listOf("mb1" to "d1"), remote.deleteCalls)
        assertNull(drafts.get("d1"))
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }

    @Test
    fun `delete waits for an in-flight update and then removes the server draft`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft(serverSynced = true, pendingSync = false)))
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val sync = SyncDraftUseCase(drafts, remote)
        val delete = DeleteDraftUseCase(drafts, sync)

        val pushJob = launch { sync(draft(serverSynced = true, pendingSync = false)) }
        testScheduler.runCurrent()
        assertEquals(1, remote.updateCalls.size)

        val deleteJob = launch { delete("d1") }
        testScheduler.runCurrent()
        assertTrue(remote.deleteCalls.isEmpty())

        gate.complete(Unit)
        pushJob.join()
        deleteJob.join()

        assertTrue(remote.createCalls.isEmpty())
        assertEquals(1, remote.updateCalls.size)
        assertEquals(listOf("mb1" to "d1"), remote.deleteCalls)
        assertNull(drafts.get("d1"))
    }

    @Test
    fun `failed server delete queues cleanup and a stale push cannot recreate the draft`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val remote = FakeDraftSyncRepository().apply {
            deleteResult = { _, _ -> Result.failure(IllegalStateException("offline")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)
        val stale = drafts.get("d1")!!

        DeleteDraftUseCase(drafts, sync)("d1")

        assertNull(drafts.get("d1"))
        assertEquals(listOf("mb1" to "d1"), remote.deleteCalls)
        assertEquals(listOf("d1"), drafts.pendingDeletions("mb1").map { it.draftId })

        // A push that was already holding this snapshot must not recreate the tombstoned draft.
        assertTrue(sync(stale).isSuccess)
        assertTrue(remote.createCalls.isEmpty(), "a tombstoned draft must not be pushed")

        remote.deleteResult = { _, _ -> Result.success(Unit) }
        sync.syncPending("mb1")

        assertEquals(2, remote.deleteCalls.size)
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
        assertTrue(remote.createCalls.isEmpty())
    }

    @Test
    fun `a 404 on server delete clears the cleanup tombstone`() = runTest {
        val drafts = FakeDraftRepository(initial = listOf(draft()))
        val remote = FakeDraftSyncRepository().apply {
            deleteResult = { _, _ -> Result.failure(ApiException(404, "Not found")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)

        sync.delete("d1")

        assertNull(drafts.get("d1"))
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }
}
