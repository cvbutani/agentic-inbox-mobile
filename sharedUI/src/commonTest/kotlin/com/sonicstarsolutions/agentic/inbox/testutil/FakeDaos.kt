package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.data.local.DraftDao
import com.sonicstarsolutions.agentic.inbox.data.local.DraftDeletionDao
import com.sonicstarsolutions.agentic.inbox.data.local.DraftDeletionEntity
import com.sonicstarsolutions.agentic.inbox.data.local.DraftEntity
import com.sonicstarsolutions.agentic.inbox.data.local.EmailDao
import com.sonicstarsolutions.agentic.inbox.data.local.EmailEntity
import com.sonicstarsolutions.agentic.inbox.data.local.FolderDao
import com.sonicstarsolutions.agentic.inbox.data.local.FolderEntity
import com.sonicstarsolutions.agentic.inbox.data.local.MailboxDao
import com.sonicstarsolutions.agentic.inbox.data.local.MailboxEntity
import com.sonicstarsolutions.agentic.inbox.data.local.OutboxDao
import com.sonicstarsolutions.agentic.inbox.data.local.OutboxEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Hand-written in-memory implementations of Room's `@Dao` interfaces — Room's own generated
 * implementation can't be exercised in a JVM host test (Android's builder needs a real
 * `Context`), so repository tests verify cache-fallback behavior against these instead. */
class FakeMailboxDao : MailboxDao {
    private val rows = mutableListOf<MailboxEntity>()

    override suspend fun upsertAll(mailboxes: List<MailboxEntity>) {
        mailboxes.forEach { new -> rows.removeAll { it.id == new.id }; rows.add(new) }
    }

    override suspend fun getAll(): List<MailboxEntity> = rows.toList()

    override suspend fun deleteAll() {
        rows.clear()
    }
}

class FakeFolderDao : FolderDao {
    private val rows = mutableListOf<FolderEntity>()

    override suspend fun upsertAll(folders: List<FolderEntity>) {
        folders.forEach { new -> rows.removeAll { it.mailboxId == new.mailboxId && it.id == new.id }; rows.add(new) }
    }

    override suspend fun getForMailbox(mailboxId: String): List<FolderEntity> = rows.filter { it.mailboxId == mailboxId }

    override suspend fun getForDomain(domain: String): List<FolderEntity> =
        rows.filter { it.mailboxId.substringAfter('@').equals(domain, ignoreCase = true) }

    override suspend fun deleteForMailbox(mailboxId: String) {
        rows.removeAll { it.mailboxId == mailboxId }
    }

    override suspend fun deleteAll() {
        rows.clear()
    }
}

class FakeEmailDao : EmailDao {
    private val rows = mutableListOf<EmailEntity>()

    override suspend fun upsertAll(emails: List<EmailEntity>) {
        emails.forEach { new -> rows.removeAll { it.mailboxId == new.mailboxId && it.id == new.id }; rows.add(new) }
    }

    override suspend fun getForFolder(mailboxId: String, folderId: String): List<EmailEntity> =
        rows.filter { it.mailboxId == mailboxId && it.folderId == folderId }.sortedByDescending { it.date }

    override suspend fun getForDomainFolder(domain: String, folderId: String, limit: Int): List<EmailEntity> =
        rows.filter { it.mailboxId.substringAfter('@').equals(domain, ignoreCase = true) && it.folderId == folderId }
            .sortedByDescending { it.date }
            .take(limit)

    override suspend fun markRead(mailboxId: String, emailId: String) {
        val index = rows.indexOfFirst { it.mailboxId == mailboxId && it.id == emailId }
        if (index >= 0) rows[index] = rows[index].copy(read = true, threadUnreadCount = 0)
    }

    override suspend fun markThreadRead(mailboxId: String, threadId: String) {
        for (i in rows.indices) {
            if (rows[i].mailboxId == mailboxId && rows[i].threadId == threadId) {
                rows[i] = rows[i].copy(read = true, threadUnreadCount = 0)
            }
        }
    }

    override suspend fun deleteById(mailboxId: String, emailId: String) {
        rows.removeAll { it.mailboxId == mailboxId && it.id == emailId }
    }

    override suspend fun deleteThreadInFolder(mailboxId: String, threadId: String, folderId: String) {
        rows.removeAll { it.mailboxId == mailboxId && it.threadId == threadId && it.folderId == folderId }
    }

    override suspend fun deleteForFolder(mailboxId: String, folderId: String) {
        rows.removeAll { it.mailboxId == mailboxId && it.folderId == folderId }
    }

    override suspend fun deleteAll() {
        rows.clear()
    }
}

class FakeOutboxDao : OutboxDao {
    private val rows = MutableStateFlow<List<OutboxEntity>>(emptyList())

    override suspend fun upsert(message: OutboxEntity) {
        rows.value = rows.value.filterNot { it.id == message.id } + message
    }

    override fun observeForMailbox(mailboxId: String): Flow<List<OutboxEntity>> =
        rows.map { list -> list.filter { it.mailboxId == mailboxId }.sortedBy { it.createdAt } }

    override suspend fun getAll(): List<OutboxEntity> = rows.value.sortedBy { it.createdAt }

    override suspend fun getById(id: String): OutboxEntity? = rows.value.firstOrNull { it.id == id }

    override suspend fun deleteById(id: String) {
        rows.value = rows.value.filterNot { it.id == id }
    }

    /** Replaces a stored row verbatim to simulate a corrupted payload in Room. */
    suspend fun replaceRaw(row: OutboxEntity) {
        rows.value = rows.value.map { if (it.id == row.id) row else it }
    }

    override suspend fun markFailure(id: String, error: String?, permanent: Boolean, retryAtEpochMillis: Long?) {
        rows.value = rows.value.map { row ->
            if (row.id == id) {
                row.copy(lastError = error, failedPermanently = permanent, retryAtEpochMillis = retryAtEpochMillis)
            } else {
                row
            }
        }
    }

    override suspend fun markAwaitingCleanup(id: String, error: String?, retryAtEpochMillis: Long?) {
        rows.value = rows.value.map { row ->
            if (row.id == id) {
                row.copy(
                    sendSucceeded = true,
                    failedPermanently = false,
                    lastError = error,
                    retryAtEpochMillis = retryAtEpochMillis,
                )
            } else {
                row
            }
        }
    }
}

class FakeDraftDao : DraftDao {
    private val rows = MutableStateFlow<List<DraftEntity>>(emptyList())

    override suspend fun upsert(draft: DraftEntity) {
        rows.value = rows.value.filterNot { it.id == draft.id } + draft
    }

    override suspend fun getById(id: String): DraftEntity? = rows.value.firstOrNull { it.id == id }

    override fun observeForMailbox(mailboxId: String): Flow<List<DraftEntity>> =
        rows.map { list -> list.filter { it.mailboxId == mailboxId }.sortedByDescending { it.updatedAt } }

    override suspend fun pendingForMailbox(mailboxId: String): List<DraftEntity> =
        rows.value.filter { it.mailboxId == mailboxId && it.pendingSync && !it.syncConflict }.sortedBy { it.updatedAt }

    override suspend fun pendingForSync(): List<DraftEntity> =
        rows.value.filter { it.pendingSync && !it.syncConflict }.sortedBy { it.updatedAt }

    override suspend fun markSynced(id: String, updatedAt: Long) {
        rows.value = rows.value.map { row ->
            if (row.id == id && row.updatedAt <= updatedAt) {
                row.copy(pendingSync = false, serverSynced = true, syncConflict = false)
            } else {
                row
            }
        }
    }

    override suspend fun markSyncConflict(id: String, updatedAt: Long) {
        rows.value = rows.value.map { row ->
            if (row.id == id && row.updatedAt == updatedAt) row.copy(pendingSync = false, syncConflict = true) else row
        }
    }

    override suspend fun deleteById(id: String) {
        rows.value = rows.value.filterNot { it.id == id }
    }
}

class FakeDraftDeletionDao : DraftDeletionDao {
    private val rows = MutableStateFlow<List<DraftDeletionEntity>>(emptyList())

    override suspend fun upsert(deletion: DraftDeletionEntity) {
        rows.value = rows.value.filterNot { it.draftId == deletion.draftId } + deletion
    }

    override suspend fun getForMailbox(mailboxId: String): List<DraftDeletionEntity> =
        rows.value.filter { it.mailboxId == mailboxId }.sortedBy { it.draftId }

    override suspend fun getAll(): List<DraftDeletionEntity> = rows.value.sortedBy { it.draftId }

    override suspend fun countForDraft(draftId: String): Int =
        rows.value.count { it.draftId == draftId }

    override suspend fun deleteById(draftId: String) {
        rows.value = rows.value.filterNot { it.draftId == draftId }
    }
}
