package com.sonicstarsolutions.agentic.inbox.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.navigation.NotificationRouter
import org.koin.mp.KoinPlatform

private const val EXTRA_MAILBOX_ID = "mail.mailboxId"
private const val EXTRA_MAILBOX_NAME = "mail.mailboxName"
private const val EXTRA_EMAIL_ID = "mail.emailId"
private const val EXTRA_THREAD_ID = "mail.threadId"
private const val EXTRA_IS_CONVERSATION = "mail.isConversation"
private const val EXTRA_UNREAD_COUNT = "mail.unreadCount"
private const val EXTRA_ACTION = "mail.action"

/** Opens the app at [target]. */
internal fun mailIntent(context: Context, target: MailTarget): Intent =
    requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Distinct data keeps one notification's PendingIntent from taking another's extras.
        .setData(Uri.fromParts("agenticinbox-mail", "${target.mailboxId}/${target.emailId.orEmpty()}", null))
        .putExtra(EXTRA_MAILBOX_ID, target.mailboxId)
        .putExtra(EXTRA_MAILBOX_NAME, target.mailboxName)
        .putExtra(EXTRA_EMAIL_ID, target.emailId)
        .putExtra(EXTRA_THREAD_ID, target.threadId)
        .putExtra(EXTRA_IS_CONVERSATION, target.isConversation)
        .putExtra(EXTRA_UNREAD_COUNT, target.unreadCount)

/** Passes a tapped notification on to the app's navigation; other intents are ignored. */
fun openFromNotification(intent: Intent?) {
    if (intent == null) return
    // Reopening from Recents replays the old intent; that is not a new tap.
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
    val mailboxId = intent.getStringExtra(EXTRA_MAILBOX_ID) ?: return
    KoinPlatform.getKoin().get<NotificationRouter>().open(
        MailTarget(
            mailboxId = mailboxId,
            mailboxName = intent.getStringExtra(EXTRA_MAILBOX_NAME) ?: mailboxId,
            emailId = intent.getStringExtra(EXTRA_EMAIL_ID),
            threadId = intent.getStringExtra(EXTRA_THREAD_ID),
            isConversation = intent.getBooleanExtra(EXTRA_IS_CONVERSATION, false),
            unreadCount = intent.getIntExtra(EXTRA_UNREAD_COUNT, 1),
        ),
    )
}

/** The broadcast sent when a notification action button is tapped. */
internal fun mailActionIntent(context: Context, target: MailTarget, action: NewMailAction): Intent =
    Intent(context, NewMailActionReceiver::class.java)
        .setAction(action.id)
        // Distinct data keeps each message/action PendingIntent from reusing another's extras.
        .setData(
            Uri.fromParts(
                "agenticinbox-action",
                "${target.mailboxId}/${target.emailId.orEmpty()}/${action.name}",
                null,
            ),
        )
        .putExtra(EXTRA_MAILBOX_ID, target.mailboxId)
        .putExtra(EXTRA_MAILBOX_NAME, target.mailboxName)
        .putExtra(EXTRA_EMAIL_ID, target.emailId)
        .putExtra(EXTRA_THREAD_ID, target.threadId)
        .putExtra(EXTRA_IS_CONVERSATION, target.isConversation)
        .putExtra(EXTRA_UNREAD_COUNT, target.unreadCount)
        .putExtra(EXTRA_ACTION, action.id)

internal fun mailActionPendingIntent(context: Context, target: MailTarget, action: NewMailAction): PendingIntent =
    PendingIntent.getBroadcast(
        context,
        (target.mailboxId + target.emailId.orEmpty() + action.name).hashCode(),
        mailActionIntent(context, target, action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

/** Reads back a [NewMailAction] broadcast; null for anything that is not one. */
internal fun mailActionFrom(intent: Intent?): Pair<NewMailAction, MailTarget>? {
    if (intent == null) return null
    val action = NewMailAction.fromId(intent.getStringExtra(EXTRA_ACTION)) ?: return null
    val mailboxId = intent.getStringExtra(EXTRA_MAILBOX_ID) ?: return null
    val emailId = intent.getStringExtra(EXTRA_EMAIL_ID) ?: return null
    val target = MailTarget(
        mailboxId = mailboxId,
        mailboxName = intent.getStringExtra(EXTRA_MAILBOX_NAME) ?: mailboxId,
        emailId = emailId,
        threadId = intent.getStringExtra(EXTRA_THREAD_ID),
        isConversation = intent.getBooleanExtra(EXTRA_IS_CONVERSATION, false),
        unreadCount = intent.getIntExtra(EXTRA_UNREAD_COUNT, 1),
    )
    return action to target
}
