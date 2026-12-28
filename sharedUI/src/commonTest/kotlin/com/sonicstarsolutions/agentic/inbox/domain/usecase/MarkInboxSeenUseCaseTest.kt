package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MarkInboxSeenUseCaseTest {

    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val notifier = FakeNewMailNotifier()
    private val badge = FakeAppBadge()
    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val markSeen = MarkInboxSeenUseCase(state, notifier, RefreshAppBadgeUseCase(settings, state, badge))

    private fun mail(id: String, date: String, mailboxId: String = "") = EmailSummary(
        id = id, subject = "s", sender = "x", recipient = "y", date = date, read = false, starred = false,
        threadId = null, folderId = "inbox", snippet = null, mailboxId = mailboxId,
    )

    private fun millis(date: String) = kotlin.time.Instant.parse(date).toEpochMilliseconds()

    @Test
    fun `moves the watermark to the newest message shown and clears that mailbox's notifications`() = runTest {
        markSeen(
            mailboxId = "a",
            emails = listOf(mail("1", "2026-12-04T10:00:00Z"), mail("2", "2026-12-04T11:00:00Z")),
        )

        assertEquals(millis("2026-12-04T11:00:00Z"), state.watermark("a"))
        assertEquals(listOf("a"), notifier.clearedMailboxes)
    }

    @Test
    fun `an empty inbox still clears notifications but sets no watermark`() = runTest {
        markSeen(mailboxId = "a", emails = emptyList())

        assertNull(state.watermark("a"))
        assertEquals(listOf("a"), notifier.clearedMailboxes)
    }

    @Test
    fun `never moves the watermark back, as when an offline cache shows older mail`() = runTest {
        state.advanceWatermark("a", millis("2026-12-04T12:00:00Z"))

        markSeen("a", listOf(mail("1", "2026-12-04T10:00:00Z")))

        assertEquals(millis("2026-12-04T12:00:00Z"), state.watermark("a"))
    }

    @Test
    fun `the all inboxes list updates each mailbox its rows belong to`() = runTest {
        markSeen(
            mailboxId = "",
            emails = listOf(
                mail("1", "2026-12-04T10:00:00Z", mailboxId = "a"),
                mail("2", "2026-12-04T11:00:00Z", mailboxId = "b"),
            ),
        )

        assertEquals(millis("2026-12-04T10:00:00Z"), state.watermark("a"))
        assertEquals(millis("2026-12-04T11:00:00Z"), state.watermark("b"))
        assertEquals(setOf("a", "b"), notifier.clearedMailboxes.toSet())
    }

    @Test
    fun `a message with an unreadable date is ignored rather than crashing`() = runTest {
        markSeen("a", listOf(mail("1", "not a date"), mail("2", "2026-12-04T10:00:00Z")))

        assertEquals(millis("2026-12-04T10:00:00Z"), state.watermark("a"))
    }

    @Test
    fun `seeing the inbox clears its badge, leaving other mailboxes' unread counts`() = runTest {
        state.setUnreadCount("a", 3)
        state.setUnreadCount("b", 2)

        markSeen("a", listOf(mail("1", "2026-12-04T10:00:00Z")))

        assertEquals(2, badge.count)
        assertEquals(2, state.unreadCounts()["b"])
        assertEquals(0, state.unreadCounts()["a"])
    }

    @Test
    fun `seeing the only mailbox clears the badge completely`() = runTest {
        state.setUnreadCount("a", 3)

        markSeen("a", emptyList())

        assertEquals(listOf(0), badge.calls)
    }
}
