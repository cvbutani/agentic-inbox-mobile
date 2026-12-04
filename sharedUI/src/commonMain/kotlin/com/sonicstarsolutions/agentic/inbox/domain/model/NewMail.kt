package com.sonicstarsolutions.agentic.inbox.domain.model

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
) {
    /** True to show one notification per message; false to show a single summary instead. */
    val showIndividually: Boolean get() = messages.size <= MAX_INDIVIDUAL

    companion object {
        const val MAX_INDIVIDUAL = 5
    }
}
