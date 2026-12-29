package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailPage
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.QuietHours
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeFolderRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NewMailCheckerTest {

    private val minute = 60_000L
    private val t0 = 1_800_000_000_000L // an arbitrary "now", in epoch millis

    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val mailboxes = FakeMailboxRepository(
        result = Result.success(listOf(mailbox("a"), mailbox("b"))),
    )
    private val inboxes = mutableMapOf<String, Result<List<EmailSummary>>>()
    private val emails = FakeEmailRepository(
        handler = { mailboxId, _, _, _ ->
            (inboxes[mailboxId] ?: Result.success(emptyList())).map { EmailPage(it, it.size) }
        },
    )
    private val folders = FakeFolderRepository().apply {
        handler = { mailboxId ->
            val unread = (inboxes[mailboxId]?.getOrNull().orEmpty()).count { it.isUnread() }
            Result.success(
                SystemFolders.defaults.map { folder ->
                    if (folder.id == SystemFolders.INBOX) {
                        folder.copy(unreadCount = unread, unreadCountKnown = true)
                    } else {
                        folder
                    }
                },
            )
        }
    }
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val notifier = FakeNewMailNotifier()
    private val badge = FakeAppBadge()
    private var now = t0
    private var foreground = false

    private val checker
        get() = NewMailChecker(
            settings = settings,
            mailboxes = mailboxes,
            emails = emails,
            folders = folders,
            state = state,
            notifier = notifier,
            refreshBadge = RefreshAppBadgeUseCase(settings, state, badge),
            now = { now },
            isAppInForeground = { foreground },
            timeZone = { TimeZone.UTC },
        )

    private fun mailbox(id: String) = Mailbox(id = id, email = "$id@example.dev", name = id)

    /** A message received [minutesAfter] minutes after [t0]. */
    private fun mail(
        id: String,
        minutesAfter: Int,
        read: Boolean = false,
        threadUnreadCount: Int = 0,
        mailboxId: String = "a",
    ): EmailSummary = EmailSummary(
        id = id,
        subject = "Subject $id",
        sender = "Sender <sender@example.com>",
        recipient = "$mailboxId@example.dev",
        date = kotlin.time.Instant.fromEpochMilliseconds(t0 + minutesAfter * minute).toString(),
        read = read,
        starred = false,
        threadId = null,
        folderId = "inbox",
        snippet = null,
        threadUnreadCount = threadUnreadCount,
        mailboxId = mailboxId,
    )

    private fun setInbox(mailboxId: String, vararg mail: EmailSummary) {
        inboxes[mailboxId] = Result.success(mail.toList())
    }

    @Test
    fun `does nothing while notifications are off`() = runTest {
        settings.value = NotificationSettings(enabled = false)

        val result = checker.check()

        assertEquals(CheckResult.Skipped, result)
        assertTrue(emails.calls.isEmpty())
    }

    @Test
    fun `does nothing while the app is on screen, where live updates already cover it`() = runTest {
        state.advanceWatermark("a", 0)
        state.advanceWatermark("b", 0)
        setInbox("a", mail("m1", 0))
        foreground = true

        val result = checker.check()

        assertEquals(CheckResult.Skipped, result)
        assertTrue(emails.calls.isEmpty())
        assertTrue(notifier.batches.isEmpty())
    }

    @Test
    fun `a run on screen still takes the missing baselines, so the next one can notify`() = runTest {
        // The first periodic run fires as soon as notifications are turned on, with the app open.
        // Skipping it outright would push the first notification two intervals away.
        setInbox("a", mail("old", 0))
        foreground = true

        assertEquals(CheckResult.Skipped, checker.check())
        assertEquals(t0, state.watermark("a"))
        assertTrue(notifier.batches.isEmpty())

        foreground = false
        now += 31 * minute
        setInbox("a", mail("new", 10), mail("old", 0))
        checker.check()

        assertEquals(listOf("new"), notifier.batches.single().messages.map { it.id })
    }

    @Test
    fun `the first check only sets a baseline and never notifies for existing mail`() = runTest {
        setInbox("a", mail("m1", 0), mail("m2", -30))

        val result = checker.check()

        assertTrue(notifier.batches.isEmpty())
        assertEquals(CheckResult.Done(checked = 2, notified = 0, failed = 0), result)
        assertEquals(t0, state.watermark("a"))
    }

    @Test
    fun `an empty inbox gets a baseline too, so its first message notifies`() = runTest {
        checker.check()
        assertEquals(0L, state.watermark("a"))

        now += 31 * minute
        setInbox("a", mail("m1", 5))
        checker.check()

        assertEquals(listOf("m1"), notifier.batches.single().messages.map { it.id })
    }

    @Test
    fun `later checks notify unread mail newer than the watermark, newest first`() = runTest {
        setInbox("a", mail("old", 0))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("new1", 10), mail("new2", 20), mail("old", 0))
        val result = checker.check()

        val batch = notifier.batches.single()
        assertEquals("a", batch.mailboxId)
        assertEquals("a@example.dev", batch.mailboxAddress)
        assertEquals(listOf("new2", "new1"), batch.messages.map { it.id })
        assertEquals(CheckResult.Done(checked = 2, notified = 2, failed = 0), result)
        assertEquals(t0 + 20 * minute, state.watermark("a"))
    }

    @Test
    fun `the same mail is never notified twice`() = runTest {
        setInbox("a", mail("old", 0))
        checker.check()
        now += 31 * minute
        setInbox("a", mail("new", 10), mail("old", 0))
        checker.check()

        now += 31 * minute
        checker.check()

        assertEquals(1, notifier.batches.size)
    }

    @Test
    fun `mail already read elsewhere does not notify but still moves the watermark`() = runTest {
        setInbox("a", mail("old", 0))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("readOnWeb", 10, read = true), mail("old", 0))
        checker.check()

        assertTrue(notifier.batches.isEmpty())
        assertEquals(t0 + 10 * minute, state.watermark("a"))
    }

    @Test
    fun `a read conversation with unread earlier messages still counts as unread`() = runTest {
        setInbox("a", mail("old", 0))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("thread", 10, read = true, threadUnreadCount = 2), mail("old", 0))
        checker.check()

        assertEquals(listOf("thread"), notifier.batches.single().messages.map { it.id })
    }

    @Test
    fun `reads only page one of the inbox folder`() = runTest {
        checker.check()

        assertTrue(emails.calls.isNotEmpty())
        assertTrue(emails.calls.all { it.folder == "inbox" && it.page == 1 })
    }

    @Test
    fun `a mailbox checked recently is not due yet`() = runTest {
        checker.check()
        emails.calls.clear()

        now += 10 * minute
        checker.check()

        assertTrue(emails.calls.isEmpty())
    }

    @Test
    fun `a mailbox is due a little before its interval, since the OS runs work late or early`() = runTest {
        checker.check()
        emails.calls.clear()

        now += 26 * minute
        checker.check()

        assertEquals(setOf("a", "b"), emails.calls.map { it.mailboxId }.toSet())
    }

    @Test
    fun `a mailbox with its own interval is checked on its own schedule`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("b" to MailboxNotificationOverride(intervalMinutes = 120)),
        )
        checker.check()
        emails.calls.clear()

        now += 31 * minute
        checker.check()

        assertEquals(listOf("a"), emails.calls.map { it.mailboxId })
    }

    @Test
    fun `a mailbox that opted out is never fetched`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("b" to MailboxNotificationOverride(enabled = false)),
        )

        checker.check()

        assertEquals(listOf("a"), emails.calls.map { it.mailboxId }.distinct())
    }

    @Test
    fun `one failing mailbox does not stop the others and is retried next run`() = runTest {
        inboxes["a"] = Result.failure(RuntimeException("offline"))
        setInbox("b", mail("b1", 0, mailboxId = "b"))

        val result = checker.check()

        assertEquals(CheckResult.Done(checked = 1, notified = 0, failed = 1), result)
        assertEquals(null, state.lastCheckedAt("a"))
        assertEquals(t0, state.lastCheckedAt("b"))
    }

    @Test
    fun `fails when the mailbox list cannot be loaded`() = runTest {
        mailboxes.result = Result.failure(RuntimeException("signed out"))

        assertEquals(CheckResult.Failed, checker.check())
    }

    @Test
    fun `a notification that cannot be shown leaves the watermark so it is tried again`() = runTest {
        setInbox("a", mail("old", 0))
        checker.check()
        now += 31 * minute
        setInbox("a", mail("new", 10), mail("old", 0))
        notifier.failWith = IllegalStateException("permission revoked")

        val result = checker.check()

        assertEquals(CheckResult.Done(checked = 1, notified = 0, failed = 1), result)
        assertEquals(t0, state.watermark("a"))

        notifier.failWith = null
        now += 31 * minute
        checker.check()
        assertEquals(listOf("new"), notifier.batches.single().messages.map { it.id })
    }

    @Test
    fun `each mailbox is notified separately`() = runTest {
        setInbox("a", mail("a0", 0))
        setInbox("b", mail("b0", 0, mailboxId = "b"))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("a1", 5), mail("a0", 0))
        setInbox("b", mail("b1", 6, mailboxId = "b"), mail("b0", 0, mailboxId = "b"))
        checker.check()

        assertEquals(setOf("a", "b"), notifier.batches.map { it.mailboxId }.toSet())
    }

    @Test
    fun `a check updates the icon badge to the total unread count of enabled mailboxes`() = runTest {
        setInbox("a", mail("a0", 0))
        setInbox("b", mail("b0", 0, mailboxId = "b"))

        checker.check()

        assertEquals(2, badge.count)

        now += 31 * minute
        setInbox("a", mail("a1", 5), mail("a0", 0))
        setInbox("b", mail("b0", 0, mailboxId = "b"))
        checker.check()

        assertEquals(3, badge.count)
    }

    @Test
    fun `the badge uses the server folder unread count beyond the fetched page`() = runTest {
        setInbox("a", *Array(50) { i -> mail("a$i", i) })
        folders.handler = { mailboxId ->
            Result.success(
                SystemFolders.defaults.map { folder ->
                    val unread = if (folder.id == SystemFolders.INBOX && mailboxId == "a") 120 else 0
                    folder.copy(unreadCount = unread, unreadCountKnown = true)
                },
            )
        }

        checker.check()

        assertEquals(120, badge.count)
    }

    @Test
    fun `an omitted inbox folder falls back to the page count instead of clearing the badge`() = runTest {
        setInbox("a", *Array(50) { i -> mail("a$i", i) })
        // Defaults are synthesized when the server omits the folder: count unknown, not zero.
        folders.handler = { Result.success(SystemFolders.defaults) }

        checker.check()

        assertEquals(50, badge.count)
    }

    @Test
    fun `a complete inbox page refreshes the badge without a folder request`() = runTest {
        setInbox("a", mail("a0", 0), mail("a1", 5))

        checker.check()

        assertEquals(0, folders.getFoldersCalls)
        assertEquals(2, badge.count)
    }

    @Test
    fun `an unchanged capped inbox keeps its known count without another folder request`() = runTest {
        setInbox("a", *Array(50) { i -> mail("a$i", i) })
        folders.handler = {
            Result.success(
                SystemFolders.defaults.map { folder ->
                    if (folder.id == SystemFolders.INBOX) folder.copy(unreadCount = 60, unreadCountKnown = true) else folder
                },
            )
        }
        checker.check()
        assertEquals(1, folders.getFoldersCalls)
        assertEquals(60, badge.count)

        now += 31 * minute
        checker.check()

        assertEquals(1, folders.getFoldersCalls, "no new mail and a capped page keep the known count")
        assertEquals(60, badge.count)
    }

    @Test
    fun `a foreground baseline check refreshes the badge`() = runTest {
        setInbox("a", mail("a0", 0), mail("a1", 5))
        setInbox("b", mail("b0", 0, mailboxId = "b"))
        foreground = true

        checker.check()

        assertEquals(3, badge.count)
    }

    @Test
    fun `the badge ignores mailboxes the user turned off`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("b" to MailboxNotificationOverride(enabled = false)),
        )
        state.setUnreadCount("a", 0)
        state.setUnreadCount("b", 7)
        setInbox("a", mail("a0", 0))

        checker.check()

        assertEquals(1, badge.count)
    }

    @Test
    fun `mail arriving during quiet hours is delivered silently and still advances the watermark`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            quietHours = QuietHours(enabled = true, startMinute = 7 * 60, endMinute = 9 * 60),
        )
        setInbox("a", mail("old", 0))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("new", 10), mail("old", 0))
        val result = checker.check()

        val batch = notifier.batches.single()
        assertTrue(batch.silent)
        assertEquals(listOf("new"), batch.messages.map { it.id })
        assertEquals(t0 + 10 * minute, state.watermark("a"))
        assertEquals(CheckResult.Done(checked = 2, notified = 1, failed = 0), result)
        assertEquals(2, badge.count)
    }

    @Test
    fun `mail outside quiet hours alerts normally`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            quietHours = QuietHours(enabled = true, startMinute = 22 * 60, endMinute = 7 * 60),
        )
        setInbox("a", mail("old", 0))
        checker.check()

        now += 31 * minute
        setInbox("a", mail("new", 10), mail("old", 0))
        checker.check()

        assertFalse(notifier.batches.single().silent)
    }

    @Test
    fun `repeated authentication failures are counted and a successful check resets them`() = runTest {
        inboxes["a"] = Result.failure(ApiException(403, "denied"))

        checker.check()
        assertEquals(1, state.authFailureCount())

        checker.check()
        assertEquals(2, state.authFailureCount())

        setInbox("a", mail("old", 0))
        emails.calls.clear()
        now += 31 * minute
        checker.check()

        assertEquals(0, state.authFailureCount())
    }

    @Test
    fun `a non-authentication failure does not count as an authentication failure`() = runTest {
        inboxes["a"] = Result.failure(RuntimeException("offline"))

        checker.check()

        assertEquals(0, state.authFailureCount())
    }
}
