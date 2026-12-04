package com.sonicstarsolutions.agentic.inbox.domain.model

import com.sonicstarsolutions.agentic.inbox.util.EmailAddressUtils
import kotlinx.serialization.Serializable

/** What background checks remember about each mailbox, keyed by mailbox id. */
@Serializable
data class NewMailState(
    /** Received time (epoch millis) of the newest Inbox message already notified or seen. */
    val watermarks: Map<String, Long> = emptyMap(),
    /** When the mailbox was last checked successfully (epoch millis). */
    val lastCheckedAt: Map<String, Long> = emptyMap(),
)

/** The new mail one check found in one mailbox, newest first. */
data class NewMailBatch(
    val mailboxId: String,
    val mailboxAddress: String,
    val messages: List<EmailSummary>,
    /** The name the mailbox's screens are titled with. */
    val mailboxName: String = mailboxAddress,
) {
    /** True to show one notification per message; false to show a single summary instead. */
    val showIndividually: Boolean get() = messages.size <= MAX_INDIVIDUAL

    /** One notice per message, oldest first so the newest is posted last and sits on top. Empty
     * when there are too many to list. */
    fun notices(): List<NewMailNotice> =
        if (!showIndividually) {
            emptyList()
        } else {
            messages.asReversed().map { email ->
                val sender = EmailAddressUtils.parseAddresses(email.sender).firstOrNull()
                NewMailNotice(
                    title = sender?.name ?: sender?.address ?: email.sender,
                    text = email.subject.ifBlank { "(no subject)" },
                    emailId = email.id,
                    threadId = email.threadId,
                )
            }
        }

    /** Stands for the whole batch: alone when there are too many to list, else as the heading. */
    fun summary(): NewMailNotice = NewMailNotice(
        title = if (messages.size == 1) "1 new message" else "${messages.size} new messages",
        text = mailboxAddress,
    )

    companion object {
        const val MAX_INDIVIDUAL = 5
    }
}

/** The words of one notification, and the message it opens (none for a summary). */
data class NewMailNotice(
    val title: String,
    val text: String,
    val emailId: String? = null,
    val threadId: String? = null,
)

/** Where a tapped notification leads: a mailbox, and a message in it when there is one. */
data class MailTarget(
    val mailboxId: String,
    val mailboxName: String,
    val emailId: String? = null,
    val threadId: String? = null,
)
