package com.sonicstarsolutions.agentic.inbox.ui.settings

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.interval_hours
import agentic_inbox.sharedui.generated.resources.interval_minutes
import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.data.repository.NotificationSettingsRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.QuietHours
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshAppBadgeUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RefreshNewMailChecksUseCase
import com.sonicstarsolutions.agentic.inbox.platform.AppInfo
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailScheduler
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationPermission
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
class NotificationSettingsViewModelTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val storage = InMemoryNotificationSettingsStorage()
    private val permission = FakeNotificationPermission()
    private val scheduler = FakeNewMailScheduler()
    private val badge = FakeAppBadge()
    private val newMailState = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val mailboxes = FakeMailboxRepository(
        result = Result.success(listOf(Mailbox(id = "a", email = "a@example.dev", name = "a"))),
    )

    private class FakeAppInfo(override val backgroundTimingNote: UiMessage? = null) : AppInfo {
        override val versionName: String = "1.0"
    }

    private fun buildViewModel(appInfo: AppInfo = FakeAppInfo()): NotificationSettingsViewModel {
        val repository = NotificationSettingsRepositoryImpl(storage, CoroutineScope(UnconfinedTestDispatcher()))
        return NotificationSettingsViewModel(
            repository = repository,
            permission = permission,
            refreshChecks = RefreshNewMailChecksUseCase(
                repository,
                mailboxes,
                newMailState,
                scheduler,
                RefreshAppBadgeUseCase(repository, newMailState, badge),
            ),
            newMailState = newMailState,
            appInfo = appInfo,
        )
    }

    @Test
    fun `starts off with the 30 minute default`() = runTest {
        val state = buildViewModel().state.value

        assertFalse(state.enabled)
        assertEquals(30, state.defaultIntervalMinutes)
        assertFalse(state.blockedBySystem)
    }

    @Test
    fun `turning on asks for permission, saves and schedules`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onEnabledChanged(true)

        assertEquals(1, permission.requests)
        assertTrue(viewModel.state.value.enabled)
        assertTrue(storage.stored.enabled)
        assertEquals(listOf("schedule(30)"), scheduler.calls)
    }

    @Test
    fun `does not ask again when permission is already granted`() = runTest {
        permission.granted = true

        buildViewModel().onEnabledChanged(true)

        assertEquals(0, permission.requests)
        assertTrue(storage.stored.enabled)
    }

    @Test
    fun `a refused permission leaves notifications off and says why`() = runTest {
        permission.grantOnRequest = false
        val viewModel = buildViewModel()

        viewModel.onEnabledChanged(true)

        assertFalse(viewModel.state.value.enabled)
        assertFalse(storage.stored.enabled)
        assertTrue(viewModel.state.value.blockedBySystem)
        assertTrue(scheduler.calls.isEmpty())
    }

    @Test
    fun `turning off saves and cancels without asking anything`() = runTest {
        storage.stored = NotificationSettings(enabled = true)
        permission.granted = true
        val viewModel = buildViewModel()

        viewModel.onEnabledChanged(false)

        assertFalse(storage.stored.enabled)
        assertEquals(listOf("cancel()"), scheduler.calls)
        assertEquals(0, permission.requests)
    }

    @Test
    fun `choosing a default interval saves it and reschedules`() = runTest {
        storage.stored = NotificationSettings(enabled = true)
        val viewModel = buildViewModel()

        viewModel.onDefaultIntervalChosen(120)

        assertEquals(120, viewModel.state.value.defaultIntervalMinutes)
        assertEquals(120, storage.stored.defaultIntervalMinutes)
        assertEquals(listOf("schedule(120)"), scheduler.calls)
    }

    @Test
    fun `permission revoked in system settings shows as blocked when the screen returns`() = runTest {
        storage.stored = NotificationSettings(enabled = true)
        permission.granted = false
        val viewModel = buildViewModel()

        viewModel.onScreenShown()

        assertTrue(viewModel.state.value.blockedBySystem)
    }

    @Test
    fun `the blocked notice clears once permission is granted in system settings`() = runTest {
        permission.grantOnRequest = false
        val viewModel = buildViewModel()
        viewModel.onEnabledChanged(true)

        permission.granted = true
        viewModel.onScreenShown()

        assertFalse(viewModel.state.value.blockedBySystem)
    }

    @Test
    fun `no blocked notice for a user who never turned notifications on`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onScreenShown()

        assertFalse(viewModel.state.value.blockedBySystem)
    }

    @Test
    fun `opens the system settings`() = runTest {
        buildViewModel().onOpenSystemSettings()

        assertEquals(1, permission.settingsOpened)
    }

    @Test
    fun `passes on the platform's note about timing, if it has one`() = runTest {
        assertNull(buildViewModel().state.value.timingNote)
        assertEquals(UiMessage.Text("later"), buildViewModel(FakeAppInfo(UiMessage.Text("later"))).state.value.timingNote)
    }

    @Test
    fun `intervals read as plural resources in minutes then hours`() {
        assertEquals(
            listOf(
                UiMessage.Plural(Res.plurals.interval_minutes, 15, listOf(15)),
                UiMessage.Plural(Res.plurals.interval_minutes, 30, listOf(30)),
                UiMessage.Plural(Res.plurals.interval_hours, 1, listOf(1)),
                UiMessage.Plural(Res.plurals.interval_hours, 2, listOf(2)),
                UiMessage.Plural(Res.plurals.interval_hours, 4, listOf(4)),
            ),
            listOf(15, 30, 60, 120, 240).map(::intervalLabel),
        )
    }

    @Test
    fun `quiet hours start off, overnight 22 to 7`() = runTest {
        val state = buildViewModel().state.value

        assertFalse(state.quietHoursEnabled)
        assertEquals(QuietHours.DEFAULT_START_MINUTE, state.quietHoursStartMinute)
        assertEquals(QuietHours.DEFAULT_END_MINUTE, state.quietHoursEndMinute)
    }

    @Test
    fun `turning quiet hours on and choosing times persists them`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onQuietHoursEnabledChanged(true)
        viewModel.onQuietHoursStartChanged(23 * 60 + 30)
        viewModel.onQuietHoursEndChanged(6 * 60 + 15)

        assertEquals(QuietHours(enabled = true, startMinute = 1410, endMinute = 375), storage.stored.quietHours)
        val state = viewModel.state.value
        assertTrue(state.quietHoursEnabled)
        assertEquals(1410, state.quietHoursStartMinute)
        assertEquals(375, state.quietHoursEndMinute)
    }

    @Test
    fun `an out-of-range quiet time is clamped before it is stored`() = runTest {
        val viewModel = buildViewModel()

        viewModel.onQuietHoursStartChanged(2000)
        viewModel.onQuietHoursEndChanged(-10)

        assertEquals(1439, storage.stored.quietHours.startMinute)
        assertEquals(0, storage.stored.quietHours.endMinute)
    }

    @Test
    fun `a single failed check is not shown as a sign-in problem`() = runTest {
        newMailState.recordAuthFailure()

        assertFalse(buildViewModel().state.value.signInProblem)
    }

    @Test
    fun `repeated authentication failures surface a quiet sign-in notice that clears on success`() = runTest {
        newMailState.recordAuthFailure()
        newMailState.recordAuthFailure()
        val viewModel = buildViewModel()
        assertTrue(viewModel.state.value.signInProblem)

        newMailState.resetAuthFailures()
        viewModel.onScreenShown()

        assertFalse(viewModel.state.value.signInProblem)
    }
}
