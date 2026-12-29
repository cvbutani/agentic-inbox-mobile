package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailNotice
import com.sonicstarsolutions.agentic.inbox.domain.model.toUserInfo
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * One thread per mailbox. Identifiers start with the mailbox, which is how [clear] finds them.
 * Hiding sender and subject on a locked screen is the system's "Show Previews" setting.
 */
class IosNewMailNotifier(private val permission: NotificationPermission) : NewMailNotifier {

    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun notify(batch: NewMailBatch) {
        if (!permission.isGranted()) {
            println("[NewMail] not notifying ${batch.mailboxId}: permission not granted")
            return
        }
        // iOS groups by thread itself, so a heading is only needed when nothing is listed.
        val notices = if (batch.showIndividually) batch.notices() else listOf(batch.summary())
        notices.forEach { add(batch, it) }
        println("[NewMail] posted ${notices.size} notification(s) for ${batch.mailboxId}")
    }

    private suspend fun add(batch: NewMailBatch, notice: NewMailNotice): Unit = suspendCoroutine { continuation ->
        val content = UNMutableNotificationContent().apply {
            setTitle(notice.title)
            setBody(notice.text)
            setSubtitle(if (batch.showIndividually) "" else batch.mailboxName)
            // Quiet hours: still delivered, just silent.
            setSound(if (batch.silent) null else UNNotificationSound.defaultSound)
            setThreadIdentifier("mail:${batch.mailboxId}")
            val target = MailTarget(
                mailboxId = batch.mailboxId,
                mailboxName = batch.mailboxName,
                emailId = notice.emailId,
                threadId = notice.threadId,
                isConversation = notice.isConversation,
                unreadCount = notice.unreadCount,
            )
            setUserInfo(target.toUserInfo().entries.associate { (key, value) -> key as Any? to value as Any? })
            if (notice.emailId != null) setCategoryIdentifier(MAIL_ACTION_CATEGORY)
        }
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = prefix(batch.mailboxId) + (notice.emailId ?: "summary"),
            content = content,
            trigger = null,
        )
        center.addNotificationRequest(request) { error ->
            if (error == null) {
                continuation.resume(Unit)
            } else {
                println("[NewMail] couldn't post notification: ${error.localizedDescription}")
                // The checker then keeps its watermark and tries again.
                continuation.resumeWithException(IllegalStateException(error.localizedDescription))
            }
        }
    }

    override fun clear(mailboxId: String) {
        center.getDeliveredNotificationsWithCompletionHandler { delivered ->
            val ids = delivered.orEmpty()
                .filterIsInstance<UNNotification>()
                .map { it.request.identifier }
                .filter { it.startsWith(prefix(mailboxId)) }
            if (ids.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(ids)
        }
    }

    override fun dismiss(mailboxId: String, emailId: String) {
        center.removeDeliveredNotificationsWithIdentifiers(listOf(prefix(mailboxId) + emailId))
    }

    override fun clearAll() = center.removeAllDeliveredNotifications()

    private fun prefix(mailboxId: String) = "mail:$mailboxId:"
}
