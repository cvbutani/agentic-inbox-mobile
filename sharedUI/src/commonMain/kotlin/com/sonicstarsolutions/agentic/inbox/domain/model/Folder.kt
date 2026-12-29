package com.sonicstarsolutions.agentic.inbox.domain.model

data class Folder(
    val id: String,
    val name: String,
    val unreadCount: Int = 0,
    val isSystem: Boolean = false,
    /** False for a synthesized default or cached row whose unread count did not come from the
     * server in this response, so callers never mistake an omitted count for a real zero. */
    val unreadCountKnown: Boolean = true,
)

/**
 * System folder ids, from the Worker's shared/folders.ts — always present, never user-editable,
 * and always shown in the drawer ahead of any custom folder. Server-reported unread counts get
 * merged onto these defaults by FolderRepositoryImpl; the id/name/order here is the fallback.
 */
object SystemFolders {
    const val INBOX = "inbox"
    const val DRAFT = "draft"
    const val SENT = "sent"
    const val ARCHIVE = "archive"
    const val SPAM = "spam"
    const val TRASH = "trash"

    /** Client-only pseudo-folder shown when there are queued sends. Never sent to the server. */
    const val OUTBOX = "outbox"

    val defaults: List<Folder> = listOf(
        Folder(id = INBOX, name = "Inbox", isSystem = true, unreadCountKnown = false),
        Folder(id = DRAFT, name = "Drafts", isSystem = true, unreadCountKnown = false),
        Folder(id = SENT, name = "Sent", isSystem = true, unreadCountKnown = false),
        Folder(id = ARCHIVE, name = "Archive", isSystem = true, unreadCountKnown = false),
        Folder(id = SPAM, name = "Junk", isSystem = true, unreadCountKnown = false),
        Folder(id = TRASH, name = "Trash", isSystem = true, unreadCountKnown = false),
    )

    val ids: Set<String> = defaults.map { it.id }.toSet()
}
