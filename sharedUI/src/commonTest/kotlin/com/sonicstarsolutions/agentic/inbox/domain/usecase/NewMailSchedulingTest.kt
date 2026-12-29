package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailScheduler
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NewMailSchedulingTest {

    private val settings = FakeNotificationSettingsRepository()
    private val mailboxes = FakeMailboxRepository(
        result = Result.success(listOf("a", "b").map { Mailbox(id = it, email = "$it@example.dev", name = it) }),
    )
    private val scheduler = FakeNewMailScheduler()
    private val notifier = FakeNewMailNotifier()
    private val badge = FakeAppBadge()
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())

    private val refresh
        get() = RefreshNewMailChecksUseCase(
            settings,
            mailboxes,
            state,
            scheduler,
            RefreshAppBadgeUseCase(settings, state, badge),
        )

    @Test
    fun `cancels the schedule while notifications are off`() = runTest {
        settings.value = NotificationSettings(enabled = false)

        refresh()

        assertEquals(listOf("cancel()"), scheduler.calls)
    }

    @Test
    fun `schedules at the default interval when notifications are on`() = runTest {
        settings.value = NotificationSettings(enabled = true)

        refresh()

        assertEquals(listOf("schedule(30)"), scheduler.calls)
    }

    @Test
    fun `schedules at the shortest interval any enabled mailbox needs`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            defaultIntervalMinutes = 120,
            mailboxes = mapOf("b" to MailboxNotificationOverride(intervalMinutes = 60)),
        )

        refresh()

        assertEquals(listOf("schedule(60)"), scheduler.calls)
    }

    @Test
    fun `cancels when every mailbox has opted out`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf(
                "a" to MailboxNotificationOverride(enabled = false),
                "b" to MailboxNotificationOverride(enabled = false),
            ),
        )

        refresh()

        assertEquals(listOf("cancel()"), scheduler.calls)
    }

    @Test
    fun `disabling a mailbox forgets its unread count and updates the badge`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("a" to MailboxNotificationOverride(enabled = false)),
        )
        state.setUnreadCount("a", 2)
        state.setUnreadCount("b", 3)

        refresh(forgottenMailboxIds = listOf("a"))

        assertNull(state.unreadCounts()["a"])
        assertEquals(3, badge.count)
    }

    @Test
    fun `deleting one mailbox forgets it and refreshes the badge while another stays enabled`() = runTest {
        settings.value = NotificationSettings(enabled = true)
        state.setUnreadCount("a", 2)
        state.setUnreadCount("b", 3)

        refresh(knownMailboxIds = listOf("b"), forgottenMailboxIds = listOf("a"))

        assertNull(state.unreadCounts()["a"])
        assertEquals(3, badge.count)
        assertEquals(listOf("schedule(30)"), scheduler.calls)
    }

    @Test
    fun `leaves the schedule alone when the mailbox list cannot be loaded`() = runTest {
        settings.value = NotificationSettings(enabled = true)
        mailboxes.result = Result.failure(RuntimeException("offline"))

        refresh()

        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun `stopping checks cancels work, forgets what was seen and clears notifications`() = runTest {
        state.advanceWatermark("a", 1_000)
        state.recordCheck("a", at = 5)

        StopNewMailChecksUseCase(scheduler, state, notifier, badge)()

        assertEquals(listOf("cancel()"), scheduler.calls)
        assertNull(state.watermark("a"))
        assertNull(state.lastCheckedAt("a"))
        assertEquals(1, notifier.clearAllCalls)
        assertEquals(listOf(0), badge.calls)
    }

    @Test
    fun `turning notifications off clears the icon badge`() = runTest {
        settings.value = NotificationSettings(enabled = false)

        refresh()

        assertEquals(listOf(0), badge.calls)
    }

    @Test
    fun `at most five new messages are shown one by one, more become a single summary`() {
        fun batch(count: Int) = NewMailBatch(
            mailboxId = "a",
            mailboxAddress = "a@example.dev",
            messages = List(count) {
                EmailSummary("m$it", "s", "x", "y", "2026-12-04T10:00:00Z", false, false, null, "inbox", null)
            },
        )

        assertTrue(batch(1).showIndividually)
        assertTrue(batch(5).showIndividually)
        assertFalse(batch(6).showIndividually)
    }
}
