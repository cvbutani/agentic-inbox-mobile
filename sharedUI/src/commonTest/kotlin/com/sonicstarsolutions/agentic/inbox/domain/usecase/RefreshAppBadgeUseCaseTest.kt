package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RefreshAppBadgeUseCaseTest {

    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val badge = FakeAppBadge()
    private val refresh = RefreshAppBadgeUseCase(settings, state, badge)

    @Test
    fun `sets the badge to the sum of enabled mailboxes' unread counts`() = runTest {
        state.setUnreadCount("a", 2)
        state.setUnreadCount("b", 3)

        refresh()

        assertEquals(5, badge.count)
    }

    @Test
    fun `clears the badge when there is no unread mail`() = runTest {
        refresh()

        assertEquals(listOf(0), badge.calls)
    }

    @Test
    fun `clears the badge when notifications are off`() = runTest {
        state.setUnreadCount("a", 4)
        settings.value = NotificationSettings(enabled = false)

        refresh()

        assertEquals(listOf(0), badge.calls)
    }

    @Test
    fun `ignores a mailbox that turned notifications off`() = runTest {
        settings.value = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("b" to MailboxNotificationOverride(enabled = false)),
        )
        state.setUnreadCount("a", 1)
        state.setUnreadCount("b", 5)

        refresh()

        assertEquals(1, badge.count)
    }
}
