package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.isAuthenticationFailure
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.model.displayName
import com.sonicstarsolutions.agentic.inbox.domain.repository.EmailRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.FolderRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.MailboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.NotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.platform.NewMailNotifier
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

sealed interface CheckResult {
    /** Nothing was notified by design: notifications are off, or the app is on screen. */
    data object Skipped : CheckResult

    /** The mailbox list could not be loaded; the whole run is worth retrying. */
    data object Failed : CheckResult

    data class Done(val checked: Int, val notified: Int, val failed: Int) : CheckResult
}

/**
 * One background run: looks at the Inbox of every mailbox that is due and notifies for unread
 * mail newer than that mailbox's watermark.
 */
class NewMailChecker(
    private val settings: NotificationSettingsRepository,
    private val mailboxes: MailboxRepository,
    private val emails: EmailRepository,
    private val folders: FolderRepository,
    private val state: NewMailStateRepository,
    private val notifier: NewMailNotifier,
    private val refreshBadge: RefreshAppBadgeUseCase,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** On screen, the live updates already show new mail. */
    private val isAppInForeground: () -> Boolean = { false },
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    suspend fun check(): CheckResult {
        // On screen, nothing is notified; the run only takes baselines that are still missing.
        val onScreen = isAppInForeground()
        val config = settings.current()
        if (!config.enabled) return CheckResult.Skipped
        val all = mailboxes.getMailboxes().getOrElse { error ->
            if (!onScreen && error.isAuthenticationFailure()) state.recordAuthFailure()
            return CheckResult.Failed
        }

        val startedAt = now()
        val silent = config.quietHours.isActiveAt(startedAt, timeZone())
        var checked = 0
        var notified = 0
        var failed = 0
        var sawAuthFailure = false
        for (mailbox in all) {
            if (!config.isEnabledFor(mailbox.id)) continue
            val wanted = if (onScreen) state.watermark(mailbox.id) == null else isDue(mailbox.id, config, startedAt)
            if (!wanted) continue
            when (val outcome = checkMailbox(mailbox, startedAt, silent)) {
                is MailboxCheck.Failed -> {
                    failed++
                    if (outcome.error?.isAuthenticationFailure() == true) sawAuthFailure = true
                }
                is MailboxCheck.Checked -> {
                    checked++
                    notified += outcome.notified
                }
            }
        }
        if (!onScreen) {
            if (sawAuthFailure) {
                state.recordAuthFailure()
            } else if (checked > 0) {
                state.resetAuthFailures()
            }
        }
        // Foreground checks still refresh unread counts for mailboxes getting their baseline.
        if (!onScreen || checked > 0) refreshBadge()
        return if (onScreen) CheckResult.Skipped else CheckResult.Done(checked, notified, failed)
    }

    private suspend fun isDue(mailboxId: String, config: NotificationSettings, at: Long): Boolean {
        val last = state.lastCheckedAt(mailboxId) ?: return true
        return at - last >= config.intervalFor(mailboxId) * MILLIS_PER_MINUTE - DUE_SLACK_MILLIS
    }

    private sealed interface MailboxCheck {
        data class Checked(val notified: Int) : MailboxCheck
        data class Failed(val error: Throwable?) : MailboxCheck
    }

    /** How many messages were notified, or why the mailbox could not be checked. */
    private suspend fun checkMailbox(mailbox: Mailbox, at: Long, silent: Boolean): MailboxCheck {
        val mailboxId = mailbox.id
        val page = emails.getEmails(mailboxId, SystemFolders.INBOX, page = 1, limit = CHECK_LIMIT)
            .getOrElse { return MailboxCheck.Failed(it) }
        val watermark = state.watermark(mailboxId)
        // No watermark means this is the baseline run: existing mail is not news.
        val fresh = if (watermark == null) {
            emptyList()
        } else {
            page.emails
                .filter { it.isUnread() && (it.receivedAtMillis() ?: 0) > watermark }
                .sortedByDescending { it.receivedAtMillis() }
        }
        if (fresh.isNotEmpty()) {
            try {
                notifier.notify(NewMailBatch(mailboxId, mailbox.email, fresh, mailbox.displayName, silent))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Leave the watermark where it is so the next run tries again.
                return MailboxCheck.Failed(e)
            }
        }
        // A short page contains the whole Inbox, so its unread count needs no extra request.
        // A capped page is only refreshed from the server folder count when something changed
        // (new mail) or no count is known yet; an unchanged capped run keeps the last known total
        // instead of spending one folder request per mailbox on every background run.
        val pageUnread = page.emails.count { it.isUnread() }
        val pageComplete = page.emails.size < CHECK_LIMIT
        val knownUnread = state.unreadCounts()[mailboxId]
        val unreadCount = when {
            pageComplete -> pageUnread
            fresh.isNotEmpty() || knownUnread == null ->
                folders.getFolders(mailboxId).getOrNull()
                    ?.firstOrNull { it.id == SystemFolders.INBOX && it.unreadCountKnown }
                    ?.unreadCount
                    ?: pageUnread
            else -> knownUnread
        }
        if (unreadCount != knownUnread) state.setUnreadCount(mailboxId, unreadCount)
        state.advanceWatermark(mailboxId, page.emails.mapNotNull { it.receivedAtMillis() }.maxOrNull() ?: 0)
        state.recordCheck(mailboxId, at)
        return MailboxCheck.Checked(fresh.size)
    }

    private companion object {
        const val CHECK_LIMIT = 50
        const val MILLIS_PER_MINUTE = 60_000L

        /** The OS runs periodic work a little early or late; without slack a mailbox checked at
         * 30:00 would be skipped at 29:50 and wait a whole extra interval. */
        const val DUE_SLACK_MILLIS = 5 * MILLIS_PER_MINUTE
    }
}

/** The message's received time, or null when the server's date cannot be read. */
internal fun EmailSummary.receivedAtMillis(): Long? =
    try {
        Instant.parse(date).toEpochMilliseconds()
    } catch (e: IllegalArgumentException) {
        null
    }
