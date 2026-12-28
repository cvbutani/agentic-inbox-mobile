package com.sonicstarsolutions.agentic.inbox.platform

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailNotice

/**
 * One "New mail" channel, grouped per mailbox. Each notification is tagged with its mailbox id,
 * which is how [clear] finds them again.
 */
class AndroidNewMailNotifier(
    private val context: Context,
    @DrawableRes private val smallIcon: Int,
) : NewMailNotifier {

    private val manager get() = NotificationManagerCompat.from(context)

    // Lint cannot see that areNotificationsEnabled() covers the permission.
    @SuppressLint("MissingPermission")
    override suspend fun notify(batch: NewMailBatch) {
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("New mail")
                .setShowBadge(true)
                .build(),
        )
        batch.notices().forEach { notice ->
            manager.notify(batch.mailboxId, notice.emailId.hashCode(), build(batch, notice, isSummary = false))
        }
        manager.notify(batch.mailboxId, SUMMARY_ID, build(batch, batch.summary(), isSummary = true))
    }

    override fun clear(mailboxId: String) {
        val system = context.getSystemService(NotificationManager::class.java)
        system.activeNotifications
            .filter { it.tag == mailboxId }
            .forEach { system.cancel(it.tag, it.id) }
    }

    override fun dismiss(mailboxId: String, emailId: String) {
        val system = context.getSystemService(NotificationManager::class.java)
        val id = emailId.hashCode()
        system.cancel(mailboxId, id)
        val remaining = system.activeNotifications.count {
            it.tag == mailboxId && it.id != SUMMARY_ID && it.id != id
        }
        if (remaining == 0) system.cancel(mailboxId, SUMMARY_ID)
    }

    override fun clearAll() = manager.cancelAll()

    private fun build(batch: NewMailBatch, notice: NewMailNotice, isSummary: Boolean): Notification {
        val target = MailTarget(
            mailboxId = batch.mailboxId,
            mailboxName = batch.mailboxName,
            emailId = notice.emailId,
            threadId = notice.threadId,
            isConversation = notice.isConversation,
            unreadCount = notice.unreadCount,
        )
        val tap = PendingIntent.getActivity(
            context,
            (batch.mailboxId + notice.emailId.orEmpty()).hashCode(),
            mailIntent(context, target),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // What a locked screen shows when the user hides sensitive content: no sender, no subject.
        val public = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle("New mail")
            .build()
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setSubText(batch.mailboxAddress)
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setGroup("mail:${batch.mailboxId}")
            .setGroupSummary(isSummary)
            // Beside individual messages the heading stays quiet; on its own it must alert.
            .setGroupAlertBehavior(
                if (batch.showIndividually) {
                    NotificationCompat.GROUP_ALERT_CHILDREN
                } else {
                    NotificationCompat.GROUP_ALERT_ALL
                },
            )
        if (batch.silent) {
            builder.setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW)
        }
        // Actions only make sense for a concrete message, not the summary.
        if (!isSummary && notice.emailId != null) {
            builder.addAction(
                NotificationCompat.Action(
                    android.R.drawable.ic_menu_save,
                    "Archive",
                    mailActionPendingIntent(context, target, NewMailAction.ARCHIVE),
                ),
            )
            builder.addAction(
                NotificationCompat.Action(
                    android.R.drawable.ic_menu_view,
                    "Mark as read",
                    mailActionPendingIntent(context, target, NewMailAction.MARK_READ),
                ),
            )
        }
        return builder.build()
    }

    private companion object {
        const val CHANNEL_ID = "new_mail"
        const val SUMMARY_ID = 0
    }
}
