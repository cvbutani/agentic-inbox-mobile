package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.Credentials
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeCredentialsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeFolderRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RunBackgroundMailCheckUseCaseTest {

    private val credentials = FakeCredentialsRepository()
    private val emails = FakeEmailRepository()
    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val run = RunBackgroundMailCheckUseCase(
        loadCredentials = LoadCredentialsUseCase(credentials),
        observeCredentials = ObserveCredentialsUseCase(credentials),
        checker = NewMailChecker(
            settings = settings,
            mailboxes = FakeMailboxRepository(
                result = Result.success(listOf(Mailbox(id = "a", email = "a@example.dev", name = "a"))),
            ),
            emails = emails,
            folders = FakeFolderRepository(),
            state = state,
            notifier = FakeNewMailNotifier(),
            refreshBadge = RefreshAppBadgeUseCase(settings, state, FakeAppBadge()),
        ),
    )

    @Test
    fun `loads the stored credentials before checking, since a background process has none yet`() = runTest {
        credentials.stored = Credentials(baseUrl = "https://mail.example.dev", clientId = "id", clientSecret = "secret")

        val result = run()

        assertEquals(credentials.stored, credentials.state.value)
        assertEquals(CheckResult.Done(checked = 1, notified = 0, failed = 0), result)
    }

    @Test
    fun `checks nothing when signed out`() = runTest {
        val result = run()

        assertEquals(CheckResult.Skipped, result)
        assertTrue(emails.calls.isEmpty())
    }
}
