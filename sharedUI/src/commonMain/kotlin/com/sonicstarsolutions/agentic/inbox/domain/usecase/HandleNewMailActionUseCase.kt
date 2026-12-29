package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.repository.EmailRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.FolderRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier

/**
 * Runs an action tapped on a new-mail notification without opening the app: updates the server,
 * the local cache, the notification itself and the icon badge. A background process has no
 * credentials loaded, so they are read from storage first.
 */
class HandleNewMailActionUseCase(
    private val loadCredentials: LoadCredentialsUseCase,
    private val observeCredentials: ObserveCredentialsUseCase,
    private val bulkUpdateEmails: BulkUpdateEmailsUseCase,
    private val moveEmail: MoveEmailUseCase,
    private val emails: EmailRepository,
    private val folders: FolderRepository,
    private val state: NewMailStateRepository,
    private val notifier: NewMailNotifier,
    private val refreshBadge: RefreshAppBadgeUseCase,
) {
    suspend operator fun invoke(action: NewMailAction, target: MailTarget): Result<Unit> {
        val emailId = target.emailId
            ?: return Result.failure(IllegalArgumentException("Notification has no message to act on"))
        loadCredentials()
        if (!observeCredentials().value.isComplete()) {
            return Result.failure(IllegalStateException("Not signed in"))
        }
        val result = when (action) {
            NewMailAction.MARK_READ -> markRead(target, emailId)
            NewMailAction.ARCHIVE -> archive(target, emailId)
        }
        result.onSuccess {
            emails.applyLocalAction(
                target.mailboxId,
                emailId,
                action,
                threadId = target.threadId,
                isConversation = target.isConversation,
            )
            notifier.dismiss(target.mailboxId, emailId)
            // A conversation action can mark/archive several unread messages at once, so decrementing
            // by one would be wrong. Re-read the server's Inbox total when it's available; otherwise
            // subtract the unread count the notification itself stood for.
            val inboxUnread = folders.getFolders(target.mailboxId).getOrNull()
                ?.firstOrNull { it.id == SystemFolders.INBOX && it.unreadCountKnown }
                ?.unreadCount
            if (inboxUnread != null) {
                state.setUnreadCount(target.mailboxId, inboxUnread)
            } else if (target.unreadCount > 0) {
                state.adjustUnreadCount(target.mailboxId, -target.unreadCount)
            }
            refreshBadge()
        }
        return result
    }

    private suspend fun markRead(target: MailTarget, emailId: String): Result<Unit> {
        val conversations = if (target.isConversation && target.threadId != null) {
            mapOf(emailId to target.threadId)
        } else {
            emptyMap()
        }
        val outcome = bulkUpdateEmails(
            mailboxId = target.mailboxId,
            action = BulkAction.READ,
            emailIds = listOf(emailId),
            conversations = conversations,
            folder = SystemFolders.INBOX.takeIf { conversations.isNotEmpty() },
        )
        return if (outcome.failed.isEmpty()) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("Couldn't mark the message as read"))
        }
    }

    private suspend fun archive(target: MailTarget, emailId: String): Result<Unit> {
        if (target.isConversation && target.threadId != null) {
            val outcome = bulkUpdateEmails(
                mailboxId = target.mailboxId,
                action = BulkAction.MOVE,
                emailIds = listOf(emailId),
                folderId = SystemFolders.ARCHIVE,
                conversations = mapOf(emailId to target.threadId),
                folder = SystemFolders.INBOX,
            )
            return if (outcome.failed.isEmpty()) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Couldn't archive the message"))
            }
        }
        return moveEmail(target.mailboxId, emailId, SystemFolders.ARCHIVE)
    }
}
