package com.sonicstarsolutions.agentic.inbox.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.navigation.NotificationRouter
import org.koin.mp.KoinPlatform

private const val EXTRA_MAILBOX_ID = "mail.mailboxId"
private const val EXTRA_MAILBOX_NAME = "mail.mailboxName"
private const val EXTRA_EMAIL_ID = "mail.emailId"
private const val EXTRA_THREAD_ID = "mail.threadId"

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
        ),
    )
}
