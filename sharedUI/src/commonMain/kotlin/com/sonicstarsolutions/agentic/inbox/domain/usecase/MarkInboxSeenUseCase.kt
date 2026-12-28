package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier

/**
 * Records that the user has the Inbox in front of them, so none of it is notified later, and
 * removes the notifications that are now stale. Viewing the list does not mark any message read,
 * so unread counts and the icon badge are left to the background check and explicit actions.
 */
class MarkInboxSeenUseCase(
    private val state: NewMailStateRepository,
    private val notifier: NewMailNotifier,
) {
    /** [mailboxId] is blank for the "All inboxes" list, where each row names its own mailbox. */
    suspend operator fun invoke(mailboxId: String, emails: List<EmailSummary>) {
        val byMailbox = emails.groupBy { it.mailboxId.ifBlank { mailboxId } }.filterKeys { it.isNotBlank() }
        for ((id, shown) in byMailbox) {
            shown.mapNotNull { it.receivedAtMillis() }.maxOrNull()?.let { state.advanceWatermark(id, it) }
            notifier.clear(id)
        }
        if (byMailbox.isEmpty() && mailboxId.isNotBlank()) {
            notifier.clear(mailboxId)
        }
    }
}
