package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.NotificationSettingsRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxNotificationOverride
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshAppBadgeUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshNewMailChecksUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailScheduler
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNotificationSettingsStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MailboxNotificationsViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val storage = InMemoryNotificationSettingsStorage(NotificationSettings(enabled = true))
    private val scheduler = FakeNewMailScheduler()
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val badge = FakeAppBadge()
    private val mailboxes = FakeMailboxRepository(
        result = Result.success(listOf("a", "b").map { Mailbox(id = it, email = "$it@example.dev", name = it) }),
    )

    private fun buildViewModel(mailboxId: String = "a"): MailboxNotificationsViewModel {
        val repository = NotificationSettingsRepositoryImpl(storage, CoroutineScope(UnconfinedTestDispatcher()))
        return MailboxNotificationsViewModel(
            repository = repository,
            refreshChecks = RefreshNewMailChecksUseCase(
                repository,
                mailboxes,
                state,
                scheduler,
                RefreshAppBadgeUseCase(repository, state, badge),
            ),
            mailboxId = mailboxId,
        )
    }

    @Test
    fun `a mailbox with no override is on and follows the default`() = runTest {
        storage.stored = NotificationSettings(enabled = true, defaultIntervalMinutes = 60)

        val state = buildViewModel().state.value

        assertTrue(state.available)
        assertTrue(state.enabled)
        assertNull(state.intervalMinutes)
        assertEquals(60, state.defaultIntervalMinutes)
    }

    @Test
    fun `is unavailable while notifications are off for the app, keeping its own choice`() = runTest {
        storage.stored = NotificationSettings(
            enabled = false,
            mailboxes = mapOf("a" to MailboxNotificationOverride(enabled = false)),
        )

        val state = buildViewModel().state.value

        assertFalse(state.available)
        assertFalse(state.enabled)
    }

    @Test
    fun `turning this mailbox off saves only this mailbox and reschedules`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onEnabledChanged(false)

        assertFalse(viewModel.state.value.enabled)
        assertEquals(setOf("a"), storage.stored.mailboxes.keys)
        assertTrue(storage.stored.enabled)
        assertEquals(listOf("schedule(30)"), scheduler.calls)
    }

    @Test
    fun `turning this mailbox off forgets its unread state and updates the badge`() = runTest {
        state.setUnreadCount("a", 2)
        state.setUnreadCount("b", 3)
        val viewModel = buildViewModel("a")

        viewModel.onEnabledChanged(false)

        assertNull(state.unreadCounts()["a"])
        assertEquals(3, badge.count)
    }

    @Test
    fun `overriding the interval reschedules at the new shortest`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onIntervalChosen(15)

        assertEquals(15, viewModel.state.value.intervalMinutes)
        assertEquals(listOf("schedule(15)"), scheduler.calls)
    }

    @Test
    fun `going back to the default removes the override`() = runTest {
        storage.stored = NotificationSettings(
            enabled = true,
            mailboxes = mapOf("a" to MailboxNotificationOverride(intervalMinutes = 240)),
        )
        val viewModel = buildViewModel()
        assertEquals(240, viewModel.state.value.intervalMinutes)

        viewModel.onIntervalChosen(null)

        assertNull(viewModel.state.value.intervalMinutes)
        assertTrue(storage.stored.mailboxes.isEmpty())
    }
}
