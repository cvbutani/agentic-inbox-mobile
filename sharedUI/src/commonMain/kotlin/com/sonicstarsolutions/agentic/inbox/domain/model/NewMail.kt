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
    /** Last known number of unread Inbox rows per mailbox, for the app icon badge. */
    val unreadCounts: Map<String, Int> = emptyMap(),
    /** Consecutive background checks that failed to authenticate. Reset by a successful check. */
    val authFailures: Int = 0,
) {
    companion object {
        /** Consecutive authentication failures before the user is shown a quiet notice. */
        const val AUTH_FAILURE_NOTICE_THRESHOLD = 2
    }
}

/** The new mail one check found in one mailbox, newest first. */
data class NewMailBatch(
    val mailboxId: String,
    val mailboxAddress: String,
    val messages: List<EmailSummary>,
    /** The name the mailbox's screens are titled with. */
    val mailboxName: String = mailboxAddress,
    /** True during quiet hours: the notification still appears, but without sound or vibration. */
    val silent: Boolean = false,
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
                    isConversation = email.isConversation,
                    unreadCount = when {
                        email.threadUnreadCount > 0 -> email.threadUnreadCount
                        email.isUnread() -> 1
                        else -> 0
                    },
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
    val isConversation: Boolean = false,
    /** How many unread messages this notice stands for (the thread's unread count for a conversation). */
    val unreadCount: Int = 1,
)

/** Where a tapped notification leads: a mailbox, and a message in it when there is one. */
data class MailTarget(
    val mailboxId: String,
    val mailboxName: String,
    val emailId: String? = null,
    val threadId: String? = null,
    /** True when the Inbox row stands for a whole conversation, so actions apply to the thread. */
    val isConversation: Boolean = false,
    /** Unread messages this notification stands for; used as the badge decrement if folders can't be read. */
    val unreadCount: Int = 1,
)

/** An action offered directly on a new-mail notification. */
enum class NewMailAction(val id: String) {
    ARCHIVE("com.sonicstarsolutions.agentic.inbox.action.ARCHIVE"),
    MARK_READ("com.sonicstarsolutions.agentic.inbox.action.MARK_READ");

    companion object {
        fun fromId(id: String?): NewMailAction? = entries.firstOrNull { it.id == id }
    }
}

private const val KEY_MAILBOX_ID = "mail.mailboxId"
private const val KEY_MAILBOX_NAME = "mail.mailboxName"
private const val KEY_EMAIL_ID = "mail.emailId"
private const val KEY_THREAD_ID = "mail.threadId"
private const val KEY_IS_CONVERSATION = "mail.isConversation"
private const val KEY_UNREAD_COUNT = "mail.unreadCount"

/** The form a target takes in an iOS notification's user info. */
fun MailTarget.toUserInfo(): Map<String, String> = buildMap {
    put(KEY_MAILBOX_ID, mailboxId)
    put(KEY_MAILBOX_NAME, mailboxName)
    emailId?.let { put(KEY_EMAIL_ID, it) }
    threadId?.let { put(KEY_THREAD_ID, it) }
    if (isConversation) put(KEY_IS_CONVERSATION, "true")
    put(KEY_UNREAD_COUNT, unreadCount.toString())
}

/** The target in [userInfo], or null when the notification is not about mail. */
fun mailTargetFrom(userInfo: Map<*, *>): MailTarget? {
    val mailboxId = userInfo[KEY_MAILBOX_ID] as? String ?: return null
    return MailTarget(
        mailboxId = mailboxId,
        mailboxName = userInfo[KEY_MAILBOX_NAME] as? String ?: mailboxId,
        emailId = userInfo[KEY_EMAIL_ID] as? String,
        threadId = userInfo[KEY_THREAD_ID] as? String,
        isConversation = userInfo[KEY_IS_CONVERSATION] as? String == "true",
        unreadCount = (userInfo[KEY_UNREAD_COUNT] as? String)?.toIntOrNull() ?: 1,
    )
}
