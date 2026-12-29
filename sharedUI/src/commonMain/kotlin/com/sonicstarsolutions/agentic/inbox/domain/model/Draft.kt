package com.sonicstarsolutions.agentic.inbox.domain.model

/**
 * An unsent message the composer is holding onto.
 *
 * Room is the offline cache and outbox for server drafts: the same id is used as the server draft
 * id (`draft_id` on create, the path id on update), so a draft started on one device resumes and
 * updates the same row on the web and other devices. A draft with [pendingSync] has local changes
 * not yet accepted by the server and is retried later; [serverSynced] says the id already exists
 * on the server (update rather than create).
 *
 * [mode] is the name of a [com.sonicstarsolutions.agentic.inbox.ui.compose.ComposeMode] value,
 * carried as a String for the same reason the Compose nav destination does it: the domain layer
 * shouldn't depend on a UI enum. Together with [originalEmailId] and [threadId] it's what lets a
 * resumed reply still reply to the right message.
 */
data class Draft(
    val id: String,
    val mailboxId: String,
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val subject: String = "",
    val body: String = "",
    val mode: String,
    val originalEmailId: String? = null,
    val threadId: String? = null,
    val updatedAt: Long,
    /** Files attached to the draft, stored with it so resuming never drops them. */
    val attachments: List<ComposeAttachment> = emptyList(),
    /** True when [attachments] was stored with the draft. False for a draft from before
     * attachments were persisted, where an empty list means "unknown", not "none". */
    val attachmentsPersisted: Boolean = false,
    /** True once the server has accepted this id as a draft (updates use PUT). */
    val serverSynced: Boolean = false,
    /** True while local changes have not reached the server yet (offline outbox). */
    val pendingSync: Boolean = false,
    /**
     * True when the server rejected an update because this id is no longer a draft (409, e.g.
     * it was sent from another client). The local copy is kept and no longer retried/deleted
     * against the server until the user edits it again.
     */
    val syncConflict: Boolean = false,
) {
    /** A draft with nothing in it isn't worth keeping - the composer deletes rather than saves
     * these, so closing an untouched composer doesn't litter the Drafts folder. */
    val isEmpty: Boolean
        get() = to.isBlank() && cc.isBlank() && bcc.isBlank() && subject.isBlank() && body.isBlank() && attachments.isEmpty()
}

/** A server draft deletion still waiting to reach the Worker (offline cleanup retry). */
data class PendingDraftDeletion(
    val mailboxId: String,
    val draftId: String,
)
