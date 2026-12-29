package com.sonicstarsolutions.agentic.inbox.navigation

import androidx.navigation3.runtime.NavKey
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.displayName

/** Where a shared item's new message should be composed from. */
data class ShareTarget(
    val mailboxId: String,
    val mailboxName: String,
    /** Non-null when composing from the domain-wide "All inboxes" composer. */
    val domain: String? = null,
)

/**
 * Picks the composer's mailbox for a shared item. An inbox already open behind the share wins,
 * so sharing from inside a mailbox composes from that mailbox. With no inbox open (cold start):
 * a single mailbox composes from it directly; several mailboxes on one domain use the
 * domain-wide composer so the sender can be picked there; mailboxes spanning domains fall back
 * to the first one, since a composer belongs to one domain.
 */
fun shareTargetFor(backStack: List<NavKey>, mailboxes: List<Mailbox>): ShareTarget? {
    val inbox = backStack.lastOrNull { it is Inbox } as? Inbox
    if (inbox != null) return ShareTarget(inbox.mailboxId, inbox.mailboxName, inbox.domain)
    // On the mailbox picker (or settings above it) the user is about to choose a mailbox:
    // wait for that choice instead of composing from an arbitrary first mailbox.
    if (backStack.firstOrNull() is MailboxPicker) return null
    return shareTargetFor(mailboxes)
}

/** The cold-start choice from the account's mailboxes; null when there are none yet. */
fun shareTargetFor(mailboxes: List<Mailbox>): ShareTarget? {
    if (mailboxes.isEmpty()) return null
    val sorted = mailboxes.sortedBy { it.email.lowercase() }
    val domains = sorted.map { it.email.substringAfter('@', "").lowercase() }.distinct()
    if (sorted.size > 1 && domains.size == 1 && domains.single().isNotBlank()) {
        return ShareTarget(mailboxId = "", mailboxName = "All inboxes", domain = domains.single())
    }
    val first = sorted.first()
    return ShareTarget(mailboxId = first.id, mailboxName = first.displayName)
}
