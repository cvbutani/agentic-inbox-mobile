package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.BulkOutcome
import com.sonicstarsolutions.agentic.inbox.domain.model.Folder
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.repository.EmailRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.FolderRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshAppBadgeUseCase

/**
 * Passes folder reads through to the real repository, and whenever the server reports the Inbox
 * unread count also records that count and refreshes the app icon badge. This keeps the badge in
 * step with folder reloads after in-app actions and foreground checks without every screen
 * having to remember to do it. Omitted/cached counts ([Folder.unreadCountKnown] false) never
 * overwrite a known count with a synthesized zero.
 */
class BadgeSyncingFolderRepository(
    private val delegate: FolderRepository,
    private val state: NewMailStateRepository,
    private val refreshBadge: RefreshAppBadgeUseCase,
) : FolderRepository by delegate {

    override suspend fun getFolders(mailboxId: String): Result<List<Folder>> {
        val result = delegate.getFolders(mailboxId)
        val inbox = result.getOrNull()
            ?.firstOrNull { it.id == SystemFolders.INBOX && it.unreadCountKnown }
        if (inbox != null && state.unreadCounts()[mailboxId] != inbox.unreadCount) {
            state.setUnreadCount(mailboxId, inbox.unreadCount)
            // Only repost the badge when the count actually changed; a routine folder reload
            // with the same total shouldn't touch the platform badge.
            refreshBadge()
        }
        return result
    }
}

/**
 * After an in-app email mutation that can change unread counts succeeds, reloads the mailbox's
 * folders so [BadgeSyncingFolderRepository] can update the badge from the server's authoritative
 * Inbox unread total. Failed mutations and non-unread changes (star/label) do no extra work.
 */
class BadgeSyncingEmailRepository(
    private val delegate: EmailRepository,
    private val folders: FolderRepository,
) : EmailRepository by delegate {

    private suspend fun syncBadge(mailboxId: String) {
        folders.getFolders(mailboxId)
    }

    override suspend fun moveEmail(mailboxId: String, emailId: String, folderId: String): Result<Unit> =
        delegate.moveEmail(mailboxId, emailId, folderId).onSuccess { syncBadge(mailboxId) }

    override suspend fun deleteEmail(mailboxId: String, emailId: String): Result<Unit> =
        delegate.deleteEmail(mailboxId, emailId).onSuccess { syncBadge(mailboxId) }

    override suspend fun setRead(mailboxId: String, emailId: String, read: Boolean): Result<Unit> =
        delegate.setRead(mailboxId, emailId, read).onSuccess { syncBadge(mailboxId) }

    override suspend fun markThreadRead(mailboxId: String, threadId: String): Result<Unit> =
        delegate.markThreadRead(mailboxId, threadId).onSuccess { syncBadge(mailboxId) }

    override suspend fun bulkUpdate(
        mailboxId: String,
        action: BulkAction,
        emailIds: Collection<String>,
        folderId: String?,
        labelId: String?,
        conversations: Map<String, String>,
        folder: String?,
    ): BulkOutcome {
        val outcome = delegate.bulkUpdate(
            mailboxId = mailboxId,
            action = action,
            emailIds = emailIds,
            folderId = folderId,
            labelId = labelId,
            conversations = conversations,
            folder = folder,
        )
        if (outcome.succeeded.isNotEmpty() && action in UNREAD_AFFECTING) {
            syncBadge(mailboxId)
        }
        return outcome
    }

    private companion object {
        val UNREAD_AFFECTING = setOf(BulkAction.READ, BulkAction.UNREAD, BulkAction.MOVE, BulkAction.DELETE)
    }
}
