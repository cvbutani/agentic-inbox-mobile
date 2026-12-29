package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftDao
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftDeletionDao
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DraftRepositoryImplTest {

    private fun draft(id: String, updatedAt: Long, pendingSync: Boolean = true) = Draft(
        id = id,
        mailboxId = "mb1",
        to = "bob@example.dev",
        subject = "Subject $id",
        body = "Body $id",
        mode = "NEW",
        updatedAt = updatedAt,
        serverSynced = !pendingSync,
        pendingSync = pendingSync,
    )

    @Test
    fun `sync state survives a save and read round trip`() = runTest {
        val repository = DraftRepositoryImpl(FakeDraftDao(), FakeDraftDeletionDao())

        repository.save(draft("d1", updatedAt = 5L))

        val stored = repository.get("d1")!!
        assertTrue(stored.pendingSync)
        assertFalse(stored.serverSynced)
    }

    @Test
    fun `pending drafts are listed per mailbox and markSynced updates only the matching revision`() = runTest {
        val repository = DraftRepositoryImpl(FakeDraftDao(), FakeDraftDeletionDao())
        repository.save(draft("d1", updatedAt = 5L))
        repository.save(draft("d2", updatedAt = 6L).copy(mailboxId = "other"))
        repository.save(draft("d3", updatedAt = 7L, pendingSync = false))

        assertEquals(listOf("d1"), repository.pendingForMailbox("mb1").map { it.id })

        repository.markSynced("d1", updatedAt = 4L)
        assertTrue(repository.get("d1")!!.pendingSync, "a stale response must not clear a newer edit")

        repository.markSynced("d1", updatedAt = 5L)
        val synced = repository.get("d1")!!
        assertFalse(synced.pendingSync)
        assertTrue(synced.serverSynced)
        assertTrue(repository.pendingForMailbox("mb1").isEmpty())
    }

    @Test
    fun `conflicted drafts are excluded from pending sync and markSyncConflict only matches the revision`() = runTest {
        val repository = DraftRepositoryImpl(FakeDraftDao(), FakeDraftDeletionDao())
        repository.save(draft("d1", updatedAt = 5L))

        repository.markSyncConflict("d1", updatedAt = 4L)
        assertTrue(repository.get("d1")!!.pendingSync, "a stale conflict must not clear a newer edit")

        repository.markSyncConflict("d1", updatedAt = 5L)
        val stored = repository.get("d1")!!
        assertTrue(stored.syncConflict)
        assertFalse(stored.pendingSync)
        assertTrue(repository.pendingForMailbox("mb1").isEmpty())
        assertTrue(repository.pendingForSync().isEmpty())
    }

    @Test
    fun `deletion tombstones are queued per mailbox and cleared by id`() = runTest {
        val repository = DraftRepositoryImpl(FakeDraftDao(), FakeDraftDeletionDao())

        repository.queueDeletion("mb1", "d1")
        repository.queueDeletion("mb2", "d2")

        assertTrue(repository.isDeletionQueued("d1"))
        assertEquals(listOf("d1"), repository.pendingDeletions("mb1").map { it.draftId })
        assertEquals(listOf("d2"), repository.pendingDeletions("mb2").map { it.draftId })

        repository.clearDeletion("d1")
        assertFalse(repository.isDeletionQueued("d1"))
        assertTrue(repository.pendingDeletions("mb1").isEmpty())
        assertTrue(repository.isDeletionQueued("d2"))
    }
}
